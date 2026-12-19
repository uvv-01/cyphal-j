#define _DEFAULT_SOURCE
#define _POSIX_C_SOURCE 200809L

#include "canard.h"

#include <errno.h>
#include <linux/can.h>
#include <linux/can/raw.h>
#include <net/if.h>
#include <poll.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>

static void* mem_alloc(void* const user_reference, const size_t size) {
    (void) user_reference;
    return malloc(size);
}

static void mem_free(void* const user_reference, const size_t size, void* const pointer) {
    (void) user_reference;
    (void) size;
    free(pointer);
}

static uint64_t now_usec(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return ((uint64_t) ts.tv_sec * 1000000ULL) + ((uint64_t) ts.tv_nsec / 1000ULL);
}

static int open_canfd_socket(const char* ifname) {
    int fd = socket(PF_CAN, SOCK_RAW, CAN_RAW);
    if (fd < 0) { perror("socket"); return -1; }
    int enable_fd = 1;
    if (setsockopt(fd, SOL_CAN_RAW, CAN_RAW_FD_FRAMES, &enable_fd, sizeof(enable_fd)) < 0) {
        perror("setsockopt(CAN_RAW_FD_FRAMES)");
        close(fd);
        return -1;
    }
    struct ifreq ifr;
    memset(&ifr, 0, sizeof(ifr));
    snprintf(ifr.ifr_name, sizeof(ifr.ifr_name), "%s", ifname);
    if (ioctl(fd, SIOCGIFINDEX, &ifr) < 0) { perror("ioctl"); close(fd); return -1; }
    struct sockaddr_can addr;
    memset(&addr, 0, sizeof(addr));
    addr.can_family = AF_CAN;
    addr.can_ifindex = ifr.ifr_ifindex;
    if (bind(fd, (struct sockaddr*) &addr, sizeof(addr)) < 0) { perror("bind"); close(fd); return -1; }
    return fd;
}

static void fill_pattern(uint8_t* dst, size_t len, uint8_t seed) {
    for (size_t i = 0; i < len; i++) {
        dst[i] = (uint8_t) ((seed * 37U + (uint8_t) i) & 0xFFU);
    }
}

static int check_padded_payload(const uint8_t* got, size_t got_len, const uint8_t* expected, size_t exp_len) {
    if (got_len < exp_len) {
        fprintf(stderr, "Length too small: got=%zu expected>=%zu\n", got_len, exp_len);
        return -1;
    }
    if (exp_len > 0 && memcmp(got, expected, exp_len) != 0) {
        fprintf(stderr, "Payload prefix mismatch at len=%zu\n", exp_len);
        return -1;
    }
    for (size_t i = exp_len; i < got_len; i++) {
        if (got[i] != 0U) {
            fprintf(stderr, "Non-zero transport padding at byte %zu: 0x%02X\n", i, got[i]);
            return -1;
        }
    }
    return 0;
}

static int write_raw_fd_frame(int fd, uint32_t ext_id, const uint8_t* data, uint8_t len) {
    struct canfd_frame cf;
    memset(&cf, 0, sizeof(cf));
    cf.can_id = ext_id | CAN_EFF_FLAG;
    cf.len = len;
    cf.flags = CANFD_BRS;
    if (len > 0 && data != NULL) {
        memcpy(cf.data, data, len);
    }
    if (write(fd, &cf, sizeof(cf)) != (ssize_t) sizeof(cf)) {
        perror("write(raw canfd)");
        return -1;
    }
    return 0;
}

static uint16_t crc16_ccitt_false(const uint8_t* data, size_t len) {
    uint16_t crc = 0xFFFFU;
    for (size_t i = 0; i < len; i++) {
        crc ^= (uint16_t) (((uint16_t) data[i]) << 8U);
        for (int b = 0; b < 8; b++) {
            crc = (crc & 0x8000U) ? (uint16_t) ((crc << 1U) ^ 0x1021U) : (uint16_t) (crc << 1U);
        }
    }
    return crc;
}

static int send_fd_transfer(
    int fd,
    struct CanardInstance* ins,
    struct CanardMemoryResource mem,
    const struct CanardTransferMetadata* meta,
    const uint8_t* payload_buf,
    size_t payload_len)
{
    struct CanardTxQueue txq = canardTxInit(64, CANARD_MTU_CAN_FD, mem);
    const struct CanardPayload pl = { .size = payload_len, .data = payload_len > 0 ? payload_buf : NULL };
    uint64_t now = now_usec();
    if (canardTxPush(&txq, ins, now + 2000000ULL, meta, pl, now, NULL) <= 0) {
        fprintf(stderr, "canardTxPush(FD) failed\n");
        return -1;
    }
    struct CanardTxQueueItem* item = NULL;
    while ((item = canardTxPeek(&txq)) != NULL) {
        struct canfd_frame cf;
        memset(&cf, 0, sizeof(cf));
        cf.can_id = item->frame.extended_can_id | CAN_EFF_FLAG;
        cf.len = (uint8_t) item->frame.payload.size;
        cf.flags = CANFD_BRS;
        if (cf.len > 0 && item->frame.payload.data != NULL) {
            memcpy(cf.data, item->frame.payload.data, cf.len);
        }
        if (write(fd, &cf, sizeof(cf)) != (ssize_t) sizeof(cf)) {
            perror("write(canfd)");
            canardTxPop(&txq, item); canardTxFree(&txq, ins, item);
            return -1;
        }
        canardTxPop(&txq, item);
        canardTxFree(&txq, ins, item);
    }
    return 0;
}

static int rx_wait_fd(int fd, struct CanardInstance* ins, int timeout_ms, struct CanardRxTransfer* out) {
    uint64_t deadline = now_usec() + (uint64_t) timeout_ms * 1000ULL;
    while (true) {
        uint64_t cur = now_usec();
        if (cur >= deadline) {
            fprintf(stderr, "Timed out waiting for CAN FD transfer\n");
            return -1;
        }
        int rem = (int) ((deadline - cur) / 1000ULL);
        if (rem < 1) rem = 1;
        struct pollfd pfd = { .fd = fd, .events = POLLIN, .revents = 0 };
        int pr = poll(&pfd, 1, rem);
        if (pr <= 0) continue;
        struct canfd_frame cf;
        if (read(fd, &cf, sizeof(cf)) != (ssize_t) sizeof(cf)) continue;
        if (!(cf.can_id & CAN_EFF_FLAG) || (cf.can_id & (CAN_RTR_FLAG | CAN_ERR_FLAG)) || cf.len > 64) continue;
        struct CanardFrame rf = {
            .extended_can_id = cf.can_id & CAN_EFF_MASK,
            .payload = { .size = cf.len, .data = cf.data },
        };
        memset(out, 0, sizeof(*out));
        int8_t acc = canardRxAccept(ins, now_usec(), &rf, 0U, out, NULL);
        if (acc < 0) return -1;
        if (acc == 1) return 0;
    }
}

int main(int argc, char** argv) {
    if (argc < 3) {
        fprintf(stderr, "Usage: %s <iface> <mode>\n", argv[0]);
        return 2;
    }
    const char* ifname = argv[1];
    const char* mode = argv[2];
    int fd = open_canfd_socket(ifname);
    if (fd < 0) return 1;

    struct CanardMemoryResource mem = { .user_reference = NULL, .allocate = mem_alloc, .deallocate = mem_free };
    struct CanardInstance ins = canardInit(mem);
    ins.node_id = 17;

    if (strcmp(mode, "fd_msg_tx") == 0) {
        size_t sizes[] = { 10, 45, 63, 73, 150 };
        for (size_t i = 0; i < 5; i++) {
            uint8_t buf[160];
            fill_pattern(buf, sizes[i], (uint8_t) (i + 1));
            struct CanardTransferMetadata meta = { CanardPriorityFast, CanardTransferKindMessage, 1400U, CANARD_NODE_ID_UNSET, (uint8_t) i };
            if (send_fd_transfer(fd, &ins, mem, &meta, buf, sizes[i]) != 0) return 1;
            usleep(2000);
        }
        printf("LC_CANFD_MSG_TX_OK count=5\n");
    } else if (strcmp(mode, "fd_msg_rx") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1400U, 256U, 2000000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        size_t sizes[] = { 10, 45, 63, 73, 150 };
        for (size_t i = 0; i < 5; i++) {
            struct CanardRxTransfer tr;
            if (rx_wait_fd(fd, &ins, 10000, &tr) != 0) return 1;
            uint8_t exp[160];
            fill_pattern(exp, sizes[i], (uint8_t) (i + 20));
            if (check_padded_payload((const uint8_t*) tr.payload.data, tr.payload.size, exp, sizes[i]) != 0) {
                return 1;
            }
            if (tr.payload.data) mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
        }
        printf("LC_CANFD_MSG_RX_OK count=5\n");
    } else if (strcmp(mode, "fd_svc_server") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindRequest, 250U, 256U, 2000000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        struct CanardRxTransfer req;
        if (rx_wait_fd(fd, &ins, 10000, &req) != 0) return 1;
        uint8_t exp_req[100];
        fill_pattern(exp_req, 100, 5);
        if (check_padded_payload((const uint8_t*) req.payload.data, req.payload.size, exp_req, 100) != 0) {
            return 1;
        }
        uint8_t resp[80];
        fill_pattern(resp, 80, 9);
        struct CanardTransferMetadata rmeta = {
            .priority = req.metadata.priority,
            .transfer_kind = CanardTransferKindResponse,
            .port_id = req.metadata.port_id,
            .remote_node_id = req.metadata.remote_node_id,
            .transfer_id = req.metadata.transfer_id,
        };
        if (send_fd_transfer(fd, &ins, mem, &rmeta, resp, sizeof(resp)) != 0) return 1;
        printf("LC_CANFD_SVC_SERVER_OK tid=%u req_rx=%zu resp_tx=80\n",
                (unsigned) req.metadata.transfer_id, req.payload.size);
        mem_free(NULL, req.payload.allocated_size, req.payload.data);
    } else if (strcmp(mode, "fd_svc_client") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindResponse, 251U, 256U, 2000000ULL, &sub);
        uint8_t req[90];
        fill_pattern(req, 90, 11);
        struct CanardTransferMetadata rmeta = {
            .priority = CanardPriorityNominal,
            .transfer_kind = CanardTransferKindRequest,
            .port_id = 251U,
            .remote_node_id = 42,
            .transfer_id = 6,
        };
        if (send_fd_transfer(fd, &ins, mem, &rmeta, req, sizeof(req)) != 0) return 1;
        struct CanardRxTransfer resp;
        if (rx_wait_fd(fd, &ins, 10000, &resp) != 0) return 1;
        uint8_t exp_resp[70];
        fill_pattern(exp_resp, 70, 15);
        if (resp.metadata.transfer_id != 6 ||
            check_padded_payload((const uint8_t*) resp.payload.data, resp.payload.size, exp_resp, 70) != 0) {
            return 1;
        }
        printf("LC_CANFD_SVC_CLIENT_OK tid=%u req_tx=90 resp_rx=%zu\n",
                (unsigned) resp.metadata.transfer_id, resp.payload.size);
        mem_free(NULL, resp.payload.allocated_size, resp.payload.data);
    } else if (strcmp(mode, "fd_anon_tx") == 0) {
        ins.node_id = CANARD_NODE_ID_UNSET;
        uint8_t buf[63];
        fill_pattern(buf, 63, 31);
        struct CanardTransferMetadata meta = { CanardPriorityFast, CanardTransferKindMessage, 1401U, CANARD_NODE_ID_UNSET, 0 };
        if (send_fd_transfer(fd, &ins, mem, &meta, buf, 63) != 0) return 1;
        printf("LC_CANFD_ANON_TX_OK len=63\n");
    } else if (strcmp(mode, "fd_anon_rx") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1401U, 64U, 2000000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        struct CanardRxTransfer tr;
        if (rx_wait_fd(fd, &ins, 10000, &tr) != 0) return 1;
        uint8_t exp[63]; fill_pattern(exp, 63, 41);
        if (tr.metadata.remote_node_id != CANARD_NODE_ID_UNSET ||
            check_padded_payload((const uint8_t*) tr.payload.data, tr.payload.size, exp, 63) != 0) {
            mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
            return 1;
        }
        mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
        printf("LC_CANFD_ANON_RX_OK remote_node_id=%u len=63\n", (unsigned) tr.metadata.remote_node_id);
    } else if (strcmp(mode, "fd_adversarial_tx") == 0) {
        uint32_t valid_id = (3U << 26U) | (3U << 21U) | (1402U << 8U) | 17U;
        // 1. reserved bit 23 set in CAN FD frame
        uint8_t sf[12]; memset(sf, 0, sizeof(sf)); sf[0] = 0x5A; sf[11] = 0xE0;
        if (write_raw_fd_frame(fd, valid_id | (1U << 23U), sf, 12) != 0) return 1;
        // 2. 0-byte empty CAN FD frame
        if (write_raw_fd_frame(fd, valid_id, NULL, 0) != 0) return 1;
        // 3. truncated non-final FD frame (32B < 64B, SOT=1, EOT=0, toggle=1)
        uint8_t trunc32[32]; fill_pattern(trunc32, 31, 5); trunc32[31] = 0xA0;
        if (write_raw_fd_frame(fd, valid_id, trunc32, 32) != 0) return 1;
        // 4. single-frame FD with toggle=0 (0xC0)
        uint8_t bad_tog[12]; memset(bad_tog, 0, sizeof(bad_tog)); bad_tog[0] = 0x11; bad_tog[11] = 0xC0;
        if (write_raw_fd_frame(fd, valid_id, bad_tog, 12) != 0) return 1;
        // 5. multi-frame FD with corrupted CRC on TID=1
        uint8_t bad_f0[64]; fill_pattern(bad_f0, 63, 7); bad_f0[63] = 0xA1;
        uint8_t bad_f1[12]; memset(bad_f1, 0, sizeof(bad_f1)); bad_f1[0] = 0xAA; bad_f1[11] = 0x41;
        if (write_raw_fd_frame(fd, valid_id, bad_f0, 64) != 0) return 1;
        if (write_raw_fd_frame(fd, valid_id, bad_f1, 12) != 0) return 1;
        // 6. valid-CRC 71-byte FD transfer with non-zero byte at index 70 (past Java limit 70 -> resourceLimitDrop)
        uint8_t f0[64]; uint8_t pl71[71]; fill_pattern(pl71, 71, 8); pl71[70] = 0x5A;
        memcpy(f0, pl71, 63); f0[63] = 0xA2;
        uint8_t pad_tail[16]; memset(pad_tail, 0, sizeof(pad_tail));
        memcpy(pad_tail, pl71 + 63, 8); // bytes 63..70
        uint8_t crc_input[76]; memset(crc_input, 0, sizeof(crc_input));
        memcpy(crc_input, pl71, 71); // 5 zero pad bytes -> 76 bytes before CRC (63 + 8 + 5 + 2 + 1 = 79 -> 16B second frame)
        uint16_t crc = crc16_ccitt_false(crc_input, 76);
        pad_tail[13] = (uint8_t) (crc >> 8U);
        pad_tail[14] = (uint8_t) (crc & 0xFFU);
        pad_tail[15] = 0x42; // EOT=1, toggle=0, TID=2
        if (write_raw_fd_frame(fd, valid_id, f0, 64) != 0) return 1;
        if (write_raw_fd_frame(fd, valid_id, pad_tail, 16) != 0) return 1;
        usleep(5000);
        // 7. Genuine 70-byte multi-frame FD transfer on TID=9 (matches Java limit 70)
        uint8_t good70[70]; fill_pattern(good70, 70, 77);
        struct CanardTransferMetadata meta = { CanardPriorityFast, CanardTransferKindMessage, 1402U, CANARD_NODE_ID_UNSET, 9 };
        if (send_fd_transfer(fd, &ins, mem, &meta, good70, 70) != 0) return 1;
        printf("LC_CANFD_ADVERSARIAL_TX_OK\n");
    } else if (strcmp(mode, "fd_adversarial_rx") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1402U, 70U, 2000000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        struct CanardRxTransfer tr;
        if (rx_wait_fd(fd, &ins, 10000, &tr) != 0) return 1;
        uint8_t exp[70]; fill_pattern(exp, 70, 77);
        if (tr.metadata.transfer_id != 9 ||
            check_padded_payload((const uint8_t*) tr.payload.data, tr.payload.size, exp, 70) != 0) {
            fprintf(stderr, "FD adversarial RX mismatch: tid=%u len=%zu\n",
                    (unsigned) tr.metadata.transfer_id, tr.payload.size);
            mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
            return 1;
        }
        mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
        printf("LC_CANFD_ADVERSARIAL_RX_OK recovered_tid=9 len=70\n");
    } else if (strcmp(mode, "fd_rollover_tx") == 0) {
        for (int i = 0; i < 35; i++) {
            uint8_t buf[80];
            size_t len = (i % 2 == 0) ? 12U : 80U;
            fill_pattern(buf, len, (uint8_t) i);
            struct CanardTransferMetadata meta = { CanardPriorityNominal, CanardTransferKindMessage, 1406U, CANARD_NODE_ID_UNSET, (uint8_t) (i & 31) };
            if (send_fd_transfer(fd, &ins, mem, &meta, buf, len) != 0) return 1;
            usleep(1500);
        }
        printf("LC_CANFD_ROLLOVER_TX_OK count=35\n");
    } else if (strcmp(mode, "fd_rollover_rx") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1406U, 128U, 2000000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        for (int i = 0; i < 35; i++) {
            struct CanardRxTransfer tr;
            if (rx_wait_fd(fd, &ins, 10000, &tr) != 0) return 1;
            size_t len = (i % 2 == 0) ? 12U : 80U;
            uint8_t exp[80]; fill_pattern(exp, len, (uint8_t) i);
            if (tr.metadata.transfer_id != (uint8_t) (i & 31) ||
                check_padded_payload((const uint8_t*) tr.payload.data, tr.payload.size, exp, len) != 0) {
                fprintf(stderr, "FD Rollover RX mismatch at %d: tid=%u len=%zu\n", i, tr.metadata.transfer_id, tr.payload.size);
                mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
                return 1;
            }
            mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
        }
        printf("LC_CANFD_ROLLOVER_RX_OK count=35\n");
    } else if (strcmp(mode, "fd_preempt_tx") == 0) {
        uint8_t low_pl[140]; fill_pattern(low_pl, 140, 42);
        uint8_t high_pl[80]; fill_pattern(high_pl, 80, 99);
        struct CanardTxQueue q = canardTxInit(64, CANARD_MTU_CAN_FD, mem);
        struct CanardTransferMetadata m_low = { CanardPrioritySlow, CanardTransferKindMessage, 1403U, CANARD_NODE_ID_UNSET, 0 };
        struct CanardTransferMetadata m_high = { CanardPriorityImmediate, CanardTransferKindMessage, 1403U, CANARD_NODE_ID_UNSET, 1 };
        uint64_t t = now_usec();
        canardTxPush(&q, &ins, t + 2000000ULL, &m_low, (struct CanardPayload){ 140, low_pl }, t, NULL);
        struct CanardTxQueueItem* first_low = canardTxPeek(&q);
        write_raw_fd_frame(fd, first_low->frame.extended_can_id, first_low->frame.payload.data, (uint8_t) first_low->frame.payload.size);
        canardTxPop(&q, first_low); canardTxFree(&q, &ins, first_low);
        usleep(2000);
        canardTxPush(&q, &ins, t + 2000000ULL, &m_high, (struct CanardPayload){ 80, high_pl }, t, NULL);
        struct CanardTxQueueItem* it = NULL;
        while ((it = canardTxPeek(&q)) != NULL) {
            write_raw_fd_frame(fd, it->frame.extended_can_id, it->frame.payload.data, (uint8_t) it->frame.payload.size);
            canardTxPop(&q, it); canardTxFree(&q, &ins, it);
            usleep(1000);
        }
        printf("LC_CANFD_PREEMPT_TX_OK\n");
    } else if (strcmp(mode, "fd_xsub_preempt_rx") == 0) {
        struct CanardRxSubscription sub_low, sub_high;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1403U, 256U, 2000000ULL, &sub_low);
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1404U, 256U, 2000000ULL, &sub_high);
        printf("READY\n"); fflush(stdout);
        struct CanardRxTransfer t1, t2;
        if (rx_wait_fd(fd, &ins, 10000, &t1) != 0) return 1;
        if (rx_wait_fd(fd, &ins, 10000, &t2) != 0) return 1;
        uint8_t exp_high[80]; fill_pattern(exp_high, 80, 99);
        uint8_t exp_low[140]; fill_pattern(exp_low, 140, 42);
        if (t1.metadata.port_id != 1404U ||
            check_padded_payload((const uint8_t*) t1.payload.data, t1.payload.size, exp_high, 80) != 0) {
            mem_free(NULL, t1.payload.allocated_size, t1.payload.data);
            mem_free(NULL, t2.payload.allocated_size, t2.payload.data);
            return 1;
        }
        if (t2.metadata.port_id != 1403U ||
            check_padded_payload((const uint8_t*) t2.payload.data, t2.payload.size, exp_low, 140) != 0) {
            mem_free(NULL, t1.payload.allocated_size, t1.payload.data);
            mem_free(NULL, t2.payload.allocated_size, t2.payload.data);
            return 1;
        }
        mem_free(NULL, t1.payload.allocated_size, t1.payload.data);
        mem_free(NULL, t2.payload.allocated_size, t2.payload.data);
        printf("LC_CANFD_XSUB_PREEMPT_RX_OK order=1404(prio1,80B),1403(prio6,140B)\n");
    } else if (strcmp(mode, "fd_tid_policy_tx") == 0) {
        uint8_t buf[10]; memset(buf, 0xA5, sizeof(buf));
        struct CanardTransferMetadata m0 = { CanardPriorityNominal, CanardTransferKindMessage, 1405U, CANARD_NODE_ID_UNSET, 0 };
        struct CanardTransferMetadata m15 = { CanardPriorityNominal, CanardTransferKindMessage, 1405U, CANARD_NODE_ID_UNSET, 15 };
        struct CanardTransferMetadata m16 = { CanardPriorityNominal, CanardTransferKindMessage, 1405U, CANARD_NODE_ID_UNSET, 16 };
        struct CanardTransferMetadata m31 = { CanardPriorityNominal, CanardTransferKindMessage, 1405U, CANARD_NODE_ID_UNSET, 31 };
        buf[0] = 0x10; if (send_fd_transfer(fd, &ins, mem, &m0, buf, 10) != 0) return 1;
        usleep(15000);
        buf[0] = 0x11; if (send_fd_transfer(fd, &ins, mem, &m15, buf, 10) != 0) return 1;
        usleep(350000);
        buf[0] = 0x20; if (send_fd_transfer(fd, &ins, mem, &m0, buf, 10) != 0) return 1;
        usleep(15000);
        buf[0] = 0x21; if (send_fd_transfer(fd, &ins, mem, &m0, buf, 10) != 0) return 1;
        usleep(15000);
        buf[0] = 0x22; if (send_fd_transfer(fd, &ins, mem, &m16, buf, 10) != 0) return 1;
        usleep(15000);
        buf[0] = 0x23; if (send_fd_transfer(fd, &ins, mem, &m31, buf, 10) != 0) return 1;
        usleep(350000);
        buf[0] = 0x30; if (send_fd_transfer(fd, &ins, mem, &m16, buf, 10) != 0) return 1;
        usleep(350000);
        buf[0] = 0x31; if (send_fd_transfer(fd, &ins, mem, &m31, buf, 10) != 0) return 1;
        usleep(350000);
        buf[0] = 0x32; if (send_fd_transfer(fd, &ins, mem, &m31, buf, 10) != 0) return 1;
        usleep(350000);
        buf[0] = 0x33; if (send_fd_transfer(fd, &ins, mem, &m0, buf, 10) != 0) return 1;
        printf("LC_CANFD_TID_POLICY_TX_OK sent=10\n");
    } else if (strcmp(mode, "fd_tid_policy_lc_rx") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1405U, 64U, 200000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        const uint8_t expected_tids[9] = { 0, 15, 0, 16, 31, 16, 31, 31, 0 };
        for (size_t i = 0; i < 9; i++) {
            struct CanardRxTransfer tr;
            if (rx_wait_fd(fd, &ins, 10000, &tr) != 0) return 1;
            if (tr.metadata.transfer_id != expected_tids[i]) {
                fprintf(stderr, "FD libcanard tid_policy mismatch at %zu: expected=%u got=%u\n",
                        i, expected_tids[i], tr.metadata.transfer_id);
                mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
                return 1;
            }
            mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
        }
        printf("LC_CANFD_TID_POLICY_RX_OK accepted=0,15,0,16,31,16,31,31,0\n");
    } else if (strcmp(mode, "fd_edge_tx") == 0) {
        const size_t sizes[4] = { 0, 1, 63, 64 };
        for (size_t i = 0; i < 4; i++) {
            uint8_t buf[64]; fill_pattern(buf, sizes[i], (uint8_t) (i + 5));
            struct CanardTransferMetadata meta = { CanardPriorityFast, CanardTransferKindMessage, 1407U, CANARD_NODE_ID_UNSET, (uint8_t) i };
            if (send_fd_transfer(fd, &ins, mem, &meta, buf, sizes[i]) != 0) return 1;
            usleep(2000);
        }
        printf("LC_CANFD_EDGE_TX_OK sizes=0,1,63,64\n");
    } else if (strcmp(mode, "fd_edge_rx") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1407U, 128U, 2000000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        const size_t sizes[4] = { 0, 1, 63, 64 };
        for (size_t i = 0; i < 4; i++) {
            struct CanardRxTransfer tr;
            if (rx_wait_fd(fd, &ins, 10000, &tr) != 0) return 1;
            uint8_t exp[64]; fill_pattern(exp, sizes[i], (uint8_t) (i + 15));
            if (tr.metadata.transfer_id != (uint8_t) i ||
                check_padded_payload((const uint8_t*) tr.payload.data, tr.payload.size, exp, sizes[i]) != 0) {
                mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
                return 1;
            }
            mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
        }
        printf("LC_CANFD_EDGE_RX_OK sizes=0,1,63,64\n");
    } else {
        fprintf(stderr, "Unknown mode: %s\n", mode);
        close(fd);
        return 2;
    }

    close(fd);
    return 0;
}
