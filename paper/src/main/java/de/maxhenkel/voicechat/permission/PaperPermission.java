package de.maxhenkel.voicechat.permission;

import io.papermc.paper.command.brigadier.BukkitPermissionPredicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Predicate;

public class PaperPermission implements Permission {

    private final org.bukkit.permissions.Permission node;
    private final PermissionType type;

    public PaperPermission(org.bukkit.permissions.Permission node, PermissionType type) {
        this.node = node;
        this.type = type;
    }

    @Override
    public boolean hasPermission(ServerPlayer player) {
        return player.getBukkitEntity().hasPermission(node);
    }

    @Override
    public PermissionType getPermissionType() {
        return type;
    }

    @Override
    public Predicate<CommandSourceStack> getCommandRequirement() {
        return new BukkitPermissionPredicate<>(node.getName());
    }

    public org.bukkit.permissions.Permission getNode() {
        return node;
    }
}
