package de.maxhenkel.voicechat.voice.server;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.compatibility.PlayerHideEvent;
import de.maxhenkel.voicechat.compatibility.PlayerShowEvent;
import de.maxhenkel.voicechat.net.*;
import de.maxhenkel.voicechat.permission.PermissionManager;
import de.maxhenkel.voicechat.plugins.PluginManager;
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
    private final Map<UUID, Set<String>> forceMutingPlugins;
    private final Map<UUID, Set<String>> forceDisablingPlugins;

    public PlayerStateManager() {
        this.states = new ConcurrentHashMap<>();
        this.hiders = new ConcurrentHashMap<>();
        this.forceMutingPlugins = new ConcurrentHashMap<>();
        this.forceDisablingPlugins = new ConcurrentHashMap<>();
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
            forceMutingPlugins.remove(event.getPlayer().getUniqueId());
            forceDisablingPlugins.remove(event.getPlayer().getUniqueId());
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
            updateForcedState(event.getPlayer(), state);
        }
        broadcastState(event.getPlayer(), state);
        Voicechat.LOGGER.debug("Setting default state of {}: {}", event.getPlayer().getName(), state);
    }

    public synchronized void onPlayerHide(PlayerHideEvent event) {
        RemovePlayerStatePacket packet = new RemovePlayerStatePacket(event.getHiddenPlayer().getUniqueId());
        NetManager.sendToClient(event.getObserver(), packet);
        Voicechat.LOGGER.debug("Removing state of {} for {}", event.getHiddenPlayer().getName(), event.getObserver().getName());
    }

    public synchronized void onPlayerShow(PlayerShowEvent event) {
        if (isHiddenByPlugin(event.getShownPlayer().getUniqueId(), event.getObserver().getUniqueId())) {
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
        PlayerState state;
        synchronized (this) {
            state = states.get(player.getUniqueId());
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
        Player player = Bukkit.getPlayer(playerUuid);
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
    private boolean updateForcedState(Player player, PlayerState state) {
        boolean forceMuted = !player.hasPermission(PermissionManager.SPEAK_PERMISSION) || isForced(forceMutingPlugins, player.getUniqueId());
        boolean forceDisabled = !player.hasPermission(PermissionManager.LISTEN_PERMISSION) || isForced(forceDisablingPlugins, player.getUniqueId());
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
        Player player = Bukkit.getPlayer(playerUuid);
        if (player == null) {
            return false;
        }
        if (observerUuid == null) {
            return isHiddenFromEveryone(plugin, player);
        }
        Player observer = Bukkit.getPlayer(observerUuid);
        if (observer == null || playerUuid.equals(observerUuid)) {
            return false;
        }
        if (plugin == null) {
            return !canSee(observer, player);
        }
        PlayerHider hider = hiders.get(plugin.getPluginId());
        return hider != null && hider.hides(playerUuid, observerUuid);
    }

    private boolean isHiddenFromEveryone(@Nullable VoicechatPlugin plugin, Player player) {
        if (plugin != null) {
            PlayerHider hider = hiders.get(plugin.getPluginId());
            return hider != null && hider.hidesFromEveryone(player.getUniqueId());
        }
        for (PlayerHider hider : hiders.values()) {
            if (hider.hidesFromEveryone(player.getUniqueId())) {
                return true;
            }
        }
        boolean anyOtherPlayer = false;
        for (Player observer : Voicechat.INSTANCE.getServer().getOnlinePlayers()) {
            if (observer.getUniqueId().equals(player.getUniqueId())) {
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
        return Voicechat.compatibility.canSee(observer, player) && !isHiddenByPlugin(player.getUniqueId(), observer.getUniqueId());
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
