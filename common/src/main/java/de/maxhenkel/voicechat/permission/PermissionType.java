package de.maxhenkel.voicechat.permission;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;

import javax.annotation.Nullable;

public enum PermissionType {

    EVERYONE, OPS;

    public boolean hasPermission(@Nullable ServerPlayer player) {
        return hasPermission(player == null ? null : player.permissions());
    }

    public boolean hasPermission(@Nullable PermissionSet permissions) {
        return switch (this) {
            case EVERYONE -> true;
            case OPS ->
                    permissions != null && permissions.hasPermission(new net.minecraft.server.permissions.Permission.HasCommandLevel(PermissionLevel.ADMINS));
        };
    }

}
