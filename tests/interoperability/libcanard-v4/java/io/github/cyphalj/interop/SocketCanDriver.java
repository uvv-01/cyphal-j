package io.github.cyphalj.interop;

import io.github.cyphalj.transport.can.CanDriver;
import io.github.cyphalj.transport.can.CanDriverCapabilities;
import io.github.cyphalj.transport.can.CanFrame;
import io.github.cyphalj.transport.can.CanSendResult;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Test-only SocketCAN bridge adapter implementing {@link CanDriver} via a minimal native AF_CAN helper.
 * Classic CAN (MTU 8), extended 29-bit identifiers only. Not part of the production artifact.
 */
final class SocketCanDriver implements CanDriver {
    private final Path bridgeBinary;
    private final String interfaceName;
    private final CanDriverCapabilities capabilities;
    private final ArrayBlockingQueue<CanFrame> receiveQueue;
    private final Object sendLock = new Object();

    private Process process;
    private BufferedReader stdoutReader;
    private BufferedWriter stdinWriter;
    private Thread readerThread;
    private volatile boolean open;
    private volatile boolean closing;
    private volatile String pendingAck;
    private final Object ackLock = new Object();

    SocketCanDriver(Path bridgeBinary, String interfaceName, int receiveQueueCapacity) {
        this.bridgeBinary = bridgeBinary;
        this.interfaceName = interfaceName;
        this.capabilities = CanDriverCapabilities.classicCan(receiveQueueCapacity);
        this.receiveQueue = new ArrayBlockingQueue<CanFrame>(receiveQueueCapacity);
    }

    @Override
    public synchronized void open() {
        if (open) {
            throw new IllegalStateException("SocketCanDriver is already open");
        }
        closing = false;
        receiveQueue.clear();
        try {
            ProcessBuilder pb = new ProcessBuilder(bridgeBinary.toAbsolutePath().toString(), interfaceName);
            pb.redirectErrorStream(false);
            process = pb.start();
            stdoutReader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.US_ASCII));
            stdinWriter = new BufferedWriter(
                    new OutputStreamWriter(process.getOutputStream(), StandardCharsets.US_ASCII));
            String readyLine = stdoutReader.readLine();
            if (!"READY".equals(readyLine)) {
                throw new IllegalStateException("Unexpected socketcan_bridge startup line: " + readyLine);
            }
            open = true;
            readerThread = new Thread(this::readLoop, "socketcan-bridge-rx");
            readerThread.setDaemon(true);
            readerThread.start();
        } catch (IOException ex) {
            closeQuietly();
            throw new IllegalStateException("Failed to open SocketCAN bridge for " + interfaceName, ex);
        }
    }

    private void readLoop() {
        try {
            String line;
            while ((line = stdoutReader.readLine()) != null) {
                if (line.startsWith("RX ")) {
                    CanFrame frame = parseRxFrame(line);
                    if (frame != null) {
                        receiveQueue.offer(frame);
                    }
                } else if ("ACK".equals(line) || line.startsWith("ERR ")) {
                    synchronized (ackLock) {
                        pendingAck = line;
                        ackLock.notifyAll();
                    }
                } else if ("BYE".equals(line)) {
                    break;
                }
            }
        } catch (IOException ignored) {
            if (!closing) {
                open = false;
            }
        }
    }

    private static CanFrame parseRxFrame(String line) {
        int hash = line.indexOf('#', 3);
        int at = line.indexOf('@', hash + 1);
        if (hash < 0 || at < 0) {
            return null;
        }
        int identifier = Integer.parseInt(line.substring(3, hash), 16);
        String hexData = line.substring(hash + 1, at);
        long timestampNanos = Long.parseLong(line.substring(at + 1));
        byte[] data = hexToBytes(hexData);
        return new CanFrame(identifier, true, CanFrame.Format.CLASSIC, data, timestampNanos);
    }

    @Override
    public CanSendResult send(CanFrame frame) {
        if (frame == null) {
            throw new IllegalArgumentException("frame must not be null");
        }
        if (!open) {
            return CanSendResult.DRIVER_CLOSED;
        }
        if (!capabilities.supports(frame)) {
            return CanSendResult.UNSUPPORTED_FRAME;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("TX ");
        String idHex = Integer.toHexString(frame.getIdentifier());
        for (int i = idHex.length(); i < 8; i++) {
            sb.append('0');
        }
        sb.append(idHex).append('#');
        byte[] data = frame.getData();
        for (byte b : data) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        sb.append('\n');

        synchronized (sendLock) {
            if (!open) {
                return CanSendResult.DRIVER_CLOSED;
            }
            synchronized (ackLock) {
                pendingAck = null;
            }
            try {
                stdinWriter.write(sb.toString());
                stdinWriter.flush();
            } catch (IOException ex) {
                return CanSendResult.DRIVER_CLOSED;
            }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            synchronized (ackLock) {
                while (pendingAck == null) {
                    long remNanos = deadline - System.nanoTime();
                    if (remNanos <= 0L) {
                        throw new IllegalStateException("Timed out waiting for socketcan_bridge TX ACK");
                    }
                    try {
                        ackLock.wait(Math.max(1L, TimeUnit.NANOSECONDS.toMillis(remNanos)));
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Interrupted waiting for TX ACK", ex);
                    }
                }
                if (!"ACK".equals(pendingAck)) {
                    throw new IllegalStateException("SocketCAN bridge send error: " + pendingAck);
                }
            }
            return CanSendResult.SENT;
        }
    }

    @Override
    public Optional<CanFrame> poll() {
        return Optional.ofNullable(receiveQueue.poll());
    }

    @Override
    public CanDriverCapabilities getCapabilities() {
        return capabilities;
    }

    @Override
    public boolean isOpen() {
        return open;
    }

    @Override
    public synchronized void close() {
        closing = true;
        open = false;
        closeQuietly();
    }

    private void closeQuietly() {
        if (stdinWriter != null) {
            try {
                stdinWriter.write("QUIT\n");
                stdinWriter.flush();
                stdinWriter.close();
            } catch (IOException ignored) {
            }
            stdinWriter = null;
        }
        if (process != null) {
            try {
                process.waitFor(2, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            process.destroyForcibly();
            process = null;
        }
        if (stdoutReader != null) {
            try {
                stdoutReader.close();
            } catch (IOException ignored) {
            }
            stdoutReader = null;
        }
    }

    private static byte[] hexToBytes(String hex) {
        byte[] result = new byte[hex.length() / 2];
        for (int i = 0; i < result.length; i++) {
            int hi = Character.digit(hex.charAt(i * 2), 16);
            int lo = Character.digit(hex.charAt(i * 2 + 1), 16);
            result[i] = (byte) ((hi << 4) | lo);
        }
        return result;
    }
}
