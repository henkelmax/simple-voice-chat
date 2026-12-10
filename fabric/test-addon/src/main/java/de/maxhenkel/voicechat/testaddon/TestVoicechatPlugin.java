package de.maxhenkel.voicechat.testaddon;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.CreateGroupEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.InitializePlayerStateEvent;
import de.maxhenkel.voicechat.api.events.LeaveGroupEvent;
import de.maxhenkel.voicechat.api.events.PlayerForcedStateEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;

import javax.annotation.Nullable;
import java.util.UUID;

public class TestVoicechatPlugin implements VoicechatPlugin {

    private static VoicechatServerApi serverApi;
    private static TestVoicechatPlugin plugin;

    @Override
    public String getPluginId() {
        return "voicechat_test_addon";
    }

    @Override
    public void initialize(VoicechatApi api) {
        plugin = this;
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, event -> serverApi = event.getVoicechat());
        registration.registerEvent(PlayerForcedStateEvent.class, this::onForcedState);
        registration.registerEvent(InitializePlayerStateEvent.class, this::onInitializePlayerState);
        registration.registerEvent(LeaveGroupEvent.class, this::onLeaveGroup);
        registration.registerEvent(CreateGroupEvent.class, this::onCreateGroup);
    }

    public static boolean registerVolumeCategory(String id, String name, @Nullable String parent) {
        if (serverApi == null) {
            return false;
        }
        serverApi.registerVolumeCategory(serverApi.volumeCategoryBuilder()
                .setId(id)
                .setName(name)
                .setParent(parent)
                .build());
        return true;
    }

    public static void evaluateForcedState(UUID playerUuid) {
        if (serverApi == null) {
            return;
        }
        VoicechatConnection connection = serverApi.getConnectionOf(playerUuid);
        if (connection != null) {
            connection.evaluateForcedState();
        }
    }

    public static void updateHidden(UUID playerUuid) {
        if (serverApi == null) {
            return;
        }
        if (TestAddon.HIDDEN.contains(playerUuid)) {
            serverApi.hidePlayer(plugin, playerUuid);
        } else {
            serverApi.showPlayer(plugin, playerUuid);
        }
    }

    public static void setHiddenFrom(UUID playerUuid, UUID observerUuid, boolean hidden) {
        if (serverApi == null) {
            return;
        }
        if (hidden) {
            serverApi.hidePlayer(plugin, playerUuid, observerUuid);
        } else {
            serverApi.showPlayer(plugin, playerUuid, observerUuid);
        }
    }

    private void onForcedState(PlayerForcedStateEvent event) {
        UUID uuid = event.getConnection().getPlayer().getUuid();
        if (TestAddon.FORCE_MUTED.contains(uuid)) {
            event.forceMute();
        }
        if (TestAddon.FORCE_DISABLED.contains(uuid)) {
            event.forceDisable();
        }
    }

    private void onInitializePlayerState(InitializePlayerStateEvent event) {
        UUID uuid = event.getPlayer().getUuid();
        if (TestAddon.HIDDEN.contains(uuid)) {
            event.getVoicechat().hidePlayer(this, uuid);
        }
    }

    private void onLeaveGroup(LeaveGroupEvent event) {
        if (TestAddon.PREVENT_LEAVE_GROUP.contains(event.getConnection().getPlayer().getUuid())) {
            event.cancel();
        }
    }

    private void onCreateGroup(CreateGroupEvent event) {
        VoicechatConnection connection = event.getConnection();
        if (connection != null && TestAddon.PREVENT_CREATE_GROUP.contains(connection.getPlayer().getUuid())) {
            event.cancel();
        }
    }

}
