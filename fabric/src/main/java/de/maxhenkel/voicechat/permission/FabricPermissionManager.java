package de.maxhenkel.voicechat.permission;

import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.function.Predicate;

public class FabricPermissionManager extends PermissionManager {

    @Override
    public Permission createPermissionInternal(String modId, String node, PermissionType type) {
        Identifier identifier = Identifier.fromNamespaceAndPath(modId, node);
        Predicate<CommandSourceStack> commandRequirement = PermissionPredicates.require(identifier, fromPermissionType(type));
        return new Permission() {
            @Override
            public boolean hasPermission(ServerPlayer player) {
                return player.checkPermission(identifier, fromPermissionType(type));
            }

            @Override
            public PermissionType getPermissionType() {
                return type;
            }

            @Override
            public Predicate<CommandSourceStack> getCommandRequirement() {
                return commandRequirement;
            }
        };
    }

    private PermissionLevel fromPermissionType(PermissionType type) {
        return switch (type) {
            case OPS -> PermissionLevel.ADMINS;
            default -> PermissionLevel.ALL;
        };
    }

}
