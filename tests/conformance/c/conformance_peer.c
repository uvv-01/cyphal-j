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

static int open_can_socket(const char* ifname) {
    int fd = socket(PF_CAN, SOCK_RAW, CAN_RAW);
    if (fd < 0) { perror("socket"); return -1; }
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

static int write_raw_frame(int fd, uint32_t ext_id, const uint8_t* data, uint8_t dlc) {
    struct can_frame cf;
    memset(&cf, 0, sizeof(cf));
    cf.can_id = ext_id | CAN_EFF_FLAG;
    cf.can_dlc = dlc;
    if (dlc > 0 && data != NULL) {
        memcpy(cf.data, data, dlc);
    }
    if (write(fd, &cf, sizeof(cf)) != (ssize_t) sizeof(cf)) {
        perror("write(raw)");
        return -1;
    }
    return 0;
}

static int send_transfer(
    int fd,
    struct CanardInstance* ins,
    struct CanardMemoryResource mem,
    const struct CanardTransferMetadata* meta,
    const uint8_t* payload_buf,
    size_t payload_len)
{
    struct CanardTxQueue txq = canardTxInit(64, CANARD_MTU_CAN_CLASSIC, mem);
    const struct CanardPayload pl = { .size = payload_len, .data = payload_len > 0 ? payload_buf : NULL };
    uint64_t now = now_usec();
    if (canardTxPush(&txq, ins, now + 2000000ULL, meta, pl, now, NULL) <= 0) {
        fprintf(stderr, "canardTxPush failed\n");
        return -1;
    }
    struct CanardTxQueueItem* item = NULL;
    while ((item = canardTxPeek(&txq)) != NULL) {
        if (write_raw_frame(fd, item->frame.extended_can_id,
                (const uint8_t*) item->frame.payload.data, (uint8_t) item->frame.payload.size) != 0) {
            canardTxPop(&txq, item); canardTxFree(&txq, ins, item);
            return -1;
        }
        canardTxPop(&txq, item);
        canardTxFree(&txq, ins, item);
    }
    return 0;
}

static int rx_wait_transfer(int fd, struct CanardInstance* ins, int timeout_ms, struct CanardRxTransfer* out) {
    uint64_t deadline = now_usec() + (uint64_t) timeout_ms * 1000ULL;
    while (true) {
        uint64_t cur = now_usec();
        if (cur >= deadline) {
            fprintf(stderr, "Timed out waiting for transfer\n");
            return -1;
        }
        int rem = (int) ((deadline - cur) / 1000ULL);
        if (rem < 1) rem = 1;
        struct pollfd pfd = { .fd = fd, .events = POLLIN, .revents = 0 };
        int pr = poll(&pfd, 1, rem);
        if (pr <= 0) continue;
        struct can_frame cf;
        if (read(fd, &cf, sizeof(cf)) != (ssize_t) sizeof(cf)) continue;
        if (!(cf.can_id & CAN_EFF_FLAG) || (cf.can_id & (CAN_RTR_FLAG | CAN_ERR_FLAG)) || cf.can_dlc > 8) continue;
        struct CanardFrame rf = {
            .extended_can_id = cf.can_id & CAN_EFF_MASK,
            .payload = { .size = cf.can_dlc, .data = cf.data },
        };
        memset(out, 0, sizeof(*out));
        int8_t acc = canardRxAccept(ins, now_usec(), &rf, 0U, out, NULL);
        if (acc < 0) return -1;
        if (acc == 1) return 0;
    }
}

static void fill_pattern(uint8_t* dst, size_t len, uint8_t seed) {
    for (size_t i = 0; i < len; i++) {
        dst[i] = (uint8_t) ((seed * 31U + (uint8_t) i) & 0xFFU);
    }
}

static void write_bits_le(uint8_t* dst, size_t bit_offset, size_t width, uint64_t val) {
    for (size_t b = 0; b < width; b++) {
        size_t pos = bit_offset + b;
        if ((val >> b) & 1ULL) {
            dst[pos >> 3U] |= (uint8_t) (1U << (pos & 7U));
        }
    }
}

int main(int argc, char** argv) {
    if (argc < 3) {
        fprintf(stderr, "Usage: %s <iface> <mode>\n", argv[0]);
        return 2;
    }
    const char* ifname = argv[1];
    const char* mode = argv[2];
    int fd = open_can_socket(ifname);
    if (fd < 0) return 1;

    struct CanardMemoryResource mem = { .user_reference = NULL, .allocate = mem_alloc, .deallocate = mem_free };
    struct CanardInstance ins = canardInit(mem);
    ins.node_id = 17;

    if (strcmp(mode, "boundary_tx") == 0) {
        size_t sizes[] = { 0, 7, 8, 12, 63 };
        for (size_t i = 0; i < 5; i++) {
            uint8_t buf[64];
            fill_pattern(buf, sizes[i], (uint8_t) (i + 1));
            struct CanardTransferMetadata meta = { CanardPriorityHigh, CanardTransferKindMessage, 1234U, CANARD_NODE_ID_UNSET, (uint8_t) i };
            if (send_transfer(fd, &ins, mem, &meta, buf, sizes[i]) != 0) return 1;
            usleep(2000);
        }
        printf("LC_BOUNDARY_TX_OK count=5\n");
    } else if (strcmp(mode, "boundary_rx") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1234U, 128U, 2000000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        size_t sizes[] = { 0, 7, 8, 12, 63 };
        for (size_t i = 0; i < 5; i++) {
            struct CanardRxTransfer tr;
            if (rx_wait_transfer(fd, &ins, 10000, &tr) != 0) return 1;
            uint8_t exp[64]; fill_pattern(exp, sizes[i], (uint8_t) (i + 10));
            if (tr.payload.size != sizes[i] || (sizes[i] > 0 && memcmp(tr.payload.data, exp, sizes[i]) != 0)) {
                fprintf(stderr, "Boundary RX mismatch at %zu: got size=%zu\n", i, tr.payload.size);
                return 1;
            }
            if (tr.payload.data) mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
        }
        printf("LC_BOUNDARY_RX_OK count=5\n");
    } else if (strcmp(mode, "rollover_tx") == 0) {
        for (int i = 0; i < 35; i++) {
            uint8_t buf[10];
            size_t len = (i % 2 == 0) ? 5U : 10U;
            fill_pattern(buf, len, (uint8_t) i);
            struct CanardTransferMetadata meta = { CanardPriorityNominal, CanardTransferKindMessage, 1235U, CANARD_NODE_ID_UNSET, (uint8_t) (i & 31) };
            if (send_transfer(fd, &ins, mem, &meta, buf, len) != 0) return 1;
            usleep(1500);
        }
        printf("LC_ROLLOVER_TX_OK count=35\n");
    } else if (strcmp(mode, "rollover_rx") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1235U, 64U, 2000000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        for (int i = 0; i < 35; i++) {
            struct CanardRxTransfer tr;
            if (rx_wait_transfer(fd, &ins, 10000, &tr) != 0) return 1;
            size_t len = (i % 2 == 0) ? 5U : 10U;
            uint8_t exp[10]; fill_pattern(exp, len, (uint8_t) i);
            if (tr.metadata.transfer_id != (uint8_t) (i & 31) || tr.payload.size != len || memcmp(tr.payload.data, exp, len) != 0) {
                fprintf(stderr, "Rollover RX mismatch at %d: tid=%u len=%zu\n", i, tr.metadata.transfer_id, tr.payload.size);
                return 1;
            }
            mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
        }
        printf("LC_ROLLOVER_RX_OK count=35\n");
    } else if (strcmp(mode, "anon_tx") == 0) {
        ins.node_id = CANARD_NODE_ID_UNSET;
        uint8_t payload[5] = { 0xA1, 0xB2, 0xC3, 0xD4, 0xE5 };
        struct CanardTransferMetadata meta = { CanardPriorityFast, CanardTransferKindMessage, 1236U, CANARD_NODE_ID_UNSET, 0 };
        if (send_transfer(fd, &ins, mem, &meta, payload, 5U) != 0) return 1;
        printf("LC_ANON_TX_OK\n");
    } else if (strcmp(mode, "anon_rx") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1236U, 16U, 2000000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        struct CanardRxTransfer tr;
        if (rx_wait_transfer(fd, &ins, 10000, &tr) != 0) return 1;
        uint8_t exp[4] = { 0xDE, 0xAD, 0xBE, 0xEF };
        if (tr.metadata.remote_node_id != CANARD_NODE_ID_UNSET || tr.payload.size != 4U || memcmp(tr.payload.data, exp, 4U) != 0) {
            fprintf(stderr, "Anon RX mismatch\n"); return 1;
        }
        mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
        printf("LC_ANON_RX_OK remote_node_id=%u\n", (unsigned) tr.metadata.remote_node_id);
    } else if (strcmp(mode, "preempt_tx") == 0) {
        uint8_t low_pl[16]; fill_pattern(low_pl, 16, 42);
        uint8_t high_pl[10]; fill_pattern(high_pl, 10, 99);
        struct CanardTxQueue q = canardTxInit(32, CANARD_MTU_CAN_CLASSIC, mem);
        struct CanardTransferMetadata m_low = { CanardPrioritySlow, CanardTransferKindMessage, 1237U, CANARD_NODE_ID_UNSET, 0 };
        struct CanardTransferMetadata m_high = { CanardPriorityImmediate, CanardTransferKindMessage, 1237U, CANARD_NODE_ID_UNSET, 1 };
        uint64_t t = now_usec();
        canardTxPush(&q, &ins, t + 2000000ULL, &m_low, (struct CanardPayload){ 16, low_pl }, t, NULL);
        // Send 1 frame of low_pl, then push & send all of high_pl, then remainder of low_pl.
        struct CanardTxQueueItem* first_low = canardTxPeek(&q);
        write_raw_frame(fd, first_low->frame.extended_can_id, first_low->frame.payload.data, (uint8_t) first_low->frame.payload.size);
        canardTxPop(&q, first_low); canardTxFree(&q, &ins, first_low);

        canardTxPush(&q, &ins, t + 2000000ULL, &m_high, (struct CanardPayload){ 10, high_pl }, t, NULL);
        struct CanardTxQueueItem* it = NULL;
        while ((it = canardTxPeek(&q)) != NULL) {
            write_raw_frame(fd, it->frame.extended_can_id, it->frame.payload.data, (uint8_t) it->frame.payload.size);
            canardTxPop(&q, it); canardTxFree(&q, &ins, it);
            usleep(1000);
        }
        printf("LC_PREEMPT_TX_OK\n");
    } else if (strcmp(mode, "dsdl_service_server") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindRequest, 120U, 64U, 2000000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        struct CanardRxTransfer req;
        if (rx_wait_transfer(fd, &ins, 10000, &req) != 0) return 1;
        if (req.payload.size != 20U) {
            fprintf(stderr, "Expected 20-byte ConfigureTelemetryRequest, got %zu\n", req.payload.size);
            return 1;
        }
        const uint8_t* p = (const uint8_t*) req.payload.data;
        uint8_t cfg_mode = p[0];
        float target_temp = 0.0f;
        memcpy(&target_temp, p + 1, 4U);
        uint32_t period_ms = (uint32_t) p[5] | ((uint32_t) p[6] << 8U) | ((uint32_t) p[7] << 16U) | ((uint32_t) p[8] << 24U);
        uint32_t delim = (uint32_t) p[9] | ((uint32_t) p[10] << 8U) | ((uint32_t) p[11] << 16U) | ((uint32_t) p[12] << 24U);
        uint16_t sensor_id = (uint16_t) p[13] | ((uint16_t) p[14] << 8U);
        if (cfg_mode != 2U || target_temp != 110.5f || period_ms != 250U || delim != 7U || sensor_id != 99U) {
            fprintf(stderr, "DSDL payload mismatch: mode=%u temp=%.2f period=%u delim=%u sensor=%u\n",
                    cfg_mode, target_temp, period_ms, delim, sensor_id);
            return 1;
        }
        // Build 6-byte ConfigureTelemetryResponse independently bit-by-bit (bool accepted + uint8 applied_mode + float32 clamped=85.0f)
        uint8_t resp[6];
        memset(resp, 0, sizeof(resp));
        write_bits_le(resp, 0U, 1U, 1ULL);
        write_bits_le(resp, 1U, 8U, cfg_mode);
        float clamped = (target_temp > 85.0f) ? 85.0f : target_temp;
        uint32_t clamped_bits = 0;
        memcpy(&clamped_bits, &clamped, 4U);
        write_bits_le(resp, 9U, 32U, clamped_bits);

        struct CanardTransferMetadata rmeta = {
            .priority = req.metadata.priority,
            .transfer_kind = CanardTransferKindResponse,
            .port_id = req.metadata.port_id,
            .remote_node_id = req.metadata.remote_node_id,
            .transfer_id = req.metadata.transfer_id,
        };
        if (send_transfer(fd, &ins, mem, &rmeta, resp, sizeof(resp)) != 0) return 1;
        printf("LC_DSDL_SERVICE_OK mode=%u period=%u sensor=%u\n", cfg_mode, period_ms, sensor_id);
        mem_free(NULL, req.payload.allocated_size, req.payload.data);
    } else if (strcmp(mode, "adversarial_tx") == 0) {
        uint32_t valid_id = (3U << 26U) | (3U << 21U) | (1238U << 8U) | 17U;
        // 1. reserved bit 23 set
        uint8_t sf[2] = { 0x11, 0xE0 };
        write_raw_frame(fd, valid_id | (1U << 23U), sf, 2);
        // 2. reserved bit 7 set
        write_raw_frame(fd, valid_id | (1U << 7U), sf, 2);
        // 3. 0-byte frame
        write_raw_frame(fd, valid_id, NULL, 0);
        // 4. empty multi-frame EOT after frame 0 matching CRC of 5 bytes
        uint8_t pre5[5] = { 1, 2, 3, 4, 5 };
        uint16_t crc = 0xFFFFU;
        for (size_t i = 0; i < 5; i++) {
            crc ^= (uint16_t) (((uint16_t) pre5[i]) << 8U);
            for (int b = 0; b < 8; b++) crc = (crc & 0x8000U) ? (uint16_t) ((crc << 1U) ^ 0x1021U) : (uint16_t) (crc << 1U);
        }
        uint8_t f0[8] = { 1, 2, 3, 4, 5, (uint8_t) (crc >> 8U), (uint8_t) (crc & 0xFFU), 0xA0 };
        uint8_t empty_eot[1] = { 0x40 };
        write_raw_frame(fd, valid_id, f0, 8);
        write_raw_frame(fd, valid_id, empty_eot, 1);
        // 5. bad CRC transfer on TID=1
        uint8_t bad_f0[8] = { 10, 11, 12, 13, 14, 15, 16, 0xA1 };
        uint8_t bad_f1[4] = { 17, 0x00, 0x00, 0x41 };
        write_raw_frame(fd, valid_id, bad_f0, 8);
        write_raw_frame(fd, valid_id, bad_f1, 4);
        usleep(2000);
        // 6. Followed by 1 genuine 16-byte transfer via libcanard (TID=9)
        uint8_t good_pl[16]; fill_pattern(good_pl, 16, 77);
        struct CanardTransferMetadata meta = { CanardPriorityFast, CanardTransferKindMessage, 1238U, CANARD_NODE_ID_UNSET, 9 };
        if (send_transfer(fd, &ins, mem, &meta, good_pl, 16) != 0) return 1;
        printf("LC_ADVERSARIAL_AND_VALID_OK\n");
    } else if (strcmp(mode, "tid_policy_tx") == 0) {
        // Burst 1 (< timeout=200ms): 0, 15
        struct CanardTransferMetadata m0 = { CanardPriorityNominal, CanardTransferKindMessage, 1239U, CANARD_NODE_ID_UNSET, 0 };
        struct CanardTransferMetadata m15 = { CanardPriorityNominal, CanardTransferKindMessage, 1239U, CANARD_NODE_ID_UNSET, 15 };
        uint8_t b0 = 0x10, b1 = 0x11;
        if (send_transfer(fd, &ins, mem, &m0, &b0, 1) != 0) return 1;
        usleep(15000);
        if (send_transfer(fd, &ins, mem, &m15, &b1, 1) != 0) return 1;
        usleep(350000); // > 200ms timeout

        // Burst 2 (< timeout=200ms): 0, 0(dup), 16, 31
        uint8_t b2 = 0x20, b3 = 0x21, b4 = 0x22, b5 = 0x23;
        struct CanardTransferMetadata m16 = { CanardPriorityNominal, CanardTransferKindMessage, 1239U, CANARD_NODE_ID_UNSET, 16 };
        struct CanardTransferMetadata m31 = { CanardPriorityNominal, CanardTransferKindMessage, 1239U, CANARD_NODE_ID_UNSET, 31 };
        if (send_transfer(fd, &ins, mem, &m0, &b2, 1) != 0) return 1;
        usleep(15000);
        if (send_transfer(fd, &ins, mem, &m0, &b3, 1) != 0) return 1;
        usleep(15000);
        if (send_transfer(fd, &ins, mem, &m16, &b4, 1) != 0) return 1;
        usleep(15000);
        if (send_transfer(fd, &ins, mem, &m31, &b5, 1) != 0) return 1;
        usleep(350000); // > 200ms timeout

        // Post-timeout (> 200ms spacing between every transfer): 16, 31, 31(post-timeout dup), 0
        uint8_t b6 = 0x30, b7 = 0x31, b8 = 0x32, b9 = 0x33;
        if (send_transfer(fd, &ins, mem, &m16, &b6, 1) != 0) return 1;
        usleep(350000);
        if (send_transfer(fd, &ins, mem, &m31, &b7, 1) != 0) return 1;
        usleep(350000);
        if (send_transfer(fd, &ins, mem, &m31, &b8, 1) != 0) return 1;
        usleep(350000);
        if (send_transfer(fd, &ins, mem, &m0, &b9, 1) != 0) return 1;
        printf("LC_TID_POLICY_TX_OK sent=10\n");
    } else if (strcmp(mode, "tid_policy_lc_rx") == 0) {
        struct CanardRxSubscription sub;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1239U, 64U, 200000ULL, &sub);
        printf("READY\n"); fflush(stdout);
        // libcanard single-iface accepts 9 transfers: [0, 15, 0, 16, 31, 16, 31, 31, 0] (rejects only immediate dup 0 within 200ms)
        const uint8_t expected_tids[9] = { 0, 15, 0, 16, 31, 16, 31, 31, 0 };
        for (size_t i = 0; i < 9; i++) {
            struct CanardRxTransfer tr;
            if (rx_wait_transfer(fd, &ins, 10000, &tr) != 0) {
                fprintf(stderr, "libcanard tid_policy RX stopped at index %zu\n", i);
                return 1;
            }
            if (tr.metadata.transfer_id != expected_tids[i]) {
                fprintf(stderr, "libcanard tid_policy mismatch at %zu: expected=%u got=%u\n",
                        i, expected_tids[i], tr.metadata.transfer_id);
                mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
                return 1;
            }
            mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
        }
        printf("LC_TID_POLICY_RX_OK accepted=0,15,0,16,31,16,31,31,0\n");
    } else if (strcmp(mode, "xsub_preempt_rx") == 0) {
        struct CanardRxSubscription sub_low, sub_high;
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1237U, 64U, 2000000ULL, &sub_low);
        canardRxSubscribe(&ins, CanardTransferKindMessage, 1240U, 64U, 2000000ULL, &sub_high);
        printf("READY\n"); fflush(stdout);
        struct CanardRxTransfer t1, t2;
        if (rx_wait_transfer(fd, &ins, 10000, &t1) != 0) return 1;
        if (rx_wait_transfer(fd, &ins, 10000, &t2) != 0) return 1;
        uint8_t exp_high[10]; fill_pattern(exp_high, 10, 99);
        uint8_t exp_low[16]; fill_pattern(exp_low, 16, 42);
        if (t1.metadata.port_id != 1240U || t1.payload.size != 10U || memcmp(t1.payload.data, exp_high, 10U) != 0) {
            fprintf(stderr, "Expected preempting high transfer 1240 (10B) first, got port=%u len=%zu\n",
                    (unsigned) t1.metadata.port_id, t1.payload.size);
            mem_free(NULL, t1.payload.allocated_size, t1.payload.data);
            mem_free(NULL, t2.payload.allocated_size, t2.payload.data);
            return 1;
        }
        if (t2.metadata.port_id != 1237U || t2.payload.size != 16U || memcmp(t2.payload.data, exp_low, 16U) != 0) {
            fprintf(stderr, "Expected resumed low transfer 1237 (16B) second, got port=%u len=%zu\n",
                    (unsigned) t2.metadata.port_id, t2.payload.size);
            mem_free(NULL, t1.payload.allocated_size, t1.payload.data);
            mem_free(NULL, t2.payload.allocated_size, t2.payload.data);
            return 1;
        }
        mem_free(NULL, t1.payload.allocated_size, t1.payload.data);
        mem_free(NULL, t2.payload.allocated_size, t2.payload.data);
        printf("LC_XSUB_PREEMPT_RX_OK order=1240(prio1,10B),1237(prio6,16B)\n");
    } else {
        fprintf(stderr, "Unknown mode: %s\n", mode);
        close(fd);
        return 2;
    }

    close(fd);
    return 0;
}
