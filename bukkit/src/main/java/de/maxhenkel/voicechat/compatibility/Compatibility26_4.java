package de.maxhenkel.voicechat.compatibility;

import com.mojang.brigadier.arguments.ArgumentType;
import de.maxhenkel.voicechat.BukkitVersion;
import de.maxhenkel.voicechat.PaperVersion;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.function.Predicate;

import static de.maxhenkel.voicechat.compatibility.ReflectionUtils.*;
import static de.maxhenkel.voicechat.compatibility.ReflectionUtils.call;

public class Compatibility26_4 extends JsonMessageBaseCompatibility {

    public static final BukkitVersion VERSION_26_3 = BukkitVersion.parseBukkitVersion("26.4-R0.1");
    public static final PaperVersion VERSION_PAPER_26_4 = PaperVersion.parsePaperVersion("26.4.build.0");

    public static final Compatibility26_4 INSTANCE = new Compatibility26_4();

    private Method stringArgument;
    private Method playerArgument;
    private Method uuidArgument;
    private Predicate<Object> commandRequirement;
    private Method fromJson;
    private Method getHandle;
    private Method sendSystemMessage;

    public void init() throws Exception {
        super.init();

        Class<?> argumentStringClass = getClazz("net.minecraft.commands.arguments.StringArgument");
        stringArgument = getMethod(argumentStringClass, "string");

        Class<?> argumentEntityClass = getClazz("net.minecraft.commands.arguments.EntityArgument");
        playerArgument = getMethod(argumentEntityClass, "entity");

        Class<?> argumentUuidClass = getClazz("net.minecraft.commands.arguments.UuidArgument");
        uuidArgument = getMethod(argumentUuidClass, "uuid");

        commandRequirement = getField(getClazz("net.minecraft.server.permissions.PermissionProviderCheck"), "ALWAYS_PASS");

        Class<?> craftPlayer = getBukkitClass("entity.CraftPlayer");
        getHandle = getMethod(craftPlayer, "getHandle");
        Class<?> componentClass = getClazz("net.minecraft.network.chat.Component");
        Class<?> craftChatMessageClass = getBukkitClass("util.CraftChatMessage");
        fromJson = getMethod(craftChatMessageClass, new String[]{"fromJSON"}, new Class[]{String.class});
        Class<?> player = getClazz("net.minecraft.server.level.ServerPlayer");
        sendSystemMessage = getMethod(player, new String[]{"sendSystemMessage"}, new Class[]{componentClass, boolean.class});
    }

    @Override
    public void sendJsonMessage(Player player, String json) {
        send(player, json, false);
    }

    @Override
    public void sendJsonStatusMessage(Player player, String json) {
        send(player, json, true);
    }

    @Override
    public String createTranslationMessage(String key, String... args) {
        return Compatibility1_8.constructTranslationMessage(key, args);
    }

    @Override
    public void sendInviteMessage(Player player, Player commandSender, String groupName, String joinCommand) {
        sendJsonMessage(player, Compatibility1_21_5.constructInviteMessage(commandSender, groupName, joinCommand));
    }

    @Override
    public void sendIncompatibleMessage(Player player, String pluginVersion, String pluginName) {
        sendJsonMessage(player, Compatibility1_8.constructIncompatibleMessage(pluginVersion, pluginName));
    }

    @Override
    public ArgumentType<String> stringArgument() {
        return call(stringArgument, null);
    }

    @Override
    public ArgumentType<?> playerArgument() {
        return call(playerArgument, null);
    }

    @Override
    public ArgumentType<?> uuidArgument() {
        return call(uuidArgument, null);
    }

    @Override
    public Predicate<Object> commandRequirement() {
        return commandRequirement;
    }

    protected void send(Player player, String json, boolean status) {
        call(sendSystemMessage, call(getHandle, player), call(fromJson, null, json), status);
    }


}
