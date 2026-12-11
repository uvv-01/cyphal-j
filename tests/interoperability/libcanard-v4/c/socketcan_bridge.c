#define _DEFAULT_SOURCE
#define _POSIX_C_SOURCE 200809L

#include <ctype.h>
#include <errno.h>
#include <linux/can.h>
#include <linux/can/raw.h>
#include <net/if.h>
#include <poll.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>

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

static uint64_t monotonic_ns(void)
{
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) {
        return 0;
    }
    return ((uint64_t) ts.tv_sec * 1000000000ULL) + (uint64_t) ts.tv_nsec;
}

static int parse_tx_line(const char* line, struct can_frame* out_frame)
{
    if (strncmp(line, "TX ", 3) != 0) {
        return -1;
    }
    const char* p = line + 3;
    const char* sep = strchr(p, '#');
    if (sep == NULL || sep == p || (sep - p) > 8) {
        return -1;
    }
    uint32_t can_id = 0;
    for (const char* q = p; q < sep; q++) {
        int v = hex_nibble(*q);
        if (v < 0) {
            return -1;
        }
        can_id = (can_id << 4) | (uint32_t) v;
    }
    if (can_id > CAN_EFF_MASK) {
        return -1;
    }
    const char* data_str = sep + 1;
    size_t hex_len = strcspn(data_str, "\r\n");
    if ((hex_len % 2U) != 0U || hex_len > 16U) {
        return -1;
    }
    memset(out_frame, 0, sizeof(*out_frame));
    out_frame->can_id = can_id | CAN_EFF_FLAG;
    out_frame->can_dlc = (uint8_t) (hex_len / 2U);
    for (uint8_t i = 0; i < out_frame->can_dlc; i++) {
        int hi = hex_nibble(data_str[i * 2U]);
        int lo = hex_nibble(data_str[i * 2U + 1U]);
        if (hi < 0 || lo < 0) {
            return -1;
        }
        out_frame->data[i] = (uint8_t) ((hi << 4) | lo);
    }
    return 0;
}

int main(int argc, char** argv)
{
    if (argc != 2) {
        fprintf(stderr, "Usage: %s <can-interface>\n", argv[0]);
        return 2;
    }
    const char* ifname = argv[1];
    const int fd = socket(PF_CAN, SOCK_RAW, CAN_RAW);
    if (fd < 0) {
        perror("socket(PF_CAN)");
        return 1;
    }
    struct ifreq ifr;
    memset(&ifr, 0, sizeof(ifr));
    if (strlen(ifname) >= sizeof(ifr.ifr_name)) {
        fprintf(stderr, "Interface name too long: %s\n", ifname);
        close(fd);
        return 2;
    }
    snprintf(ifr.ifr_name, sizeof(ifr.ifr_name), "%s", ifname);
    if (ioctl(fd, SIOCGIFINDEX, &ifr) < 0) {
        perror("ioctl(SIOCGIFINDEX)");
        close(fd);
        return 1;
    }
    struct sockaddr_can addr;
    memset(&addr, 0, sizeof(addr));
    addr.can_family = AF_CAN;
    addr.can_ifindex = ifr.ifr_ifindex;
    if (bind(fd, (struct sockaddr*) &addr, sizeof(addr)) < 0) {
        perror("bind(AF_CAN)");
        close(fd);
        return 1;
    }

    printf("READY\n");
    fflush(stdout);

    struct pollfd fds[2];
    fds[0].fd = STDIN_FILENO;
    fds[0].events = POLLIN;
    fds[1].fd = fd;
    fds[1].events = POLLIN;

    char line[128];
    while (1) {
        int pr = poll(fds, 2, -1);
        if (pr < 0) {
            if (errno == EINTR) {
                continue;
            }
            perror("poll");
            break;
        }
        if (fds[1].revents & POLLIN) {
            struct can_frame cf;
            ssize_t n = read(fd, &cf, sizeof(cf));
            if (n == (ssize_t) sizeof(cf)) {
                if ((cf.can_id & CAN_EFF_FLAG) && !(cf.can_id & (CAN_RTR_FLAG | CAN_ERR_FLAG)) && cf.can_dlc <= 8) {
                    printf("RX %08X#", cf.can_id & CAN_EFF_MASK);
                    for (uint8_t i = 0; i < cf.can_dlc; i++) {
                        printf("%02X", cf.data[i]);
                    }
                    printf("@%llu\n", (unsigned long long) monotonic_ns());
                    fflush(stdout);
                }
            }
        }
        if (fds[0].revents & (POLLIN | POLLHUP)) {
            if (fgets(line, sizeof(line), stdin) == NULL) {
                break;
            }
            if (strncmp(line, "QUIT", 4) == 0) {
                printf("BYE\n");
                fflush(stdout);
                break;
            }
            struct can_frame tx_cf;
            if (parse_tx_line(line, &tx_cf) != 0) {
                printf("ERR parse\n");
                fflush(stdout);
                continue;
            }
            ssize_t written = write(fd, &tx_cf, sizeof(tx_cf));
            if (written != (ssize_t) sizeof(tx_cf)) {
                printf("ERR write %d\n", errno);
                fflush(stdout);
                continue;
            }
            printf("ACK\n");
            fflush(stdout);
        }
    }

    close(fd);
    return 0;
}
