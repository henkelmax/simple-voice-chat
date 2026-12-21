package de.maxhenkel.voicechat.api.events;

import de.maxhenkel.voicechat.api.ServerPlayer;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;

import java.util.UUID;

/**
 * This event is emitted when a player joins the server, before voice chat broadcasts the initial state of the player.
 * <br>
 * It is recommended to use {@link VoicechatServerApi#setHidden(VoicechatPlugin, UUID, boolean)} in this event to hide a joining player from ever appearing to anyone.
 * The same applies to {@link VoicechatServerApi#setForceMuted(VoicechatPlugin, UUID, boolean)} and {@link VoicechatServerApi#setForceDisabled(VoicechatPlugin, UUID, boolean)}.
 * <br>
 * This event is fired for every player, even if they don't have voice chat installed.
 * <br/>
 * <b>NOTE</b>: Calling {@link VoicechatServerApi#isForceDisabled} or {@link VoicechatServerApi#isForceMuted} in this event is undefined behavior.
 */
public interface InitializePlayerStateEvent extends ServerEvent {

    /**
     * @return the player that joined
     */
    ServerPlayer getPlayer();

}
