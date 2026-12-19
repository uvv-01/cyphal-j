package io.github.cyphalj.transport.can;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Shared Cyphal/CAN v1.0 message and service endpoint over an existing frame driver.
 * Serialization is the caller's responsibility. The driver remains caller-owned.
 */
public final class CyphalMessageNode implements AutoCloseable {
    private static final int TAIL_START = 0x80;
    private static final int TAIL_END = 0x40;
    private static final int TAIL_TOGGLE = 0x20;
    private static final int TAIL_TRANSFER_ID = 0x1F;

    private final CanDriver driver;
    /** Sentinel returned by {@link #getLocalNodeId()} and {@link CyphalMessage#getSourceNodeId()} for anonymous endpoints. */
    public static final int ANONYMOUS_NODE_ID = -1;

    private final int localNodeId;
    private final AtomicInteger anonymousPseudoCounter = new AtomicInteger();
    private final CanFrame.Format format;
    private final LongSupplier clock;
    private final CyphalMessageNodeLimits limits;
    private final Object receiveLock = new Object();
    private final Object pollLock = new Object();
    private final Object transmitLock = new Object();
    private final LinkedHashMap<Integer, TxSession> txSessions = new LinkedHashMap<Integer, TxSession>();
    // Insertion order is also the deterministic least-recently-used eviction order.
    private final LinkedHashMap<SessionKey, RxSession> rxSessions =
            new LinkedHashMap<SessionKey, RxSession>();
    private final Map<Integer, List<Consumer<CyphalMessage>>> subscribers =
            new LinkedHashMap<Integer, List<Consumer<CyphalMessage>>>();
    // Services are handled by this same polling endpoint; a second object must never poll this driver.
    private final Map<Integer, ServiceHandler> serviceHandlers = new LinkedHashMap<Integer, ServiceHandler>();
    private final LinkedHashMap<ServiceTxKey, ServiceTxSession> serviceTxSessions =
            new LinkedHashMap<ServiceTxKey, ServiceTxSession>();
    private final Map<ServicePendingKey, PendingCall> pendingCalls = new LinkedHashMap<ServicePendingKey, PendingCall>();
    private final LinkedHashMap<ServiceRxKey, ServiceRxSession> serviceRxSessions = new LinkedHashMap<ServiceRxKey, ServiceRxSession>();
    private final List<Runnable> serviceTasks = new ArrayList<Runnable>();
    private final List<Delivery> deferredDeliveries = new ArrayList<Delivery>();
    private final List<Delivery> callbackQueue = new ArrayList<Delivery>();

    private int inFlightTransfers;
    private int bufferedTransfers;
    // Frame ordinal for deterministic observation ordering; comparisons use serial-number arithmetic.
    private long receiveObservationOrder;
    private long lastClockValue;
    private boolean hasClockValue;
    private long receivedFrames;
    private long dispatchedTransfers;
    private long malformedFrames;
    private long duplicateTransfers;
    private long staleTransfers;
    private long reorderedTransfers;
    private long timedOutTransfers;
    private long evictedReceiveStates;
    private long resourceLimitDrops;
    private long callbackExceptions;
    private long ignoredFrames;
    private boolean dispatchingCallbacks;
    private boolean closed;
    private long serviceRequestsReceived, serviceResponsesReceived, serviceUnknownRequests, serviceStaleRequests;
    private long serviceDuplicates, serviceUnmatchedResponses, serviceTimedOut, serviceHandlerExceptions;
    private long serviceSendFailures, serviceMalformedFrames;

    /**
     * Creates a node-ID-assigned Cyphal/CAN endpoint using {@link System#nanoTime()} and {@link CyphalMessageNodeLimits#defaults()}.
     *
     * @param driver caller-owned CAN driver (non-null; must be opened separately)
     * @param localNodeId local node-ID in {@code [0, 127]}
     * @param format transmit CAN frame format ({@link CanFrame.Format#CLASSIC} or {@link CanFrame.Format#FD})
     * @throws IllegalArgumentException if any argument is null or {@code localNodeId} is outside {@code [0, 127]}
     */
    public CyphalMessageNode(CanDriver driver, int localNodeId, CanFrame.Format format) {
        this(driver, localNodeId, format, System::nanoTime, CyphalMessageNodeLimits.defaults());
    }

    /**
     * Creates a node-ID-assigned Cyphal/CAN endpoint with a custom clock and resource limits.
     *
     * @param driver caller-owned CAN driver (non-null)
     * @param localNodeId local node-ID in {@code [0, 127]}
     * @param format transmit CAN frame format (non-null)
     * @param clock monotonic nanosecond time source used for timeouts and reception timestamps (non-null)
     * @param limits resource and timeout limits (non-null; see {@link CyphalMessageNodeLimits#builder()})
     * @throws IllegalArgumentException if any argument is null or {@code localNodeId} is outside {@code [0, 127]}
     */
    public CyphalMessageNode(CanDriver driver, int localNodeId, CanFrame.Format format,
                             LongSupplier clock, CyphalMessageNodeLimits limits) {
        this(driver, localNodeId, format, clock, limits, false);
    }

    private CyphalMessageNode(CanDriver driver, int localNodeId, CanFrame.Format format,
                              LongSupplier clock, CyphalMessageNodeLimits limits, boolean anonymous) {
        if (driver == null) throw new IllegalArgumentException("driver must not be null");
        if (anonymous) {
            if (localNodeId != ANONYMOUS_NODE_ID) {
                throw new IllegalArgumentException("anonymous node must use ANONYMOUS_NODE_ID");
            }
        } else if (localNodeId < 0 || localNodeId > 127) {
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
     * Creates an anonymous Cyphal/CAN message endpoint with no assigned node-ID.
     * Anonymous endpoints can subscribe to messages and transmit single-frame anonymous messages,
     * but cannot publish node-addressed messages, call services, or handle service requests.
     *
     * @param driver caller-owned CAN driver (non-null)
     * @param format transmit CAN frame format (non-null)
     * @return new anonymous message endpoint
     */
    public static CyphalMessageNode anonymous(CanDriver driver, CanFrame.Format format) {
        return anonymous(driver, format, System::nanoTime, CyphalMessageNodeLimits.defaults());
    }

    /**
     * Creates an anonymous Cyphal/CAN message endpoint with custom clock and resource limits.
     *
     * @param driver caller-owned CAN driver (non-null)
     * @param format transmit CAN frame format (non-null)
     * @param clock monotonic nanosecond time source (non-null)
     * @param limits resource and timeout limits (non-null)
     * @return new anonymous message endpoint
     */
    public static CyphalMessageNode anonymous(CanDriver driver, CanFrame.Format format,
                                              LongSupplier clock, CyphalMessageNodeLimits limits) {
        return new CyphalMessageNode(driver, ANONYMOUS_NODE_ID, format, clock, limits, true);
    }

    /** @return {@code true} if this endpoint was created via {@link #anonymous} */
    public boolean isAnonymous() {
        return localNodeId == ANONYMOUS_NODE_ID;
    }

    /** @return configured local node-ID in {@code [0, 127]}, or {@link #ANONYMOUS_NODE_ID} ({@code -1}) if anonymous */
    public int getLocalNodeId() {
        return localNodeId;
    }

    /**
     * Publishes a single-frame anonymous Cyphal/CAN message (Cyphal/CAN v1.0 &sect;4.2.1.1)
     * with Transfer-ID fixed at {@code 0} and an automatically mixed 7-bit pseudo-node-ID in {@code [0, 127]}.
     *
     * @param subjectId Cyphal subject-ID in {@code [0, 8191]}
     * @param priority Cyphal transfer priority in {@code [0, 7]}
     * @param payload serialized message payload ({@code <= 7} bytes Classic CAN, {@code <= 63} bytes CAN FD)
     * @return local driver submission result (Transfer-ID {@code 0})
     * @throws IllegalStateException if the node is closed
     * @throws IllegalArgumentException if arguments are invalid, exceed single-frame length, or exceed limits
     */
    public MessagePublishResult publishAnonymousMessage(int subjectId, int priority, byte[] payload) {
        if (payload == null) throw new IllegalArgumentException("payload must not be null");
        int mixed = (subjectId * 31) ^ Arrays.hashCode(payload) ^ anonymousPseudoCounter.getAndIncrement();
        return publishAnonymousMessage(subjectId, priority, mixed & 0x7F, payload);
    }

    /**
     * Publishes a single-frame anonymous Cyphal/CAN message (Transfer-ID {@code 0}) using an explicit
     * 7-bit pseudo-node-ID. Multi-frame anonymous transfers are forbidden by Cyphal/CAN v1.0 and rejected.
     *
     * @param subjectId Cyphal subject-ID in {@code [0, 8191]}
     * @param priority Cyphal transfer priority in {@code [0, 7]}
     * @param pseudoNodeId 7-bit pseudo-node-ID in {@code [0, 127]}
     * @param payload serialized message payload ({@code <= 7} bytes Classic CAN, {@code <= 63} bytes CAN FD)
     * @return local driver submission result (Transfer-ID {@code 0})
     * @throws IllegalStateException if the node is closed
     * @throws IllegalArgumentException if arguments are invalid, exceed single-frame length, or exceed limits
     */
    public MessagePublishResult publishAnonymousMessage(int subjectId, int priority, int pseudoNodeId, byte[] payload) {
        synchronized (receiveLock) {
            if (closed) throw new IllegalStateException("node is closed");
        }
        if (payload == null) throw new IllegalArgumentException("payload must not be null");
        int singleFrameMax = format == CanFrame.Format.CLASSIC ? 7 : 63;
        if (payload.length > singleFrameMax) {
            throw new IllegalArgumentException(
                    "anonymous transfers must fit in a single frame (" + singleFrameMax + " bytes max for " + format + ")");
        }
        if (payload.length > limits.getMaximumTransferPayloadBytes()) {
            throw new IllegalArgumentException("payload exceeds configured maximumTransferPayloadBytes");
        }
        CyphalCanId canId = CyphalCanId.message(priority, subjectId, pseudoNodeId, true);
        List<CanFrame> frames = CanTransferCodec.encode(canId.toCanIdentifier(), format,
                Arrays.copyOf(payload, payload.length), 0);
        synchronized (transmitLock) {
            int accepted = 0;
            for (CanFrame frame : frames) {
                CanSendResult result = driver.send(frame);
                if (result != CanSendResult.SENT) {
                    return new MessagePublishResult(0, frames.size(), accepted, result);
                }
                accepted++;
            }
            return new MessagePublishResult(0, frames.size(), accepted, null);
        }
    }

    /**
     * Publishes an already serialized node-addressed message payload on a non-anonymous endpoint.
     * Transfer-ID state is owned by this node per subject-ID, starts at zero, and advances modulo 32.
     * An ID is consumed for every valid submission attempt, including partial driver failures,
     * so partially transmitted transfers are never retried under a reused Transfer-ID.
     *
     * @param subjectId Cyphal subject-ID in {@code [0, 8191]}
     * @param priority Cyphal transfer priority in {@code [0, 7]}
     * @param payload already-serialized payload bytes (non-null)
     * @return local driver submission result with allocated Transfer-ID and accepted frame count
     * @throws IllegalStateException if the node is anonymous, closed, or active TX session capacity is exhausted
     * @throws IllegalArgumentException if arguments are null/out of range or exceed configured payload/frame bounds
     */
    public MessagePublishResult publishMessage(int subjectId, int priority, byte[] payload) {
        if (localNodeId < 0) {
            throw new IllegalStateException("anonymous node must use publishAnonymousMessage");
        }
        synchronized (receiveLock) {
            if (closed) throw new IllegalStateException("node is closed");
        }
        if (payload == null) throw new IllegalArgumentException("payload must not be null");
        if (payload.length > limits.getMaximumTransferPayloadBytes()) {
            throw new IllegalArgumentException("payload exceeds configured maximumTransferPayloadBytes");
        }
        CyphalCanId canId = CyphalCanId.message(priority, subjectId, localNodeId);
        TxSession tx;
        synchronized (txSessions) {
            tx = txSessions.get(subjectId);
            if (tx != null) {
                txSessions.remove(subjectId);
                txSessions.put(subjectId, tx);
            } else {
                if (txSessions.size() >= limits.getMaximumMessageTxSessions()) {
                    pruneIdleTxSessionsLocked(clock.getAsLong());
                }
                if (txSessions.size() >= limits.getMaximumMessageTxSessions()) {
                    throw new IllegalStateException("message transmit session capacity exhausted");
                }
                tx = new TxSession();
                txSessions.put(subjectId, tx);
            }
            tx.activeUses++;
        }
        boolean used = false;
        try {
            synchronized (tx) {
                if (CanTransferCodec.frameCount(format, payload.length) > limits.getMaximumFramesPerTransfer()) {
                    throw new IllegalArgumentException("encoded transfer exceeds configured maximumFramesPerTransfer");
                }
                int transferId = tx.counter.peek();
                List<CanFrame> frames = CanTransferCodec.encode(canId.toCanIdentifier(), format,
                        Arrays.copyOf(payload, payload.length), transferId);
                tx.counter.next();
                used = true;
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
        } finally {
            long usedAt = used ? clock.getAsLong() : 0L;
            synchronized (txSessions) {
                if (used) {
                    tx.hasUsed = true;
                    tx.lastUsedNanos = usedAt;
                }
                tx.activeUses--;
                if (!tx.hasUsed && tx.activeUses == 0 && txSessions.get(subjectId) == tx) {
                    txSessions.remove(subjectId);
                }
            }
        }
    }

    /**
     * Submits one unicast service request and returns a {@link ServiceCall} handle for its eventual response.
     * Requests allocate modulo-32 Transfer-IDs per {@code (serverNodeId, serviceId)} session; response
     * matching uses server, service, and echoed Transfer-ID.
     *
     * <p><strong>Polling requirement:</strong> This node creates no background thread. The returned
     * {@link ServiceCall#getResponse()} future only completes or expires with {@link TimeoutException}
     * when {@link #poll()} or {@link #pollAvailable()} runs after submission/timeout.</p>
     *
     * @param serverNodeId target server node-ID in {@code [0, 127]}, different from {@link #getLocalNodeId()}
     * @param serviceId Cyphal service-ID in {@code [0, 511]}
     * @param priority Cyphal transfer priority in {@code [0, 7]}
     * @param requestPayload serialized request bytes (non-null)
     * @param timeoutNanos non-negative response timeout in nanoseconds measured from full driver acceptance
     * @return call handle reporting local submission status and response future
     * @throws IllegalStateException if the node is anonymous or closed
     * @throws IllegalArgumentException if any argument is null, negative, or exceeds protocol/configured bounds
     */
    public ServiceCall callService(int serverNodeId, int serviceId, int priority,
                                   byte[] requestPayload, long timeoutNanos) {
        if (localNodeId < 0) {
            throw new IllegalStateException("anonymous node cannot invoke services");
        }
        synchronized (receiveLock) {
            if (closed) throw new IllegalStateException("node is closed");
        }
        if (serverNodeId < 0 || serverNodeId > 127 || serverNodeId == localNodeId)
            throw new IllegalArgumentException("serverNodeId must be a different node in [0, 127]");
        if (serviceId < 0 || serviceId > 511) throw new IllegalArgumentException("serviceId must be in [0, 511]");
        if (priority < 0 || priority > 7) throw new IllegalArgumentException("priority must be in [0, 7]");
        if (requestPayload == null) throw new IllegalArgumentException("requestPayload must not be null");
        if (timeoutNanos < 0) throw new IllegalArgumentException("timeoutNanos must be non-negative");
        if (requestPayload.length > limits.getMaximumTransferPayloadBytes())
            throw new IllegalArgumentException("request payload exceeds configured maximum");
        CyphalCanId canId = CyphalCanId.service(priority, serviceId, serverNodeId,
                localNodeId, CyphalCanId.ServiceRole.REQUEST);
        ServiceTxKey txKey = new ServiceTxKey(serverNodeId, serviceId);
        ServiceTxSession tx;
        List<CanFrame> prebuiltZeroFrames = null;
        synchronized (receiveLock) {
            if (closed) throw new IllegalStateException("node is closed");
            tx = serviceTxSessions.get(txKey);
            if (tx != null) {
                serviceTxSessions.remove(txKey);
                serviceTxSessions.put(txKey, tx);
                tx.activeUses++;
            }
        }
        if (tx == null) {
            prebuiltZeroFrames = encodeValidatedRequestFrames(canId, requestPayload, 0);
            synchronized (receiveLock) {
                if (closed) throw new IllegalStateException("node is closed");
                tx = serviceTxSessions.get(txKey);
                if (tx != null) {
                    serviceTxSessions.remove(txKey);
                    serviceTxSessions.put(txKey, tx);
                } else {
                    if (serviceTxSessions.size() >= limits.getMaximumServiceSessions()) {
                        pruneIdleServiceTxSessionsLocked(clock.getAsLong());
                    }
                    if (serviceTxSessions.size() >= limits.getMaximumServiceSessions()
                            || pendingCalls.size() >= limits.getMaximumPendingServiceRequests()) {
                        return failedCall(0, ServiceCall.Status.CAPACITY_EXHAUSTED);
                    }
                    tx = new ServiceTxSession();
                    serviceTxSessions.put(txKey, tx);
                }
                tx.activeUses++;
            }
        }
        boolean used = false;
        try {
            synchronized (tx) {
                int tid = tx.counter.peek();
                List<CanFrame> frames = (tid == 0 && prebuiltZeroFrames != null)
                        ? prebuiltZeroFrames
                        : encodeValidatedRequestFrames(canId, requestPayload, tid);
                CompletableFuture<ServiceResponse> future = new CompletableFuture<ServiceResponse>();
                ServicePendingKey pendingKey = new ServicePendingKey(serverNodeId, serviceId, tid);
                PendingCall pending = new PendingCall(future, timeoutNanos);
                synchronized (receiveLock) {
                    if (closed) throw new IllegalStateException("node is closed");
                    if (pendingCalls.size() >= limits.getMaximumPendingServiceRequests())
                        return failedCall(tid, ServiceCall.Status.CAPACITY_EXHAUSTED);
                    if (pendingCalls.containsKey(pendingKey))
                        return failedCall(tid, ServiceCall.Status.TRANSFER_ID_IN_USE);
                    pendingCalls.put(pendingKey, pending);
                }
                tx.counter.next();
                used = true;
                int accepted = 0;
                CanSendResult failure = null;
                RuntimeException sendException = null;
                try {
                    synchronized (transmitLock) {
                        for (CanFrame frame : frames) {
                            failure = driver.send(frame);
                            if (failure != CanSendResult.SENT) break;
                            accepted++;
                        }
                    }
                } catch (RuntimeException ex) {
                    sendException = ex;
                }
                if (sendException != null) {
                    synchronized (receiveLock) {
                        if (pendingCalls.get(pendingKey) == pending) pendingCalls.remove(pendingKey);
                        serviceSendFailures++;
                        future.completeExceptionally(sendException);
                    }
                    throw sendException;
                }
                if (accepted < frames.size()) {
                    synchronized (receiveLock) {
                        if (pendingCalls.get(pendingKey) == pending) pendingCalls.remove(pendingKey);
                        serviceSendFailures++;
                        future.completeExceptionally(new IllegalStateException("service request submission failed: " + failure));
                    }
                    return new ServiceCall(tid, frames.size(), accepted,
                            failure == CanSendResult.DRIVER_CLOSED ? ServiceCall.Status.DRIVER_CLOSED
                                    : ServiceCall.Status.UNSUPPORTED_FRAME, future, cancellation(pendingKey, pending));
                }
                synchronized (receiveLock) {
                    if (pendingCalls.get(pendingKey) == pending) {
                        pending.startedNanos = clock.getAsLong();
                        pending.armed = true;
                    }
                }
                return new ServiceCall(tid, frames.size(), accepted, ServiceCall.Status.ACCEPTED,
                        future, cancellation(pendingKey, pending));
            }
        } finally {
            long usedAt = used ? clock.getAsLong() : 0L;
            synchronized (receiveLock) {
                if (used) {
                    tx.hasUsed = true;
                    tx.lastUsedNanos = usedAt;
                }
                tx.activeUses--;
                if (!tx.hasUsed && tx.activeUses == 0 && serviceTxSessions.get(txKey) == tx) {
                    serviceTxSessions.remove(txKey);
                }
            }
        }
    }

    private List<CanFrame> encodeValidatedRequestFrames(CyphalCanId canId, byte[] requestPayload, int tid) {
        if (CanTransferCodec.frameCount(format, requestPayload.length) > limits.getMaximumFramesPerTransfer()) {
            throw new IllegalArgumentException("encoded request exceeds configured frame limit");
        }
        return CanTransferCodec.encode(canId.toCanIdentifier(), format,
                Arrays.copyOf(requestPayload, requestPayload.length), tid);
    }

    /**
     * Registers a service request handler for {@code serviceId}. Handlers run synchronously on the polling thread.
     *
     * @param serviceId Cyphal service-ID in {@code [0, 511]}
     * @param handler callback invoked on incoming requests (non-null)
     * @return idempotent {@link AutoCloseable} registration handle
     * @throws IllegalStateException if the node is anonymous, closed, or {@code serviceId} is already registered
     * @throws IllegalArgumentException if {@code serviceId} is outside {@code [0, 511]} or {@code handler} is null
     */
    public ServiceSubscription registerService(int serviceId, ServiceHandler handler) {
        if (localNodeId < 0) {
            throw new IllegalStateException("anonymous node cannot register service handlers");
        }
        synchronized (receiveLock) {
            if (closed) throw new IllegalStateException("node is closed");
        }
        if (serviceId < 0 || serviceId > 511) throw new IllegalArgumentException("serviceId must be in [0, 511]");
        if (handler == null) throw new IllegalArgumentException("handler must not be null");
        synchronized (receiveLock) {
            if (closed) throw new IllegalStateException("node is closed");
            if (!serviceHandlers.containsKey(serviceId) && serviceHandlers.size() >= 512)
                throw new IllegalStateException("service handler capacity exhausted");
            if (serviceHandlers.containsKey(serviceId)) throw new IllegalStateException("service already registered");
            serviceHandlers.put(serviceId, handler);
        }
        return new ServiceSubscription(serviceId, handler);
    }

    private ServiceCall failedCall(int tid, ServiceCall.Status status) {
        CompletableFuture<ServiceResponse> future = new CompletableFuture<ServiceResponse>();
        future.completeExceptionally(new IllegalStateException("service request not submitted: " + status));
        return new ServiceCall(tid, 0, 0, status, future, new ServiceCall.Cancellation() {
            @Override public boolean runAndReport(CompletableFuture<ServiceResponse> value) { return false; }
            @Override public void run() { }
        });
    }

    private ServiceCall.Cancellation cancellation(final ServicePendingKey key, final PendingCall pending) {
        return new ServiceCall.Cancellation() {
            @Override public boolean runAndReport(CompletableFuture<ServiceResponse> future) {
                synchronized (receiveLock) {
                    if (pendingCalls.get(key) != pending) return false;
                    pendingCalls.remove(key);
                    return future.cancel(false);
                }
            }
            @Override public void run() { runAndReport(pending.future); }
        };
    }

    /**
     * Registers a subject listener. Callbacks execute on the thread calling {@link #poll()} or {@link #pollAvailable()}.
     *
     * @param subjectId Cyphal subject-ID in {@code [0, 8191]}
     * @param listener message consumer (non-null)
     * @return idempotent {@link AutoCloseable} subscription handle
     * @throws IllegalStateException if the node is closed
     * @throws IllegalArgumentException if {@code subjectId} is outside {@code [0, 8191]} or {@code listener} is null
     */
    public Subscription subscribe(int subjectId, Consumer<CyphalMessage> listener) {
        synchronized (receiveLock) {
            if (closed) throw new IllegalStateException("node is closed");
        }
        if (subjectId < 0 || subjectId > 8191) {
            throw new IllegalArgumentException("subjectId must be in [0, 8191]");
        }
        if (listener == null) throw new IllegalArgumentException("listener must not be null");
        synchronized (receiveLock) {
            if (closed) throw new IllegalStateException("node is closed");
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
     * Polls and processes at most one driver frame, then advances idle/timeout expiration across
     * message assemblies, service sessions, and pending service calls even when no frame arrived.
     *
     * <p>Callbacks and future completions execute synchronously on the calling thread after internal state locks
     * are released; reentrant calls to {@code poll()} from inside callbacks return {@code false}.</p>
     *
     * @return {@code true} only if one frame was consumed from the driver
     * @throws IllegalStateException if the injected monotonic clock moves backwards
     */
    public boolean poll() {
        synchronized (pollLock) {
            synchronized (receiveLock) {
                if (closed || dispatchingCallbacks) return false;
            }
            Optional<CanFrame> next = driver.poll();
            long now = clock.getAsLong();
            boolean hasFrame = next.isPresent();
            Delivery singleDelivery = null;
            List<Delivery> deliveries = null;
            List<Runnable> serviceDispatches = null;
            boolean hasPendingDeliveries;
            synchronized (receiveLock) {
                if (closed) return false;
                if (hasClockValue && now - lastClockValue < 0) {
                    throw new IllegalStateException("clock moved backwards");
                }
                lastClockValue = now;
                hasClockValue = true;
                long observationOrder = receiveObservationOrder;
                if (hasFrame) {
                    receivedFrames++;
                    observationOrder = ++receiveObservationOrder;
                }
                if (!rxSessions.isEmpty()) {
                    pruneExpired(now);
                }
                synchronized (txSessions) {
                    if (!txSessions.isEmpty()) {
                        pruneIdleTxSessionsLocked(now);
                    }
                }
                pruneServiceState(now);
                Delivery immediateDelivery = hasFrame
                        ? acceptFrame(next.get(), now, observationOrder)
                        : null;
                if (bufferedTransfers > 0) {
                    if (!rxSessions.isEmpty()) {
                        releaseUnblockedTransfers();
                    }
                    if (!serviceRxSessions.isEmpty()) {
                        releaseServiceTransfers();
                    }
                }
                if (immediateDelivery != null) {
                    if (deferredDeliveries.isEmpty()) {
                        singleDelivery = immediateDelivery;
                    } else {
                        deliveries = new ArrayList<Delivery>(1 + deferredDeliveries.size());
                        deliveries.add(immediateDelivery);
                        deliveries.addAll(deferredDeliveries);
                        deferredDeliveries.clear();
                    }
                } else if (!deferredDeliveries.isEmpty()) {
                    if (deferredDeliveries.size() == 1) {
                        singleDelivery = deferredDeliveries.get(0);
                    } else {
                        deliveries = new ArrayList<Delivery>(deferredDeliveries);
                    }
                    deferredDeliveries.clear();
                }
                hasPendingDeliveries = singleDelivery != null || deliveries != null || !callbackQueue.isEmpty();
                if (!serviceTasks.isEmpty()) {
                    serviceDispatches = new ArrayList<Runnable>(serviceTasks);
                    serviceTasks.clear();
                }
            }
            if (hasPendingDeliveries) {
                dispatchAll(singleDelivery, deliveries);
            }
            if (serviceDispatches != null) {
                dispatchServiceTasks(serviceDispatches);
            }
            return hasFrame;
        }
    }

    /**
     * Closes this endpoint idempotently without closing the caller-owned driver.
     * Pending service calls fail with {@link IllegalStateException}, and in-flight
     * or held receive state is cleared.
     */
    @Override
    public void close() {
        synchronized (receiveLock) {
            if (closed) return;
            closed = true;
            for (PendingCall pending : pendingCalls.values()) {
                pending.future.completeExceptionally(new IllegalStateException("node closed"));
            }
            pendingCalls.clear();
            rxSessions.clear();
            serviceRxSessions.clear();
            serviceTxSessions.clear();
            deferredDeliveries.clear();
            serviceTasks.clear();
            callbackQueue.clear();
            inFlightTransfers = 0;
            bufferedTransfers = 0;
        }
        synchronized (txSessions) {
            txSessions.clear();
        }
    }
    /**
     * Repeatedly calls {@link #poll()} until the driver has no immediately queued frame.
     *
     * @return total number of frames consumed during this drain call
     */
    public int pollAvailable() {
        int count = 0;
        while (poll()) count++;
        return count;
    }

    /** @return immutable snapshot of cumulative protocol, error, and bounded session counters */
    public CyphalMessageNodeStatistics getStatistics() {
        synchronized (receiveLock) {
            return new CyphalMessageNodeStatistics(receivedFrames, dispatchedTransfers,
                    malformedFrames, duplicateTransfers, staleTransfers, reorderedTransfers,
                    timedOutTransfers,
                    evictedReceiveStates, resourceLimitDrops, callbackExceptions, ignoredFrames,
                    rxSessions.size() + serviceRxSessions.size(), inFlightTransfers, bufferedTransfers,
                    pendingCalls.size(), serviceRequestsReceived, serviceResponsesReceived,
                    serviceUnknownRequests, serviceDuplicates, serviceStaleRequests, serviceUnmatchedResponses,
                    serviceTimedOut, serviceHandlerExceptions, serviceSendFailures, serviceMalformedFrames);
        }
    }

    private Delivery acceptFrame(CanFrame frame, long now, long observationOrder) {
        final CyphalCanId id;
        try {
            id = CyphalCanId.fromFrame(frame);
        } catch (IllegalArgumentException ex) {
            synchronized (receiveLock) { malformedFrames++; }
            return null;
        }
        if (id.getKind() != CyphalCanId.Kind.MESSAGE) {
            acceptServiceFrame(frame, id, now, observationOrder);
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
                    byte[] payload = validateRxPayload(frame.getFormat(), transfer.getPayload());
                    if (payload == null) {
                        resourceLimitDrops++;
                        return null;
                    }
                    dispatchedTransfers++;
                    return new Delivery(new CyphalMessage(id.getSubjectId(), -1, id.getPriority(),
                            transfer.getTransferId(), now, true, payload),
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
                    Delivery delivery = completeSingle(frame, id, transferId, now, observationOrder,
                            session, listeners);
                    if (session != null) touch(key, session);
                    return delivery;
                }
                if (!toggle || data.length != mtu) {
                    if (session != null) {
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
                if (inFlightTransfers + bufferedTransfers >= limits.getMaximumInFlightTransfers()) {
                    evictOldestInFlightAssembly();
                    if (inFlightTransfers + bufferedTransfers >= limits.getMaximumInFlightTransfers()) {
                        resourceLimitDrops++;
                        touch(key, session);
                        return null;
                    }
                }
                List<CanFrame> frames = new ArrayList<CanFrame>();
                frames.add(frame);
                Assembly assembly = new Assembly(frame.getIdentifier(), frame.getFormat(), transferId,
                        now, observationOrder, data.length - 1, frames);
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
            // Stray/corrupted continuation frames with mismatched identity, TID, or toggle
            // must be rejected without destroying an active healthy multi-frame assembly.
            if (frame.getIdentifier() != assembly.canIdentifier
                    || frame.getFormat() != assembly.format
                    || transferId != assembly.transferId
                    || toggle != ((assembly.frames.size() & 1) == 0)) {
                malformedFrames++;
                touch(key, session);
                return null;
            }
            if (data.length < 2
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
            byte[] payload = validateRxPayload(frame.getFormat(), transfer.getPayload());
            if (payload == null) {
                resourceLimitDrops++;
                touch(key, session);
                return null;
            }
            Delivery delivery = completeTransfer(session, transfer.getTransferId(), assembly.firstFrameNanos,
                    assembly.firstFrameOrder,
                    new CyphalMessage(id.getSubjectId(), id.getSourceNodeIdOrPseudoId(),
                            id.getPriority(), transfer.getTransferId(), assembly.firstFrameNanos, false, payload),
                    new ArrayList<Consumer<CyphalMessage>>(listeners));
            touch(key, session);
            return delivery;
        }
    }

    private void acceptServiceFrame(CanFrame frame, CyphalCanId id, long now, long observationOrder) {
        synchronized (receiveLock) {
            if (localNodeId < 0
                    || id.getDestinationNodeId() != localNodeId
                    || id.getSourceNodeIdOrPseudoId() == localNodeId) {
                ignoredFrames++;
                return;
            }
            byte[] data = frame.getData();
            if (data.length < 1) { malformedFrames++; serviceMalformedFrames++; return; }
            int tail = data[data.length - 1] & 0xFF;
            boolean start = (tail & TAIL_START) != 0, end = (tail & TAIL_END) != 0;
            boolean toggle = (tail & TAIL_TOGGLE) != 0;
            int tid = tail & TAIL_TRANSFER_ID;
            int mtu = frame.getFormat() == CanFrame.Format.CLASSIC ? 8 : 64;
            if (id.getServiceRole() == CyphalCanId.ServiceRole.REQUEST
                    && !serviceHandlers.containsKey(id.getServiceId())) {
                if (start && end) {
                    if (!toggle) { malformedFrames++; serviceMalformedFrames++; return; }
                    try {
                        CanTransferCodec.Transfer transfer = CanTransferCodec.decode(Collections.singletonList(frame));
                        if (validateRxPayload(frame.getFormat(), transfer.getPayload()) == null) {
                            resourceLimitDrops++;
                            return;
                        }
                        serviceUnknownRequests++;
                    } catch (IllegalArgumentException ex) {
                        malformedFrames++; serviceMalformedFrames++;
                    }
                } else if (start) {
                    if (!toggle || data.length != mtu) {
                        malformedFrames++; serviceMalformedFrames++; return;
                    }
                    if (limits.getMaximumFramesPerTransfer() < 2) {
                        resourceLimitDrops++; return;
                    }
                    serviceUnknownRequests++;
                } else {
                    ignoredFrames++;
                }
                return;
            }
            if (id.getServiceRole() == CyphalCanId.ServiceRole.RESPONSE
                    && !pendingCalls.containsKey(new ServicePendingKey(
                            id.getSourceNodeIdOrPseudoId(), id.getServiceId(), tid))) {
                if (start && end) {
                    if (!toggle) { malformedFrames++; serviceMalformedFrames++; return; }
                    try {
                        CanTransferCodec.Transfer transfer = CanTransferCodec.decode(Collections.singletonList(frame));
                        if (validateRxPayload(frame.getFormat(), transfer.getPayload()) == null) {
                            resourceLimitDrops++;
                            return;
                        }
                        serviceResponsesReceived++;
                        serviceUnmatchedResponses++;
                    } catch (IllegalArgumentException ex) {
                        malformedFrames++; serviceMalformedFrames++;
                    }
                } else if (start) {
                    if (!toggle || data.length != mtu) {
                        malformedFrames++; serviceMalformedFrames++; return;
                    }
                    if (limits.getMaximumFramesPerTransfer() < 2) {
                        resourceLimitDrops++; return;
                    }
                    serviceResponsesReceived++;
                    serviceUnmatchedResponses++;
                } else {
                    ignoredFrames++;
                }
                return;
            }
            ServiceRxKey key = new ServiceRxKey(id.getSourceNodeIdOrPseudoId(), id.getServiceId(), id.getServiceRole());
            ServiceRxSession session = serviceRxSessions.get(key);
            if (start && end) {
                if (!toggle) { malformedFrames++; serviceMalformedFrames++; return; }
                try {
                    CanTransferCodec.Transfer transfer = CanTransferCodec.decode(Collections.singletonList(frame));
                    byte[] payload = validateRxPayload(frame.getFormat(), transfer.getPayload());
                    if (payload == null) {
                        resourceLimitDrops++;
                        return;
                    }
                    if (session != null) {
                        touchServiceSession(key, session);
                        if (session.assemblies.remove(id.getPriority()) != null) inFlightTransfers--;
                    }
                    processServiceTransfer(key, id, session, tid, payload, now, observationOrder);
                } catch (IllegalArgumentException ex) {
                    malformedFrames++; serviceMalformedFrames++;
                } finally {
                    cleanupEmptyResponseSession(key, id, session);
                }
                return;
            }
            if (start) {
                if (!toggle || data.length != mtu) {
                    cleanupEmptyResponseSession(key, id, session);
                    malformedFrames++; serviceMalformedFrames++; return;
                }
                if (id.getServiceRole() == CyphalCanId.ServiceRole.REQUEST
                        && isDuplicateServiceStart(session, tid, now)) {
                    serviceDuplicates++;
                    return;
                }
                if (limits.getMaximumFramesPerTransfer() < 2) {
                    cleanupEmptyResponseSession(key, id, session);
                    resourceLimitDrops++;
                    return;
                }
                session = getOrCreateServiceSession(key);
                if (session == null) { resourceLimitDrops++; return; }
                if (session.assemblies.containsKey(id.getPriority())) {
                    session.assemblies.remove(id.getPriority()); inFlightTransfers--;
                }
                if (inFlightTransfers + bufferedTransfers >= limits.getMaximumInFlightTransfers()) {
                    evictOldestInFlightAssembly();
                    if (inFlightTransfers + bufferedTransfers >= limits.getMaximumInFlightTransfers()) {
                        cleanupEmptyResponseSession(key, id, session);
                        resourceLimitDrops++; return;
                    }
                }
                List<CanFrame> frames = new ArrayList<CanFrame>(); frames.add(frame);
                session.assemblies.put(id.getPriority(), new ServiceAssembly(tid, now, observationOrder,
                        frame.getIdentifier(), frame.getFormat(), data.length - 1, frames));
                inFlightTransfers++;
                return;
            }
            if (session == null) { malformedFrames++; serviceMalformedFrames++; return; }
            ServiceAssembly assembly = session.assemblies.get(id.getPriority());
            if (assembly == null || assembly.transferId != tid || assembly.identifier != frame.getIdentifier()
                    || assembly.format != frame.getFormat() || toggle != ((assembly.frames.size() & 1) == 0)) {
                cleanupEmptyResponseSession(key, id, session);
                malformedFrames++; serviceMalformedFrames++; return;
            }
            if (data.length < 2 || data.length > mtu || (!end && data.length != mtu)) {
                session.assemblies.remove(id.getPriority());
                inFlightTransfers--;
                cleanupEmptyResponseSession(key, id, session);
                malformedFrames++; serviceMalformedFrames++; return;
            }
            long rawLimit = (long) limits.getMaximumTransferPayloadBytes() + 66L;
            if (assembly.frames.size() >= limits.getMaximumFramesPerTransfer()
                    || assembly.rawBytes + data.length - 1 > rawLimit) {
                session.assemblies.remove(id.getPriority()); inFlightTransfers--;
                cleanupEmptyResponseSession(key, id, session);
                resourceLimitDrops++; return;
            }
            touchServiceSession(key, session);
            assembly.frames.add(frame); assembly.rawBytes += data.length - 1;
            if (!end) return;
            session.assemblies.remove(id.getPriority()); inFlightTransfers--;
            try {
                CanTransferCodec.Transfer transfer = CanTransferCodec.decode(assembly.frames);
                byte[] payload = validateRxPayload(frame.getFormat(), transfer.getPayload());
                if (payload == null) {
                    resourceLimitDrops++; return;
                }
                processServiceTransfer(key, id, session, tid, payload,
                        assembly.firstNanos, assembly.firstOrder);
            } catch (IllegalArgumentException ex) {
                malformedFrames++; serviceMalformedFrames++;
            } finally {
                cleanupEmptyResponseSession(key, id, session);
            }
        }
    }

    private boolean isDuplicateServiceStart(ServiceRxSession session, int transferId, long timestamp) {
        if (session == null) return false;
        if (session.pending.containsKey(transferId)) return true;
        return session.lastTransferId == transferId
                && !elapsedMoreThan(timestamp, session.lastTimestamp, limits.getTransferIdTimeoutNanos());
    }

    private void cleanupEmptyResponseSession(ServiceRxKey key, CyphalCanId id, ServiceRxSession session) {
        if (id.getServiceRole() == CyphalCanId.ServiceRole.RESPONSE && session != null
                && session.lastTransferId < 0 && session.assemblies.isEmpty() && session.pending.isEmpty()) {
            serviceRxSessions.remove(key);
        }
    }

    private ServiceRxSession getOrCreateServiceSession(ServiceRxKey key) {
        ServiceRxSession value = serviceRxSessions.get(key);
        if (value != null) { serviceRxSessions.remove(key); serviceRxSessions.put(key, value); return value; }
        if (serviceRxSessions.size() >= limits.getMaximumReceiveSessions()) {
            Iterator<Map.Entry<ServiceRxKey, ServiceRxSession>> it = serviceRxSessions.entrySet().iterator();
            if (it.hasNext()) {
                ServiceRxSession evicted = it.next().getValue();
                inFlightTransfers -= evicted.assemblies.size();
                bufferedTransfers -= evicted.pending.size();
                it.remove(); evictedReceiveStates++;
            }
        }
        value = new ServiceRxSession(); serviceRxSessions.put(key, value); return value;
    }

    private void processServiceTransfer(ServiceRxKey key, CyphalCanId id, ServiceRxSession session,
                                        int tid, byte[] payload, long timestamp, long observationOrder) {
        if (id.getServiceRole() == CyphalCanId.ServiceRole.RESPONSE) {
            serviceResponsesReceived++;
            ServicePendingKey pendingKey = new ServicePendingKey(id.getSourceNodeIdOrPseudoId(), id.getServiceId(), tid);
            PendingCall pending = pendingCalls.remove(pendingKey);
            if (pending == null) { serviceUnmatchedResponses++; return; }
            ServiceTxSession txSession = serviceTxSessions.get(new ServiceTxKey(id.getSourceNodeIdOrPseudoId(), id.getServiceId()));
            if (txSession != null) {
                txSession.hasUsed = true;
                txSession.lastUsedNanos = timestamp;
            }
            final ServiceResponse response = new ServiceResponse(id.getSourceNodeIdOrPseudoId(),
                    id.getServiceId(), id.getPriority(), tid, timestamp, payload);
            serviceTasks.add(new Runnable() { @Override public void run() { pending.future.complete(response); } });
            return;
        }
        if (session == null) session = getOrCreateServiceSession(key);
        if (session == null) { resourceLimitDrops++; return; }
        if (session.pending.containsKey(tid)) { serviceDuplicates++; return; }
        ServiceTransfer transfer = new ServiceTransfer(id.getSourceNodeIdOrPseudoId(), id.getServiceId(),
                id.getPriority(), tid, timestamp, observationOrder, payload);
        boolean preceding = false;
        if (session.lastTransferId < 0) {
            for (ServiceAssembly a : session.assemblies.values()) if (observationOrderBefore(a.firstOrder, observationOrder)) preceding = true;
            for (ServiceTransfer p : session.pending.values()) if (observationOrderBefore(p.observationOrder, observationOrder)) preceding = true;
        } else {
            int candidateDistance = transferIdDistance(tid, session.lastTransferId);
            for (ServiceAssembly a : session.assemblies.values()) {
                int distance = transferIdDistance(a.transferId, session.lastTransferId);
                if (distance > 0 && distance < candidateDistance && candidateDistance < 16) preceding = true;
            }
            for (ServiceTransfer p : session.pending.values()) {
                int distance = transferIdDistance(p.transferId, session.lastTransferId);
                if (distance > 0 && distance < candidateDistance && candidateDistance < 16) preceding = true;
            }
        }
        if (preceding) {
            if (inFlightTransfers + bufferedTransfers >= limits.getMaximumInFlightTransfers()) { resourceLimitDrops++; return; }
            session.pending.put(tid, transfer); bufferedTransfers++; return;
        }
        if (session.lastTransferId >= 0 && !elapsedMoreThan(timestamp, session.lastTimestamp,
                limits.getTransferIdTimeoutNanos())) {
            int distance = transferIdDistance(tid, session.lastTransferId);
            if (distance == 0) { serviceDuplicates++; return; }
            if (distance >= 16) { serviceStaleRequests++; return; }
        }
        acceptServiceRequest(session, transfer);
    }

    private void acceptServiceRequest(ServiceRxSession session, ServiceTransfer transfer) {
        long previousTimestamp = session.lastTimestamp;
        boolean hadPrevious = session.lastTransferId >= 0;
        session.lastTransferId = transfer.transferId;
        session.lastTimestamp = hadPrevious && transfer.timestampNanos < previousTimestamp
                ? previousTimestamp : transfer.timestampNanos;
        serviceRequestsReceived++;
        serviceTasks.add(new Runnable() {
            @Override public void run() { dispatchServiceRequest(transfer); }
        });
    }

    private void releaseServiceTransfers() {
        for (ServiceRxSession session : serviceRxSessions.values()) {
            boolean released;
            do {
                released = false;
                if (session.pending.isEmpty()) break;
                ServiceTransfer candidate = null;
                if (session.lastTransferId < 0) {
                    for (ServiceTransfer value : session.pending.values())
                        if (candidate == null || observationOrderBefore(value.observationOrder, candidate.observationOrder)) candidate = value;
                } else {
                    for (ServiceTransfer value : session.pending.values()) {
                        int d = transferIdDistance(value.transferId, session.lastTransferId);
                        if (d > 0 && d < 16 && (candidate == null || d < transferIdDistance(candidate.transferId, session.lastTransferId))) candidate = value;
                    }
                }
                if (candidate == null) {
                    if (session.lastTransferId >= 0) {
                        for (Integer staleId : new ArrayList<Integer>(session.pending.keySet())) {
                            session.pending.remove(staleId);
                            bufferedTransfers--;
                            serviceStaleRequests++;
                        }
                    }
                    break;
                }
                for (ServiceAssembly a : session.assemblies.values()) {
                    if (session.lastTransferId < 0 && observationOrderBefore(a.firstOrder, candidate.observationOrder)) { candidate = null; break; }
                    if (session.lastTransferId >= 0) {
                        int d = transferIdDistance(a.transferId, session.lastTransferId);
                        if (d > 0 && d < transferIdDistance(candidate.transferId, session.lastTransferId)) { candidate = null; break; }
                    }
                }
                if (candidate != null) {
                    session.pending.remove(candidate.transferId);
                    bufferedTransfers--;
                    acceptServiceRequest(session, candidate);
                    released = true;
                }
            } while (released);
        }
    }

    private void dispatchServiceRequest(ServiceTransfer transfer) {
        ServiceHandler handler;
        synchronized (receiveLock) {
            if (closed) return;
            handler = serviceHandlers.get(transfer.serviceId);
        }
        if (handler == null) { synchronized (receiveLock) { serviceUnknownRequests++; } return; }
        byte[] response;
        try {
            response = handler.handle(new ServiceRequest(transfer.clientNodeId, transfer.serviceId,
                    transfer.priority, transfer.transferId, transfer.timestampNanos, transfer.payload));
            if (response == null) throw new IllegalArgumentException("service handler returned null response");
            if (response.length > limits.getMaximumTransferPayloadBytes())
                throw new IllegalArgumentException("service response exceeds configured payload maximum");
        } catch (Exception ex) {
            synchronized (receiveLock) { serviceHandlerExceptions++; }
            return;
        }
        CyphalCanId canId = CyphalCanId.service(transfer.priority, transfer.serviceId,
                transfer.clientNodeId, localNodeId, CyphalCanId.ServiceRole.RESPONSE);
        List<CanFrame> frames;
        try {
            if (CanTransferCodec.frameCount(format, response.length) > limits.getMaximumFramesPerTransfer()) {
                synchronized (receiveLock) { resourceLimitDrops++; }
                return;
            }
            frames = CanTransferCodec.encode(canId.toCanIdentifier(), format, response, transfer.transferId);
        } catch (IllegalArgumentException ex) { synchronized (receiveLock) { serviceHandlerExceptions++; } return; }
        try {
            synchronized (transmitLock) {
                for (CanFrame frame : frames) {
                    if (driver.send(frame) != CanSendResult.SENT) {
                        synchronized (receiveLock) { serviceSendFailures++; }
                        return;
                    }
                }
            }
        } catch (RuntimeException ex) {
            synchronized (receiveLock) { serviceSendFailures++; }
        }
    }

    private void dispatchServiceTasks(List<Runnable> tasks) {
        for (Runnable task : tasks) {
            synchronized (receiveLock) {
                if (closed) return;
                dispatchingCallbacks = true;
            }
            try { task.run(); }
            catch (RuntimeException ex) { synchronized (receiveLock) { callbackExceptions++; } }
            finally { synchronized (receiveLock) { dispatchingCallbacks = false; } }
        }
    }

    private void pruneServiceState(long now) {
        if (!serviceRxSessions.isEmpty()) {
            Iterator<Map.Entry<ServiceRxKey, ServiceRxSession>> it = serviceRxSessions.entrySet().iterator();
            while (it.hasNext()) {
                ServiceRxSession s = it.next().getValue();
                if (!s.assemblies.isEmpty()) {
                    Iterator<Map.Entry<Integer, ServiceAssembly>> assemblies = s.assemblies.entrySet().iterator();
                    while (assemblies.hasNext()) {
                        ServiceAssembly a = assemblies.next().getValue();
                        if (elapsedMoreThan(now, a.firstNanos, limits.getIncompleteTransferTimeoutNanos())) {
                            assemblies.remove(); inFlightTransfers--; timedOutTransfers++;
                        }
                    }
                }
                if (s.lastTransferId >= 0 && elapsedMoreThan(now, s.lastTimestamp, limits.getTransferIdTimeoutNanos()))
                    s.lastTransferId = -1;
                if (s.lastTransferId < 0 && s.assemblies.isEmpty() && s.pending.isEmpty()) it.remove();
            }
        }
        if (!pendingCalls.isEmpty()) {
            Iterator<Map.Entry<ServicePendingKey, PendingCall>> pending = pendingCalls.entrySet().iterator();
            while (pending.hasNext()) {
                Map.Entry<ServicePendingKey, PendingCall> e = pending.next();
                PendingCall call = e.getValue();
                if (call.armed && elapsedMoreThan(now, call.startedNanos, call.timeoutNanos)) {
                    final CompletableFuture<ServiceResponse> future = call.future;
                    pending.remove(); serviceTimedOut++;
                    serviceTasks.add(new Runnable() { @Override public void run() { future.completeExceptionally(new TimeoutException("service response timed out")); } });
                }
            }
        }
        if (!serviceTxSessions.isEmpty()) {
            pruneIdleServiceTxSessionsLocked(now);
        }
    }

    private void pruneIdleServiceTxSessionsLocked(long now) {
        Iterator<Map.Entry<ServiceTxKey, ServiceTxSession>> it = serviceTxSessions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<ServiceTxKey, ServiceTxSession> entry = it.next();
            ServiceTxSession s = entry.getValue();
            if (s.activeUses == 0 && s.hasUsed
                    && elapsedMoreThan(now, s.lastUsedNanos, limits.getTransferIdTimeoutNanos())
                    && !hasPendingCallForServiceTxKeyLocked(entry.getKey())) {
                it.remove();
            }
        }
    }

    private boolean hasPendingCallForServiceTxKeyLocked(ServiceTxKey key) {
        for (ServicePendingKey pendingKey : pendingCalls.keySet()) {
            if (pendingKey.server == key.server && pendingKey.service == key.service) {
                return true;
            }
        }
        return false;
    }

    private void pruneIdleTxSessionsLocked(long now) {
        Iterator<Map.Entry<Integer, TxSession>> it = txSessions.entrySet().iterator();
        while (it.hasNext()) {
            TxSession s = it.next().getValue();
            if (s.activeUses == 0 && s.hasUsed
                    && elapsedMoreThan(now, s.lastUsedNanos, limits.getTransferIdTimeoutNanos())) {
                it.remove();
            }
        }
    }

    private Delivery completeSingle(CanFrame frame, CyphalCanId id, int transferId, long now,
                                    long observationOrder,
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
        byte[] payload = validateRxPayload(frame.getFormat(), transfer.getPayload());
        if (payload == null) {
            resourceLimitDrops++;
            return null;
        }
        SessionKey key = new SessionKey(id.getSourceNodeIdOrPseudoId(), id.getSubjectId());
        if (session == null) session = getOrCreateSession(key);
        if (session == null) {
            resourceLimitDrops++;
            return null;
        }
        discardAssembly(session, id.getPriority());
        Delivery delivery = completeTransfer(session, transferId, now, observationOrder,
                new CyphalMessage(id.getSubjectId(), id.getSourceNodeIdOrPseudoId(),
                        id.getPriority(), transferId, now, false, payload),
                new ArrayList<Consumer<CyphalMessage>>(listeners));
        touch(key, session);
        return delivery;
    }

    private boolean isDuplicateStart(RxSession session, int transferId, long timestamp) {
        return session != null && session.lastAcceptedTransferId == transferId
                && !elapsedMoreThan(timestamp, session.lastAcceptedTimestampNanos,
                        limits.getTransferIdTimeoutNanos());
    }

    private Delivery completeTransfer(RxSession session, int transferId, long timestamp,
                                      long observationOrder,
                                      CyphalMessage message, List<Consumer<CyphalMessage>> listeners) {
        if (session.pending.containsKey(transferId)) {
            duplicateTransfers++;
            return null;
        }
        Delivery completed = new Delivery(message, listeners);
        if (session.lastAcceptedTransferId < 0) {
            if (!hasPrecedingAssembly(session, transferId, observationOrder)
                    && !hasPrecedingPending(session, transferId, observationOrder)) {
                acceptTransfer(session, transferId, timestamp);
                return completed;
            }
            if (inFlightTransfers + bufferedTransfers >= limits.getMaximumInFlightTransfers()) {
                resourceLimitDrops++;
                return null;
            }
            session.pending.put(transferId, new PendingTransfer(timestamp, observationOrder, completed));
            bufferedTransfers++;
            reorderedTransfers++;
            return null;
        }
        if (isDuplicateStart(session, transferId, timestamp)) {
            duplicateTransfers++;
            return null;
        }
        if (hasPrecedingAssembly(session, transferId, observationOrder)
                || hasPrecedingPending(session, transferId, observationOrder)) {
            if (inFlightTransfers + bufferedTransfers >= limits.getMaximumInFlightTransfers()) {
                resourceLimitDrops++;
                return null;
            }
            session.pending.put(transferId, new PendingTransfer(timestamp, observationOrder, completed));
            bufferedTransfers++;
            reorderedTransfers++;
            return null;
        }
        if (elapsedMoreThan(timestamp, session.lastAcceptedTimestampNanos,
                limits.getTransferIdTimeoutNanos())) {
            acceptTransfer(session, transferId, timestamp);
            return completed;
        }
        int distance = transferIdDistance(transferId, session.lastAcceptedTransferId);
        if (distance == 0) {
            duplicateTransfers++;
            return null;
        }
        // With a modulo-32 counter, deltas 16..31 are behind (or exactly
        // ambiguous at 16) within the forward half-range. Timeout recovery
        // below is the unambiguous way to establish a new baseline.
        if (distance >= 16) {
            staleTransfers++;
            return null;
        }
        acceptTransfer(session, transferId, timestamp);
        return completed;
    }

    private void acceptTransfer(RxSession session, int transferId, long timestamp) {
        long previousTimestamp = session.lastAcceptedTimestampNanos;
        boolean hadPrevious = session.lastAcceptedTransferId >= 0;
        session.lastAcceptedTransferId = transferId;
        session.lastAcceptedTimestampNanos = hadPrevious && timestamp < previousTimestamp
                ? previousTimestamp : timestamp;
        dispatchedTransfers++;
    }

    private boolean hasPrecedingAssembly(RxSession session, int transferId, long observationOrder) {
        if (session.lastAcceptedTransferId < 0) {
            for (Assembly assembly : session.assemblies.values()) {
                if (observationOrderBefore(assembly.firstFrameOrder, observationOrder)) return true;
            }
            return false;
        }
        int candidateDistance = transferIdDistance(transferId, session.lastAcceptedTransferId);
        for (Assembly assembly : session.assemblies.values()) {
            int distance = transferIdDistance(assembly.transferId, session.lastAcceptedTransferId);
            if (distance > 0 && distance < candidateDistance && candidateDistance < 16) return true;
        }
        return false;
    }

    private boolean hasPrecedingPending(RxSession session, int transferId, long observationOrder) {
        if (session.pending.isEmpty()) return false;
        if (session.lastAcceptedTransferId < 0) {
            for (PendingTransfer pending : session.pending.values()) {
                if (observationOrderBefore(pending.observationOrder, observationOrder)) return true;
            }
            return false;
        }
        int candidateDistance = transferIdDistance(transferId, session.lastAcceptedTransferId);
        for (Integer pendingId : session.pending.keySet()) {
            int distance = transferIdDistance(pendingId, session.lastAcceptedTransferId);
            if (distance > 0 && distance < candidateDistance && candidateDistance < 16) return true;
        }
        return false;
    }

    private void releaseUnblockedTransfers() {
        for (RxSession session : rxSessions.values()) {
            boolean released;
            do {
                released = false;
                if (session.pending.isEmpty()) break;
                Integer candidateId = nextPendingId(session);
                if (candidateId == null) {
                    for (Integer staleId : new ArrayList<Integer>(session.pending.keySet())) {
                        session.pending.remove(staleId);
                        bufferedTransfers--;
                        staleTransfers++;
                    }
                    break;
                }
                PendingTransfer candidate = session.pending.get(candidateId);
                if (hasPrecedingAssembly(session, candidateId, candidate.observationOrder)) break;
                session.pending.remove(candidateId);
                bufferedTransfers--;
                acceptTransfer(session, candidateId, candidate.timestampNanos);
                deferredDeliveries.add(candidate.delivery);
                released = true;
            } while (released);
        }
    }

    private Integer nextPendingId(RxSession session) {
        if (session.lastAcceptedTransferId < 0) {
            Integer earliestId = null;
            long earliestOrder = Long.MAX_VALUE;
            for (Map.Entry<Integer, PendingTransfer> entry : session.pending.entrySet()) {
                if (earliestId == null || observationOrderBefore(entry.getValue().observationOrder, earliestOrder)) {
                    earliestOrder = entry.getValue().observationOrder;
                    earliestId = entry.getKey();
                }
            }
            return earliestId;
        }
        int next = (session.lastAcceptedTransferId + 1) & TAIL_TRANSFER_ID;
        if (session.pending.containsKey(next)) return next;
        int selectedId = -1;
        int selectedDistance = 32;
        for (Integer candidateId : session.pending.keySet()) {
            int distance = transferIdDistance(candidateId, session.lastAcceptedTransferId);
            if (distance > 0 && distance < 16 && distance < selectedDistance) {
                selectedId = candidateId;
                selectedDistance = distance;
            }
        }
        return selectedId < 0 ? null : selectedId;
    }

    private static int transferIdDistance(int candidate, int previous) {
        return (candidate - previous) & TAIL_TRANSFER_ID;
    }

    /** Serial-number comparison, valid while retained observations span less than half the long range. */
    private static boolean observationOrderBefore(long first, long second) {
        return first != second && second - first > 0;
    }

    private RxSession getOrCreateSession(SessionKey key) {
        RxSession session = rxSessions.get(key);
        if (session != null) return session;
        if (rxSessions.size() >= limits.getMaximumReceiveSessions()) {
            Iterator<Map.Entry<SessionKey, RxSession>> iterator = rxSessions.entrySet().iterator();
            if (!iterator.hasNext()) return null;
            Map.Entry<SessionKey, RxSession> oldest = iterator.next();
            inFlightTransfers -= oldest.getValue().assemblies.size();
            bufferedTransfers -= oldest.getValue().pending.size();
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

    private void evictOldestInFlightAssembly() {
        SessionKey oldestMsgKey = null;
        RxSession oldestMsgSession = null;
        int oldestMsgPriority = -1;
        ServiceRxKey oldestSvcKey = null;
        ServiceRxSession oldestSvcSession = null;
        int oldestSvcPriority = -1;
        long oldestAge = -1;
        long oldestOrder = 0;

        for (Map.Entry<SessionKey, RxSession> entry : rxSessions.entrySet()) {
            for (Map.Entry<Integer, Assembly> slot : entry.getValue().assemblies.entrySet()) {
                long age = lastClockValue - slot.getValue().firstFrameNanos;
                long order = slot.getValue().firstFrameOrder;
                if (isOlderCandidate(age, order, oldestAge, oldestOrder,
                        oldestMsgSession != null || oldestSvcSession != null)) {
                    oldestAge = age;
                    oldestOrder = order;
                    oldestMsgKey = entry.getKey();
                    oldestMsgSession = entry.getValue();
                    oldestMsgPriority = slot.getKey();
                    oldestSvcSession = null;
                }
            }
        }
        for (Map.Entry<ServiceRxKey, ServiceRxSession> entry : serviceRxSessions.entrySet()) {
            for (Map.Entry<Integer, ServiceAssembly> slot : entry.getValue().assemblies.entrySet()) {
                long age = lastClockValue - slot.getValue().firstNanos;
                long order = slot.getValue().firstOrder;
                if (isOlderCandidate(age, order, oldestAge, oldestOrder,
                        oldestMsgSession != null || oldestSvcSession != null)) {
                    oldestAge = age;
                    oldestOrder = order;
                    oldestSvcKey = entry.getKey();
                    oldestSvcSession = entry.getValue();
                    oldestSvcPriority = slot.getKey();
                    oldestMsgSession = null;
                }
            }
        }
        if (oldestMsgSession != null) {
            discardAssembly(oldestMsgSession, oldestMsgPriority);
            touch(oldestMsgKey, oldestMsgSession);
            evictedReceiveStates++;
        } else if (oldestSvcSession != null) {
            if (oldestSvcSession.assemblies.remove(oldestSvcPriority) != null) {
                inFlightTransfers--;
            }
            if (oldestSvcKey.role == CyphalCanId.ServiceRole.RESPONSE
                    && oldestSvcSession.lastTransferId < 0
                    && oldestSvcSession.assemblies.isEmpty()
                    && oldestSvcSession.pending.isEmpty()) {
                serviceRxSessions.remove(oldestSvcKey);
            } else {
                touchServiceSession(oldestSvcKey, oldestSvcSession);
            }
            evictedReceiveStates++;
        }
    }

    private static boolean isOlderCandidate(long age, long order, long oldestAge, long oldestOrder, boolean hasOldest) {
        if (!hasOldest) return true;
        if (age != oldestAge) return age > oldestAge;
        return observationOrderBefore(order, oldestOrder);
    }

    private void touchServiceSession(ServiceRxKey key, ServiceRxSession session) {
        serviceRxSessions.remove(key);
        serviceRxSessions.put(key, session);
    }

    private void pruneExpired(long now) {
        Iterator<Map.Entry<SessionKey, RxSession>> sessions = rxSessions.entrySet().iterator();
        while (sessions.hasNext()) {
            RxSession session = sessions.next().getValue();
            if (!session.assemblies.isEmpty()) {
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
            }
            if (session.lastAcceptedTransferId >= 0
                    && elapsedMoreThan(now, session.lastAcceptedTimestampNanos,
                            limits.getTransferIdTimeoutNanos())) {
                session.lastAcceptedTransferId = -1;
            }
            if (session.assemblies.isEmpty() && session.lastAcceptedTransferId < 0
                    && session.pending.isEmpty()) {
                sessions.remove();
            }
        }
    }

    private byte[] validateRxPayload(CanFrame.Format frameFormat, byte[] decodedPayload) {
        int maxLogical = limits.getMaximumTransferPayloadBytes();
        if (decodedPayload.length <= maxLogical) {
            return decodedPayload;
        }
        int maxWire = CanTransferCodec.maximumEncodedPayloadLength(frameFormat, maxLogical);
        if (decodedPayload.length > maxWire) {
            return null;
        }
        for (int i = maxLogical; i < decodedPayload.length; i++) {
            if (decodedPayload[i] != 0) {
                return null;
            }
        }
        return Arrays.copyOf(decodedPayload, maxLogical);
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

    private void dispatchAll(Delivery singleDelivery, List<Delivery> deliveries) {
        synchronized (receiveLock) {
            if (singleDelivery != null) {
                callbackQueue.add(singleDelivery);
            } else if (deliveries != null && !deliveries.isEmpty()) {
                callbackQueue.addAll(deliveries);
            }
            if (dispatchingCallbacks) return;
            dispatchingCallbacks = true;
        }
        try {
            while (true) {
                Delivery delivery;
                synchronized (receiveLock) {
                    if (callbackQueue.isEmpty()) {
                        dispatchingCallbacks = false;
                        return;
                    }
                    delivery = callbackQueue.remove(0);
                }
                dispatch(delivery);
            }
        } finally {
            synchronized (receiveLock) { dispatchingCallbacks = false; }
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

    /** Idempotent registration handle for a service request handler. */
    public final class ServiceSubscription implements AutoCloseable {
        private final int serviceId;
        private final ServiceHandler handler;
        private boolean closed;
        private ServiceSubscription(int serviceId, ServiceHandler handler) { this.serviceId = serviceId; this.handler = handler; }
        @Override public void close() {
            synchronized (receiveLock) {
                if (!closed) {
                    closed = true;
                    if (serviceHandlers.get(serviceId) == handler) {
                        serviceHandlers.remove(serviceId);
                        Iterator<Map.Entry<ServiceRxKey, ServiceRxSession>> it = serviceRxSessions.entrySet().iterator();
                        while (it.hasNext()) {
                            Map.Entry<ServiceRxKey, ServiceRxSession> entry = it.next();
                            if (entry.getKey().service == serviceId
                                    && entry.getKey().role == CyphalCanId.ServiceRole.REQUEST) {
                                ServiceRxSession removed = entry.getValue();
                                inFlightTransfers -= removed.assemblies.size();
                                bufferedTransfers -= removed.pending.size();
                                it.remove();
                            }
                        }
                    }
                }
            }
        }
    }

    private static final class TxSession {
        private final TransferIdCounter counter = new TransferIdCounter();
        private long lastUsedNanos;
        private boolean hasUsed;
        private int activeUses;
    }

    private static final class ServiceTxKey {
        private final int server, service;
        private ServiceTxKey(int server, int service) { this.server = server; this.service = service; }
        @Override public boolean equals(Object o) { return o instanceof ServiceTxKey && server == ((ServiceTxKey)o).server && service == ((ServiceTxKey)o).service; }
        @Override public int hashCode() { return server * 521 + service; }
    }
    private static final class ServiceTxSession {
        private final TransferIdCounter counter = new TransferIdCounter();
        private long lastUsedNanos;
        private boolean hasUsed;
        private int activeUses;
    }
    private static final class ServicePendingKey {
        private final int server, service, tid;
        private ServicePendingKey(int server, int service, int tid) { this.server = server; this.service = service; this.tid = tid; }
        @Override public boolean equals(Object o) { if (!(o instanceof ServicePendingKey)) return false; ServicePendingKey k=(ServicePendingKey)o; return server==k.server&&service==k.service&&tid==k.tid; }
        @Override public int hashCode() { return (server * 521 + service) * 31 + tid; }
    }
    private static final class PendingCall {
        private final CompletableFuture<ServiceResponse> future;
        private final long timeoutNanos;
        private long startedNanos;
        private boolean armed;
        private PendingCall(CompletableFuture<ServiceResponse> future, long timeoutNanos) {
            this.future = future;
            this.timeoutNanos = timeoutNanos;
        }
    }
    private static final class ServiceRxKey {
        private final int source, service;
        private final CyphalCanId.ServiceRole role;
        private ServiceRxKey(int source, int service, CyphalCanId.ServiceRole role) { this.source=source; this.service=service; this.role=role; }
        @Override public boolean equals(Object o) { if (!(o instanceof ServiceRxKey)) return false; ServiceRxKey k=(ServiceRxKey)o; return source==k.source&&service==k.service&&role==k.role; }
        @Override public int hashCode() { return (source * 521 + service) * 31 + role.hashCode(); }
    }
    private static final class ServiceRxSession {
        private final Map<Integer, ServiceAssembly> assemblies = new LinkedHashMap<Integer, ServiceAssembly>();
        private final Map<Integer, ServiceTransfer> pending = new LinkedHashMap<Integer, ServiceTransfer>();
        private int lastTransferId = -1;
        private long lastTimestamp;
    }
    private static final class ServiceAssembly {
        private final int transferId, identifier;
        private final CanFrame.Format format;
        private final long firstNanos, firstOrder;
        private long rawBytes;
        private final List<CanFrame> frames;
        private ServiceAssembly(int tid, long nanos, long order, int identifier, CanFrame.Format format, long rawBytes, List<CanFrame> frames) {
            this.transferId=tid; this.firstNanos=nanos; this.firstOrder=order; this.identifier=identifier; this.format=format; this.rawBytes=rawBytes; this.frames=frames;
        }
    }
    private static final class ServiceTransfer {
        private final int clientNodeId, serviceId, priority, transferId;
        private final long timestampNanos, observationOrder;
        private final byte[] payload;
        private ServiceTransfer(int client, int service, int priority, int tid, long timestamp, long order, byte[] payload) {
            this.clientNodeId=client; this.serviceId=service; this.priority=priority; this.transferId=tid;
            this.timestampNanos=timestamp; this.observationOrder=order; this.payload=Arrays.copyOf(payload,payload.length);
        }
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
        private final Map<Integer, PendingTransfer> pending = new LinkedHashMap<Integer, PendingTransfer>();
        private int lastAcceptedTransferId = -1;
        private long lastAcceptedTimestampNanos;
    }

    private static final class PendingTransfer {
        private final long timestampNanos;
        private final long observationOrder;
        private final Delivery delivery;
        private PendingTransfer(long timestampNanos, long observationOrder, Delivery delivery) {
            this.timestampNanos = timestampNanos;
            this.observationOrder = observationOrder;
            this.delivery = delivery;
        }
    }

    private static final class Assembly {
        private final int canIdentifier;
        private final CanFrame.Format format;
        private final int transferId;
        private final long firstFrameNanos;
        private final long firstFrameOrder;

        private long rawBytes;
        private final List<CanFrame> frames;
        private Assembly(int canIdentifier, CanFrame.Format format, int transferId,
                         long firstFrameNanos, long firstFrameOrder, long rawBytes, List<CanFrame> frames) {
            this.canIdentifier = canIdentifier;
            this.format = format;
            this.transferId = transferId;
            this.firstFrameNanos = firstFrameNanos;
            this.firstFrameOrder = firstFrameOrder;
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
