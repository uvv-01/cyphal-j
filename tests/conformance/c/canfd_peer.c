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
    } else {
        fprintf(stderr, "Unknown mode: %s\n", mode);
        close(fd);
        return 2;
    }

    close(fd);
    return 0;
}
