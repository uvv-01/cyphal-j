#define _DEFAULT_SOURCE
#include "canard.h"

#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static void* mem_alloc(void* const user_reference, const size_t size) {
    (void) user_reference;
    return malloc(size);
}

static void mem_free(void* const user_reference, const size_t size, void* const pointer) {
    (void) user_reference;
    (void) size;
    free(pointer);
}

static void format_hex(const uint8_t* data, size_t len, char* out) {
    for (size_t i = 0; i < len; i++) {
        sprintf(out + (i * 2), "%02X", data[i]);
    }
    out[len * 2] = '\0';
}

static void fill_pattern(uint8_t* out, size_t len, uint8_t seed) {
    for (size_t i = 0; i < len; i++) {
        out[i] = (uint8_t) ((seed * 29U + (uint8_t) i) & 0xFFU);
    }
}

static const char* kind_str(enum CanardTransferKind kind) {
    switch (kind) {
        case CanardTransferKindMessage: return "MESSAGE";
        case CanardTransferKindRequest: return "SERVICE";
        case CanardTransferKindResponse: return "SERVICE";
        default: return "UNKNOWN";
    }
}

static const char* role_str(enum CanardTransferKind kind) {
    switch (kind) {
        case CanardTransferKindRequest: return "REQUEST";
        case CanardTransferKindResponse: return "RESPONSE";
        default: return "-";
    }
}

static void emit_accept_vector(
    FILE* out,
    const char* id,
    const char* spec_ref,
    uint8_t src_node,
    enum CanardPriority priority,
    enum CanardTransferKind kind,
    uint16_t port_id,
    uint8_t dst_node,
    uint8_t tid,
    const uint8_t* payload,
    size_t payload_len)
{
    struct CanardMemoryResource mem = { .user_reference = NULL, .allocate = mem_alloc, .deallocate = mem_free };
    struct CanardInstance tx_ins = canardInit(mem);
    tx_ins.node_id = (src_node > CANARD_NODE_ID_MAX) ? CANARD_NODE_ID_UNSET : src_node;

    struct CanardTxQueue txq = canardTxInit(128, CANARD_MTU_CAN_CLASSIC, mem);
    struct CanardTransferMetadata meta = {
        .priority = priority,
        .transfer_kind = kind,
        .port_id = port_id,
        .remote_node_id = (kind == CanardTransferKindMessage) ? CANARD_NODE_ID_UNSET : dst_node,
        .transfer_id = tid,
    };
    struct CanardPayload pl = { .size = payload_len, .data = (payload_len > 0) ? payload : NULL };
    int32_t pushed = canardTxPush(&txq, &tx_ins, 2000000ULL, &meta, pl, 1000ULL, NULL);
    if (pushed <= 0) {
        fprintf(stderr, "canardTxPush failed for %s: %d\n", id, (int) pushed);
        exit(1);
    }

    // Independently verify round-trip decode in libcanard RX too.
    struct CanardInstance rx_ins = canardInit(mem);
    rx_ins.node_id = (kind == CanardTransferKindMessage) ? 120 : dst_node;
    struct CanardRxSubscription sub;
    if (canardRxSubscribe(&rx_ins, kind, port_id, 1024U, 2000000ULL, &sub) < 0) {
        fprintf(stderr, "canardRxSubscribe failed for %s\n", id);
        exit(1);
    }

    char payload_hex[1025];
    format_hex(payload, payload_len, payload_hex);

    char frames_csv[16384];
    size_t fpos = 0;
    frames_csv[0] = '\0';

    struct CanardRxTransfer rx_out;
    memset(&rx_out, 0, sizeof(rx_out));
    int rx_done = 0;
    int first = 1;
    uint8_t pseudo_id = src_node;

    struct CanardTxQueueItem* item = NULL;
    while ((item = canardTxPeek(&txq)) != NULL) {
        if (first && src_node > CANARD_NODE_ID_MAX) {
            pseudo_id = (uint8_t) (item->frame.extended_can_id & 0x7FU);
        }
        char fhex[32];
        format_hex((const uint8_t*) item->frame.payload.data, item->frame.payload.size, fhex);
        int written = snprintf(frames_csv + fpos, sizeof(frames_csv) - fpos,
                "%s%08X#%s", first ? "" : ";", (unsigned) item->frame.extended_can_id, fhex);
        if (written < 0 || (size_t) written >= sizeof(frames_csv) - fpos) {
            fprintf(stderr, "Frame buffer overflow for %s\n", id);
            exit(1);
        }
        fpos += (size_t) written;
        first = 0;

        struct CanardFrame rx_frame = {
            .extended_can_id = item->frame.extended_can_id,
            .payload = {
                .size = item->frame.payload.size,
                .data = item->frame.payload.data,
            },
        };
        int8_t acc = canardRxAccept(&rx_ins, 2000ULL, &rx_frame, 0U, &rx_out, NULL);
        if (acc == 1) {
            rx_done = 1;
        }
        canardTxPop(&txq, item);
        canardTxFree(&txq, &tx_ins, item);
    }

    if (!rx_done || rx_out.payload.size != payload_len ||
        (payload_len > 0 && memcmp(rx_out.payload.data, payload, payload_len) != 0)) {
        fprintf(stderr, "libcanard self-RX mismatch for %s (rx_done=%d size=%zu expected=%zu)\n",
                id, rx_done, rx_out.payload.size, payload_len);
        exit(1);
    }
    if (rx_out.payload.data != NULL) {
        mem_free(NULL, rx_out.payload.allocated_size, rx_out.payload.data);
    }
    canardRxUnsubscribe(&rx_ins, kind, port_id);

    int anon = (src_node > CANARD_NODE_ID_MAX) ? 1 : 0;
    int out_src = anon ? (int) pseudo_id : (int) src_node;
    int out_dst = (kind == CanardTransferKindMessage) ? -1 : (int) dst_node;
    fprintf(out, "%s\t%s\tlibcanard-v4.0.0@d362f195\t%s\tACCEPT\t%d\t%u\t%d\t%d\t%s\t%d\t%u\t%s\t%s\n",
            id, spec_ref, kind_str(kind), (int) priority, (unsigned) port_id,
            out_src, out_dst, role_str(kind), anon, (unsigned) tid,
            payload_len == 0 ? "-" : payload_hex, frames_csv);
}

static int libcanard_accepts_frames(
    enum CanardTransferKind kind,
    uint16_t port_id,
    uint8_t local_node_id,
    const uint32_t* can_ids,
    const uint8_t payloads[][8],
    const size_t* lens,
    size_t count)
{
    struct CanardMemoryResource mem = { .user_reference = NULL, .allocate = mem_alloc, .deallocate = mem_free };
    struct CanardInstance ins = canardInit(mem);
    ins.node_id = local_node_id;
    struct CanardRxSubscription sub;
    if (canardRxSubscribe(&ins, kind, port_id, 256U, 2000000ULL, &sub) < 0) {
        exit(1);
    }
    int accepted = 0;
    for (size_t i = 0; i < count; i++) {
        struct CanardFrame f = {
            .extended_can_id = can_ids[i],
            .payload = { .size = lens[i], .data = lens[i] > 0 ? payloads[i] : NULL },
        };
        struct CanardRxTransfer tr;
        memset(&tr, 0, sizeof(tr));
        int8_t rc = canardRxAccept(&ins, 1000ULL + i, &f, 0U, &tr, NULL);
        if (rc == 1) {
            accepted = 1;
            if (tr.payload.data != NULL) {
                mem_free(NULL, tr.payload.allocated_size, tr.payload.data);
            }
        }
    }
    canardRxUnsubscribe(&ins, kind, port_id);
    return accepted;
}

static void emit_reject_vector(
    FILE* out,
    const char* id,
    const char* spec_ref,
    const char* outcome,
    enum CanardTransferKind kind,
    uint16_t port_id,
    uint8_t local_node_id,
    const uint32_t* can_ids,
    const uint8_t payloads[][8],
    const size_t* lens,
    size_t count)
{
    if (libcanard_accepts_frames(kind, port_id, local_node_id, can_ids, payloads, lens, count)) {
        fprintf(stderr, "ERROR: libcanard unexpectedly accepted reject vector %s\n", id);
        exit(1);
    }
    char frames_csv[2048];
    size_t fpos = 0;
    frames_csv[0] = '\0';
    for (size_t i = 0; i < count; i++) {
        char fhex[32];
        format_hex(payloads[i], lens[i], fhex);
        int w = snprintf(frames_csv + fpos, sizeof(frames_csv) - fpos,
                "%s%08X#%s", i == 0 ? "" : ";", (unsigned) can_ids[i], fhex);
        if (w < 0 || (size_t) w >= sizeof(frames_csv) - fpos) {
            exit(1);
        }
        fpos += (size_t) w;
    }
    fprintf(out, "%s\t%s\tlibcanard-v4.0.0@d362f195+CyphalV1Spec\t%s\t%s\t-\t%u\t-\t%u\t%s\t-\t-\t-\t%s\n",
            id, spec_ref, kind_str(kind), outcome, (unsigned) port_id,
            (unsigned) local_node_id, role_str(kind), frames_csv);
}

int main(int argc, char** argv) {
    if (argc != 2) {
        fprintf(stderr, "Usage: %s <out.tsv>\n", argv[0]);
        return 2;
    }
    FILE* out = fopen(argv[1], "w");
    if (!out) {
        perror("fopen");
        return 1;
    }
    fprintf(out, "# Cyphal v1.0 independent conformance vectors generated with libcanard v4.0.0 (d362f195c074f37056dfe5aef33e4558da3cd53a)\n");
    fprintf(out, "id\tspec_ref\toracle\tkind\toutcome\tprio\tport_id\tsrc_node\tdst_node\trole\tanon\ttid\tpayload_hex\tframes_csv\n");

    uint8_t hb[7] = { 0x00, 0x00, 0x00, 0x00, 0x00, 0x01, 0xA1 };
    emit_accept_vector(out, "SPEC-MSG-HEARTBEAT", "Cyphal-v1.0-S4.2.3", 42, CanardPriorityNominal, CanardTransferKindMessage, 0x1D55U, 0, 0, hb, 7);

    emit_accept_vector(out, "LC-MSG-0B", "Cyphal-v1.0-S4.2.1", 0, CanardPriorityExceptional, CanardTransferKindMessage, 0U, 0, 0, hb, 0);

    uint8_t p1[1] = { 0x5AU };
    emit_accept_vector(out, "LC-MSG-1B", "Cyphal-v1.0-S4.1.1", 127, CanardPriorityOptional, CanardTransferKindMessage, 8191U, 0, 31, p1, 1);

    uint8_t p7[7]; fill_pattern(p7, 7, 1);
    emit_accept_vector(out, "LC-MSG-7B", "Cyphal-v1.0-S4.2.1", 17, CanardPriorityFast, CanardTransferKindMessage, 1234U, 0, 15, p7, 7);

    uint8_t p8[8]; fill_pattern(p8, 8, 2);
    emit_accept_vector(out, "LC-MSG-8B", "Cyphal-v1.0-S4.2.2", 17, CanardPriorityHigh, CanardTransferKindMessage, 1234U, 0, 0, p8, 8);

    uint8_t p12[12]; fill_pattern(p12, 12, 3);
    emit_accept_vector(out, "LC-MSG-12B", "Cyphal-v1.0-S4.2.2", 42, CanardPriorityNominal, CanardTransferKindMessage, 500U, 0, 31, p12, 12);

    uint8_t p13[13]; fill_pattern(p13, 13, 4);
    emit_accept_vector(out, "LC-MSG-13B", "Cyphal-v1.0-S4.2.2", 42, CanardPriorityLow, CanardTransferKindMessage, 500U, 0, 1, p13, 13);

    uint8_t p63[63]; fill_pattern(p63, 63, 5);
    emit_accept_vector(out, "LC-MSG-63B", "Cyphal-v1.0-S4.2.2", 99, CanardPrioritySlow, CanardTransferKindMessage, 4095U, 0, 19, p63, 63);

    uint8_t p256[256]; fill_pattern(p256, 256, 6);
    emit_accept_vector(out, "LC-MSG-256B", "Cyphal-v1.0-S4.2.2", 10, CanardPriorityImmediate, CanardTransferKindMessage, 1024U, 0, 30, p256, 256);

    uint8_t anon4[4] = { 0xDE, 0xAD, 0xBE, 0xEF };
    emit_accept_vector(out, "LC-MSG-ANON", "Cyphal-v1.0-S4.1.1", CANARD_NODE_ID_UNSET, CanardPriorityFast, CanardTransferKindMessage, 7510U, 0, 0, anon4, 4);

    uint8_t srq3[3] = { 0x11, 0x22, 0x33 };
    emit_accept_vector(out, "LC-SVC-REQ-SINGLE", "Cyphal-v1.0-S4.1.1", 42, CanardPriorityHigh, CanardTransferKindRequest, 234U, 17, 7, srq3, 3);

    uint8_t srs5[5] = { 0xCA, 0xFE, 0xBA, 0xBE, 0x01 };
    emit_accept_vector(out, "LC-SVC-RESP-SINGLE", "Cyphal-v1.0-S4.1.1", 17, CanardPriorityHigh, CanardTransferKindResponse, 234U, 42, 7, srs5, 5);

    uint8_t srq19[19]; fill_pattern(srq19, 19, 7);
    emit_accept_vector(out, "LC-SVC-REQ-MULTI", "Cyphal-v1.0-S4.2.2", 127, CanardPriorityExceptional, CanardTransferKindRequest, 511U, 0, 31, srq19, 19);

    uint8_t srs29[29]; fill_pattern(srs29, 29, 8);
    emit_accept_vector(out, "LC-SVC-RESP-MULTI", "Cyphal-v1.0-S4.2.2", 0, CanardPriorityOptional, CanardTransferKindResponse, 511U, 127, 31, srs29, 29);

    // Reject vectors verified directly against libcanard rx.
    {
        uint32_t ids[1] = { 0x1064D211U | (1U << 23) };
        uint8_t pl[1][8] = { { 0x01, 0xE0 } };
        size_t ln[1] = { 2 };
        emit_reject_vector(out, "SPEC-REJ-MSG-RES23", "Cyphal-v1.0-S4.1.1.4", "REJECT_ALL", CanardTransferKindMessage, 1234U, 42, ids, pl, ln, 1);
    }
    {
        uint32_t ids[1] = { 0x1064D211U | (1U << 7) };
        uint8_t pl[1][8] = { { 0x01, 0xE0 } };
        size_t ln[1] = { 2 };
        emit_reject_vector(out, "SPEC-REJ-MSG-RES07", "Cyphal-v1.0-S4.1.1.4", "REJECT_ALL", CanardTransferKindMessage, 1234U, 42, ids, pl, ln, 1);
    }
    {
        uint32_t ids[1] = { 0x0F3A88AAU | (1U << 23) };
        uint8_t pl[1][8] = { { 0x01, 0xE0 } };
        size_t ln[1] = { 2 };
        emit_reject_vector(out, "SPEC-REJ-SVC-RES23", "Cyphal-v1.0-S4.1.1.5", "REJECT_ALL", CanardTransferKindRequest, 234U, 17, ids, pl, ln, 1);
    }
    {
        uint32_t ids[1] = { 0x1064D211U };
        uint8_t pl[1][8] = { { 0 } };
        size_t ln[1] = { 0 };
        emit_reject_vector(out, "SPEC-REJ-EMPTY-FRAME", "Cyphal-v1.0-S4.1.1.7", "REJECT_TRANSFER", CanardTransferKindMessage, 1234U, 42, ids, pl, ln, 1);
    }
    {
        uint32_t ids[1] = { 0x1064D211U };
        uint8_t pl[1][8] = { { 0x01, 0xC0 } }; // SOT=1, EOT=1, TGL=0
        size_t ln[1] = { 2 };
        emit_reject_vector(out, "SPEC-REJ-SF-NO-TOGGLE", "Cyphal-v1.0-S4.1.1.7", "REJECT_TRANSFER", CanardTransferKindMessage, 1234U, 42, ids, pl, ln, 1);
    }
    {
        uint32_t anon_id = 0x1164D275U; // service=0, anon=1, subject=1234, pseudo=0x75
        uint32_t ids[2] = { anon_id, anon_id };
        uint8_t pl[2][8] = {
            { 1, 2, 3, 4, 5, 6, 7, 0xA0 },
            { 8, 9, 0xC2, 0xD1, 0x40 }
        };
        size_t ln[2] = { 8, 5 };
        emit_reject_vector(out, "SPEC-REJ-ANON-MULTI", "Cyphal-v1.0-S4.2.2", "REJECT_NODE_ONLY", CanardTransferKindMessage, 1234U, 42, ids, pl, ln, 2);
    }
    {
        uint32_t ids[2] = { 0x1064D211U, 0x1064D211U };
        uint8_t pl[2][8] = {
            { 1, 2, 3, 4, 5, 6, 7, 0xA0 },
            { 8, 9, 0x12, 0x34, 0x60 } // bad toggle (1 instead of 0)
        };
        size_t ln[2] = { 8, 5 };
        emit_reject_vector(out, "SPEC-REJ-BAD-TOGGLE", "Cyphal-v1.0-S4.2.2", "REJECT_TRANSFER", CanardTransferKindMessage, 1234U, 42, ids, pl, ln, 2);
    }
    {
        // Corrupted CRC-16 from valid 8-byte transfer
        uint8_t p8_raw[8]; fill_pattern(p8_raw, 8, 2);
        struct CanardMemoryResource mem = { .user_reference = NULL, .allocate = mem_alloc, .deallocate = mem_free };
        struct CanardInstance ti = canardInit(mem); ti.node_id = 17;
        struct CanardTxQueue q = canardTxInit(16, CANARD_MTU_CAN_CLASSIC, mem);
        struct CanardTransferMetadata m = { CanardPriorityHigh, CanardTransferKindMessage, 1234U, CANARD_NODE_ID_UNSET, 2 };
        struct CanardPayload b = { 8, p8_raw };
        canardTxPush(&q, &ti, 2000000ULL, &m, b, 1000ULL, NULL);
        uint32_t ids[2]; uint8_t pl[2][8]; size_t ln[2]; size_t idx = 0;
        struct CanardTxQueueItem* it = NULL;
        while ((it = canardTxPeek(&q)) != NULL) {
            ids[idx] = it->frame.extended_can_id;
            ln[idx] = it->frame.payload.size;
            memcpy(pl[idx], it->frame.payload.data, ln[idx]);
            idx++;
            canardTxPop(&q, it); canardTxFree(&q, &ti, it);
        }
        pl[1][1] ^= 0xFFU; // corrupt CRC
        emit_reject_vector(out, "SPEC-REJ-BAD-CRC", "Cyphal-v1.0-S4.2.2.4", "REJECT_TRANSFER", CanardTransferKindMessage, 1234U, 42, ids, pl, ln, 2);
    }
    {
        // Empty multi-frame EOT (data.length == 1, even when first frame holds matching CRC of first 5 bytes)
        uint8_t f0_prefix[5] = { 1, 2, 3, 4, 5 };
        uint16_t crc = 0xFFFFU;
        for (size_t i = 0; i < 5; i++) {
            crc ^= (uint16_t) (((uint16_t) f0_prefix[i]) << 8U);
            for (int b = 0; b < 8; b++) crc = (crc & 0x8000U) ? (uint16_t) ((crc << 1U) ^ 0x1021U) : (uint16_t) (crc << 1U);
        }
        uint32_t ids[2] = { 0x1064D211U, 0x1064D211U };
        uint8_t pl[2][8] = {
            { 1, 2, 3, 4, 5, (uint8_t) (crc >> 8U), (uint8_t) (crc & 0xFFU), 0xA0 },
            { 0x40 }
        };
        size_t ln[2] = { 8, 1 };
        emit_reject_vector(out, "SPEC-REJ-EMPTY-MFT-EOT", "Cyphal-v1.0-S4.2.1.2", "REJECT_TRANSFER", CanardTransferKindMessage, 1234U, 42, ids, pl, ln, 2);
    }
    {
        // Service frame with src == dst (local node id 42 == dst 42)
        uint32_t id_self = (3U << 26U) | (1U << 25U) | (1U << 24U) | (234U << 14U) | (42U << 7U) | 42U;
        uint32_t ids[1] = { id_self };
        uint8_t pl[1][8] = { { 0x11, 0xE0 } };
        size_t ln[1] = { 2 };
        emit_reject_vector(out, "SPEC-REJ-SVC-SRC-EQ-DST", "Cyphal-v1.0-S4.1.1.5", "REJECT_NODE_ONLY", CanardTransferKindRequest, 234U, 42, ids, pl, ln, 1);
    }

    fclose(out);
    printf("Generated golden vectors -> %s\n", argv[1]);
    return 0;
}
