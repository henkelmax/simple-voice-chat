package de.maxhenkel.voicechat.voice.server;

import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraft.world.server.ServerWorld;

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

    public static List<ServerPlayerEntity> getPlayers(MinecraftServer server) {
        List<ServerPlayerEntity> players = new ArrayList<>(server.getPlayerList().getPlayers());
        // Copying the list off-thread can cause null values and duplicates
        // This filters out null values. Duplicates are tolerable
        players.removeIf(Objects::isNull);
        return players;
    }

    @Nullable
    public static ServerPlayerEntity getPlayer(MinecraftServer server, UUID playerUuid) {
        //TODO Potentially handle off-thread access issues
        return server.getPlayerList().getPlayer(playerUuid);
    }

    public static Collection<ServerPlayerEntity> getPlayersInRange(ServerWorld level, Vector3d pos, double range, @Nullable Predicate<ServerPlayerEntity> filter) {
        List<ServerPlayerEntity> nearbyPlayers = new ArrayList<>();
        for (ServerPlayerEntity player : getPlayers(level.getServer())) {
            if (player.level != level) {
                continue;
            }
            if (isInRange(player.position(), pos, range) && (filter == null || filter.test(player))) {
                nearbyPlayers.add(player);
            }
        }
        return nearbyPlayers;
    }

    public static boolean isInRange(Vector3d pos1, Vector3d pos2, double range) {
        return pos1.distanceToSqr(pos2) <= range * range;
    }

}
