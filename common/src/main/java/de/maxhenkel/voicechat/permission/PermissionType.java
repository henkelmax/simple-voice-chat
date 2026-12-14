package de.maxhenkel.voicechat.permission;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.permissions.Permissions;

import javax.annotation.Nullable;

public enum PermissionType {

    EVERYONE, OPS;

    public boolean hasPermission(@Nullable ServerPlayer player) {
        return switch (this) {
            case EVERYONE -> true;
            case OPS ->
                    player != null && player.permissions().hasPermission(new net.minecraft.server.permissions.Permission.HasCommandLevel(PermissionLevel.ADMINS));
        };
    }

    public PermissionProviderCheck<CommandSourceStack> getCommandRequirement() {
        return switch (this) {
            case EVERYONE -> PermissionProviderCheck.ALWAYS_PASS.cast();
            case OPS -> Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN));
        };
    }

}
