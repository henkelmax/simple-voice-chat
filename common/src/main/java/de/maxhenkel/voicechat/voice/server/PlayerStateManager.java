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
import de.maxhenkel.voicechat.plugins.impl.audiosender.AudioSenderImpl;
import de.maxhenkel.voicechat.voice.common.PlayerState;
import net.minecraft.entity.player.EntityPlayerMP;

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
    private final Map<String, Set<UUID>> forceMutedPlayers;
    private final Map<String, Set<UUID>> forceDisabledPlayers;
    private final Server voicechatServer;

    public PlayerStateManager(Server voicechatServer) {
        this.voicechatServer = voicechatServer;
        this.states = new ConcurrentHashMap<>();
        this.hiders = new ConcurrentHashMap<>();
        this.forceMutedPlayers = new ConcurrentHashMap<>();
        this.forceDisabledPlayers = new ConcurrentHashMap<>();

        CommonCompatibilityManager.INSTANCE.getNetManager().updateStateChannel.setServerListener((server, player, handler, packet) -> {
            PlayerState state;
            synchronized (this) {
                state = states.get(player.getUniqueID());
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
            Voicechat.LOGGER.debug("Got state of {}: {}", player.getName(), state);
        });
    }

    public void broadcastState(@Nullable EntityPlayerMP stateOwner, PlayerState state) {
        PlayerStatePacket packet = new PlayerStatePacket(state);
        synchronized (this) {
            // Outdated states of players that already logged out must not be sent anymore
            if (states.get(state.getUuid()) != state) {
                return;
            }
            for (EntityPlayerMP receiver : voicechatServer.getServer().getPlayerList().getPlayers()) {
                if (stateOwner != null && !canSee(receiver, stateOwner)) {
                    continue;
                }
                NetManager.sendToClient(receiver, packet);
            }
        }
        PluginManager.instance().onPlayerStateChanged(state);
    }

    private synchronized void broadcastRemoveState(EntityPlayerMP stateOwner) {
        RemovePlayerStatePacket packet = new RemovePlayerStatePacket(stateOwner.getUniqueID());
        for (EntityPlayerMP receiver : voicechatServer.getServer().getPlayerList().getPlayers()) {
            if (!canSee(receiver, stateOwner)) {
                continue;
            }
            NetManager.sendToClient(receiver, packet);
        }
    }

    public synchronized void onPlayerCompatibilityCheckSucceeded(EntityPlayerMP player) {
        List<PlayerState> stateList = new ArrayList<>(states.size());
        for (PlayerState state : states.values()) {
            EntityPlayerMP otherPlayer = voicechatServer.getServer().getPlayerList().getPlayerByUUID(state.getUuid());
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
        Voicechat.LOGGER.debug("Sending initial states to {}", player.getName());
    }

    public void onPlayerLoggedIn(EntityPlayerMP player) {
        PluginManager.instance().onInitializePlayerState(player);
        PlayerState state = defaultDisconnectedState(player);
        synchronized (this) {
            states.put(player.getUniqueID(), state);
            updateForcedState(state);
        }
        broadcastState(player, state);
        Voicechat.LOGGER.debug("Setting default state of {}: {}", player.getName(), state);
        if (AudioSenderImpl.getRegisteredPlayers().contains(player.getUniqueID())) {
            evaluateForcedState(player);
        }
    }

    public void onPlayerLoggedOut(EntityPlayerMP player) {
        synchronized (this) {
            states.remove(player.getUniqueID());
            broadcastRemoveState(player);
            for (PlayerHider hider : hiders.values()) {
                hider.removeHides(player.getUniqueID());
            }
            for (Set<UUID> players : forceMutedPlayers.values()) {
                players.remove(player.getUniqueID());
            }
            for (Set<UUID> players : forceDisabledPlayers.values()) {
                players.remove(player.getUniqueID());
            }
        }
        // Send the default disconnected state to the API when disconnecting
        PluginManager.instance().onPlayerStateChanged(defaultDisconnectedState(player));
        Voicechat.LOGGER.debug("Removing state of {}", player.getGameProfile().getName());
    }

    public synchronized void onPlayerHide(EntityPlayerMP visibilityChangedPlayer, EntityPlayerMP observingPlayer) {
        RemovePlayerStatePacket packet = new RemovePlayerStatePacket(visibilityChangedPlayer.getUniqueID());
        NetManager.sendToClient(observingPlayer, packet);
        Voicechat.LOGGER.debug("Removing state of {} for {}", visibilityChangedPlayer.getGameProfile().getName(), observingPlayer.getGameProfile().getName());
    }

    public synchronized void onPlayerShow(EntityPlayerMP visibilityChangedPlayer, EntityPlayerMP observingPlayer) {
        if (isHidden(visibilityChangedPlayer.getUniqueID(), observingPlayer.getUniqueID())) {
            return;
        }
        PlayerState state = states.get(visibilityChangedPlayer.getUniqueID());
        if (state == null) {
            state = defaultDisconnectedState(visibilityChangedPlayer);
        }
        PlayerStatePacket packet = new PlayerStatePacket(state);
        NetManager.sendToClient(observingPlayer, packet);
        Voicechat.LOGGER.debug("Sending state of {} to {}", visibilityChangedPlayer.getGameProfile().getName(), observingPlayer.getGameProfile().getName());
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

        @Nullable EntityPlayerMP player = voicechatServer.getServer().getPlayerList().getPlayerByUUID(uuid);

        broadcastState(player, state);
        Voicechat.LOGGER.debug("Set state of {} to disconnected: {}", uuid, state);
    }

    public void onPlayerVoicechatConnect(EntityPlayerMP player) {
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUniqueID());
            if (state == null) {
                return;
            }
            state.setDisconnected(false);
        }
        broadcastState(player, state);
        Voicechat.LOGGER.debug("Set state of {} to connected: {}", player.getName(), state);
    }

    public void evaluateForcedState(EntityPlayerMP player) {
        synchronized (this) {
            PlayerState state = states.get(player.getUniqueID());
            if (state == null) {
                return;
            }
            state.setSpeakPermission(PermissionManager.INSTANCE.SPEAK_PERMISSION.hasPermission(player));
            state.setListenPermission(PermissionManager.INSTANCE.LISTEN_PERMISSION.hasPermission(player));
        }
        applyForcedState(player);
    }

    public void setForceMuted(VoicechatPlugin plugin, UUID playerUuid, boolean forceMuted) {
        EntityPlayerMP player = voicechatServer.getServer().getPlayerList().getPlayerByUUID(playerUuid);
        if (player == null) {
            return;
        }
        Set<UUID> players = forceMutedPlayers.computeIfAbsent(plugin.getPluginId(), pluginId -> ConcurrentHashMap.newKeySet());
        if (forceMuted) {
            players.add(playerUuid);
        } else {
            players.remove(playerUuid);
        }
        applyForcedState(player);
    }

    public void setForceDisabled(VoicechatPlugin plugin, UUID playerUuid, boolean forceDisabled) {
        EntityPlayerMP player = voicechatServer.getServer().getPlayerList().getPlayerByUUID(playerUuid);
        if (player == null) {
            return;
        }
        Set<UUID> players = forceDisabledPlayers.computeIfAbsent(plugin.getPluginId(), pluginId -> ConcurrentHashMap.newKeySet());
        if (forceDisabled) {
            players.add(playerUuid);
        } else {
            players.remove(playerUuid);
        }
        applyForcedState(player);
    }

    private void applyForcedState(EntityPlayerMP player) {
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUniqueID());
            // There is no state yet while the player is joining, it gets the forced state when it's created
            if (state == null || !updateForcedState(state)) {
                return;
            }
        }
        broadcastState(player, state);
    }

    /**
     * @return if the forced state changed
     */
    private boolean updateForcedState(PlayerState state) {
        boolean forceMuted = !state.hasSpeakPermission() || isForced(forceMutedPlayers, state.getUuid());
        boolean forceDisabled = !state.hasListenPermission() || isForced(forceDisabledPlayers, state.getUuid());
        if (state.isForceMuted() == forceMuted && state.isForceDisabled() == forceDisabled) {
            return false;
        }
        state.setForceMuted(forceMuted);
        state.setForceDisabled(forceDisabled);
        Voicechat.LOGGER.debug("Updated forced state of {}: {}", state.getName(), state);
        return true;
    }

    private static boolean isForced(Map<String, Set<UUID>> forcedPlayers, UUID playerUuid) {
        for (Set<UUID> players : forcedPlayers.values()) {
            if (players.contains(playerUuid)) {
                return true;
            }
        }
        return false;
    }

    public synchronized void hidePlayer(VoicechatPlugin plugin, UUID playerUuid, @Nullable UUID observerUuid) {
        if (!isOnline(playerUuid) || (observerUuid != null && !isOnline(observerUuid))) {
            return;
        }
        hiders.computeIfAbsent(plugin.getPluginId(), pluginId -> new PlayerHider()).hide(playerUuid, observerUuid);
        syncVisibility(playerUuid, observerUuid);
    }

    public synchronized void showPlayer(VoicechatPlugin plugin, UUID playerUuid, @Nullable UUID observerUuid) {
        PlayerHider hider = hiders.get(plugin.getPluginId());
        if (hider == null) {
            return;
        }
        hider.show(playerUuid, observerUuid);
        syncVisibility(playerUuid, observerUuid);
    }

    private boolean isHidden(UUID playerUuid, UUID observerUuid) {
        for (PlayerHider hider : hiders.values()) {
            if (hider.hides(playerUuid, observerUuid)) {
                return true;
            }
        }
        return false;
    }

    private boolean isOnline(UUID playerUuid) {
        return voicechatServer.getServer().getPlayerList().getPlayerByUUID(playerUuid) != null;
    }

    private void syncVisibility(UUID playerUuid, @Nullable UUID observerUuid) {
        EntityPlayerMP player = voicechatServer.getServer().getPlayerList().getPlayerByUUID(playerUuid);
        if (player == null) {
            return;
        }
        if (observerUuid == null) {
            for (EntityPlayerMP observer : voicechatServer.getServer().getPlayerList().getPlayers()) {
                syncVisibility(player, observer);
            }
            return;
        }
        EntityPlayerMP observer = voicechatServer.getServer().getPlayerList().getPlayerByUUID(observerUuid);
        if (observer != null) {
            syncVisibility(player, observer);
        }
    }

    private void syncVisibility(EntityPlayerMP player, EntityPlayerMP observer) {
        // Observers that can't see the player on the platform don't have the state, they either never received it or it was removed when the platform hid the player
        if (!CommonCompatibilityManager.INSTANCE.canSee(observer, player)) {
            return;
        }
        PlayerState state = states.get(player.getUniqueID());
        if (state == null) {
            return;
        }
        if (canSee(observer, player)) {
            NetManager.sendToClient(observer, new PlayerStatePacket(state));
        } else {
            NetManager.sendToClient(observer, new RemovePlayerStatePacket(player.getUniqueID()));
        }
    }

    public boolean canSee(EntityPlayerMP observer, EntityPlayerMP player) {
        if (observer.getUniqueID().equals(player.getUniqueID())) {
            return true;
        }
        return CommonCompatibilityManager.INSTANCE.canSee(observer, player) && !isHidden(player.getUniqueID(), observer.getUniqueID());
    }

    @Nullable
    public PlayerState getState(UUID playerUUID) {
        return states.get(playerUUID);
    }

    public static PlayerState defaultDisconnectedState(EntityPlayerMP player) {
        return new PlayerState(player.getUniqueID(), player.getGameProfile().getName(), false, false, true);
    }

    public void setGroup(EntityPlayerMP player, @Nullable UUID group) {
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUniqueID());
            if (state == null) {
                return;
            }
            state.setGroup(group);
        }
        broadcastState(player, state);
        Voicechat.LOGGER.debug("Setting group of {}: {}", player.getName(), state);
    }

    public Collection<PlayerState> getStates() {
        return states.values();
    }

}
