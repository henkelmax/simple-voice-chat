package de.maxhenkel.voicechat.voice.server;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * A wrapper for looping over players that's thread safe.
 */
public class ServerPlayerManager {

    public static List<ServerPlayer> getPlayers(MinecraftServer server) {
        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
        // Copying the list off-thread can cause null values and duplicates
        // This filters out null values. Duplicates are tolerable
        players.removeIf(Objects::isNull);
        return players;
    }

    @Nullable
    public static ServerPlayer getPlayer(MinecraftServer server, UUID playerUuid) {
        //TODO Potentially handle off-thread access issues
        return server.getPlayerList().getPlayer(playerUuid);
    }

    public static Collection<ServerPlayer> getPlayersInRange(ServerLevel level, Vec3 pos, double range, @Nullable Predicate<ServerPlayer> filter) {
        List<ServerPlayer> nearbyPlayers = new ArrayList<>();
        for (ServerPlayer player : getPlayers(level.getServer())) {
            if (player.level() != level) {
                continue;
            }
            if (isInRange(player.position(), pos, range) && (filter == null || filter.test(player))) {
                nearbyPlayers.add(player);
            }
        }
        return nearbyPlayers;
    }

    public static boolean isInRange(Vec3 pos1, Vec3 pos2, double range) {
        return pos1.distanceToSqr(pos2) <= range * range;
    }

}
