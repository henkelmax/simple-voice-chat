package de.maxhenkel.voicechat.testaddon;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.CreateGroupEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.InitializePlayerStateEvent;
import de.maxhenkel.voicechat.api.events.LeaveGroupEvent;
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

    public static void setForceMuted(UUID playerUuid, boolean forceMuted) {
        if (serverApi == null) {
            return;
        }
        serverApi.setForceMuted(plugin, playerUuid, forceMuted);
    }

    public static void setForceDisabled(UUID playerUuid, boolean forceDisabled) {
        if (serverApi == null) {
            return;
        }
        serverApi.setForceDisabled(plugin, playerUuid, forceDisabled);
    }

    public static void setHidden(UUID playerUuid, @Nullable UUID observerUuid, boolean hidden) {
        if (serverApi == null) {
            return;
        }
        if (hidden) {
            serverApi.hidePlayer(plugin, playerUuid, observerUuid);
        } else {
            serverApi.showPlayer(plugin, playerUuid, observerUuid);
        }
    }

    private void onInitializePlayerState(InitializePlayerStateEvent event) {
        UUID uuid = event.getPlayer().getUuid();
        if (TestAddon.HIDDEN.contains(uuid)) {
            event.getVoicechat().hidePlayer(this, uuid);
        }
        if (TestAddon.FORCE_MUTED.contains(uuid)) {
            event.getVoicechat().setForceMuted(this, uuid, true);
        }
        if (TestAddon.FORCE_DISABLED.contains(uuid)) {
            event.getVoicechat().setForceDisabled(this, uuid, true);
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
