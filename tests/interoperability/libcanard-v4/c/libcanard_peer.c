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

#if CANARD_CYPHAL_SPECIFICATION_VERSION_MAJOR != 1 || CANARD_CYPHAL_SPECIFICATION_VERSION_MINOR != 0
#error "Expected Cyphal v1.0 specification support in libcanard v4.0.0"
#endif

static void* mem_alloc(void* const user_reference, const size_t size)
{
    (void) user_reference;
    return malloc(size);
}

static void mem_free(void* const user_reference, const size_t size, void* const pointer)
{
    (void) user_reference;
    (void) size;
    free(pointer);
}

static uint64_t now_usec(void)
{
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) {
        return 0;
    }
    return ((uint64_t) ts.tv_sec * 1000000ULL) + ((uint64_t) ts.tv_nsec / 1000ULL);
}

static int hex_nibble(char c)
{
    if (c >= '0' && c <= '9') {
        return c - '0';
    }
    if (c >= 'a' && c <= 'f') {
        return 10 + (c - 'a');
    }
    if (c >= 'A' && c <= 'F') {
        return 10 + (c - 'A');
    }
    return -1;
}

static int decode_hex(const char* hex, uint8_t* out, size_t max_len, size_t* out_len)
{
    size_t len = strlen(hex);
    if ((len % 2U) != 0U) {
        return -1;
    }
    size_t bytes = len / 2U;
    if (bytes > max_len) {
        return -1;
    }
    for (size_t i = 0; i < bytes; i++) {
        int hi = hex_nibble(hex[i * 2U]);
        int lo = hex_nibble(hex[i * 2U + 1U]);
        if (hi < 0 || lo < 0) {
            return -1;
        }
        out[i] = (uint8_t) ((hi << 4) | lo);
    }
    *out_len = bytes;
    return 0;
}

static void print_hex(const uint8_t* data, size_t len)
{
    for (size_t i = 0; i < len; i++) {
        printf("%02X", data[i]);
    }
}

static int open_can_socket(const char* ifname)
{
    int fd = socket(PF_CAN, SOCK_RAW, CAN_RAW);
    if (fd < 0) {
        perror("socket(PF_CAN)");
        return -1;
    }
    struct ifreq ifr;
    memset(&ifr, 0, sizeof(ifr));
    if (strlen(ifname) >= sizeof(ifr.ifr_name)) {
        fprintf(stderr, "Interface name too long: %s\n", ifname);
        close(fd);
        return -1;
    }
    snprintf(ifr.ifr_name, sizeof(ifr.ifr_name), "%s", ifname);
    if (ioctl(fd, SIOCGIFINDEX, &ifr) < 0) {
        perror("ioctl(SIOCGIFINDEX)");
        close(fd);
        return -1;
    }
    struct sockaddr_can addr;
    memset(&addr, 0, sizeof(addr));
    addr.can_family = AF_CAN;
    addr.can_ifindex = ifr.ifr_ifindex;
    if (bind(fd, (struct sockaddr*) &addr, sizeof(addr)) < 0) {
        perror("bind(AF_CAN)");
        close(fd);
        return -1;
    }
    return fd;
}

static int push_and_write_transfer(
    int can_fd,
    struct CanardInstance* ins,
    struct CanardMemoryResource mem,
    const struct CanardTransferMetadata* meta,
    const uint8_t* payload_buf,
    size_t payload_len,
    int* out_frames)
{
    struct CanardTxQueue txq = canardTxInit(64, CANARD_MTU_CAN_CLASSIC, mem);
    const struct CanardPayload payload = {
        .size = payload_len,
        .data = payload_len > 0 ? payload_buf : NULL,
    };
    const uint64_t now = now_usec();
    int32_t pushed = canardTxPush(&txq, ins, now + 2000000ULL, meta, payload, now, NULL);
    if (pushed <= 0) {
        fprintf(stderr, "canardTxPush failed: %d\n", (int) pushed);
        return -1;
    }
    int sent_frames = 0;
    struct CanardTxQueueItem* item = NULL;
    while ((item = canardTxPeek(&txq)) != NULL) {
        if (item->frame.extended_can_id > CAN_EFF_MASK || item->frame.payload.size > 8U) {
            fprintf(stderr, "Unexpected Classic CAN frame dimensions\n");
            canardTxPop(&txq, item);
            canardTxFree(&txq, ins, item);
            return -1;
        }
        struct can_frame cf;
        memset(&cf, 0, sizeof(cf));
        cf.can_id = item->frame.extended_can_id | CAN_EFF_FLAG;
        cf.can_dlc = (uint8_t) item->frame.payload.size;
        if (cf.can_dlc > 0 && item->frame.payload.data != NULL) {
            memcpy(cf.data, item->frame.payload.data, cf.can_dlc);
        }
        ssize_t written = write(can_fd, &cf, sizeof(cf));
        if (written != (ssize_t) sizeof(cf)) {
            perror("write(vcan)");
            canardTxPop(&txq, item);
            canardTxFree(&txq, ins, item);
            return -1;
        }
        sent_frames++;
        canardTxPop(&txq, item);
        canardTxFree(&txq, ins, item);
    }
    if (out_frames != NULL) {
        *out_frames = sent_frames;
    }
    return 0;
}

static int receive_single_transfer(
    int can_fd,
    struct CanardInstance* ins,
    const char* ifname,
    int timeout_ms,
    struct CanardRxTransfer* out_rx)
{
    const uint64_t deadline_usec = now_usec() + ((uint64_t) timeout_ms * 1000ULL);
    while (true) {
        uint64_t current = now_usec();
        if (current >= deadline_usec) {
            fprintf(stderr, "Timed out waiting for libcanard RX transfer on %s\n", ifname);
            return -1;
        }
        int remaining_ms = (int) ((deadline_usec - current) / 1000ULL);
        if (remaining_ms < 1) {
            remaining_ms = 1;
        }
        struct pollfd pfd = { .fd = can_fd, .events = POLLIN, .revents = 0 };
        int pr = poll(&pfd, 1, remaining_ms);
        if (pr < 0) {
            if (errno == EINTR) {
                continue;
            }
            perror("poll");
            return -1;
        }
        if (pr == 0) {
            continue;
        }
        struct can_frame cf;
        ssize_t n = read(can_fd, &cf, sizeof(cf));
        if (n != (ssize_t) sizeof(cf)) {
            continue;
        }
        if (!(cf.can_id & CAN_EFF_FLAG) || (cf.can_id & (CAN_RTR_FLAG | CAN_ERR_FLAG)) || cf.can_dlc > 8) {
            continue;
        }
        struct CanardFrame rx_frame = {
            .extended_can_id = cf.can_id & CAN_EFF_MASK,
            .payload = {
                .size = cf.can_dlc,
                .data = cf.data,
            },
        };
        memset(out_rx, 0, sizeof(*out_rx));
        int8_t acc = canardRxAccept(ins, now_usec(), &rx_frame, 0U, out_rx, NULL);
        if (acc < 0) {
            fprintf(stderr, "canardRxAccept error: %d\n", (int) acc);
            return -1;
        }
        if (acc == 1) {
            return 0;
        }
    }
}

int main(int argc, char** argv)
{
    const char* mode = NULL;
    const char* ifname = "vcan0";
    int node_id = 17;
    int subject_id = 1234;
    int service_id = 234;
    int priority = 4;
    int transfer_id = 0;
    int expected_source = 42;
    int target_node = 42;
    const char* payload_hex = "";
    const char* response_hex = "";
    int timeout_ms = 10000;

    for (int i = 1; i + 1 < argc; i += 2) {
        if (strcmp(argv[i], "--mode") == 0) {
            mode = argv[i + 1];
        } else if (strcmp(argv[i], "--iface") == 0) {
            ifname = argv[i + 1];
        } else if (strcmp(argv[i], "--node-id") == 0) {
            node_id = atoi(argv[i + 1]);
        } else if (strcmp(argv[i], "--subject") == 0) {
            subject_id = atoi(argv[i + 1]);
        } else if (strcmp(argv[i], "--service") == 0) {
            service_id = atoi(argv[i + 1]);
        } else if (strcmp(argv[i], "--priority") == 0) {
            priority = atoi(argv[i + 1]);
        } else if (strcmp(argv[i], "--transfer-id") == 0) {
            transfer_id = atoi(argv[i + 1]);
        } else if (strcmp(argv[i], "--expected-source") == 0) {
            expected_source = atoi(argv[i + 1]);
        } else if (strcmp(argv[i], "--target-node") == 0) {
            target_node = atoi(argv[i + 1]);
        } else if (strcmp(argv[i], "--payload-hex") == 0) {
            payload_hex = argv[i + 1];
        } else if (strcmp(argv[i], "--response-hex") == 0) {
            response_hex = argv[i + 1];
        } else if (strcmp(argv[i], "--timeout-ms") == 0) {
            timeout_ms = atoi(argv[i + 1]);
        } else {
            fprintf(stderr, "Unknown flag: %s\n", argv[i]);
            return 2;
        }
    }

    if (mode == NULL || (strcmp(mode, "tx") != 0 && strcmp(mode, "rx") != 0
            && strcmp(mode, "server") != 0 && strcmp(mode, "client") != 0)) {
        fprintf(stderr, "Must pass --mode tx|rx|server|client\n");
        return 2;
    }

    uint8_t payload_buf[256];
    size_t payload_len = 0;
    if (decode_hex(payload_hex, payload_buf, sizeof(payload_buf), &payload_len) != 0) {
        fprintf(stderr, "Invalid --payload-hex\n");
        return 2;
    }

    uint8_t response_buf[256];
    size_t response_len = 0;
    if (decode_hex(response_hex, response_buf, sizeof(response_buf), &response_len) != 0) {
        fprintf(stderr, "Invalid --response-hex\n");
        return 2;
    }

    struct CanardMemoryResource mem = {NULL, mem_free, mem_alloc};
    struct CanardInstance ins = canardInit(mem);
    ins.node_id = (CanardNodeID) node_id;

    int can_fd = open_can_socket(ifname);
    if (can_fd < 0) {
        return 1;
    }

    if (strcmp(mode, "tx") == 0) {
        const struct CanardTransferMetadata meta = {
            .priority = (enum CanardPriority) priority,
            .transfer_kind = CanardTransferKindMessage,
            .port_id = (CanardPortID) subject_id,
            .remote_node_id = CANARD_NODE_ID_UNSET,
            .transfer_id = (CanardTransferID) transfer_id,
        };
        int sent_frames = 0;
        if (push_and_write_transfer(can_fd, &ins, mem, &meta, payload_buf, payload_len, &sent_frames) != 0) {
            close(can_fd);
            return 1;
        }
        printf("LIBCANARD_TX_OK node_id=%d subject_id=%d priority=%d transfer_id=%d frames=%d payload_len=%zu payload=",
               node_id, subject_id, priority, transfer_id, sent_frames, payload_len);
        print_hex(payload_buf, payload_len);
        printf("\n");
        fflush(stdout);
        close(can_fd);
        return 0;
    }

    if (strcmp(mode, "rx") == 0) {
        struct CanardRxSubscription sub;
        int8_t sub_rc = canardRxSubscribe(
            &ins,
            CanardTransferKindMessage,
            (CanardPortID) subject_id,
            256U,
            CANARD_DEFAULT_TRANSFER_ID_TIMEOUT_USEC,
            &sub);
        if (sub_rc < 0) {
            fprintf(stderr, "canardRxSubscribe failed: %d\n", (int) sub_rc);
            close(can_fd);
            return 1;
        }

        printf("READY\n");
        fflush(stdout);

        struct CanardRxTransfer rx;
        int exit_code = 1;
        if (receive_single_transfer(can_fd, &ins, ifname, timeout_ms, &rx) == 0) {
            bool ok = (rx.metadata.transfer_kind == CanardTransferKindMessage)
                && (rx.metadata.port_id == (CanardPortID) subject_id)
                && (rx.metadata.remote_node_id == (CanardNodeID) expected_source)
                && ((int) rx.metadata.priority == priority)
                && (rx.metadata.transfer_id == (CanardTransferID) transfer_id)
                && (rx.payload.size == payload_len)
                && (payload_len == 0 || memcmp(rx.payload.data, payload_buf, payload_len) == 0);

            printf("LIBCANARD_RX_%s subject_id=%u source_node_id=%u priority=%u transfer_id=%u payload_len=%zu payload=",
                   ok ? "OK" : "MISMATCH",
                   (unsigned) rx.metadata.port_id,
                   (unsigned) rx.metadata.remote_node_id,
                   (unsigned) rx.metadata.priority,
                   (unsigned) rx.metadata.transfer_id,
                   rx.payload.size);
            if (rx.payload.data != NULL && rx.payload.size > 0) {
                print_hex((const uint8_t*) rx.payload.data, rx.payload.size);
            }
            printf("\n");
            fflush(stdout);

            if (rx.payload.data != NULL) {
                ins.memory.deallocate(ins.memory.user_reference, rx.payload.allocated_size, rx.payload.data);
            }
            exit_code = ok ? 0 : 1;
        }

        canardRxUnsubscribe(&ins, CanardTransferKindMessage, (CanardPortID) subject_id);
        close(can_fd);
        return exit_code;
    }

    if (strcmp(mode, "server") == 0) {
        struct CanardRxSubscription sub;
        int8_t sub_rc = canardRxSubscribe(
            &ins,
            CanardTransferKindRequest,
            (CanardPortID) service_id,
            256U,
            CANARD_DEFAULT_TRANSFER_ID_TIMEOUT_USEC,
            &sub);
        if (sub_rc < 0) {
            fprintf(stderr, "canardRxSubscribe(Request) failed: %d\n", (int) sub_rc);
            close(can_fd);
            return 1;
        }

        printf("READY\n");
        fflush(stdout);

        struct CanardRxTransfer rx;
        int exit_code = 1;
        if (receive_single_transfer(can_fd, &ins, ifname, timeout_ms, &rx) == 0) {
            bool req_ok = (rx.metadata.transfer_kind == CanardTransferKindRequest)
                && (rx.metadata.port_id == (CanardPortID) service_id)
                && (rx.metadata.remote_node_id == (CanardNodeID) expected_source)
                && ((int) rx.metadata.priority == priority)
                && (rx.metadata.transfer_id == (CanardTransferID) transfer_id)
                && (rx.payload.size == payload_len)
                && (payload_len == 0 || memcmp(rx.payload.data, payload_buf, payload_len) == 0);

            int sent_frames = 0;
            bool tx_ok = false;
            if (req_ok) {
                const struct CanardTransferMetadata resp_meta = {
                    .priority = rx.metadata.priority,
                    .transfer_kind = CanardTransferKindResponse,
                    .port_id = rx.metadata.port_id,
                    .remote_node_id = rx.metadata.remote_node_id,
                    .transfer_id = rx.metadata.transfer_id,
                };
                tx_ok = (push_and_write_transfer(
                    can_fd, &ins, mem, &resp_meta, response_buf, response_len, &sent_frames) == 0);
            }

            printf("LIBCANARD_SERVER_%s service_id=%u client_node_id=%u server_node_id=%d priority=%u transfer_id=%u req_len=%zu resp_frames=%d resp_len=%zu req_payload=",
                   (req_ok && tx_ok) ? "OK" : "MISMATCH",
                   (unsigned) rx.metadata.port_id,
                   (unsigned) rx.metadata.remote_node_id,
                   node_id,
                   (unsigned) rx.metadata.priority,
                   (unsigned) rx.metadata.transfer_id,
                   rx.payload.size,
                   sent_frames,
                   response_len);
            if (rx.payload.data != NULL && rx.payload.size > 0) {
                print_hex((const uint8_t*) rx.payload.data, rx.payload.size);
            }
            printf(" resp_payload=");
            print_hex(response_buf, response_len);
            printf("\n");
            fflush(stdout);

            if (rx.payload.data != NULL) {
                ins.memory.deallocate(ins.memory.user_reference, rx.payload.allocated_size, rx.payload.data);
            }
            exit_code = (req_ok && tx_ok) ? 0 : 1;
        }

        canardRxUnsubscribe(&ins, CanardTransferKindRequest, (CanardPortID) service_id);
        close(can_fd);
        return exit_code;
    }

    /* client mode */
    struct CanardRxSubscription sub;
    int8_t sub_rc = canardRxSubscribe(
        &ins,
        CanardTransferKindResponse,
        (CanardPortID) service_id,
        256U,
        0ULL,
        &sub);
    if (sub_rc < 0) {
        fprintf(stderr, "canardRxSubscribe(Response) failed: %d\n", (int) sub_rc);
        close(can_fd);
        return 1;
    }

    const struct CanardTransferMetadata req_meta = {
        .priority = (enum CanardPriority) priority,
        .transfer_kind = CanardTransferKindRequest,
        .port_id = (CanardPortID) service_id,
        .remote_node_id = (CanardNodeID) target_node,
        .transfer_id = (CanardTransferID) transfer_id,
    };
    int req_frames = 0;
    if (push_and_write_transfer(can_fd, &ins, mem, &req_meta, payload_buf, payload_len, &req_frames) != 0) {
        canardRxUnsubscribe(&ins, CanardTransferKindResponse, (CanardPortID) service_id);
        close(can_fd);
        return 1;
    }

    struct CanardRxTransfer rx;
    int exit_code = 1;
    if (receive_single_transfer(can_fd, &ins, ifname, timeout_ms, &rx) == 0) {
        bool resp_ok = (rx.metadata.transfer_kind == CanardTransferKindResponse)
            && (rx.metadata.port_id == (CanardPortID) service_id)
            && (rx.metadata.remote_node_id == (CanardNodeID) target_node)
            && ((int) rx.metadata.priority == priority)
            && (rx.metadata.transfer_id == (CanardTransferID) transfer_id)
            && (rx.payload.size == response_len)
            && (response_len == 0 || memcmp(rx.payload.data, response_buf, response_len) == 0);

        printf("LIBCANARD_CLIENT_%s service_id=%u client_node_id=%d server_node_id=%u priority=%u transfer_id=%u req_frames=%d resp_len=%zu resp_payload=",
               resp_ok ? "OK" : "MISMATCH",
               (unsigned) rx.metadata.port_id,
               node_id,
               (unsigned) rx.metadata.remote_node_id,
               (unsigned) rx.metadata.priority,
               (unsigned) rx.metadata.transfer_id,
               req_frames,
               rx.payload.size);
        if (rx.payload.data != NULL && rx.payload.size > 0) {
            print_hex((const uint8_t*) rx.payload.data, rx.payload.size);
        }
        printf("\n");
        fflush(stdout);

        if (rx.payload.data != NULL) {
            ins.memory.deallocate(ins.memory.user_reference, rx.payload.allocated_size, rx.payload.data);
        }
        exit_code = resp_ok ? 0 : 1;
    }

    canardRxUnsubscribe(&ins, CanardTransferKindResponse, (CanardPortID) service_id);
    close(can_fd);
    return exit_code;
}
