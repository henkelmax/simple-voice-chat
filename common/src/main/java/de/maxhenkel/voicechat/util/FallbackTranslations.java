package de.maxhenkel.voicechat.util;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.voice.server.ServerVoiceEvents;
import net.minecraft.command.CommandSource;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.util.text.IFormattableTextComponent;
import net.minecraft.util.text.LanguageMap;
import net.minecraft.util.text.TranslationTextComponent;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

public class FallbackTranslations {

    private static final Map<String, String> FALLBACK_TRANSLATIONS = loadFallbackTranslations();

    public static IFormattableTextComponent translatable(CommandSource source, String key, Object... args) {
        return translatable(source.getEntity() instanceof ServerPlayerEntity ? (ServerPlayerEntity) source.getEntity() : null, key, args);
    }

    public static IFormattableTextComponent translatable(@Nullable ServerPlayerEntity player, String key, Object... args) {
        ServerVoiceEvents server = Voicechat.SERVER;
        if (server == null || player == null) {
            return new TranslationTextComponent(FALLBACK_TRANSLATIONS.get(key), args);
        }
        boolean compatible = server.isCompatible(player, true);
        if (!compatible) {
            return new TranslationTextComponent(FALLBACK_TRANSLATIONS.get(key), args);
        }
        return new TranslationTextComponent(key, args);
    }

    private static Map<String, String> loadFallbackTranslations() {
        Map<String, String> translations = new HashMap<>();
        try (InputStream stream = FallbackTranslations.class.getResourceAsStream("/assets/voicechat/lang/en_us.json")) {
            LanguageMap.loadFromJson(stream, translations::put);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return translations;
    }

}
