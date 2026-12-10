package de.maxhenkel.voicechat.plugins.impl.events;

import de.maxhenkel.voicechat.api.ServerPlayer;
import de.maxhenkel.voicechat.api.events.InitializePlayerStateEvent;

public class InitializePlayerStateEventImpl extends ServerEventImpl implements InitializePlayerStateEvent {

    private final ServerPlayer player;

    public InitializePlayerStateEventImpl(ServerPlayer player) {
        this.player = player;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }

    @Override
    public ServerPlayer getPlayer() {
        return player;
    }
}
