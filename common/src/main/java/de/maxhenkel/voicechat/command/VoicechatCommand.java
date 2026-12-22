package de.maxhenkel.voicechat.command;

import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.intercompatibility.CommonCompatibilityManager;
import de.maxhenkel.voicechat.permission.Permission;
import de.maxhenkel.voicechat.permission.PermissionManager;
import de.maxhenkel.voicechat.util.FallbackTranslations;
import de.maxhenkel.voicechat.voice.common.PlayerState;
import de.maxhenkel.voicechat.voice.server.ClientConnection;
import de.maxhenkel.voicechat.voice.server.Group;
import de.maxhenkel.voicechat.voice.server.PingManager;
import de.maxhenkel.voicechat.voice.server.Server;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.Style;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraft.util.text.event.HoverEvent;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

public class VoicechatCommand extends CommandBase {

    public static final String VOICECHAT_COMMAND = "voicechat";

    @Override
    public String getName() {
        return VOICECHAT_COMMAND;
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/voicechat <help|test|invite|join|leave>";
    }

    @Override
    public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
        return true;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender commandSender, String[] args) throws CommandException {
        if (args.length >= 1) {
            if (args[0].equalsIgnoreCase("help")) {
                helpCommand(commandSender, args);
                return;
            } else if (args[0].equalsIgnoreCase("test")) {
                if (checkPermission(commandSender, PermissionManager.INSTANCE.ADMIN_PERMISSION)) {
                    testCommand(commandSender, args);
                    return;
                }
            } else if (args[0].equalsIgnoreCase("invite")) {
                if (checkNoVoicechat(commandSender)) {
                    return;
                }
                inviteCommand((EntityPlayerMP) commandSender, args);
                return;
            } else if (args[0].equalsIgnoreCase("join")) {
                if (checkNoVoicechat(commandSender)) {
                    return;
                }
                joinCommand((EntityPlayerMP) commandSender, args);
                return;
            } else if (args[0].equalsIgnoreCase("leave")) {
                if (checkNoVoicechat(commandSender)) {
                    return;
                }
                leaveCommand((EntityPlayerMP) commandSender);
                return;
            }
        }
        helpCommand(commandSender, args);
    }

    private boolean helpCommand(ICommandSender commandSender, String[] args) {
        commandSender.sendMessage(new TextComponentString("/voicechat [help]"));
        commandSender.sendMessage(new TextComponentString("/voicechat [test] <target>"));
        commandSender.sendMessage(new TextComponentString("/voicechat [invite] <target>"));
        commandSender.sendMessage(new TextComponentString("/voicechat [join] <group> [<password>]"));
        commandSender.sendMessage(new TextComponentString("/voicechat [leave]"));
        return true;
    }

    private boolean testCommand(ICommandSender commandSender, String[] args) {
        if (args.length < 2) {
            return false;
        }

        EntityPlayerMP player = commandSender.getServer().getPlayerList().getPlayerByUsername(args[1]);

        if (player == null) {
            commandSender.sendMessage(new TextComponentTranslation("commands.generic.player.notFound", args[1]));
            return true;
        }

        if (!Voicechat.SERVER.isCompatible(player)) {
            commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.player_no_voicechat", player.getDisplayName(), new TextComponentString(CommonCompatibilityManager.INSTANCE.getModName())));
            return true;
        }

        ClientConnection clientConnection = Voicechat.SERVER.getServer().getConnections().get(player.getUniqueID());

        if (clientConnection == null) {
            commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.client_not_connected"));
            return true;
        }

        boolean started = Voicechat.SERVER.getServer().getPingManager().startTest(clientConnection, new PingManager.PingListener() {

            @Override
            public void onFinish(int received, int sent, long averagePingMilliseconds) {
                CommonCompatibilityManager.INSTANCE.execute(commandSender.getServer(), () -> {
                    if (received <= 0) {
                        commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.test_timed_out", new TextComponentString(String.valueOf(sent))));
                        return;
                    }
                    int packetLoss = (sent - received) * 100 / sent;
                    commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.test_success"));
                    commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.test_round_trip", new TextComponentString(String.valueOf(averagePingMilliseconds))));
                    commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.test_packet_loss", new TextComponentString(String.valueOf(packetLoss)), new TextComponentString(String.valueOf(received)), new TextComponentString(String.valueOf(sent))));
                });
            }

            @Override
            public void onDisconnect() {
                CommonCompatibilityManager.INSTANCE.execute(commandSender.getServer(), () -> commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.client_not_connected")));
            }

            @Override
            public void onError(Throwable t) {
                Voicechat.LOGGER.warn("Failed to send ping", t);
                String error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                CommonCompatibilityManager.INSTANCE.execute(commandSender.getServer(), () -> commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.test_failed", new TextComponentString(error))));
            }
        });
        if (!started) {
            commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.test_already_running"));
            return true;
        }
        commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.test_starting", new TextComponentString(String.valueOf(PingManager.MAX_TEST_SECONDS))));
        return true;
    }

    private boolean inviteCommand(EntityPlayerMP commandSender, String[] args) {
        if (args.length < 2) {
            return false;
        }

        EntityPlayerMP player = parsePlayer(commandSender, args[1]);

        if (player == null) {
            commandSender.sendMessage(new TextComponentTranslation("commands.generic.player.notFound", args[1]));
            return true;
        }

        PlayerState state = Voicechat.SERVER.getServer().getPlayerStateManager().getState(commandSender.getUniqueID());

        if (state == null || !state.hasGroup()) {
            commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.not_in_group"));
            return true;
        }

        Group group = Voicechat.SERVER.getServer().getGroupManager().getGroup(state.getGroup());
        if (group == null) {
            return true;
        }

        if (!Voicechat.SERVER.isCompatible(player)) {
            commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.player_no_voicechat", player.getDisplayName(), new TextComponentString(CommonCompatibilityManager.INSTANCE.getModName())));
            return true;
        }

        String passwordSuffix = group.getPassword() == null ? "" : String.format(" \"%s\"", group.getPassword().replace("\\", "\\\\").replace("\"", "\\\""));
        player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.invite",
                new TextComponentString(commandSender.getName()),
                new TextComponentString(group.getName()).setStyle(new Style().setColor(TextFormatting.GRAY)),
                new TextComponentString("[").appendSibling(
                        FallbackTranslations.translatable(player, "message.voicechat.accept_invite")
                                .setStyle(new Style()
                                        .setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/voicechat join " + group.getId().toString() + passwordSuffix))
                                        .setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, FallbackTranslations.translatable(player, "message.voicechat.accept_invite.hover")))
                                        .setColor(TextFormatting.GREEN)
                                ).appendText("]").setStyle(new Style().setColor(TextFormatting.GREEN))
                )));
        commandSender.sendMessage(FallbackTranslations.translatable(commandSender, "message.voicechat.invite_successful", new TextComponentString(player.getName())));

        return true;
    }

    private boolean joinCommand(EntityPlayerMP player, String[] args) {
        String input = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
        if (input.isEmpty()) {
            return false;
        }

        UUID groupUUID;
        int groupEnd;
        if (input.startsWith("\"")) {
            StringBuilder groupName = new StringBuilder();
            groupEnd = readQuoted(input, groupName);
            groupUUID = getGroupUUID(player, Voicechat.SERVER.getServer(), groupName.toString());
        } else {
            groupEnd = input.indexOf(' ');
            if (groupEnd < 0) {
                groupEnd = input.length();
            }
            String group = input.substring(0, groupEnd);
            try {
                groupUUID = UUID.fromString(group);
            } catch (Exception e) {
                groupUUID = getGroupUUID(player, Voicechat.SERVER.getServer(), group);
            }
        }

        if (groupUUID == null) {
            return true;
        }

        String rest = input.substring(groupEnd).trim();
        String password = null;
        if (rest.startsWith("\"")) {
            StringBuilder sb = new StringBuilder();
            readQuoted(rest, sb);
            password = sb.toString();
        } else if (!rest.isEmpty()) {
            password = rest;
        }

        joinGroup(player, groupUUID, password);
        return true;
    }

    private static int readQuoted(String input, StringBuilder value) {
        int i = 1;
        for (; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '"') {
                return i + 1;
            }
            if (c == '\\' && i + 1 < input.length()) {
                i++;
                c = input.charAt(i);
            }
            value.append(c);
        }
        return i;
    }

    private UUID getGroupUUID(EntityPlayerMP player, Server server, String groupName) {
        List<Group> groups = server.getGroupManager().getGroups().values().stream().filter(group -> group.getName().equals(groupName)).collect(Collectors.toList());

        if (groups.isEmpty()) {
            player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.group_does_not_exist"));
            return null;
        }

        if (groups.size() > 1) {
            player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.group_name_not_unique"));
            return null;
        }

        return groups.get(0).getId();
    }

    private static void joinGroup(EntityPlayerMP player, UUID groupID, @Nullable String password) {
        if (!Voicechat.SERVER_CONFIG.groupsEnabled.get()) {
            player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.groups_disabled"));
            return;
        }

        Server server = Voicechat.SERVER.getServer();

        if (!PermissionManager.INSTANCE.GROUPS_PERMISSION.hasPermission(player)) {
            player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.no_group_permission"));
            return;
        }

        Group group = server.getGroupManager().getGroup(groupID);

        if (group == null) {
            player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.group_does_not_exist"));
            return;
        }

        if (!server.getGroupManager().joinGroup(group, player, password)) {
            player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.join_failed"));
            return;
        }
        player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.join_successful", new TextComponentString(group.getName()).setStyle(new Style().setColor(TextFormatting.GREEN))));
    }

    private boolean leaveCommand(EntityPlayerMP player) {
        if (!Voicechat.SERVER_CONFIG.groupsEnabled.get()) {
            player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.groups_disabled"));
            return true;
        }

        Server server = Voicechat.SERVER.getServer();
        PlayerState state = server.getPlayerStateManager().getState(player.getUniqueID());
        if (state == null || !state.hasGroup()) {
            player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.not_in_group"));
            return true;
        }

        if (!server.getGroupManager().leaveGroup(player)) {
            player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.leave_failed"));
            return true;
        }
        player.sendMessage(FallbackTranslations.translatable(player, "message.voicechat.leave_successful"));
        return true;
    }

    private static boolean checkPermission(ICommandSender commandSender, Permission permission) {
        if (commandSender instanceof EntityPlayerMP) {
            return permission.hasPermission((EntityPlayerMP) commandSender);
        }
        return commandSender.canUseCommand(commandSender.getServer().getOpPermissionLevel(), VOICECHAT_COMMAND);
    }

    private static boolean checkNoVoicechat(ICommandSender commandSender) {
        if (commandSender instanceof EntityPlayerMP) {
            EntityPlayerMP player = (EntityPlayerMP) commandSender;
            if (Voicechat.SERVER.isCompatible(player)) {
                return false;
            }
            commandSender.sendMessage(new TextComponentString(String.format(Voicechat.TRANSLATIONS.voicechatNeededForCommandMessage.get(), CommonCompatibilityManager.INSTANCE.getModName())));
        } else {
            commandSender.sendMessage(new TextComponentString(Voicechat.TRANSLATIONS.playerCommandMessage.get()));
        }
        return true;
    }

    @Nullable
    public static EntityPlayerMP parsePlayer(ICommandSender commandSender, String playerArg) {
        EntityPlayerMP player = commandSender.getServer().getPlayerList().getPlayerByUsername(playerArg);
        if (player != null) {
            return player;
        }
        try {
            UUID uuid = UUID.fromString(playerArg);
            return commandSender.getServer().getPlayerList().getPlayerByUUID(uuid);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

}
