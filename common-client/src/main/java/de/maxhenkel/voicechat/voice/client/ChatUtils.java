package de.maxhenkel.voicechat.voice.client;

import de.maxhenkel.voicechat.intercompatibility.CommonCompatibilityManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.text.*;
import net.minecraft.util.text.event.HoverEvent;

import javax.annotation.Nullable;

public class ChatUtils {

    public static void sendModErrorMessage(String translationKey, @Nullable String errorMessage) {
        Style style = new Style().setColor(TextFormatting.RED);
        if (errorMessage != null) {
            style.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new TextComponentString(errorMessage).setStyle(new Style().setColor(TextFormatting.RED))));
        }
        ITextComponent message = wrapInSquareBrackets(new TextComponentString(CommonCompatibilityManager.INSTANCE.getModName()))
                .setStyle(new Style().setColor(TextFormatting.GREEN))
                .appendText(" ")
                .appendSibling(new TextComponentTranslation(translationKey).setStyle(style));
        sendPlayerMessage(message);
    }

    private static ITextComponent wrapInSquareBrackets(ITextComponent component) {
        return new TextComponentString("[").appendSibling(component).appendText("]");
    }

    public static void sendModErrorMessage(String translationKey, @Nullable Exception e) {
        sendModErrorMessage(translationKey, e == null ? null : e.getMessage());
    }

    public static void sendModErrorMessage(String translationKey) {
        sendModErrorMessage(translationKey, (String) null);
    }

    public static void sendModMessage(ITextComponent message) {
        sendPlayerMessage(createModMessage(message));
    }

    public static ITextComponent createModMessage(ITextComponent message) {
        return new TextComponentString("")
                .appendSibling(wrapInSquareBrackets(new TextComponentString(CommonCompatibilityManager.INSTANCE.getModName())).setStyle(new Style().setColor(TextFormatting.GREEN)))
                .appendText(" ")
                .appendSibling(message);
    }

    /**
     * Must not be called from the main thread. This will ensure its on the main thread
     */
    public static void sendPlayerMessage(ITextComponent component) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            EntityPlayerSP player = mc.player;
            if (player == null) {
                return;
            }
            player.sendMessage(component);
        });
    }

    /**
     * Can be called from any thread. This will ensure its on the main thread
     */
    public static void sendOverlayMessage(ITextComponent component) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            if (mc.player != null) {
                mc.player.sendStatusMessage(component, true);
            }
        });
    }

}
