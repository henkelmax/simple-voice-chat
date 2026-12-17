package de.maxhenkel.voicechat.net;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.compatibility.FallbackCompatibility;
import de.maxhenkel.voicechat.legacy.LegacyCompatibility;
import de.maxhenkel.voicechat.util.FriendlyByteBuf;
import io.netty.buffer.Unpooled;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.HashSet;
import java.util.Set;

public class NetManager implements Listener {

    private final Set<String> packets = new HashSet<>();

    public void onEnable() {
        packets.clear();
        Bukkit.getPluginManager().registerEvents(this, Voicechat.INSTANCE);
        try {
            registerIncomingPacket(UpdateStatePacket.class);
            registerIncomingPacket(RequestSecretPacket.class);
            registerIncomingPacket(CreateGroupPacket.class);
            registerIncomingPacket(JoinGroupPacket.class);
            registerIncomingPacket(LeaveGroupPacket.class);

            registerOutgoingPacket(SecretPacket.class);
            registerOutgoingPacket(PlayerStatesPacket.class);
            registerOutgoingPacket(PlayerStatePacket.class);
            registerOutgoingPacket(RemovePlayerStatePacket.class);
            registerOutgoingPacket(AddGroupPacket.class);
            registerOutgoingPacket(RemoveGroupPacket.class);
            registerOutgoingPacket(JoinedGroupPacket.class);
            registerOutgoingPacket(AddCategoryPacket.class);
            registerOutgoingPacket(RemoveCategoryPacket.class);

            LegacyCompatibility.registerChannels(this);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to register voice chat packets", e);
        }
    }

    public void onDisable() {
        Set<String> incomingChannels = Bukkit.getMessenger().getIncomingChannels(Voicechat.INSTANCE);
        Set<String> outgoingChannels = Bukkit.getMessenger().getOutgoingChannels(Voicechat.INSTANCE);
        for (String channel : incomingChannels) {
            Bukkit.getMessenger().unregisterIncomingPluginChannel(Voicechat.INSTANCE, channel);
        }
        for (String channel : outgoingChannels) {
            Bukkit.getMessenger().unregisterOutgoingPluginChannel(Voicechat.INSTANCE, channel);
        }
        packets.clear();
    }

    public Set<String> getPackets() {
        return packets;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Set<String> outgoingChannels = Bukkit.getMessenger().getOutgoingChannels(Voicechat.INSTANCE);
        for (String channel : outgoingChannels) {
            Voicechat.compatibility.addChannel(event.getPlayer(), channel);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Set<String> outgoingChannels = Bukkit.getMessenger().getOutgoingChannels(Voicechat.INSTANCE);
        for (String channel : outgoingChannels) {
            Voicechat.compatibility.removeChannel(event.getPlayer(), channel);
        }
    }

    public <T extends Packet<?>> void registerIncomingPacket(Class<T> packetClass) throws NoSuchMethodException, InvocationTargetException, InstantiationException, IllegalAccessException {
        Constructor<T> c = packetClass.getDeclaredConstructor();
        String id = c.newInstance().getID().toString();
        packets.add(id);
        Bukkit.getMessenger().registerIncomingPluginChannel(Voicechat.INSTANCE, id, (s, player, bytes) -> {
            if (!Voicechat.SERVER.getRateLimiter().allow(player.getUniqueId())) {
                Voicechat.LOGGER.warn("Player {} exceeded packet rate limit", player.getDisplayName());
                player.kickPlayer(Voicechat.TRANSLATIONS.rateLimitKickMessage.get());
                return;
            }
            if (!Voicechat.SERVER.isCompatible(player) && !packetClass.equals(RequestSecretPacket.class)) {
                return;
            }
            T packet;
            try {
                packet = c.newInstance();
            } catch (Exception e) {
                Voicechat.LOGGER.error("Failed to create new packet instance of {}", packetClass.getSimpleName(), e);
                return;
            }
            try {
                FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
                packet.fromBytes(buffer);
            } catch (Exception e) {
                Voicechat.LOGGER.debug("Failed to parse packet", e);
                player.kickPlayer("Failed to parse packet");
                return;
            }
            T translatedPacket = LegacyCompatibility.translateIncoming(player, packet);
            if (translatedPacket != null) {
                translatedPacket.onPacket(player);
            }
        });
    }

    public <T extends Packet<?>> void registerOutgoingPacket(Class<T> packetClass) throws NoSuchMethodException, InvocationTargetException, InstantiationException, IllegalAccessException {
        String id = packetClass.getDeclaredConstructor().newInstance().getID().toString();
        packets.add(id);
        Bukkit.getMessenger().registerOutgoingPluginChannel(Voicechat.INSTANCE, id);
    }

    public static void sendToClient(Player player, Packet<?> p) {
        Voicechat.compatibility.runTask(() -> {
            if (!Voicechat.SERVER.isCompatible(player)) {
                return;
            }
            Packet<?> translatedPacket = LegacyCompatibility.translateOutgoing(player, p);
            if (translatedPacket == null) {
                return;
            }
            try {
                FriendlyByteBuf buf = new FriendlyByteBuf();
                translatedPacket.toBytes(buf);
                byte[] bytes = new byte[buf.readableBytes()];
                buf.readBytes(bytes);
                player.sendPluginMessage(Voicechat.INSTANCE, translatedPacket.getID().toString(), bytes);
            } catch (Exception e) {
                Voicechat.LOGGER.error("Failed to send packet to '{}'", player.getName(), e);
            }
        });
    }

    public static void sendMessage(CommandSender receiver, String key, String... args) {
        if (receiver instanceof Player && hasTranslations((Player) receiver)) {
            Voicechat.compatibility.sendTranslationMessage((Player) receiver, key, args);
        } else {
            receiver.sendMessage(FallbackCompatibility.fallbackTranslation(key, args));
        }
    }

    private static boolean hasTranslations(Player player) {
        return Voicechat.SERVER.getCompatibilityVersion(player.getUniqueId()) == Voicechat.COMPATIBILITY_VERSION;
    }

    public static void sendStatusMessage(Player player, String key, String... args) {
        Voicechat.compatibility.sendStatusMessage(player, key, args);
    }

}