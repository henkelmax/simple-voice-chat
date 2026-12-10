package de.maxhenkel.voicechat.voice.server;

import de.maxhenkel.voicechat.api.VoicechatPlugin;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerHider {

    private static final Map<String, PlayerHider> HIDERS = new ConcurrentHashMap<>();

    private final Set<UUID> hiddenFromEveryone;
    private final Map<UUID, Set<UUID>> hiddenFromObservers;

    private PlayerHider() {
        hiddenFromEveryone = ConcurrentHashMap.newKeySet();
        hiddenFromObservers = new ConcurrentHashMap<>();
    }

    public static PlayerHider of(VoicechatPlugin plugin) {
        return HIDERS.computeIfAbsent(plugin.getPluginId(), pluginId -> new PlayerHider());
    }

    public static boolean isHidden(UUID player, UUID observer) {
        for (PlayerHider hider : HIDERS.values()) {
            if (hider.hides(player, observer)) {
                return true;
            }
        }
        return false;
    }

    public static void removeHides(UUID player) {
        for (PlayerHider hider : HIDERS.values()) {
            hider.hiddenFromEveryone.remove(player);
            hider.hiddenFromObservers.remove(player);
            hider.hiddenFromObservers.values().forEach(observers -> observers.remove(player));
        }
    }

    public static void clear() {
        HIDERS.clear();
    }

    private boolean hides(UUID player, UUID observer) {
        if (hiddenFromEveryone.contains(player)) {
            return true;
        }
        Set<UUID> observers = hiddenFromObservers.get(player);
        return observers != null && observers.contains(observer);
    }

    public void hide(UUID player, @Nullable UUID observer) {
        if (observer == null) {
            hiddenFromEveryone.add(player);
            return;
        }
        hiddenFromObservers.computeIfAbsent(player, uuid -> ConcurrentHashMap.newKeySet()).add(observer);
    }

    public void show(UUID player, @Nullable UUID observer) {
        if (observer == null) {
            hiddenFromEveryone.remove(player);
            hiddenFromObservers.remove(player);
            return;
        }
        Set<UUID> observers = hiddenFromObservers.get(player);
        if (observers != null) {
            observers.remove(observer);
        }
    }

}
