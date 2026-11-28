package dev.moneysmp;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

public final class MonumentCommand implements CommandExecutor, TabCompleter {
    private final MonumentManager monuments;

    public MonumentCommand(MonumentManager monuments) {
        this.monuments = monuments;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            List<String> names = monuments.names();
            sender.sendMessage("§d§lSeason Monuments §7(" + names.size() + ")");
            if (names.isEmpty()) sender.sendMessage("§7No monuments have been configured.");
            else for (String name : names) sender.sendMessage(monuments.status(name));
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("status") && args.length == 2) {
            String status = monuments.status(args[1]);
            sender.sendMessage(status == null ? "§cUnknown monument." : status);
            return true;
        }
        if (!sender.hasPermission("moneysmp.admin")) {
            sender.sendMessage("§cYou do not have permission to manage monuments.");
            return true;
        }
        if (sub.equals("set") && args.length == 2) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("§cOnly a player can set a monument location.");
                return true;
            }
            if (monuments.set(args[1], player.getLocation())) sender.sendMessage("§aMonument '" + args[1] + "' set at your location.");
            else sender.sendMessage("§cInvalid name or could not save monument. Use 1–24 letters, numbers, _ or -.");
            return true;
        }
        if (sub.equals("remove") && args.length == 2) {
            sender.sendMessage(monuments.remove(args[1]) ? "§aMonument removed." : "§cUnknown monument or save failure.");
            return true;
        }
        sender.sendMessage("§eUsage: /monument <list|status <name>|set <name>|remove <name>>");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("list", "status", "set", "remove").stream()
                .filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if (args.length == 2 && (args[0].equalsIgnoreCase("status") || args[0].equalsIgnoreCase("remove"))) {
            return monuments.names().stream().filter(n -> n.toLowerCase(Locale.ROOT)
                    .startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }
}
