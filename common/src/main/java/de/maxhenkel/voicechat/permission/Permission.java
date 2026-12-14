package de.maxhenkel.voicechat.permission;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Predicate;

public interface Permission {

    boolean hasPermission(ServerPlayer player);

    PermissionType getPermissionType();

    Predicate<CommandSourceStack> getCommandRequirement();

}
