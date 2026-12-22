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
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.*;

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
            Voicechat.LOGGER.info("Received secret request of {} ({})", player.getName(), packet.getCompatibilityVersion());
            clientCompatibilities.put(player.getUniqueID(), packet.getCompatibilityVersion());
            if (!isCompatible(player)) {
                Voicechat.LOGGER.warn("Connected client {} has incompatible voice chat version (server={}, client={})", player.getDisplayNameString(), Voicechat.COMPATIBILITY_VERSION, packet.getCompatibilityVersion());
                player.sendMessage(getIncompatibleMessage(packet.getCompatibilityVersion()));
            } else {
                initializePlayerConnection(player);
            }
        });
    }

    public ITextComponent getIncompatibleMessage(int clientCompatibilityVersion) {
        if (clientCompatibilityVersion <= 6) {
            return new TextComponentString(String.format(Voicechat.TRANSLATIONS.voicechatNotCompatibleMessage.get(), BuildConstants.MOD_COMPATIBLE_VERSION, CommonCompatibilityManager.INSTANCE.getModName()));
        } else {
            return new TextComponentTranslation("message.voicechat.incompatible_version",
                    new TextComponentString(BuildConstants.MOD_COMPATIBLE_VERSION).setStyle((new Style()).setColor(TextFormatting.BOLD)),
                    new TextComponentString(CommonCompatibilityManager.INSTANCE.getModName()).setStyle((new Style()).setColor(TextFormatting.BOLD)));
        }
    }

    public boolean isCompatible(EntityPlayerMP player) {
        return isCompatible(player, false);
    }

    public boolean isCompatible(EntityPlayerMP player, boolean ignoreLegacy) {
        return isCompatible(player.getUniqueID(), ignoreLegacy);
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

    public void initializePlayerConnection(EntityPlayerMP player) {
        Server server = this.server;
        if (server == null) {
            return;
        }
        ConnectionSecret connectionSecret = server.getConnectionSecrets().create(player.getUniqueID());
        if (connectionSecret == null) {
            if (Voicechat.debugMode()) {
                Voicechat.LOGGER.warn("Player {} already requested secret - ignoring", player.getName());
            } else {
                CooldownTimer.run(String.format("already_requested_secret_%s", player.getUniqueID()), () -> {
                    Voicechat.LOGGER.warn("Player {} already requested secret - ignoring", player.getName());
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
        Voicechat.LOGGER.info("Sent secret to {}", player.getName());
    }

    public void playerLoggedIn(EntityPlayerMP serverPlayer) {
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
                if (serverPlayer.mcServer.isServerStopped()) {
                    return;
                }
                if (!serverPlayer.connection.netManager.isChannelOpen()) {
                    return;
                }
                if (!isCompatible(serverPlayer)) {
                    CommonCompatibilityManager.INSTANCE.execute(serverPlayer.mcServer, () -> {
                        serverPlayer.connection.disconnect(
                                new TextComponentString(String.format(
                                        Voicechat.TRANSLATIONS.forceVoicechatKickMessage.get(),
                                        CommonCompatibilityManager.INSTANCE.getModName(),
                                        CommonCompatibilityManager.INSTANCE.getModVersion()
                                )));
                    });
                }
            }
        }, Voicechat.SERVER_CONFIG.loginTimeout.get());
    }

    public void playerLoggedOut(EntityPlayerMP player) {
        clientCompatibilities.remove(player.getUniqueID());
        rateLimiter.onPlayerLoggedOut(player);
        if (server == null) {
            return;
        }

        server.onPlayerLoggedOut(player);
        Voicechat.LOGGER.info("Disconnecting client {}", player.getName());
    }

    public void onPlayerHide(EntityPlayerMP visibilityChangedPlayer, EntityPlayerMP observingPlayer) {
        if (server == null) {
            return;
        }

        server.onPlayerHide(visibilityChangedPlayer, observingPlayer);
    }

    public void onPlayerShow(EntityPlayerMP visibilityChangedPlayer, EntityPlayerMP observingPlayer) {
        if (server == null) {
            return;
        }

        server.onPlayerShow(visibilityChangedPlayer, observingPlayer);
    }

    public void serverVoiceChatConnected(EntityPlayerMP serverPlayer) {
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

    public void playerCompatibilityCheckSucceeded(EntityPlayerMP player) {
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
