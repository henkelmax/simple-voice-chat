package de.maxhenkel.voicechat.api;

import de.maxhenkel.voicechat.api.audiochannel.*;
import de.maxhenkel.voicechat.api.audiolistener.AudioListener;
import de.maxhenkel.voicechat.api.audiolistener.PlayerAudioListener;
import de.maxhenkel.voicechat.api.audiosender.AudioSender;
import de.maxhenkel.voicechat.api.config.ConfigAccessor;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.packets.ConvertablePacket;
import de.maxhenkel.voicechat.api.packets.EntitySoundPacket;
import de.maxhenkel.voicechat.api.packets.LocationalSoundPacket;
import de.maxhenkel.voicechat.api.packets.StaticSoundPacket;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

public interface VoicechatServerApi extends VoicechatApi {

    /**
     * Sends the sound packet to the provided connection.
     *
     * @param connection the connection to send the packet to
     * @param packet     the packet to send
     */
    void sendEntitySoundPacketTo(VoicechatConnection connection, EntitySoundPacket packet);

    /**
     * Sends the sound packet to the provided connection.
     *
     * @param connection the connection to send the packet to
     * @param packet     the packet to send
     */
    void sendLocationalSoundPacketTo(VoicechatConnection connection, LocationalSoundPacket packet);

    /**
     * Sends the sound packet to the provided connection.
     *
     * @param connection the connection to send the packet to
     * @param packet     the packet to send
     */
    void sendStaticSoundPacketTo(VoicechatConnection connection, StaticSoundPacket packet);

    /**
     * Creates a sound packet that can be converted to any type.
     * <b>NOTE</b>: When creating a packet using this method, the sequence number must be set manually using {@link de.maxhenkel.voicechat.api.packets.SoundPacket.Builder#sequenceNumber(long)}.
     *
     * @return a convertable packet without any data
     */
    ConvertablePacket createPacket();

    /**
     * Creates a sound channel for the specified entity.
     *
     * @param channelId the ID of the channel - Has to be unique
     * @param entity    the entity to attach the channel to
     * @return the channel
     */
    @Nullable
    EntityAudioChannel createEntityAudioChannel(UUID channelId, Entity entity);

    /**
     * Creates a sound channel at the provided location.
     *
     * @param channelId       the ID of the channel - Has to be unique
     * @param level           the world
     * @param initialPosition the position where the sound should be played
     * @return the channel
     */
    @Nullable
    LocationalAudioChannel createLocationalAudioChannel(UUID channelId, ServerLevel level, Position initialPosition);

    /**
     * Creates a static audio channel.
     *
     * @param channelId  the ID of the channel - Has to be unique
     * @param level      the level
     * @param connection the connection that should hear the audio
     * @return the channel
     * @deprecated use {@link #createStaticAudioChannel(UUID)} and add a target using {@link StaticAudioChannel#addTarget(VoicechatConnection)}
     */
    @Deprecated
    @Nullable
    StaticAudioChannel createStaticAudioChannel(UUID channelId, ServerLevel level, VoicechatConnection connection);

    /**
     * Creates a static audio channel.
     *
     * @param channelId the ID of the channel - Has to be unique
     * @return the channel
     */
    @Nullable
    StaticAudioChannel createStaticAudioChannel(UUID channelId);

    /**
     * Creates a new audio player.
     * <br/>
     * <br/>
     * <b>NOTE</b>: Never use more than one audio player for every audio channel.
     *
     * @param audioChannel  the channel where the audio player should send the audio to
     * @param encoder       the opus encoder used to encode the audio data
     * @param audioSupplier this gets called whenever a new audio frame needs to be sent. The size of the array always needs to be 960. To end the playback, return <code>null</code>
     * @return the audio player
     */
    AudioPlayer createAudioPlayer(AudioChannel audioChannel, OpusEncoder encoder, Supplier<short[]> audioSupplier);

    /**
     * Creates a new audio player.
     * <br/>
     * <br/>
     * <b>NOTE</b>: Never use more than one audio player for every audio channel.
     *
     * @param audioChannel the channel where the audio player should send the audio to
     * @param encoder      the opus encoder used to encode the audio data
     * @param audio        the audio data
     * @return the audio player
     */
    AudioPlayer createAudioPlayer(AudioChannel audioChannel, OpusEncoder encoder, short[] audio);

    /**
     * Creates a new audio sender.
     * <br/>
     * This can be used to simulate a player sending microphone packets.
     * This needs to be registered using {@link #registerAudioSender(AudioSender)} and unregistered using {@link #unregisterAudioSender(AudioSender)}.
     *
     * @param connection the connection of the player
     * @return the audio sender
     */
    AudioSender createAudioSender(VoicechatConnection connection);

    /**
     * <b>NOTE</b>: Only one instance of this can exist per player. This will return <code>false</code> if an audio sender for this player already exists.
     * <br/>
     * <b>NOTE</b>: The audio sender will only work for players that are connected to the server and don't have the mod installed. Otherwise, it will return <code>false</code>.
     *
     * @param sender the sender to register
     * @return if the sender was registered
     */
    boolean registerAudioSender(AudioSender sender);

    /**
     * Unregisters an audio sender.
     *
     * @param sender the sender to unregister
     * @return <code>false</code> if the audio sender was not registered.
     */
    boolean unregisterAudioSender(AudioSender sender);

    /**
     * @return a {@link PlayerAudioListener} builder
     */
    PlayerAudioListener.Builder playerAudioListenerBuilder();

    /**
     * Registers a new {@link AudioListener}.
     * <br/>
     * Returns false if the listener is already registered.
     *
     * @param listener the listener to register
     * @return if the listener was registered
     */
    boolean registerAudioListener(AudioListener listener);

    /**
     * Unregisters an {@link AudioListener}.
     * <br/>
     * Returns false if the listener is already unregistered.
     *
     * @param listener the listener to unregister
     * @return if the listener was unregistered
     */
    boolean unregisterAudioListener(AudioListener listener);

    /**
     * Unregisters an {@link AudioListener}.
     * <br/>
     * Returns false if the listener is already unregistered.
     *
     * @param listenerId the {@link AudioListener#getListenerId()} of the listener to unregister
     * @return if the listener was unregistered
     */
    boolean unregisterAudioListener(UUID listenerId);

    /**
     * Gets the connection of the player with this UUID.
     *
     * @param playerUuid the players UUID
     * @return the connection or <code>null</code> if the player is not connected
     */
    @Nullable
    VoicechatConnection getConnectionOf(UUID playerUuid);

    /**
     * Gets the connection of the player.
     *
     * @param player the player
     * @return the connection or <code>null</code> if the player is not connected
     */
    @Nullable
    default VoicechatConnection getConnectionOf(ServerPlayer player) {
        return getConnectionOf(player.getUuid());
    }

    /**
     * Same as calling {@link #setHidden(VoicechatPlugin, UUID, UUID, boolean)} with <code>null</code> as the observer.
     *
     * @param plugin the plugin that hides the player
     * @param player the UUID of the player
     * @param hidden if the player should be hidden from everyone - <code>false</code> removes all hides of the player that this plugin created, including the hides from specific observers
     */
    default void setHidden(VoicechatPlugin plugin, UUID player, boolean hidden) {
        setHidden(plugin, player, null, hidden);
    }

    /**
     * Hides or shows the player for the observer in voice chat.
     * <br/>
     * Hidden players don't show up in the voice chat state of the observer.
     * <br/>
     * A player is hidden if a vanish plugin/mod or any voice chat plugin hides them.
     * <br/>
     * Hides are removed when the hidden player or the observer leaves the server.
     * Use {@link de.maxhenkel.voicechat.api.events.InitializePlayerStateEvent} to hide a joining player before their state is broadcast.
     * This can also be called at any point of time, but calling it on a player that's not online will just get ignored.
     * <br/>
     * Showing a player only removes the hides of this plugin.
     * If this plugin hid the player from everyone, the player stays hidden from the observer if observer isn't <code>null</code>.
     * <br/>
     * <b>NOTE</b>: Hiding a player doesn't mean the player can't be heard anymore. If you want this, you need to implement this yourself.
     * <br/>
     * <b>NOTE</b>: Showing a player doesn't mean the player isn't hidden anymore. Other voice chat plugins or vanish plugins/mods can still have the player hidden.
     *
     * @param plugin   the plugin that hides the player - Used to not cause conflicts between plugins
     * @param player   the UUID of the player
     * @param observer the UUID of the observer - <code>null</code> to hide the player from everyone, or to remove all hides of the player that this plugin created, including the hides from specific observers
     * @param hidden   if the player should be hidden from the observer
     */
    void setHidden(VoicechatPlugin plugin, UUID player, @Nullable UUID observer, boolean hidden);

    /**
     * Checks if the player is hidden from the observer in voice chat.
     * This combines the hides of vanish plugins/mods and all voice chat plugins.
     * <br/>
     * <br/>
     * Same as calling {@link #isHidden(VoicechatPlugin, UUID, UUID)} with <code>null</code> as the plugin.
     *
     * @param player   the UUID of the player
     * @param observer the UUID of the observer
     * @return if the player is hidden from the observer - always <code>false</code> if one of them isn't online
     */
    default boolean isHidden(UUID player, @Nullable UUID observer) {
        return isHidden(null, player, observer);
    }

    /**
     * Checks if the player is hidden from the observer in voice chat.
     * <br/>
     * Providing <code>null</code> as the plugin combines the hides of vanish plugins/mods and all voice chat plugins (Same as {@link #isHidden(UUID, UUID)}).
     * If the plugin is provided it will only show if this plugin hides the player. This doesn't necessarily mean the player is actually visible.
     * <br/>
     * Omitting the observer checks if the player has been hidden without an observer provided - i.e. fully hidden from everyone.
     *
     * @param plugin   the plugin
     * @param player   the UUID of the player
     * @param observer the UUID of the observer
     * @return if the player is hidden from the observer - always <code>false</code> if one of them isn't online
     */
    boolean isHidden(@Nullable VoicechatPlugin plugin, UUID player, @Nullable UUID observer);

    /**
     * Force mutes the microphone of the player.
     * The server won't process any audio of the player and the player can't unmute their microphone.
     * <br/>
     * A player is force muted if they don't have the <code>voicechat.speak</code> permission or any voice chat plugin force mutes them.
     * <br/>
     * Force mutes are removed when the player leaves the server.
     * Use {@link de.maxhenkel.voicechat.api.events.InitializePlayerStateEvent} to force mute a joining player before their state is broadcast.
     * This can also be called at any point of time, but calling it on a player that's not online will just get ignored.
     *
     * @param plugin     the plugin that force mutes the player - Used to not cause conflicts between plugins
     * @param player     the UUID of the player
     * @param forceMuted if the player should be force muted - <code>false</code> only removes the force mute of this plugin
     */
    void setForceMuted(VoicechatPlugin plugin, UUID player, boolean forceMuted);

    /**
     * Force disables voice chat for the player.
     * The player won't receive any voice chat audio, the server won't process any audio of the player and the player can't enable voice chat.
     * <br/>
     * A player is force disabled if they don't have the <code>voicechat.listen</code> permission or any voice chat plugin force disables them.
     * <br/>
     * Force disables are removed when the player leaves the server.
     * Use {@link de.maxhenkel.voicechat.api.events.InitializePlayerStateEvent} to force disable a joining player before their state is broadcast.
     * This can also be called at any point of time, but calling it on a player that's not online will just get ignored.
     *
     * @param plugin        the plugin that force disables the player - Used to not cause conflicts between plugins
     * @param player        the UUID of the player
     * @param forceDisabled if the player should be force disabled - <code>false</code> only removes the force disable of this plugin
     */
    void setForceDisabled(VoicechatPlugin plugin, UUID player, boolean forceDisabled);

    /**
     * Checks if a player is force muted.
     * Same as calling {@link #isForceMuted(VoicechatPlugin, UUID)} with <code>null</code> as plugin.
     *
     * @param player the UUID of the player
     * @return if the player is force muted
     */
    default boolean isForceMuted(UUID player) {
        return isForceMuted(null, player);
    }

    /**
     * Checks if a player is force muted.
     * Providing <code>null</code> as the plugin checks if the player is actually force muted (Same as {@link #isForceMuted(UUID)}).
     * If the plugin is provided, it will only show if this specific plugin force muted the player, which doesn't necessarily mean the player is not force muted.
     *
     * @param plugin the plugin
     * @param player the UUID of the player
     * @return if the player is force muted
     */
    boolean isForceMuted(@Nullable VoicechatPlugin plugin, UUID player);

    /**
     * Checks if a player is force disabled.
     * Same as calling {@link #isForceDisabled(VoicechatPlugin, UUID)} with <code>null</code> as plugin.
     *
     * @param player the UUID of the player
     * @return if the player is force disabled
     */
    default boolean isForceDisabled(UUID player) {
        return isForceDisabled(null, player);
    }

    /**
     * Checks if a player is force disabled.
     * Providing <code>null</code> as the plugin checks if the player is actually force disabled (Same as {@link #isForceDisabled(UUID)}).
     * If the plugin is provided, it will only show if this specific plugin force disabled the player, which doesn't necessarily mean the player is not force disabled.
     *
     * @param plugin the plugin
     * @param player the UUID of the player
     * @return if the player is force disabled
     */
    boolean isForceDisabled(@Nullable VoicechatPlugin plugin, UUID player);

    /**
     * Creates a new group.
     *
     * @param name     the name of the group
     * @param password the password of the group - <code>null</code> for no password
     * @return the group
     * @deprecated use {@link #groupBuilder()} instead
     */
    @Deprecated
    Group createGroup(String name, @Nullable String password);

    /**
     * Creates a new group.
     *
     * @param name       the name of the group
     * @param password   the password of the group - <code>null</code> for no password
     * @param persistent if the group should be persistent
     * @return the group
     * @deprecated use {@link #groupBuilder()} instead
     */
    @Deprecated
    Group createGroup(String name, @Nullable String password, boolean persistent);

    /**
     * @return a new group builder
     */
    Group.Builder groupBuilder();

    /**
     * Removes a persistent group.
     *
     * <b>NOTE</b>: You can't remove a group that is not persistent or has players in it.
     *
     * @param groupId the ID of the group
     * @return if the group was removed
     */
    boolean removeGroup(UUID groupId);

    /**
     * Gets a group by its ID.
     *
     * @param groupId the ID of the group
     * @return the group or <code>null</code> if the group doesn't exist
     */
    @Nullable
    Group getGroup(UUID groupId);

    /**
     * @return all groups
     */
    Collection<Group> getGroups();

    /**
     * Gets the secret for the user with this <code>userId</code>.
     * Calling this function with a players UUID, that is already connected, this will return the secret of that player.
     * Calling it with a new random UUID this will return a new secret.
     * Use this with caution - Keep this secret confidential, as this allows connecting to the voice chat as this person.
     * Note that if this <code>userId</code> is a players UUID and this player disconnects, the secret will get removed and thus is no longer valid to connect with.
     *
     * @param userId the user ID
     * @return the secret or <code>null</code> if no server is running
     * @deprecated this will just return <code>null</code>
     */
    @Nullable
    @Deprecated
    UUID getSecret(UUID userId);

    /**
     * A convenience method to get all players in the range of a specific location.
     *
     * @param level  the world
     * @param pos    the location
     * @param range  the range
     * @param filter the filter to exclude specific players
     * @return all players in the provided location
     */
    Collection<ServerPlayer> getPlayersInRange(ServerLevel level, Position pos, double range, Predicate<ServerPlayer> filter);

    /**
     * The distance at which audio packets are broadcast.
     * <b>NOTE</b>: This is not the distance it can be heard.
     *
     * @return the maximum distance, voice chat audio packets can be received
     */
    double getBroadcastRange();

    /**
     * A convenience method to get all players in the range of a specific location.
     *
     * @param level the world
     * @param pos   the location
     * @param range the range
     * @return all players in the provided location
     */
    default Collection<ServerPlayer> getPlayersInRange(ServerLevel level, Position pos, double range) {
        return getPlayersInRange(level, pos, range, null);
    }

    /**
     * Registers a volume category.
     * This will get synchronized to all connected clients and all future clients that will connect.
     * A category can be created with {@link VoicechatApi#volumeCategoryBuilder()}.
     * The category can be unregistered with {@link #unregisterVolumeCategory}.
     *
     * @param category the category to register
     */
    void registerVolumeCategory(VolumeCategory category);

    /**
     * Unregisters a category for all connected players.
     * This will release the texture ID for the icon if one exists on all clients.
     *
     * @param category the category to remove
     */
    default void unregisterVolumeCategory(VolumeCategory category) {
        unregisterVolumeCategory(category.getId());
    }

    /**
     * Unregisters a category for all connected players.
     * This will release the texture ID for the icon if one exists on all clients.
     *
     * @param categoryId the category ID to remove
     */
    void unregisterVolumeCategory(String categoryId);

    /**
     * @return all registered volume categories
     */
    Collection<VolumeCategory> getVolumeCategories();

    /**
     * @return a read-only config accessor for the mods server config
     */
    ConfigAccessor getServerConfig();

}
