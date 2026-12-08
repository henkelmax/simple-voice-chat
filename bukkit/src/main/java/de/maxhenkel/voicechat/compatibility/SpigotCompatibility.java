package de.maxhenkel.voicechat.compatibility;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

import static de.maxhenkel.voicechat.compatibility.ReflectionUtils.*;

public class SpigotCompatibility extends FallbackCompatibility {

    public static final SpigotCompatibility INSTANCE = new SpigotCompatibility();

    private MessageSender messageSender;

    @Override
    public void init() throws Exception {
        super.init();

        Class<?> playerSpigotClass = getClazz("org.bukkit.entity.Player$Spigot");
        Class<?> baseComponentClass = getClazz("net.md_5.bungee.api.chat.BaseComponent");

        Class<?> chatMessageTypeClass = getClazz("net.md_5.bungee.api.ChatMessageType");
        Object systemType = getField(chatMessageTypeClass, "SYSTEM");
        Object actionBarType = getField(chatMessageTypeClass, "ACTION_BAR");

        Method playerSpigot = getMethod(Player.class, "spigot");
        Method sendMessage = getMethod(playerSpigotClass, new String[]{"sendMessage"}, new Class[]{chatMessageTypeClass, baseComponentClass});

        Class<?> translatableComponentClass = getClazz("net.md_5.bungee.api.chat.TranslatableComponent");
        Constructor<?> translatableComponentConstructor = getConstructor(translatableComponentClass, String.class, Object[].class);

        messageSender = ((player, actionBar, key, args) -> {
            Object messageType = actionBar ? actionBarType : systemType;
            call(sendMessage, call(playerSpigot, player), messageType, newInstance(translatableComponentConstructor, key, args));
        });
    }

    public static boolean isSpigotCompatible() {
        return doesMethodExist(Bukkit.class, "spigot");
    }

    @Override
    public void sendTranslationMessage(Player player, String key, String... args) {
        messageSender.send(player, false, key, args);
    }

    @Override
    public void sendStatusMessage(Player player, String key, String... args) {
        messageSender.send(player, true, key, args);
    }

    private interface MessageSender {
        void send(Player player, boolean actionBar, String key, String... args);
    }

}
