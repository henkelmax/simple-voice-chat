package de.maxhenkel.voicechat.voice.server;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerHider {

    private final Set<UUID> hiddenFromEveryone;
    private final Map<UUID, Set<UUID>> hiddenFromObservers;

    public PlayerHider() {
        hiddenFromEveryone = ConcurrentHashMap.newKeySet();
        hiddenFromObservers = new ConcurrentHashMap<>();
    }

    public void removeHides(UUID player) {
        hiddenFromEveryone.remove(player);
        hiddenFromObservers.remove(player);
        for (Set<UUID> observers : hiddenFromObservers.values()) {
            observers.remove(player);
        }
    }

    public boolean hides(UUID player, UUID observer) {
        if (hiddenFromEveryone.contains(player)) {
            return true;
        }
        Set<UUID> observers = hiddenFromObservers.get(player);
        return observers != null && observers.contains(observer);
    }

    public boolean hidesFromEveryone(UUID player) {
        return hiddenFromEveryone.contains(player);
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
