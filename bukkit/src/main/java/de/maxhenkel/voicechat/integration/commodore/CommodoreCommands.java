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
        LiteralArgumentBuilder<?> literalBuilder = LiteralArgumentBuilder.literal(VoiceChatCommands.VOICECHAT_COMMAND)
                .then(LiteralArgumentBuilder.literal("help"))
                .then(LiteralArgumentBuilder.literal("test").then(RequiredArgumentBuilder.argument("target", playerArgument)))
                .then(LiteralArgumentBuilder.literal("invite").then(RequiredArgumentBuilder.argument("target", playerArgument)))
                .then(LiteralArgumentBuilder.literal("join").then(RequiredArgumentBuilder.argument("group_id", uuidArgument)))
                .then(LiteralArgumentBuilder.literal("join").then(RequiredArgumentBuilder.argument("group_id", uuidArgument).then(RequiredArgumentBuilder.argument("password", stringArgument))))
                .then(LiteralArgumentBuilder.literal("join").then(RequiredArgumentBuilder.argument("group_name", stringArgument).suggests(GroupNameSuggestionProvider.INSTANCE)))
                .then(LiteralArgumentBuilder.literal("join").then(RequiredArgumentBuilder.argument("group_name", stringArgument).suggests(GroupNameSuggestionProvider.INSTANCE).then(RequiredArgumentBuilder.argument("password", stringArgument))))
                .then(LiteralArgumentBuilder.literal("leave"));

        commodore.register(literalBuilder);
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
