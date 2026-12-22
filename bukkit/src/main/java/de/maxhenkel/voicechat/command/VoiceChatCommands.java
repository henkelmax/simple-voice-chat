package de.maxhenkel.voicechat.command;

import de.maxhenkel.voicechat.BuildConstants;
import de.maxhenkel.voicechat.Voicechat;
import de.maxhenkel.voicechat.net.NetManager;
import de.maxhenkel.voicechat.permission.PermissionManager;
import de.maxhenkel.voicechat.voice.common.PlayerState;
import de.maxhenkel.voicechat.voice.server.ClientConnection;
import de.maxhenkel.voicechat.voice.server.Group;
import de.maxhenkel.voicechat.voice.server.PingManager;
import de.maxhenkel.voicechat.voice.server.Server;
import de.maxhenkel.voicechat.voice.server.ServerPlayerManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

public class VoiceChatCommands implements CommandExecutor, TabCompleter {

    public static final String VOICECHAT_COMMAND = "voicechat";

    @Override
    public boolean onCommand(CommandSender commandSender, Command command, String label, String[] args) {
        if (args.length < 1 || args[0].equalsIgnoreCase("help")) {
            return helpCommand(commandSender, command, label, args);
        }
        if (args[0].equalsIgnoreCase("test")) {
            if (!commandSender.hasPermission(PermissionManager.ADMIN_PERMISSION)) {
                return true;
            }
            return testCommand(commandSender, command, label, args);
        }
        if (args[0].equalsIgnoreCase("invite")) {
            if (checkNoVoicechat(commandSender)) {
                return true;
            }
            return inviteCommand((Player) commandSender, command, label, args);
        }
        if (args[0].equalsIgnoreCase("join")) {
            if (checkNoVoicechat(commandSender)) {
                return true;
            }
            return joinCommand((Player) commandSender, command, label, args);
        }
        if (args[0].equalsIgnoreCase("leave")) {
            if (checkNoVoicechat(commandSender)) {
                return true;
            }
            return leaveCommand((Player) commandSender, command, label, args);
        }
        return helpCommand(commandSender, command, label, args);
    }

    @Nullable
    @Override
    public List<String> onTabComplete(CommandSender commandSender, Command command, String label, String[] args) {
        if (args.length == 1) {
            return tabCompleteList(args[0], Arrays.asList("help", "test", "invite", "join", "leave"));
        }

        if (args.length == 2) {
            String arg = args[0];
            if (arg.equals("test") || arg.equals("invite")) {
                return null;
            } else if (arg.startsWith("join")) {
                return tabCompleteList(args[1], getGroupNameSuggestions());
            }
        }

        if (args.length == 3) {
            String arg = args[0];
            if (arg.startsWith("join")) {
                return Collections.emptyList();
            }
        }

        return Collections.emptyList();
    }

    private List<String> tabCompleteList(String arg, List<String> list) {
        return list.stream().filter(s -> s.startsWith(arg)).collect(Collectors.toList());
    }

    public static List<String> getGroupNameSuggestions() {
        Server server = Voicechat.SERVER.getServer();
        if (server == null) {
            return Collections.emptyList();
        }
        return server.getGroupManager().getGroups().values().stream().map(Group::getName).distinct().map(s -> {
            if (s.contains(" ") || s.startsWith("\"")) {
                return String.format("\"%s\"", s.replace("\\", "\\\\").replace("\"", "\\\""));
            }
            return s;
        }).collect(Collectors.toList());
    }

    private boolean helpCommand(CommandSender commandSender, Command command, String label, String[] args) {
        commandSender.sendMessage("/voicechat [help]");
        commandSender.sendMessage("/voicechat [test] <target>");
        commandSender.sendMessage("/voicechat [invite] <target>");
        commandSender.sendMessage("/voicechat [join] <group> [<password>]");
        commandSender.sendMessage("/voicechat [leave]");
        return true;
    }

    private boolean testCommand(CommandSender commandSender, Command command, String label, String[] args) {
        if (args.length < 2) {
            return false;
        }

        Player player = parsePlayer(commandSender, args[1]);

        if (player == null) {
            NetManager.sendMessage(commandSender, "message.voicechat.player_not_found");
            return true;
        }

        if (!Voicechat.SERVER.isCompatible(player)) {
            NetManager.sendMessage(commandSender, "message.voicechat.player_no_voicechat", player.getDisplayName(), BuildConstants.PLUGIN_NAME);
            return true;
        }

        ClientConnection clientConnection = Voicechat.SERVER.getServer().getConnections().get(player.getUniqueId());

        if (clientConnection == null) {
            NetManager.sendMessage(commandSender, "message.voicechat.client_not_connected");
            return true;
        }

        boolean started = Voicechat.SERVER.getServer().getPingManager().startTest(clientConnection, new PingManager.PingListener() {

            @Override
            public void onFinish(int received, int sent, long averagePingMilliseconds) {
                Voicechat.compatibility.runTask(() -> {
                    if (received <= 0) {
                        NetManager.sendMessage(commandSender, "message.voicechat.test_timed_out", String.valueOf(sent));
                        return;
                    }
                    int packetLoss = (sent - received) * 100 / sent;
                    NetManager.sendMessage(commandSender, "message.voicechat.test_success");
                    NetManager.sendMessage(commandSender, "message.voicechat.test_round_trip", String.valueOf(averagePingMilliseconds));
                    NetManager.sendMessage(commandSender, "message.voicechat.test_packet_loss", String.valueOf(packetLoss), String.valueOf(received), String.valueOf(sent));
                });
            }

            @Override
            public void onDisconnect() {
                Voicechat.compatibility.runTask(() -> NetManager.sendMessage(commandSender, "message.voicechat.client_not_connected"));
            }

            @Override
            public void onError(Throwable t) {
                Voicechat.LOGGER.warn("Failed to send ping", t);
                String error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                Voicechat.compatibility.runTask(() -> NetManager.sendMessage(commandSender, "message.voicechat.test_failed", error));
            }
        });
        if (!started) {
            NetManager.sendMessage(commandSender, "message.voicechat.test_already_running");
            return true;
        }
        NetManager.sendMessage(commandSender, "message.voicechat.test_starting", String.valueOf(PingManager.MAX_TEST_SECONDS));
        return true;
    }

    private boolean inviteCommand(Player commandSender, Command command, String label, String[] args) {
        if (args.length < 2) {
            return false;
        }

        Player player = parsePlayer(commandSender, args[1]);

        if (player == null || !Voicechat.compatibility.canSee(commandSender, player)) {
            NetManager.sendMessage(commandSender, "message.voicechat.player_not_found");
            return true;
        }

        PlayerState state = Voicechat.SERVER.getServer().getPlayerStateManager().getState(commandSender.getUniqueId());

        if (state == null || !state.hasGroup()) {
            NetManager.sendMessage(commandSender, "message.voicechat.not_in_group");
            return true;
        }

        Group group = Voicechat.SERVER.getServer().getGroupManager().getGroup(state.getGroup());
        if (group == null) {
            return true;
        }

        if (!Voicechat.SERVER.isCompatible(player)) {
            NetManager.sendMessage(commandSender, "message.voicechat.player_no_voicechat", player.getDisplayName(), BuildConstants.PLUGIN_NAME);
            return true;
        }

        String passwordSuffix = group.getPassword() == null ? "" : String.format(" \"%s\"", group.getPassword().replace("\\", "\\\\").replace("\"", "\\\""));
        String cmd = "/voicechat join " + group.getId().toString() + passwordSuffix;
        Voicechat.compatibility.sendInviteMessage(player, commandSender, group.getName(), cmd);

        NetManager.sendMessage(commandSender, "message.voicechat.invite_successful", player.getName());

        return true;
    }

    private boolean joinCommand(Player commandSender, Command command, String label, String[] args) {
        String input = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim();
        if (input.isEmpty()) {
            return false;
        }

        UUID groupUUID;
        int groupEnd;
        if (input.startsWith("\"")) {
            StringBuilder groupName = new StringBuilder();
            groupEnd = readQuoted(input, groupName);
            groupUUID = getGroupUUID(commandSender, Voicechat.SERVER.getServer(), groupName.toString());
        } else {
            groupEnd = input.indexOf(' ');
            if (groupEnd < 0) {
                groupEnd = input.length();
            }
            String group = input.substring(0, groupEnd);
            try {
                groupUUID = UUID.fromString(group);
            } catch (Exception e) {
                groupUUID = getGroupUUID(commandSender, Voicechat.SERVER.getServer(), group);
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

        joinGroup(commandSender, groupUUID, password);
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

    private UUID getGroupUUID(Player commandSender, Server server, String groupName) {
        List<Group> groups = server.getGroupManager().getGroups().values().stream().filter(group -> group.getName().equals(groupName)).collect(Collectors.toList());

        if (groups.isEmpty()) {
            NetManager.sendMessage(commandSender, "message.voicechat.group_does_not_exist");
            return null;
        }

        if (groups.size() > 1) {
            NetManager.sendMessage(commandSender, "message.voicechat.group_name_not_unique");
            return null;
        }

        return groups.get(0).getId();
    }

    private static void joinGroup(Player commandSender, UUID groupID, @Nullable String password) {
        if (!Voicechat.SERVER_CONFIG.groupsEnabled.get()) {
            NetManager.sendMessage(commandSender, "message.voicechat.groups_disabled");
            return;
        }

        Server server = Voicechat.SERVER.getServer();

        if (!commandSender.hasPermission(PermissionManager.GROUPS_PERMISSION)) {
            NetManager.sendMessage(commandSender, "message.voicechat.no_group_permission");
            return;
        }

        Group group = server.getGroupManager().getGroup(groupID);

        if (group == null) {
            NetManager.sendMessage(commandSender, "message.voicechat.group_does_not_exist");
            return;
        }

        if (!server.getGroupManager().joinGroup(group, commandSender, password)) {
            NetManager.sendMessage(commandSender, "message.voicechat.join_failed");
            return;
        }
        NetManager.sendMessage(commandSender, "message.voicechat.join_successful", group.getName()); //TODO Make group name green
    }

    private boolean leaveCommand(Player commandSender, Command command, String label, String[] args) {
        if (!Voicechat.SERVER_CONFIG.groupsEnabled.get()) {
            NetManager.sendMessage(commandSender, "message.voicechat.groups_disabled");
            return true;
        }

        Server server = Voicechat.SERVER.getServer();
        PlayerState state = server.getPlayerStateManager().getState(commandSender.getUniqueId());
        if (state == null || !state.hasGroup()) {
            NetManager.sendMessage(commandSender, "message.voicechat.not_in_group");
            return true;
        }

        if (!server.getGroupManager().leaveGroup(commandSender)) {
            NetManager.sendMessage(commandSender, "message.voicechat.leave_failed");
            return true;
        }
        NetManager.sendMessage(commandSender, "message.voicechat.leave_successful");
        return true;
    }

    private static boolean checkNoVoicechat(CommandSender commandSender) {
        if (commandSender instanceof Player) {
            if (Voicechat.SERVER.isCompatible((Player) commandSender)) {
                return false;
            }
            commandSender.sendMessage(String.format(Voicechat.TRANSLATIONS.voicechatNeededForCommandMessage.get(), "Simple Voice Chat"));
        } else {
            commandSender.sendMessage(Voicechat.TRANSLATIONS.playerCommandMessage.get());
        }
        return true;
    }

    @Nullable
    public static Player parsePlayer(CommandSender commandSender, String playerArg) {
        Player player = commandSender.getServer().getPlayer(playerArg);
        if (player != null) {
            return player;
        }
        try {
            UUID uuid = UUID.fromString(playerArg);
            return ServerPlayerManager.getPlayer(uuid);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}