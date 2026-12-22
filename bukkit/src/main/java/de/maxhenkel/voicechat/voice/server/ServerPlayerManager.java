package de.maxhenkel.voicechat.voice.server;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

public class ServerPlayerManager {

    @Nullable
    public static Player getPlayer(UUID playerUuid) {
        //TODO Potentially handle off-thread access issues
        return Bukkit.getPlayer(playerUuid);
    }

    public static Collection<Player> getPlayersInRange(World world, Location pos, double range, @Nullable Predicate<Player> filter) {
        List<Player> nearbyPlayers = new ArrayList<>();
        // World.getPlayers would throw a ConcurrentModificationException here
        // This should be safe across Bukkit, Spigot, Paper and Folia
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!world.equals(player.getWorld())) {
                continue;
            }
            if (isInRange(player.getLocation(), pos, range) && (filter == null || filter.test(player))) {
                nearbyPlayers.add(player);
            }
        }
        return nearbyPlayers;
    }

    public static boolean isInRange(Location pos1, Location pos2, double range) {
        return (square(pos1.getX() - pos2.getX()) + square(pos1.getY() - pos2.getY()) + square(pos1.getZ() - pos2.getZ())) <= square(range);
    }

    private static double square(double value) {
        return value * value;
    }

}
