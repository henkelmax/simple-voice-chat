package de.maxhenkel.voicechat.voice.server;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;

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

    public static List<EntityPlayerMP> getPlayers(MinecraftServer server) {
        List<EntityPlayerMP> players = new ArrayList<>(server.getPlayerList().getPlayers());
        // Copying the list off-thread can cause null values and duplicates
        // This filters out null values. Duplicates are tolerable
        players.removeIf(Objects::isNull);
        return players;
    }

    @Nullable
    public static EntityPlayerMP getPlayer(MinecraftServer server, UUID playerUuid) {
        //TODO Potentially handle off-thread access issues
        return server.getPlayerList().getPlayerByUUID(playerUuid);
    }

    public static Collection<EntityPlayerMP> getPlayersInRange(WorldServer level, Vec3d pos, double range, @Nullable Predicate<EntityPlayerMP> filter) {
        List<EntityPlayerMP> nearbyPlayers = new ArrayList<>();
        for (EntityPlayerMP player : getPlayers(level.getMinecraftServer())) {
            if (player.world != level) {
                continue;
            }
            if (isInRange(player.getPositionVector(), pos, range) && (filter == null || filter.test(player))) {
                nearbyPlayers.add(player);
            }
        }
        return nearbyPlayers;
    }

    public static boolean isInRange(Vec3d pos1, Vec3d pos2, double range) {
        return pos1.squareDistanceTo(pos2) <= range * range;
    }

}
