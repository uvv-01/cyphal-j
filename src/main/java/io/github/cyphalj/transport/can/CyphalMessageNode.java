package io.github.cyphalj.transport.can;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Message-only Cyphal/CAN v1.0 endpoint over an existing frame driver.
 * Serialization is the caller's responsibility. The driver remains caller-owned.
 */
public final class CyphalMessageNode {
    private static final int TAIL_START = 0x80;
    private static final int TAIL_END = 0x40;
    private static final int TAIL_TOGGLE = 0x20;
    private static final int TAIL_TRANSFER_ID = 0x1F;

    private final CanDriver driver;
    private final int localNodeId;
    private final CanFrame.Format format;
    private final LongSupplier clock;
    private final CyphalMessageNodeLimits limits;
    private final Object receiveLock = new Object();
    private final Object pollLock = new Object();
    private final Object transmitLock = new Object();
    private final Map<Integer, TxSession> txSessions = new LinkedHashMap<Integer, TxSession>();
    // Insertion order is also the deterministic least-recently-used eviction order.
    private final LinkedHashMap<SessionKey, RxSession> rxSessions =
            new LinkedHashMap<SessionKey, RxSession>();
    private final Map<Integer, List<Consumer<CyphalMessage>>> subscribers =
            new LinkedHashMap<Integer, List<Consumer<CyphalMessage>>>();

    private int inFlightTransfers;
    private long lastClockValue;
    private boolean hasClockValue;
    private long receivedFrames;
    private long dispatchedTransfers;
    private long malformedFrames;
    private long duplicateTransfers;
    private long timedOutTransfers;
    private long evictedReceiveStates;
    private long resourceLimitDrops;
    private long callbackExceptions;
    private long ignoredFrames;

    public CyphalMessageNode(CanDriver driver, int localNodeId, CanFrame.Format format) {
        this(driver, localNodeId, format, System::nanoTime, CyphalMessageNodeLimits.defaults());
    }

    public CyphalMessageNode(CanDriver driver, int localNodeId, CanFrame.Format format,
                             LongSupplier clock, CyphalMessageNodeLimits limits) {
        if (driver == null) throw new IllegalArgumentException("driver must not be null");
        if (localNodeId < 0 || localNodeId > 127) {
            throw new IllegalArgumentException("localNodeId must be in [0, 127]");
        }
        if (format == null) throw new IllegalArgumentException("format must not be null");
        if (clock == null) throw new IllegalArgumentException("clock must not be null");
        if (limits == null) throw new IllegalArgumentException("limits must not be null");
        this.driver = driver;
        this.localNodeId = localNodeId;
        this.format = format;
        this.clock = clock;
        this.limits = limits;
    }

    /**
     * Publishes an already serialized payload. Transfer-ID state is owned by
     * this node per subject-ID and starts at zero. An ID is consumed for every
     * attempt, including a local driver failure, so partially submitted
     * transfers are never retried under a reused ID.
     */
    public MessagePublishResult publishMessage(int subjectId, int priority, byte[] payload) {
        if (payload == null) throw new IllegalArgumentException("payload must not be null");
        if (payload.length > limits.getMaximumTransferPayloadBytes()) {
            throw new IllegalArgumentException("payload exceeds configured maximumTransferPayloadBytes");
        }
        CyphalCanId canId = CyphalCanId.message(priority, subjectId, localNodeId);
        TxSession tx;
        synchronized (txSessions) {
            tx = txSessions.get(subjectId);
            if (tx == null) {
                tx = new TxSession();
                txSessions.put(subjectId, tx);
            }
        }
        synchronized (tx) {
            int transferId = tx.counter.peek();
            List<CanFrame> frames = CanTransferCodec.encode(canId.toCanIdentifier(), format,
                    Arrays.copyOf(payload, payload.length), transferId);
            if (frames.size() > limits.getMaximumFramesPerTransfer()) {
                throw new IllegalArgumentException("encoded transfer exceeds configured maximumFramesPerTransfer");
            }
            if (CanTransferCodec.decode(frames).getPayload().length > limits.getMaximumTransferPayloadBytes()) {
                throw new IllegalArgumentException("encoded payload including transport padding exceeds configured maximumTransferPayloadBytes");
            }
            tx.counter.next();
            synchronized (transmitLock) {
                int accepted = 0;
                for (CanFrame frame : frames) {
                    CanSendResult result = driver.send(frame);
                    if (result != CanSendResult.SENT) {
                        return new MessagePublishResult(transferId, frames.size(), accepted, result);
                    }
                    accepted++;
                }
                return new MessagePublishResult(transferId, frames.size(), accepted, null);
            }
        }
    }

    /** Registers a subject listener. Closing the handle prevents future dispatches. */
    public Subscription subscribe(int subjectId, Consumer<CyphalMessage> listener) {
        if (subjectId < 0 || subjectId > 8191) {
            throw new IllegalArgumentException("subjectId must be in [0, 8191]");
        }
        if (listener == null) throw new IllegalArgumentException("listener must not be null");
        synchronized (receiveLock) {
            List<Consumer<CyphalMessage>> list = subscribers.get(subjectId);
            if (list == null) {
                list = new ArrayList<Consumer<CyphalMessage>>();
                subscribers.put(subjectId, list);
            }
            list.add(listener);
        }
        return new Subscription(subjectId, listener);
    }

    /**
     * Polls and processes at most one driver frame. Returns true when a frame
     * was consumed, whether or not it completed a transfer.
     */
    public boolean poll() {
        synchronized (pollLock) {
            Optional<CanFrame> next = driver.poll();
            if (!next.isPresent()) return false;
            long now = clock.getAsLong();
            synchronized (receiveLock) {
                if (hasClockValue && now - lastClockValue < 0) {
                    throw new IllegalStateException("clock moved backwards");
                }
                lastClockValue = now;
                hasClockValue = true;
                receivedFrames++;
            }
            Delivery delivery = acceptFrame(next.get(), now);
            if (delivery != null) dispatch(delivery);
            return true;
        }
    }
    /** Polls until the driver has no immediately available frame; returns consumed frame count. */
    public int pollAvailable() {
        int count = 0;
        while (poll()) count++;
        return count;
    }

    public CyphalMessageNodeStatistics getStatistics() {
        synchronized (receiveLock) {
            return new CyphalMessageNodeStatistics(receivedFrames, dispatchedTransfers,
                    malformedFrames, duplicateTransfers, timedOutTransfers,
                    evictedReceiveStates, resourceLimitDrops, callbackExceptions, ignoredFrames,
                    rxSessions.size(), inFlightTransfers);
        }
    }

    private Delivery acceptFrame(CanFrame frame, long now) {
        final CyphalCanId id;
        try {
            id = CyphalCanId.fromFrame(frame);
        } catch (IllegalArgumentException ex) {
            synchronized (receiveLock) { malformedFrames++; }
            return null;
        }
        if (id.getKind() != CyphalCanId.Kind.MESSAGE) {
            synchronized (receiveLock) { ignoredFrames++; }
            return null;
        }
        byte[] data = frame.getData();
        if (data.length < 1) {
            synchronized (receiveLock) { malformedFrames++; }
            return null;
        }
        int tail = data[data.length - 1] & 0xFF;
        boolean start = (tail & TAIL_START) != 0;
        boolean end = (tail & TAIL_END) != 0;
        boolean toggle = (tail & TAIL_TOGGLE) != 0;
        int transferId = tail & TAIL_TRANSFER_ID;
        int mtu = frame.getFormat() == CanFrame.Format.CLASSIC ? 8 : 64;

        synchronized (receiveLock) {
            pruneExpired(now);
            List<Consumer<CyphalMessage>> listeners = subscribers.get(id.getSubjectId());
            if (listeners == null || listeners.isEmpty()) {
                ignoredFrames++;
                return null;
            }
            if (id.isAnonymous()) {
                if (!start || !end || !toggle) {
                    malformedFrames++;
                    return null;
                }
                try {
                    CanTransferCodec.Transfer transfer = CanTransferCodec.decode(Collections.singletonList(frame));
                    if (transfer.getPayload().length > limits.getMaximumTransferPayloadBytes()) {
                        resourceLimitDrops++;
                        return null;
                    }
                    dispatchedTransfers++;
                    return new Delivery(new CyphalMessage(id.getSubjectId(), -1, id.getPriority(),
                            transfer.getTransferId(), now, true, transfer.getPayload()),
                            new ArrayList<Consumer<CyphalMessage>>(listeners));
                } catch (IllegalArgumentException ex) {
                    malformedFrames++;
                    return null;
                }
            }

            SessionKey key = new SessionKey(id.getSourceNodeIdOrPseudoId(), id.getSubjectId());
            RxSession session = rxSessions.get(key);
            if (start) {
                if (end) {
                    if (session != null) discardAssembly(session, id.getPriority());
                    Delivery delivery = completeSingle(frame, id, transferId, now, session, listeners);
                    if (session != null) touch(key, session);
                    return delivery;
                }
                if (!toggle || data.length != mtu) {
                    if (session != null) {
                        discardAssembly(session, id.getPriority());
                        touch(key, session);
                    }
                    malformedFrames++;
                    return null;
                }
                if (isDuplicateStart(session, transferId, now)) {
                    duplicateTransfers++;
                    if (session != null) touch(key, session);
                    return null;
                }
                if (limits.getMaximumFramesPerTransfer() < 2) {
                    resourceLimitDrops++;
                    return null;
                }
                session = getOrCreateSession(key);
                if (session == null) {
                    resourceLimitDrops++;
                    return null;
                }
                discardAssembly(session, id.getPriority());
                if (inFlightTransfers >= limits.getMaximumInFlightTransfers()) {
                    evictOldestAssembly();
                    if (inFlightTransfers >= limits.getMaximumInFlightTransfers()) {
                        resourceLimitDrops++;
                        touch(key, session);
                        return null;
                    }
                }
                List<CanFrame> frames = new ArrayList<CanFrame>();
                frames.add(frame);
                Assembly assembly = new Assembly(frame.getIdentifier(), frame.getFormat(), transferId,
                        now, data.length - 1, frames);
                session.assemblies.put(id.getPriority(), assembly);
                inFlightTransfers++;
                touch(key, session);
                return null;
            }

            if (session == null) {
                malformedFrames++;
                return null;
            }
            Assembly assembly = session.assemblies.get(id.getPriority());
            if (assembly == null) {
                malformedFrames++;
                touch(key, session);
                return null;
            }
            if (frame.getIdentifier() != assembly.canIdentifier
                    || frame.getFormat() != assembly.format
                    || transferId != assembly.transferId
                    || toggle != ((assembly.frames.size() & 1) == 0)
                    || data.length > mtu
                    || (!end && data.length != mtu)) {
                discardAssembly(session, id.getPriority());
                malformedFrames++;
                touch(key, session);
                return null;
            }
            long maxRawBytes = (long) limits.getMaximumTransferPayloadBytes() + 66L;
            if (assembly.frames.size() >= limits.getMaximumFramesPerTransfer()
                    || assembly.rawBytes + data.length - 1 > maxRawBytes) {
                discardAssembly(session, id.getPriority());
                resourceLimitDrops++;
                touch(key, session);
                return null;
            }
            assembly.frames.add(frame);
            assembly.rawBytes += data.length - 1;
            if (!end) {
                touch(key, session);
                return null;
            }
            session.assemblies.remove(id.getPriority());
            inFlightTransfers--;
            CanTransferCodec.Transfer transfer;
            try {
                transfer = CanTransferCodec.decode(assembly.frames);
            } catch (IllegalArgumentException ex) {
                malformedFrames++;
                touch(key, session);
                return null;
            }
            byte[] payload = transfer.getPayload();
            if (payload.length > limits.getMaximumTransferPayloadBytes()) {
                resourceLimitDrops++;
                touch(key, session);
                return null;
            }
            if (isDuplicateStart(session, transfer.getTransferId(), assembly.firstFrameNanos)) {
                duplicateTransfers++;
                touch(key, session);
                return null;
            }
            session.lastAcceptedTransferId = transfer.getTransferId();
            session.lastAcceptedTimestampNanos = assembly.firstFrameNanos;
            touch(key, session);
            dispatchedTransfers++;
            return new Delivery(new CyphalMessage(id.getSubjectId(), id.getSourceNodeIdOrPseudoId(),
                    id.getPriority(), transfer.getTransferId(), assembly.firstFrameNanos, false, payload),
                    new ArrayList<Consumer<CyphalMessage>>(listeners));
        }
    }

    private Delivery completeSingle(CanFrame frame, CyphalCanId id, int transferId, long now,
                                    RxSession session, List<Consumer<CyphalMessage>> listeners) {
        if (!((frame.getData()[frame.getDataLength() - 1] & TAIL_TOGGLE) != 0)) {
            malformedFrames++;
            return null;
        }
        CanTransferCodec.Transfer transfer;
        try {
            transfer = CanTransferCodec.decode(Collections.singletonList(frame));
        } catch (IllegalArgumentException ex) {
            malformedFrames++;
            return null;
        }
        byte[] payload = transfer.getPayload();
        if (payload.length > limits.getMaximumTransferPayloadBytes()) {
            resourceLimitDrops++;
            return null;
        }
        if (isDuplicateStart(session, transferId, now)) {
            duplicateTransfers++;
            return null;
        }
        SessionKey key = new SessionKey(id.getSourceNodeIdOrPseudoId(), id.getSubjectId());
        if (session == null) session = getOrCreateSession(key);
        if (session == null) {
            resourceLimitDrops++;
            return null;
        }
        session.lastAcceptedTransferId = transferId;
        session.lastAcceptedTimestampNanos = now;
        touch(key, session);
        dispatchedTransfers++;
        return new Delivery(new CyphalMessage(id.getSubjectId(), id.getSourceNodeIdOrPseudoId(),
                id.getPriority(), transferId, now, false, payload),
                new ArrayList<Consumer<CyphalMessage>>(listeners));
    }

    private boolean isDuplicateStart(RxSession session, int transferId, long timestamp) {
        return session != null && session.lastAcceptedTransferId == transferId
                && !elapsedMoreThan(timestamp, session.lastAcceptedTimestampNanos,
                        limits.getTransferIdTimeoutNanos());
    }

    private RxSession getOrCreateSession(SessionKey key) {
        RxSession session = rxSessions.get(key);
        if (session != null) return session;
        if (rxSessions.size() >= limits.getMaximumReceiveSessions()) {
            Iterator<Map.Entry<SessionKey, RxSession>> iterator = rxSessions.entrySet().iterator();
            if (!iterator.hasNext()) return null;
            Map.Entry<SessionKey, RxSession> oldest = iterator.next();
            inFlightTransfers -= oldest.getValue().assemblies.size();
            iterator.remove();
            evictedReceiveStates++;
        }
        session = new RxSession();
        rxSessions.put(key, session);
        return session;
    }

    private void touch(SessionKey key, RxSession session) {
        rxSessions.remove(key);
        rxSessions.put(key, session);

    }

    private void discardAssembly(RxSession session, int priority) {
        if (session.assemblies.remove(priority) != null) inFlightTransfers--;
    }

    private void evictOldestAssembly() {
        SessionKey oldestKey = null;
        RxSession oldestSession = null;
        int oldestPriority = -1;
        long oldestAge = -1;
        for (Map.Entry<SessionKey, RxSession> entry : rxSessions.entrySet()) {
            for (Map.Entry<Integer, Assembly> slot : entry.getValue().assemblies.entrySet()) {
                long age = lastClockValue - slot.getValue().firstFrameNanos;
                if (age > oldestAge) {
                    oldestAge = age;
                    oldestKey = entry.getKey();
                    oldestSession = entry.getValue();
                    oldestPriority = slot.getKey();
                }
            }
        }
        if (oldestSession != null) {
            discardAssembly(oldestSession, oldestPriority);
            touch(oldestKey, oldestSession);
            evictedReceiveStates++;
        }
    }

    private void pruneExpired(long now) {
        Iterator<Map.Entry<SessionKey, RxSession>> sessions = rxSessions.entrySet().iterator();
        while (sessions.hasNext()) {
            RxSession session = sessions.next().getValue();
            Iterator<Map.Entry<Integer, Assembly>> assemblies = session.assemblies.entrySet().iterator();
            while (assemblies.hasNext()) {
                Assembly assembly = assemblies.next().getValue();
                if (elapsedMoreThan(now, assembly.firstFrameNanos,
                        limits.getIncompleteTransferTimeoutNanos())) {
                    assemblies.remove();
                    inFlightTransfers--;
                    timedOutTransfers++;
                }
            }
            if (session.lastAcceptedTransferId >= 0
                    && elapsedMoreThan(now, session.lastAcceptedTimestampNanos,
                            limits.getTransferIdTimeoutNanos())) {
                session.lastAcceptedTransferId = -1;
            }
            if (session.assemblies.isEmpty() && session.lastAcceptedTransferId < 0) {
                sessions.remove();
            }
        }
    }

    private static boolean elapsedMoreThan(long now, long then, long timeout) {
        return now - then > timeout;
    }

    private void dispatch(Delivery delivery) {
        for (Consumer<CyphalMessage> listener : delivery.listeners) {
            try {
                listener.accept(delivery.message);
            } catch (RuntimeException ex) {
                synchronized (receiveLock) { callbackExceptions++; }
            }
        }
    }

    /** Listener removal is idempotent; an already captured dispatch may still run once. */
    public final class Subscription implements AutoCloseable {
        private final int subjectId;
        private final Consumer<CyphalMessage> listener;
        private boolean closed;

        private Subscription(int subjectId, Consumer<CyphalMessage> listener) {
            this.subjectId = subjectId;
            this.listener = listener;
        }

        @Override
        public void close() {
            synchronized (receiveLock) {
                if (closed) return;
                closed = true;
                List<Consumer<CyphalMessage>> list = subscribers.get(subjectId);
                if (list != null) {
                    list.remove(listener);
                    if (list.isEmpty()) subscribers.remove(subjectId);
                }
            }
        }
    }

    private static final class TxSession {
        private final TransferIdCounter counter = new TransferIdCounter();
    }

    private static final class SessionKey {
        private final int sourceNodeId;
        private final int subjectId;
        private SessionKey(int sourceNodeId, int subjectId) {
            this.sourceNodeId = sourceNodeId;
            this.subjectId = subjectId;
        }
        @Override public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof SessionKey)) return false;
            SessionKey that = (SessionKey) other;
            return sourceNodeId == that.sourceNodeId && subjectId == that.subjectId;
        }
        @Override public int hashCode() { return 31 * sourceNodeId + subjectId; }
    }

    private static final class RxSession {
        private final Map<Integer, Assembly> assemblies = new LinkedHashMap<Integer, Assembly>();
        private int lastAcceptedTransferId = -1;
        private long lastAcceptedTimestampNanos;
    }

    private static final class Assembly {
        private final int canIdentifier;
        private final CanFrame.Format format;
        private final int transferId;
        private final long firstFrameNanos;

        private long rawBytes;
        private final List<CanFrame> frames;
        private Assembly(int canIdentifier, CanFrame.Format format, int transferId,
                         long firstFrameNanos, long rawBytes, List<CanFrame> frames) {
            this.canIdentifier = canIdentifier;
            this.format = format;
            this.transferId = transferId;
            this.firstFrameNanos = firstFrameNanos;
            this.rawBytes = rawBytes;
            this.frames = frames;
        }
    }

    private static final class Delivery {
        private final CyphalMessage message;
        private final List<Consumer<CyphalMessage>> listeners;
        private Delivery(CyphalMessage message, List<Consumer<CyphalMessage>> listeners) {
            this.message = message;
            this.listeners = listeners;
        }
    }
}