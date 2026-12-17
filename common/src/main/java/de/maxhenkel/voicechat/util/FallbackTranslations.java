package de.maxhenkel.voicechat.util;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.voice.server.ServerVoiceEvents;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.translation.LanguageMap;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;

public class FallbackTranslations {

    private static final Map<String, String> FALLBACK_TRANSLATIONS = loadFallbackTranslations();

    public static ITextComponent translatable(ICommandSender source, String key, Object... args) {
        return translatable(source instanceof EntityPlayerMP ? (EntityPlayerMP) source : null, key, args);
    }

    public static ITextComponent translatable(@Nullable EntityPlayerMP player, String key, Object... args) {
        ServerVoiceEvents server = Voicechat.SERVER;
        if (server == null || player == null) {
            return new TextComponentTranslation(FALLBACK_TRANSLATIONS.get(key), args);
        }
        boolean compatible = server.isCompatible(player, true);
        if (!compatible) {
            return new TextComponentTranslation(FALLBACK_TRANSLATIONS.get(key), args);
        }
        return new TextComponentTranslation(key, args);
    }

    private static Map<String, String> loadFallbackTranslations() {
        try (InputStream stream = FallbackTranslations.class.getResourceAsStream("/assets/voicechat/lang/en_us.lang")) {
            return LanguageMap.parseLangFile(stream);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

}
