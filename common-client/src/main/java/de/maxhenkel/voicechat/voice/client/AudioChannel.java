package de.maxhenkel.voicechat.voice.client;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.VoicechatClient;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.config.CategoryVolumeConfig;
import de.maxhenkel.voicechat.debug.VoicechatUncaughtExceptionHandler;
import de.maxhenkel.voicechat.integration.freecam.FreecamUtil;
import de.maxhenkel.voicechat.plugins.ClientPluginManager;
import de.maxhenkel.voicechat.natives.OpusManager;
import de.maxhenkel.voicechat.voice.client.camera.CameraState;
import de.maxhenkel.voicechat.voice.client.speaker.Speaker;
import de.maxhenkel.voicechat.voice.client.speaker.SpeakerException;
import de.maxhenkel.voicechat.voice.client.speaker.SpeakerManager;
import de.maxhenkel.voicechat.voice.common.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.AxisAlignedBB;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Supplier;

public class AudioChannel extends Thread {

    private final Minecraft minecraft;
    private final ClientVoicechat client;
    private final InitializationData initializationData;
    private final SoundManager soundManager;
    private final UUID uuid;
    private final BlockingQueue<SoundPacket<?>> queue;
    private final AudioPacketBuffer packetBuffer;
    private long lastPacketTime;
    private Speaker speaker;
    private volatile boolean stopped;
    private final OpusDecoder decoder;
    private long lastSequenceNumber;
    private long lostPackets;

    public AudioChannel(ClientVoicechat client, InitializationData initializationData, SoundManager soundManager, UUID uuid) {
        this.client = client;
        this.initializationData = initializationData;
        this.soundManager = soundManager;
        this.uuid = uuid;
        this.queue = new LinkedBlockingQueue<>();
        this.packetBuffer = new AudioPacketBuffer(VoicechatClient.CLIENT_CONFIG.audioPacketThreshold.get());
        this.lastPacketTime = Utils.getMilliseconds();
        this.stopped = false;
        this.decoder = OpusManager.createDecoder();
        this.lastSequenceNumber = -1L;
        this.minecraft = Minecraft.getMinecraft();
        setDaemon(true);
        setName("AudioChannelThread-" + uuid.toString());
        setUncaughtExceptionHandler(new VoicechatUncaughtExceptionHandler());
        Voicechat.LOGGER.info("Creating audio channel {}", uuid);
    }

    public boolean canKill() {
        return Utils.getMilliseconds() - lastPacketTime > 30_000L;
    }

    public void closeAndKill() {
        Voicechat.LOGGER.info("Closing audio channel {}", uuid);
        stopped = true;
        queue.clear();
        if (Thread.currentThread() == this) {
            return;
        }
        try {
            join(3_000L);
            if (isAlive()) {
                Voicechat.LOGGER.warn("Timed out waiting for audio channel {} to close", uuid);
            }
        } catch (InterruptedException e) {
            Voicechat.LOGGER.error("Interrupted while waiting for audio channel to close", e);
        }
    }

    public UUID getChannelId() {
        return uuid;
    }

    public void addToQueue(SoundPacket<?> p) {
        queue.add(p);
    }

    @Override
    public void run() {
        try {
            try {
                speaker = SpeakerManager.createSpeaker(soundManager, uuid);
            } catch (SpeakerException e) {
                // if (soundManager.isClosing()) {
                //     Voicechat.LOGGER.debug("Sound manager closing, skipping audio channel {}", uuid);
                //     return;
                // }
                throw e;
            }

            while (!stopped) {
                // if (soundManager.isClosed()) {
                //     break;
                // }
                if (ClientManager.getPlayerStateManager().isDisabled()) {
                    closeAndKill();
                    return;
                }

                SoundPacket<?> packet = packetBuffer.poll(queue);
                if (packet == null) {
                    continue;
                }
                lastPacketTime = Utils.getMilliseconds();

                if (!packet.isFromClientAudioChannel() && lastSequenceNumber >= 0 && packet.getSequenceNumber() <= lastSequenceNumber) {
                    continue;
                }

                if (minecraft.world == null || minecraft.player == null) {
                    continue;
                }

                if (packet.getData().length == 0) {
                    if (packet instanceof PlayerSoundPacket) {
                        PlayerSoundPacket playerSoundPacket = (PlayerSoundPacket) packet;
                        ClientPluginManager.instance().onReceiveEntityClientSound(uuid, playerSoundPacket.getSender(), new short[0], playerSoundPacket.isWhispering(), playerSoundPacket.getDistance());
                    } else if (packet instanceof LocationSoundPacket) {
                        LocationSoundPacket locationSoundPacket = (LocationSoundPacket) packet;
                        ClientPluginManager.instance().onReceiveLocationalClientSound(uuid, new short[0], locationSoundPacket.getLocation(), locationSoundPacket.getDistance());
                    } else if (packet instanceof GroupSoundPacket) {
                        ClientPluginManager.instance().onReceiveStaticClientSound(uuid, new short[0]);
                    }
                    lastSequenceNumber = -1L;
                    packetBuffer.clear();
                    flushRecording();
                    decoder.resetState();
                    client.getTalkCache().stopTalking(uuid, packet.getCategory());
                    continue;
                }

                if (packet.isFromClientAudioChannel()) {
                    writeToSpeaker(packet, AudioUtils.bytesToShorts(packet.getData()));
                    continue;
                }

                int packetsToCompensate = 0;
                if (lastSequenceNumber >= 0) {
                    packetsToCompensate = (int) (packet.getSequenceNumber() - (lastSequenceNumber + 1));

                    if (packetsToCompensate > 0) {
                        lostPackets += packetsToCompensate;
                    }

                    if (packetsToCompensate > VoicechatClient.CLIENT_CONFIG.outputBufferSize.get()) {
                        Voicechat.LOGGER.debug("Skipping compensation for {} packets", packetsToCompensate);
                        packetsToCompensate = 0;
                        decoder.resetState();
                        flushRecording();
                    } else if (packetsToCompensate > 0) {
                        Voicechat.LOGGER.debug("Compensating {} packet(s) ", packetsToCompensate);
                    }
                }

                lastSequenceNumber = packet.getSequenceNumber();

                short[][] decodedFrames = decoder.decode(packet.getData(), packetsToCompensate + 1);
                for (short[] decodedFrame : decodedFrames) {
                    writeToSpeaker(packet, decodedFrame);
                }
            }
        } catch (InterruptedException ignored) {
        } catch (Throwable e) {
            Voicechat.LOGGER.error("Audio channel error", e);
        } finally {
            stopped = true;
            if (speaker != null) {
                flushRecording();
                speaker.close();
            }
            decoder.close();
            Voicechat.LOGGER.info("Closed audio channel {}", uuid);
        }
    }

    private void flushRecording() {
        AudioRecorder recorder = client.getRecorder();
        if (recorder == null) {
            return;
        }
        recorder.flushChunkThreaded(uuid);
    }

    private void writeToSpeaker(SoundPacket<?> packet, short[] monoData) {
        CameraState camera = ClientManager.getCameraState();
        float channelVolume;
        @Nullable String category = packet.getCategory();

        if (VoicechatClient.USERNAME_CACHE.has(uuid)) {
            channelVolume = (float) VoicechatClient.PLAYER_VOLUME_CONFIG.getVolume(uuid);
        } else if (category != null) {
            channelVolume = (float) ClientManager.getCategoryManager().getEffectiveVolume(category);
        } else {
            category = CategoryVolumeConfig.OTHER_CATEGORY;
            channelVolume = (float) VoicechatClient.CATEGORY_VOLUME_CONFIG.getVolume(category);
        }

        float volume = VoicechatClient.CLIENT_CONFIG.voiceChatVolume.get().floatValue() * channelVolume;

        if (packet instanceof GroupSoundPacket) {
            short[] processedMonoData = ClientPluginManager.instance().onReceiveStaticClientSound(uuid, monoData);
            speaker.play(processedMonoData, volume, packet.getCategory());
            client.getTalkCache().updateLevel(uuid, category, false, processedMonoData);
            appendRecording(() -> PositionalAudioUtils.convertToStereo(processedMonoData));
        } else if (packet instanceof PlayerSoundPacket) {
            PlayerSoundPacket soundPacket = (PlayerSoundPacket) packet;
            WorldClient level = minecraft.world;
            if (level == null) {
                return;
            }
            @Nullable Entity entity = level.getPlayerEntityByUUID(soundPacket.getSender());
            if (entity == null) {
                Vec3d position = camera.position();
                AxisAlignedBB box = new AxisAlignedBB(
                        position.x - soundPacket.getDistance() - 1F,
                        position.y - soundPacket.getDistance() - 1F,
                        position.z - soundPacket.getDistance() - 1F,
                        position.x + soundPacket.getDistance() + 1F,
                        position.y + soundPacket.getDistance() + 1F,
                        position.z + soundPacket.getDistance() + 1F
                );
                entity = level.getEntitiesInAABBexcluding(null, box, e -> e.getUniqueID().equals(soundPacket.getSender())).stream().findAny().orElse(null);
                if (entity == null) {
                    return;
                }
            }
            if (entity.getUniqueID().equals(camera.cameraEntity())) {
                short[] processedMonoData = ClientPluginManager.instance().onReceiveStaticClientSound(uuid, monoData);
                speaker.play(processedMonoData, volume, soundPacket.getCategory());
                client.getTalkCache().updateLevel(uuid, category, soundPacket.isWhispering(), processedMonoData);
                appendRecording(() -> PositionalAudioUtils.convertToStereo(processedMonoData));
                return;
            }

            float deathVolume = 1F;
            if (entity instanceof EntityLiving) {
                deathVolume = Math.min(Math.max((20F - (float) ((EntityLiving) entity).deathTime) / 20F, 0F), 1F);
            }
            volume *= deathVolume;
            Vec3d pos = entity.getPositionEyes(1F);

            short[] processedMonoData = ClientPluginManager.instance().onReceiveEntityClientSound(uuid, soundPacket.getSender(), monoData, soundPacket.isWhispering(), soundPacket.getDistance());

            if (FreecamUtil.getDistanceTo(camera, pos) > soundPacket.getDistance() + 1D) {
                return;
            }

            float distanceVolume = FreecamUtil.getDistanceVolume(camera, soundPacket.getDistance(), pos);

            if (FreecamUtil.isFreecamEnabled(camera)) {
                // Static, but with volume adjusted for distance
                volume *= distanceVolume;
                speaker.play(processedMonoData, volume, soundPacket.getCategory());
                if (distanceVolume > 0F) {
                    client.getTalkCache().updateLevel(soundPacket.getSender(), category, soundPacket.isWhispering(), processedMonoData);
                }
                float recordingVolume = volume;
                appendRecording(() -> PositionalAudioUtils.convertToStereo(processedMonoData, recordingVolume));
                return;
            }

            speaker.play(processedMonoData, volume, pos, soundPacket.getCategory(), soundPacket.getDistance());
            if (distanceVolume > 0F) {
                client.getTalkCache().updateLevel(soundPacket.getSender(), category, soundPacket.isWhispering(), processedMonoData);
            }
            float recordingVolume = deathVolume;
            appendRecording(() -> PositionalAudioUtils.convertToStereoForRecording(soundPacket.getDistance(), camera.position(), camera.yRot(), pos, processedMonoData, recordingVolume));
        } else if (packet instanceof LocationSoundPacket) {
            LocationSoundPacket p = (LocationSoundPacket) packet;
            short[] processedMonoData = ClientPluginManager.instance().onReceiveLocationalClientSound(uuid, monoData, p.getLocation(), p.getDistance());
            if (FreecamUtil.getDistanceTo(camera, p.getLocation()) > p.getDistance() + 1D) {
                return;
            }
            speaker.play(processedMonoData, volume, p.getLocation(), p.getCategory(), p.getDistance());
            client.getTalkCache().updateLevel(uuid, category, false, processedMonoData);
            appendRecording(() -> PositionalAudioUtils.convertToStereoForRecording(p.getDistance(), camera.position(), camera.yRot(), p.getLocation(), processedMonoData));
        }
    }

    private void appendRecording(Supplier<short[]> stereo) {
        AudioRecorder recorder = client.getRecorder();
        if (recorder == null) {
            return;
        }
        try {
            recorder.appendChunk(uuid, Utils.getMilliseconds(), stereo.get());
        } catch (IOException e) {
            Voicechat.LOGGER.error("Failed to record audio", e);
            client.setRecording(false);
        }
    }

    public boolean isClosed() {
        return stopped;
    }

    public BlockingQueue<SoundPacket<?>> getQueue() {
        return queue;
    }

    public Speaker getSpeaker() {
        return speaker;
    }

    public AudioPacketBuffer getPacketBuffer() {
        return packetBuffer;
    }

    public long getLostPackets() {
        return lostPackets;
    }
}