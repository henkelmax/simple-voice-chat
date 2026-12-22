package de.maxhenkel.voicechat.voice.server;

import de.maxhenkel.voicechat.BuildConstants;
import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.debug.CooldownTimer;
import de.maxhenkel.voicechat.intercompatibility.CommonCompatibilityManager;
import de.maxhenkel.voicechat.intercompatibility.CrossSideManager;
import de.maxhenkel.voicechat.legacy.LegacyCompatibility;
import de.maxhenkel.voicechat.net.NetManager;
import de.maxhenkel.voicechat.net.PacketRateLimiter;
import de.maxhenkel.voicechat.net.SecretPacket;
import de.maxhenkel.voicechat.plugins.PluginManager;
import de.maxhenkel.voicechat.voice.common.Secret;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.TranslationTextComponent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ServerVoiceEvents {

    private final Map<UUID, Integer> clientCompatibilities;
    private final PacketRateLimiter rateLimiter;
    private Server server;

    public ServerVoiceEvents() {
        clientCompatibilities = new ConcurrentHashMap<>();
        rateLimiter = new PacketRateLimiter(Voicechat.SERVER_CONFIG.tcpRateLimit.get());
        CommonCompatibilityManager.INSTANCE.onServerStarting(this::serverStarting);
        CommonCompatibilityManager.INSTANCE.onPlayerLoggedIn(this::playerLoggedIn);
        CommonCompatibilityManager.INSTANCE.onPlayerLoggedOut(this::playerLoggedOut);
        CommonCompatibilityManager.INSTANCE.onPlayerHide(this::onPlayerHide);
        CommonCompatibilityManager.INSTANCE.onPlayerShow(this::onPlayerShow);
        CommonCompatibilityManager.INSTANCE.onServerStopping(this::serverStopping);

        CommonCompatibilityManager.INSTANCE.onServerVoiceChatConnected(this::serverVoiceChatConnected);
        CommonCompatibilityManager.INSTANCE.onServerVoiceChatDisconnected(this::serverVoiceChatDisconnected);
        CommonCompatibilityManager.INSTANCE.onPlayerCompatibilityCheckSucceeded(this::playerCompatibilityCheckSucceeded);

        CommonCompatibilityManager.INSTANCE.getNetManager().requestSecretChannel.setServerListener((server, player, handler, packet) -> {
            Voicechat.LOGGER.info("Received secret request of {} ({})", player.getName().getString(), packet.getCompatibilityVersion());
            clientCompatibilities.put(player.getUUID(), packet.getCompatibilityVersion());
            if (!isCompatible(player)) {
                Voicechat.LOGGER.warn("Connected client {} has incompatible voice chat version (server={}, client={})", player.getName().getString(), Voicechat.COMPATIBILITY_VERSION, packet.getCompatibilityVersion());
                player.sendMessage(getIncompatibleMessage(packet.getCompatibilityVersion()), Util.NIL_UUID);
            } else {
                initializePlayerConnection(player);
            }
        });
    }

    public ITextComponent getIncompatibleMessage(int clientCompatibilityVersion) {
        if (clientCompatibilityVersion <= 6) {
            return new StringTextComponent(String.format(Voicechat.TRANSLATIONS.voicechatNotCompatibleMessage.get(), BuildConstants.MOD_COMPATIBLE_VERSION, CommonCompatibilityManager.INSTANCE.getModName()));
        } else {
            return new TranslationTextComponent("message.voicechat.incompatible_version",
                    new StringTextComponent(BuildConstants.MOD_COMPATIBLE_VERSION).withStyle(TextFormatting.BOLD),
                    new StringTextComponent(CommonCompatibilityManager.INSTANCE.getModName()).withStyle(TextFormatting.BOLD));
        }
    }

    public boolean isCompatible(ServerPlayerEntity player) {
        return isCompatible(player, false);
    }

    public boolean isCompatible(ServerPlayerEntity player, boolean ignoreLegacy) {
        return isCompatible(player.getUUID(), ignoreLegacy);
    }

    public boolean isCompatible(UUID playerUuid) {
        return isCompatible(playerUuid, false);
    }

    public boolean isCompatible(UUID playerUuid, boolean ignoreLegacy) {
        int compatibilityVersion = getCompatibilityVersion(playerUuid);
        if (compatibilityVersion == Voicechat.COMPATIBILITY_VERSION) {
            return true;
        }
        if (ignoreLegacy) {
            return false;
        }
        return LegacyCompatibility.isSupported(compatibilityVersion);
    }

    /**
     * @param playerUuid the player UUID
     * @return the compatibility version or -1 if not determined yet
     */
    public int getCompatibilityVersion(UUID playerUuid) {
        return clientCompatibilities.getOrDefault(playerUuid, -1);
    }

    public void serverStarting(MinecraftServer mcServer) {
        if (server != null) {
            server.close();
            server = null;
        }

        if (!CrossSideManager.get().shouldRunVoiceChatServer(mcServer)) {
            Voicechat.LOGGER.info("Disabling voice chat in singleplayer");
            return;
        }

        try {
            server = new Server(mcServer);
            server.start();
            PluginManager.instance().onServerStarted();
        } catch (Exception e) {
            Voicechat.LOGGER.error("Failed to start voice chat server", e);
        }
    }

    public void initializePlayerConnection(ServerPlayerEntity player) {
        Server server = this.server;
        if (server == null) {
            return;
        }
        ConnectionSecret connectionSecret = server.getConnectionSecrets().create(player.getUUID());
        if (connectionSecret == null) {
            if (Voicechat.debugMode()) {
                Voicechat.LOGGER.warn("Player {} already requested secret - ignoring", player.getName().getString());
            } else {
                CooldownTimer.run(String.format("already_requested_secret_%s", player.getUUID()), () -> {
                    Voicechat.LOGGER.warn("Player {} already requested secret - ignoring", player.getName().getString());
                });
            }
            return;
        }

        CommonCompatibilityManager.INSTANCE.emitPlayerCompatibilityCheckSucceeded(player);

        boolean dedicated = CommonCompatibilityManager.INSTANCE.isDedicatedServer();
        String configuredVoiceHost = dedicated ? Voicechat.SERVER_CONFIG.voiceHost.get() : "";
        String voiceHost = PluginManager.instance().getVoiceHost(player, configuredVoiceHost);
        if (!dedicated && !voiceHost.isEmpty()) {
            Voicechat.LOGGER.warn("A plugin modified voice_host on a non-dedicated server - Ignore this message if this is intended");
        }

        NetManager.sendToClient(player, new SecretPacket(player, connectionSecret.getSecret(), connectionSecret.getConnectionId(), server.getPort(), Voicechat.SERVER_CONFIG, voiceHost));
        Voicechat.LOGGER.info("Sent secret to {}", player.getName().getString());
    }

    public void playerLoggedIn(ServerPlayerEntity serverPlayer) {
        if (server != null) {
            server.onPlayerLoggedIn(serverPlayer);
        }
        if (!Voicechat.SERVER_CONFIG.forceVoiceChat.get()) {
            return;
        }

        Timer timer = new Timer(serverPlayer.getGameProfile().getName() + "%s-login-timer", true);
        timer.schedule(new TimerTask() {
            @Override
            public void run() {
                timer.cancel();
                timer.purge();
                if (!serverPlayer.server.isRunning()) {
                    return;
                }
                if (!serverPlayer.connection.connection.isConnected()) {
                    return;
                }
                if (!isCompatible(serverPlayer)) {
                    CommonCompatibilityManager.INSTANCE.execute(serverPlayer.server, () -> {
                        serverPlayer.connection.disconnect(
                                new StringTextComponent(String.format(
                                        Voicechat.TRANSLATIONS.forceVoicechatKickMessage.get(),
                                        CommonCompatibilityManager.INSTANCE.getModName(),
                                        CommonCompatibilityManager.INSTANCE.getModVersion()
                                )));
                    });
                }
            }
        }, Voicechat.SERVER_CONFIG.loginTimeout.get());
    }

    public void playerLoggedOut(ServerPlayerEntity player) {
        clientCompatibilities.remove(player.getUUID());
        rateLimiter.onPlayerLoggedOut(player);
        if (server == null) {
            return;
        }

        server.onPlayerLoggedOut(player);
        Voicechat.LOGGER.info("Disconnecting client {}", player.getName().getString());
    }

    public void onPlayerHide(ServerPlayerEntity visibilityChangedPlayer, ServerPlayerEntity observingPlayer) {
        if (server == null) {
            return;
        }

        server.onPlayerHide(visibilityChangedPlayer, observingPlayer);
    }

    public void onPlayerShow(ServerPlayerEntity visibilityChangedPlayer, ServerPlayerEntity observingPlayer) {
        if (server == null) {
            return;
        }

        server.onPlayerShow(visibilityChangedPlayer, observingPlayer);
    }

    public void serverVoiceChatConnected(ServerPlayerEntity serverPlayer) {
        Server server = this.server;
        if (server == null) {
            return;
        }

        server.onPlayerVoicechatConnect(serverPlayer);
    }

    public void serverVoiceChatDisconnected(UUID uuid) {
        Server server = this.server;
        if (server == null) {
            return;
        }

        server.onPlayerVoicechatDisconnect(uuid);
    }

    public void playerCompatibilityCheckSucceeded(ServerPlayerEntity player) {
        Server server = this.server;
        if (server == null) {
            return;
        }

        server.onPlayerCompatibilityCheckSucceeded(player);
    }

    public PacketRateLimiter getRateLimiter() {
        return rateLimiter;
    }

    @Nullable
    public Server getServer() {
        return server;
    }

    public void serverStopping(MinecraftServer mcServer) {
        if (server != null) {
            server.close();
            server = null;
        }
    }

}
