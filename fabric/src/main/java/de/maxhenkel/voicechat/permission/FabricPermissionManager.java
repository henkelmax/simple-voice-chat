package de.maxhenkel.voicechat.permission;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

public class FabricPermissionManager extends PermissionManager {

    @Override
    public Permission createPermissionInternal(String modId, String node, PermissionType type) {
        Identifier identifier = Identifier.fromNamespaceAndPath(modId, node);
        return new Permission() {
            @Override
            public boolean hasPermission(ServerPlayer player) {
                return player.checkPermission(identifier, fromPermissionType(type));
            }

            @Override
            public PermissionType getPermissionType() {
                return type;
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
