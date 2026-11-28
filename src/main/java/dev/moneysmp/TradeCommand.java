package dev.moneysmp;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

public final class TradeCommand implements CommandExecutor, TabCompleter {
    private final TradeManager trades;

    public TradeCommand(TradeManager trades) { this.trades = trades; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can trade.");
            return true;
        }
        if (args.length == 0) {
            player.sendMessage("§e/trade <player> | accept | offer | money <amount> | confirm | cancel");
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "accept" -> trades.accept(player);
            case "offer" -> trades.offer(player);
            case "confirm" -> trades.confirm(player);
            case "cancel" -> trades.cancel(player);
            case "money" -> {
                if (args.length != 2) {
                    player.sendMessage("§eUsage: /trade money <amount>");
                    return true;
                }
                long cents = parseCents(args[1]);
                if (cents <= 0) player.sendMessage("§cEnter a positive amount with up to two decimal places.");
                else trades.offerMoney(player, cents);
            }
            default -> {
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) player.sendMessage("§cThat player must be online.");
                else trades.request(player, target);
            }
        }
        return true;
    }

    private long parseCents(String input) {
        try {
            BigDecimal amount = new BigDecimal(input);
            if (amount.signum() <= 0 || amount.scale() > 2) return -1;
            return amount.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
        } catch (RuntimeException exception) { return -1; }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>(List.of("accept", "offer", "money", "confirm", "cancel"));
            for (Player online : Bukkit.getOnlinePlayers()) options.add(online.getName());
            return options.stream().filter(value -> value.toLowerCase().startsWith(args[0].toLowerCase())).toList();
        }
        return List.of();
    }
}
