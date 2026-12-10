package de.maxhenkel.voicechat.voice.server;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.compatibility.PlayerHideEvent;
import de.maxhenkel.voicechat.compatibility.PlayerShowEvent;
import de.maxhenkel.voicechat.net.*;
import de.maxhenkel.voicechat.permission.PermissionManager;
import de.maxhenkel.voicechat.plugins.PluginManager;
import de.maxhenkel.voicechat.plugins.impl.audiosender.AudioSenderImpl;
import de.maxhenkel.voicechat.voice.common.PlayerState;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerStateManager implements Listener {

    private final ConcurrentHashMap<UUID, PlayerState> states;
    private final Map<String, PlayerHider> hiders;
    private final Map<String, Set<UUID>> forceMutedPlayers;
    private final Map<String, Set<UUID>> forceDisabledPlayers;

    public PlayerStateManager() {
        this.states = new ConcurrentHashMap<>();
        this.hiders = new ConcurrentHashMap<>();
        this.forceMutedPlayers = new ConcurrentHashMap<>();
        this.forceDisabledPlayers = new ConcurrentHashMap<>();
    }

    public void onUpdateStatePacket(Player player, UpdateStatePacket packet) {
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUniqueId());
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
    }

    public void onPlayerQuit(PlayerQuitEvent event) {
        synchronized (this) {
            states.remove(event.getPlayer().getUniqueId());
            broadcastRemoveState(event.getPlayer());
            for (PlayerHider hider : hiders.values()) {
                hider.removeHides(event.getPlayer().getUniqueId());
            }
            for (Set<UUID> players : forceMutedPlayers.values()) {
                players.remove(event.getPlayer().getUniqueId());
            }
            for (Set<UUID> players : forceDisabledPlayers.values()) {
                players.remove(event.getPlayer().getUniqueId());
            }
        }
        // Send the default disconnected state to the API when disconnecting
        PluginManager.instance().onPlayerStateChanged(defaultDisconnectedState(event.getPlayer()));
        Voicechat.LOGGER.debug("Removing state of {}", event.getPlayer().getName());
    }

    public void onPlayerJoin(PlayerJoinEvent event) {
        PluginManager.instance().onInitializePlayerState(event.getPlayer());
        PlayerState state = defaultDisconnectedState(event.getPlayer());
        synchronized (this) {
            states.put(event.getPlayer().getUniqueId(), state);
            updateForcedState(state);
        }
        broadcastState(event.getPlayer(), state);
        Voicechat.LOGGER.debug("Setting default state of {}: {}", event.getPlayer().getName(), state);
        if (AudioSenderImpl.getRegisteredPlayers().contains(event.getPlayer().getUniqueId())) {
            evaluateForcedState(event.getPlayer());
        }
    }

    public synchronized void onPlayerHide(PlayerHideEvent event) {
        RemovePlayerStatePacket packet = new RemovePlayerStatePacket(event.getHiddenPlayer().getUniqueId());
        NetManager.sendToClient(event.getObserver(), packet);
        Voicechat.LOGGER.debug("Removing state of {} for {}", event.getHiddenPlayer().getName(), event.getObserver().getName());
    }

    public synchronized void onPlayerShow(PlayerShowEvent event) {
        if (isHidden(event.getShownPlayer().getUniqueId(), event.getObserver().getUniqueId())) {
            return;
        }
        PlayerState state = states.get(event.getShownPlayer().getUniqueId());
        if (state == null) {
            state = defaultDisconnectedState(event.getShownPlayer());
        }
        PlayerStatePacket packet = new PlayerStatePacket(state);
        NetManager.sendToClient(event.getObserver(), packet);
        Voicechat.LOGGER.debug("Sending state of {} to {}", event.getShownPlayer().getName(), event.getObserver().getName());
    }

    public void broadcastState(@Nullable Player stateOwner, PlayerState state) {
        PlayerStatePacket packet = new PlayerStatePacket(state);
        synchronized (this) {
            // Outdated states of players that already logged out must not be sent anymore
            if (states.get(state.getUuid()) != state) {
                return;
            }
            for (Player receiver : Voicechat.INSTANCE.getServer().getOnlinePlayers()) {
                if (stateOwner != null && !canSee(receiver, stateOwner)) {
                    continue;
                }
                NetManager.sendToClient(receiver, packet);
            }
        }
        PluginManager.instance().onPlayerStateChanged(state);
    }

    private synchronized void broadcastRemoveState(Player stateOwner) {
        RemovePlayerStatePacket packet = new RemovePlayerStatePacket(stateOwner.getUniqueId());
        for (Player receiver : Voicechat.INSTANCE.getServer().getOnlinePlayers()) {
            if (!canSee(receiver, stateOwner)) {
                continue;
            }
            NetManager.sendToClient(receiver, packet);
        }
    }

    public synchronized void onPlayerCompatibilityCheckSucceeded(Player player) {
        List<PlayerState> stateList = new ArrayList<>(states.size());
        for (PlayerState state : states.values()) {
            Player otherPlayer = Voicechat.INSTANCE.getServer().getPlayer(state.getUuid());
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

    public void onPlayerVoicechatDisconnect(UUID uuid) {
        PlayerState state;
        synchronized (this) {
            state = states.get(uuid);
            if (state == null) {
                return;
            }
            state.setDisconnected(true);
        }

        @Nullable Player player = Bukkit.getPlayer(uuid);

        broadcastState(player, state);
        Voicechat.LOGGER.debug("Set state of {} to disconnected: {}", uuid, state);
    }

    public void onPlayerVoicechatConnect(Player player) {
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUniqueId());
            if (state == null) {
                return;
            }
            state.setDisconnected(false);
        }
        broadcastState(player, state);
        Voicechat.LOGGER.debug("Set state of {} to connected: {}", player.getName(), state);
    }

    public void evaluateForcedState(Player player) {
        synchronized (this) {
            PlayerState state = states.get(player.getUniqueId());
            if (state == null) {
                return;
            }
            state.setSpeakPermission(player.hasPermission(PermissionManager.SPEAK_PERMISSION));
            state.setListenPermission(player.hasPermission(PermissionManager.LISTEN_PERMISSION));
        }
        applyForcedState(player);
    }

    public void setForceMuted(VoicechatPlugin plugin, UUID playerUuid, boolean forceMuted) {
        Player player = Bukkit.getPlayer(playerUuid);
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
        Player player = Bukkit.getPlayer(playerUuid);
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

    private void applyForcedState(Player player) {
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUniqueId());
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
        return Bukkit.getPlayer(playerUuid) != null;
    }

    private void syncVisibility(UUID playerUuid, @Nullable UUID observerUuid) {
        Player player = Bukkit.getPlayer(playerUuid);
        if (player == null) {
            return;
        }
        if (observerUuid == null) {
            for (Player observer : Voicechat.INSTANCE.getServer().getOnlinePlayers()) {
                syncVisibility(player, observer);
            }
            return;
        }
        Player observer = Bukkit.getPlayer(observerUuid);
        if (observer != null) {
            syncVisibility(player, observer);
        }
    }

    private void syncVisibility(Player player, Player observer) {
        // Observers that can't see the player on the platform don't have the state, they either never received it or it was removed when the platform hid the player
        if (!Voicechat.compatibility.canSee(observer, player)) {
            return;
        }
        PlayerState state = states.get(player.getUniqueId());
        if (state == null) {
            return;
        }
        if (canSee(observer, player)) {
            NetManager.sendToClient(observer, new PlayerStatePacket(state));
        } else {
            NetManager.sendToClient(observer, new RemovePlayerStatePacket(player.getUniqueId()));
        }
    }

    public boolean canSee(Player observer, Player player) {
        if (observer.getUniqueId().equals(player.getUniqueId())) {
            return true;
        }
        return Voicechat.compatibility.canSee(observer, player) && !isHidden(player.getUniqueId(), observer.getUniqueId());
    }

    @Nullable
    public PlayerState getState(UUID playerUUID) {
        return states.get(playerUUID);
    }

    public static PlayerState defaultDisconnectedState(Player player) {
        return new PlayerState(player.getUniqueId(), player.getName(), false, false, true);
    }

    public void setGroup(Player player, @Nullable UUID group) {
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUniqueId());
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
