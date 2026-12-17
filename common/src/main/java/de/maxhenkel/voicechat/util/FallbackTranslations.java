package de.maxhenkel.voicechat.util;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.voice.server.ServerVoiceEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

public class FallbackTranslations {

    private static final Map<String, String> FALLBACK_TRANSLATIONS = loadFallbackTranslations();

    public static MutableComponent translatable(CommandSourceStack source, String key, Object... args) {
        return translatable(source.getEntity() instanceof ServerPlayer player ? player : null, key, args);
    }

    public static MutableComponent translatable(@Nullable ServerPlayer player, String key, Object... args) {
        ServerVoiceEvents server = Voicechat.SERVER;
        if (server == null || player == null) {
            return new TranslatableComponent(FALLBACK_TRANSLATIONS.get(key), args);
        }
        boolean compatible = server.isCompatible(player, true);
        if (!compatible) {
            return new TranslatableComponent(FALLBACK_TRANSLATIONS.get(key), args);
        }
        return new TranslatableComponent(key, args);
    }

    private static Map<String, String> loadFallbackTranslations() {
        Map<String, String> translations = new HashMap<>();
        try (InputStream stream = FallbackTranslations.class.getResourceAsStream("/assets/voicechat/lang/en_us.json")) {
            Language.loadFromJson(stream, translations::put);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return translations;
    }

}
