package de.maxhenkel.voicechat.gui.widgets;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.VoicechatClient;
import de.maxhenkel.voicechat.debug.VoicechatUncaughtExceptionHandler;
import de.maxhenkel.voicechat.voice.client.*;
import de.maxhenkel.voicechat.voice.client.speaker.Speaker;
import de.maxhenkel.voicechat.voice.client.speaker.SpeakerException;
import de.maxhenkel.voicechat.voice.client.speaker.SpeakerManager;
import de.maxhenkel.voicechat.voice.common.AudioUtils;
import de.maxhenkel.voicechat.voice.common.Utils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import javax.annotation.Nullable;
import java.util.function.Consumer;

public class MicTestButton extends ToggleImageButton implements ImageButton.TooltipSupplier {

    private static final Identifier MICROPHONE = Identifier.fromNamespaceAndPath(Voicechat.MODID, "icons/microphone_button");
    private static final Component TEST_DISABLED = Component.translatable("message.voicechat.mic_test.disabled");
    private static final Component TEST_ENABLED = Component.translatable("message.voicechat.mic_test.enabled");
    private static final Component TEST_UNAVAILABLE = Component.translatable("message.voicechat.mic_test_unavailable").withStyle(ChatFormatting.RED);

    private boolean micActive;
    @Nullable
    private VoiceThread voiceThread;
    @Nullable
    private final MicListener micListener;
    private final boolean raw;
    @Nullable
    private final ClientVoicechat client;

    public MicTestButton(int xIn, int yIn, boolean raw, @Nullable MicListener micListener) {
        super(xIn, yIn, MICROPHONE, null, null, null);
        this.raw = raw;
        this.micListener = micListener;
        this.client = ClientManager.getClient();
        active = client == null || client.getSoundManager() != null;

        stateSupplier = () -> !micActive;
        tooltipSupplier = this;
    }

    public MicTestButton(int xIn, int yIn, boolean raw) {
        this(xIn, yIn, raw, null);
    }

    @Override
    public void extractContents(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float f) {
        super.extractContents(guiGraphics, mouseX, mouseY, f);
        updateLastRender();
    }

    public void updateLastRender() {
        if (voiceThread != null) {
            voiceThread.updateLastRender();
        }
    }

    public void setMicActive(boolean micActive) {
        this.micActive = micActive;
    }

    public boolean isMicActive() {
        return micActive;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        setMicActive(!micActive);
        if (micActive) {
            close();
            voiceThread = new VoiceThread(e -> {
                setMicActive(false);
                active = false;
                Voicechat.LOGGER.error("Microphone testing error", e);
            });
            voiceThread.start();
        } else {
            close();
        }
    }

    private void close() {
        if (voiceThread != null) {
            voiceThread.close();
            voiceThread = null;
        }
    }

    public void stop() {
        close();
        setMicActive(false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }

    @Nullable
    private State lastState;

    @Override
    public void updateTooltip(ImageButton button) {
        State state = getState();
        if (state != lastState) {
            lastState = state;
            button.setTooltip(Tooltip.create(state.getComponent()));
        }
    }

    private State getState() {
        if (!active || (micActive && voiceThread != null && voiceThread.micThread.hasError())) {
            return State.UNAVAILABLE;
        } else if (micActive) {
            return State.ENABLED;
        } else {
            return State.DISABLED;
        }
    }

    private enum State {
        ENABLED(TEST_ENABLED),
        DISABLED(TEST_DISABLED),
        UNAVAILABLE(TEST_UNAVAILABLE);

        private final Component component;

        State(Component component) {
            this.component = component;
        }

        public Component getComponent() {
            return component;
        }
    }

    private class VoiceThread extends Thread {

        private volatile boolean running;
        private long lastRender;
        private MicThread micThread;
        private boolean usesOwnMicThread;
        private final Consumer<Exception> onError;

        public VoiceThread(Consumer<Exception> onError) {
            this.onError = onError;
            this.running = true;
            setDaemon(true);
            setName("VoiceTestingThread");
            setUncaughtExceptionHandler(new VoicechatUncaughtExceptionHandler());

            micThread = client != null ? client.getMicThread() : null;
            if (micThread == null) {
                micThread = new MicThread(client, null, e -> Voicechat.LOGGER.error("Microphone testing error", e));
                usesOwnMicThread = true;
            }

            updateLastRender();
            setMicLocked(true);
            if (usesOwnMicThread) {
                micThread.start();
            }
        }

        @Override
        public void run() {
            SoundManager soundManager = client != null ? client.getSoundManager() : null;
            boolean ownSoundManager = soundManager == null;
            Speaker speaker = null;
            try {
                if (ownSoundManager) {
                    soundManager = SoundManager.create();
                }
                speaker = SpeakerManager.createSpeaker(soundManager, null);

                while (running) {
                    if (Utils.getMilliseconds() - lastRender > 500L) {
                        break;
                    }
                    if (micThread.isClosed() || soundManager.isClosing()) {
                        break;
                    }
                    if (micListener != null && !micThread.isMicrophoneAvailable()) {
                        micListener.onStop();
                    }
                    short[] buff = raw ? micThread.pollMic() : micThread.pollProcessedAudio(true);
                    if (buff == null) {
                        continue;
                    }

                    if (micListener != null) {
                        micListener.onMicValue(AudioUtils.getHighestAudioLevel(buff));
                    }

                    if (raw || micThread.shouldTransmitAudio()) {
                        speaker.play(buff, VoicechatClient.CLIENT_CONFIG.voiceChatVolume.get().floatValue(), null);
                    }
                }
            } catch (SpeakerException e) {
                onError.accept(e);
            } finally {
                if (speaker != null) {
                    speaker.close();
                }
                if (ownSoundManager && soundManager != null) {
                    soundManager.close();
                }
                if (usesOwnMicThread) {
                    micThread.close();
                } else {
                    setMicLocked(false);
                }
                if (micListener != null) {
                    micListener.onStop();
                }
                setMicActive(false);
                Voicechat.LOGGER.info("Mic test audio channel closed");
            }
        }

        public void updateLastRender() {
            lastRender = Utils.getMilliseconds();
        }

        private void setMicLocked(boolean locked) {
            micThread.setMicrophoneLocked(locked);
        }

        public void close() {
            if (!running) {
                return;
            }
            Voicechat.LOGGER.info("Stopping mic test audio channel");
            running = false;
            try {
                join();
            } catch (InterruptedException e) {
                Voicechat.LOGGER.warn("Failed to close microphone", e);
            }
        }
    }

    public interface MicListener {
        void onMicValue(double dB);

        void onStop();
    }
}
