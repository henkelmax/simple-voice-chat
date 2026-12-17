package de.maxhenkel.voicechat.util;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

public class FallbackTranslations {

    private static final Map<String, String> FALLBACK_TRANSLATIONS = loadFallbackTranslations();

    public static MutableComponent translatable(String key, Object... args) {
        return Component.translatableWithFallback(key, FALLBACK_TRANSLATIONS.get(key), args);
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
