package de.maxhenkel.voicechat.voice.server;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.voice.common.PingPacket;
import de.maxhenkel.voicechat.voice.common.Utils;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PingManager {

    private static final int PING_COUNT = 100;
    // Every 50 ms instead of 20 ms since this would cause the player to hit the rate limit
    private static final long PING_INTERVAL = 50L;
    private static final long REPLY_TIMEOUT = 1000L;
    public static final long MAX_TEST_SECONDS = (long) Math.ceil((PING_COUNT * PING_INTERVAL + REPLY_TIMEOUT) / 1000D);

    private final Map<UUID, PingTest> tests;
    private final Server server;

    public PingManager(Server server) {
        this.server = server;
        tests = new ConcurrentHashMap<>();
    }

    /**
     * @return if the test has started. <code>false</code> means the player already has a test running
     */
    public boolean startTest(ClientConnection connection, PingListener listener) {
        return tests.putIfAbsent(connection.getPlayerUUID(), new PingTest(connection, listener)) == null;
    }

    public void onPongPacket(UUID playerUuid, PingPacket packet) {
        PingTest test = tests.get(playerUuid);
        if (test != null) {
            test.onPong(packet.getId());
        }
    }

    public void tick() {
        tests.values().forEach(PingTest::tick);
    }

    private class PingTest {
        private final ClientConnection connection;
        private final PingListener listener;
        private final Map<UUID, Long> pendingPings;
        private long lastPingTime;
        private int sent;
        private int received;
        private long totalPing;

        public PingTest(ClientConnection connection, PingListener listener) {
            this.connection = connection;
            this.listener = listener;
            this.pendingPings = new HashMap<>();
            this.lastPingTime = Utils.getMilliseconds();
        }

        public void tick() {
            if (server.getConnection(connection.getPlayerUUID()) != connection) {
                tests.remove(connection.getPlayerUUID());
                listener.onDisconnect();
                return;
            }
            long timeSinceLastPing = Utils.getMilliseconds() - lastPingTime;
            if (sent < PING_COUNT) {
                if (timeSinceLastPing >= PING_INTERVAL) {
                    try {
                        sendPing();
                    } catch (Exception e) {
                        tests.remove(connection.getPlayerUUID());
                        listener.onError(e);
                    }
                }
                return;
            }
            if (!pendingPings.isEmpty() && timeSinceLastPing < REPLY_TIMEOUT) {
                return;
            }
            tests.remove(connection.getPlayerUUID());
            listener.onFinish(received, sent, received == 0 ? 0L : totalPing / received);
        }

        private void sendPing() throws Exception {
            UUID id = UUID.randomUUID();
            lastPingTime = Utils.getMilliseconds();
            pendingPings.put(id, lastPingTime);
            sent++;
            server.sendPacketRaw(new PingPacket(id, lastPingTime), connection);
            Voicechat.LOGGER.debug("Sent ping {}", id);
        }

        private void onPong(UUID id) {
            Long sentTime = pendingPings.remove(id);
            if (sentTime == null) {
                return;
            }
            received++;
            totalPing += Utils.getMilliseconds() - sentTime;
            Voicechat.LOGGER.debug("Received pong {}", id);
        }
    }

    public interface PingListener {

        void onFinish(int received, int sent, long averagePingMilliseconds);

        void onDisconnect();

        void onError(Throwable t);
    }

}