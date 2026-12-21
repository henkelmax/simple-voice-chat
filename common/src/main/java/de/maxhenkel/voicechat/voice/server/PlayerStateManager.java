package de.maxhenkel.voicechat.voice.server;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.intercompatibility.CommonCompatibilityManager;
import de.maxhenkel.voicechat.net.NetManager;
import de.maxhenkel.voicechat.net.PlayerStatePacket;
import de.maxhenkel.voicechat.net.PlayerStatesPacket;
import de.maxhenkel.voicechat.net.RemovePlayerStatePacket;
import de.maxhenkel.voicechat.permission.PermissionManager;
import de.maxhenkel.voicechat.plugins.PluginManager;
import de.maxhenkel.voicechat.voice.common.PlayerState;
import net.minecraft.entity.player.ServerPlayerEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerStateManager {

    private final ConcurrentHashMap<UUID, PlayerState> states;
    private final Map<String, PlayerHider> hiders;
    private final Map<UUID, Set<String>> forceMutingPlugins;
    private final Map<UUID, Set<String>> forceDisablingPlugins;
    private final Server voicechatServer;

    public PlayerStateManager(Server voicechatServer) {
        this.voicechatServer = voicechatServer;
        this.states = new ConcurrentHashMap<>();
        this.hiders = new ConcurrentHashMap<>();
        this.forceMutingPlugins = new ConcurrentHashMap<>();
        this.forceDisablingPlugins = new ConcurrentHashMap<>();

        CommonCompatibilityManager.INSTANCE.getNetManager().updateStateChannel.setServerListener((server, player, handler, packet) -> {
            PlayerState state;
            synchronized (this) {
                state = states.get(player.getUUID());
                if (state == null) {
                    return;
                }
                if (state.isDisabled() == packet.isDisabled() && state.isMuted() == packet.isMuted()) {
                    return;
                }
                state.setDisabled(packet.isDisabled());
                state.setMuted(packet.isMuted());
            }
            broadcastState(player, state);
            Voicechat.LOGGER.debug("Got state of {}: {}", player.getName().getString(), state);
        });
    }

    public void broadcastState(@Nullable ServerPlayerEntity stateOwner, PlayerState state) {
        PlayerStatePacket packet = new PlayerStatePacket(state);
        synchronized (this) {
            // Outdated states of players that already logged out must not be sent anymore
            if (states.get(state.getUuid()) != state) {
                return;
            }
            for (ServerPlayerEntity receiver : voicechatServer.getServer().getPlayerList().getPlayers()) {
                if (stateOwner != null && !canSee(receiver, stateOwner)) {
                    continue;
                }
                NetManager.sendToClient(receiver, packet);
            }
        }
        PluginManager.instance().onPlayerStateChanged(state);
    }

    private synchronized void broadcastRemoveState(ServerPlayerEntity stateOwner) {
        RemovePlayerStatePacket packet = new RemovePlayerStatePacket(stateOwner.getUUID());
        for (ServerPlayerEntity receiver : voicechatServer.getServer().getPlayerList().getPlayers()) {
            if (!canSee(receiver, stateOwner)) {
                continue;
            }
            NetManager.sendToClient(receiver, packet);
        }
    }

    public synchronized void onPlayerCompatibilityCheckSucceeded(ServerPlayerEntity player) {
        List<PlayerState> stateList = new ArrayList<>(states.size());
        for (PlayerState state : states.values()) {
            ServerPlayerEntity otherPlayer = voicechatServer.getServer().getPlayerList().getPlayer(state.getUuid());
            if (otherPlayer == null) {
                continue;
            }
            if (!canSee(player, otherPlayer)) {
                continue;
            }
            stateList.add(state);
        }
        PlayerStatesPacket packet = new PlayerStatesPacket(stateList);
        NetManager.sendToClient(player, packet);
        Voicechat.LOGGER.debug("Sending initial states to {}", player.getName().getString());
    }

    public void onPlayerLoggedIn(ServerPlayerEntity player) {
        PluginManager.instance().onInitializePlayerState(player);
        PlayerState state = defaultDisconnectedState(player);
        synchronized (this) {
            states.put(player.getUUID(), state);
            updateForcedState(player, state);
        }
        broadcastState(player, state);
        Voicechat.LOGGER.debug("Setting default state of {}: {}", player.getName().getString(), state);
    }

    public void onPlayerLoggedOut(ServerPlayerEntity player) {
        synchronized (this) {
            states.remove(player.getUUID());
            broadcastRemoveState(player);
            for (PlayerHider hider : hiders.values()) {
                hider.removeHides(player.getUUID());
            }
            forceMutingPlugins.remove(player.getUUID());
            forceDisablingPlugins.remove(player.getUUID());
        }
        // Send the default disconnected state to the API when disconnecting
        PluginManager.instance().onPlayerStateChanged(defaultDisconnectedState(player));
        Voicechat.LOGGER.debug("Removing state of {}", player.getName().getString());
    }

    public synchronized void onPlayerHide(ServerPlayerEntity visibilityChangedPlayer, ServerPlayerEntity observingPlayer) {
        RemovePlayerStatePacket packet = new RemovePlayerStatePacket(visibilityChangedPlayer.getUUID());
        NetManager.sendToClient(observingPlayer, packet);
        Voicechat.LOGGER.debug("Removing state of {} for {}", visibilityChangedPlayer.getName().getString(), observingPlayer.getName().getString());
    }

    public synchronized void onPlayerShow(ServerPlayerEntity visibilityChangedPlayer, ServerPlayerEntity observingPlayer) {
        if (isHiddenByPlugin(visibilityChangedPlayer.getUUID(), observingPlayer.getUUID())) {
            return;
        }
        PlayerState state = states.get(visibilityChangedPlayer.getUUID());
        if (state == null) {
            state = defaultDisconnectedState(visibilityChangedPlayer);
        }
        PlayerStatePacket packet = new PlayerStatePacket(state);
        NetManager.sendToClient(observingPlayer, packet);
        Voicechat.LOGGER.debug("Sending state of {} to {}", visibilityChangedPlayer.getName().getString(), observingPlayer.getName().getString());
    }

    public void onPlayerVoicechatDisconnect(UUID uuid) {
        PlayerState state;
        synchronized (this) {
            state = states.get(uuid);
            if (state == null) {
                return;
            }
            state.setDisconnected(true);
        }

        @Nullable ServerPlayerEntity player = voicechatServer.getServer().getPlayerList().getPlayer(uuid);

        broadcastState(player, state);
        Voicechat.LOGGER.debug("Set state of {} to disconnected: {}", uuid, state);
    }

    public void onPlayerVoicechatConnect(ServerPlayerEntity player) {
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUUID());
            if (state == null) {
                return;
            }
            state.setDisconnected(false);
        }
        broadcastState(player, state);
        Voicechat.LOGGER.debug("Set state of {} to connected: {}", player.getName().getString(), state);
    }

    public void evaluateForcedState(ServerPlayerEntity player) {
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUUID());
            // There is no state yet while the player is joining, it gets the forced state when it's created
            if (state == null || !updateForcedState(player, state)) {
                return;
            }
        }
        broadcastState(player, state);
    }

    public void setForceMuted(VoicechatPlugin plugin, UUID playerUuid, boolean forceMuted) {
        setForced(forceMutingPlugins, plugin, playerUuid, forceMuted);
    }

    public void setForceDisabled(VoicechatPlugin plugin, UUID playerUuid, boolean forceDisabled) {
        setForced(forceDisablingPlugins, plugin, playerUuid, forceDisabled);
    }

    private void setForced(Map<UUID, Set<String>> forcingPlugins, VoicechatPlugin plugin, UUID playerUuid, boolean forced) {
        ServerPlayerEntity player = voicechatServer.getServer().getPlayerList().getPlayer(playerUuid);
        if (player == null) {
            return;
        }
        Set<String> plugins = forcingPlugins.computeIfAbsent(playerUuid, uuid -> ConcurrentHashMap.newKeySet());
        if (forced) {
            plugins.add(plugin.getPluginId());
        } else {
            plugins.remove(plugin.getPluginId());
        }
        evaluateForcedState(player);
    }

    /**
     * @return if the forced state changed
     */
    private boolean updateForcedState(ServerPlayerEntity player, PlayerState state) {
        boolean forceMuted = !PermissionManager.INSTANCE.SPEAK_PERMISSION.hasPermission(player) || isForced(forceMutingPlugins, player.getUUID());
        boolean forceDisabled = !PermissionManager.INSTANCE.LISTEN_PERMISSION.hasPermission(player) || isForced(forceDisablingPlugins, player.getUUID());
        if (state.isForceMuted() == forceMuted && state.isForceDisabled() == forceDisabled) {
            return false;
        }
        state.setForceMuted(forceMuted);
        state.setForceDisabled(forceDisabled);
        Voicechat.LOGGER.debug("Updated forced state of {}: {}", state.getName(), state);
        return true;
    }

    private static boolean isForced(Map<UUID, Set<String>> forcingPlugins, UUID playerUuid) {
        Set<String> plugins = forcingPlugins.get(playerUuid);
        return plugins != null && !plugins.isEmpty();
    }

    public boolean isForceMuted(@Nullable VoicechatPlugin plugin, UUID playerUuid) {
        if (plugin == null) {
            PlayerState state = states.get(playerUuid);
            return state != null && state.isForceMuted();
        }
        return isForcedBy(forceMutingPlugins, plugin, playerUuid);
    }

    public boolean isForceDisabled(@Nullable VoicechatPlugin plugin, UUID playerUuid) {
        if (plugin == null) {
            PlayerState state = states.get(playerUuid);
            return state != null && state.isForceDisabled();
        }
        return isForcedBy(forceDisablingPlugins, plugin, playerUuid);
    }

    private static boolean isForcedBy(Map<UUID, Set<String>> forcingPlugins, VoicechatPlugin plugin, UUID playerUuid) {
        Set<String> plugins = forcingPlugins.get(playerUuid);
        return plugins != null && plugins.contains(plugin.getPluginId());
    }

    public synchronized void setHidden(VoicechatPlugin plugin, UUID playerUuid, @Nullable UUID observerUuid, boolean hidden) {
        if (!isOnline(playerUuid) || (observerUuid != null && !isOnline(observerUuid))) {
            return;
        }
        PlayerHider hider = hiders.computeIfAbsent(plugin.getPluginId(), pluginId -> new PlayerHider());
        if (hidden) {
            hider.hide(playerUuid, observerUuid);
        } else {
            hider.show(playerUuid, observerUuid);
        }
        syncVisibility(playerUuid, observerUuid);
    }

    public boolean isHidden(@Nullable VoicechatPlugin plugin, UUID playerUuid, @Nullable UUID observerUuid) {
        ServerPlayerEntity player = voicechatServer.getServer().getPlayerList().getPlayer(playerUuid);
        if (player == null) {
            return false;
        }
        if (observerUuid == null) {
            return isHiddenFromEveryone(plugin, player);
        }
        ServerPlayerEntity observer = voicechatServer.getServer().getPlayerList().getPlayer(observerUuid);
        if (observer == null || playerUuid.equals(observerUuid)) {
            return false;
        }
        if (plugin == null) {
            return !canSee(observer, player);
        }
        PlayerHider hider = hiders.get(plugin.getPluginId());
        return hider != null && hider.hides(playerUuid, observerUuid);
    }

    private boolean isHiddenFromEveryone(@Nullable VoicechatPlugin plugin, ServerPlayerEntity player) {
        if (plugin != null) {
            PlayerHider hider = hiders.get(plugin.getPluginId());
            return hider != null && hider.hidesFromEveryone(player.getUUID());
        }
        for (PlayerHider hider : hiders.values()) {
            if (hider.hidesFromEveryone(player.getUUID())) {
                return true;
            }
        }
        boolean anyOtherPlayer = false;
        for (ServerPlayerEntity observer : voicechatServer.getServer().getPlayerList().getPlayers()) {
            if (observer.getUUID().equals(player.getUUID())) {
                continue;
            }
            if (canSee(observer, player)) {
                return false;
            }
            anyOtherPlayer = true;
        }
        return anyOtherPlayer;
    }

    private boolean isHiddenByPlugin(UUID playerUuid, UUID observerUuid) {
        for (PlayerHider hider : hiders.values()) {
            if (hider.hides(playerUuid, observerUuid)) {
                return true;
            }
        }
        return false;
    }

    private boolean isOnline(UUID playerUuid) {
        return voicechatServer.getServer().getPlayerList().getPlayer(playerUuid) != null;
    }

    private void syncVisibility(UUID playerUuid, @Nullable UUID observerUuid) {
        ServerPlayerEntity player = voicechatServer.getServer().getPlayerList().getPlayer(playerUuid);
        if (player == null) {
            return;
        }
        if (observerUuid == null) {
            for (ServerPlayerEntity observer : voicechatServer.getServer().getPlayerList().getPlayers()) {
                syncVisibility(player, observer);
            }
            return;
        }
        ServerPlayerEntity observer = voicechatServer.getServer().getPlayerList().getPlayer(observerUuid);
        if (observer != null) {
            syncVisibility(player, observer);
        }
    }

    private void syncVisibility(ServerPlayerEntity player, ServerPlayerEntity observer) {
        // Observers that can't see the player on the platform don't have the state, they either never received it or it was removed when the platform hid the player
        if (!CommonCompatibilityManager.INSTANCE.canSee(observer, player)) {
            return;
        }
        PlayerState state = states.get(player.getUUID());
        if (state == null) {
            return;
        }
        if (canSee(observer, player)) {
            NetManager.sendToClient(observer, new PlayerStatePacket(state));
        } else {
            NetManager.sendToClient(observer, new RemovePlayerStatePacket(player.getUUID()));
        }
    }

    public boolean canSee(ServerPlayerEntity observer, ServerPlayerEntity player) {
        if (observer.getUUID().equals(player.getUUID())) {
            return true;
        }
        return CommonCompatibilityManager.INSTANCE.canSee(observer, player) && !isHiddenByPlugin(player.getUUID(), observer.getUUID());
    }

    @Nullable
    public PlayerState getState(UUID playerUUID) {
        return states.get(playerUUID);
    }

    public static PlayerState defaultDisconnectedState(ServerPlayerEntity player) {
        return new PlayerState(player.getUUID(), player.getGameProfile().getName(), false, false, true);
    }

    public void setGroup(ServerPlayerEntity player, @Nullable UUID group) {
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUUID());
            if (state == null) {
                return;
            }
            state.setGroup(group);
        }
        broadcastState(player, state);
        Voicechat.LOGGER.debug("Setting group of {}: {}", player.getName().getString(), state);
    }

    public Collection<PlayerState> getStates() {
        return states.values();
    }

}
