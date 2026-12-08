package de.maxhenkel.voicechat.integration.commodore;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.command.VoiceChatCommands;
import me.lucko.commodore.Commodore;

public class CommodoreCommands {

    public static void registerCompletions(Commodore commodore) throws MissingArgumentTypeException {
        ArgumentType<String> stringArgument = stringArgument();
        ArgumentType<?> playerArgument = playerArgument();
        ArgumentType<?> uuidArgument = uuidArgument();
        if (stringArgument == null || playerArgument == null || uuidArgument == null) {
            throw new MissingArgumentTypeException("Could not acquire argument types");
        }
        LiteralArgumentBuilder<?> literalBuilder = literal(VoiceChatCommands.VOICECHAT_COMMAND)
                .then(literal("help"))
                .then(literal("test").then(argument("target", playerArgument)))
                .then(literal("invite").then(argument("target", playerArgument)))
                .then(literal("join").then(argument("group_id", uuidArgument)))
                .then(literal("join").then(argument("group_id", uuidArgument).then(argument("password", stringArgument))))
                .then(literal("join").then(argument("group_name", stringArgument).suggests(GroupNameSuggestionProvider.INSTANCE)))
                .then(literal("join").then(argument("group_name", stringArgument).suggests(GroupNameSuggestionProvider.INSTANCE).then(argument("password", stringArgument))))
                .then(literal("leave"));

        commodore.register(literalBuilder);
    }

    private static LiteralArgumentBuilder<Object> literal(String name) {
        return LiteralArgumentBuilder.literal(name).requires(Voicechat.compatibility.commandRequirement());
    }

    private static <T> RequiredArgumentBuilder<Object, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type).requires(Voicechat.compatibility.commandRequirement());
    }

    private static ArgumentType<String> stringArgument() {
        return Voicechat.compatibility.stringArgument();
    }

    private static ArgumentType<?> playerArgument() {
        return Voicechat.compatibility.playerArgument();
    }

    private static ArgumentType<?> uuidArgument() {
        return Voicechat.compatibility.uuidArgument();
    }

}
