package dev.moneysmp;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class TradeManager {
    private record Request(UUID sender, long expires) {}

    private static final class Session {
        final UUID a;
        final UUID b;
        ItemStack offerA;
        ItemStack offerB;
        long moneyA;
        long moneyB;
        boolean confirmA;
        boolean confirmB;

        Session(UUID a, UUID b) { this.a = a; this.b = b; }
    }

    private final EconomyManager economy;
    private final Map<UUID, Request> requests = new HashMap<>();
    private final Map<UUID, Session> sessions = new HashMap<>();

    public TradeManager(EconomyManager economy) {
        this.economy = economy;
    }

    public void request(Player from, Player to) {
        if (from.equals(to)) {
            from.sendMessage("§cYou cannot trade with yourself.");
            return;
        }
        if (sessions.containsKey(from.getUniqueId()) || sessions.containsKey(to.getUniqueId())) {
            from.sendMessage("§cOne of you is already trading.");
            return;
        }
        requests.put(to.getUniqueId(), new Request(from.getUniqueId(), System.currentTimeMillis() + 60_000));
        from.sendMessage("§aTrade request sent to " + to.getName() + ".");
        to.sendMessage("§e" + from.getName() + " wants to trade. Use /trade accept within 60 seconds.");
    }

    public void accept(Player target) {
        Request request = requests.remove(target.getUniqueId());
        if (request == null || request.expires() < System.currentTimeMillis()) {
            target.sendMessage("§cYou have no active trade request.");
            return;
        }
        Player sender = Bukkit.getPlayer(request.sender());
        if (sender == null) {
            target.sendMessage("§cThat player is no longer online.");
            return;
        }
        if (sessions.containsKey(sender.getUniqueId()) || sessions.containsKey(target.getUniqueId())) {
            target.sendMessage("§cOne of you is already trading.");
            return;
        }
        Session session = new Session(sender.getUniqueId(), target.getUniqueId());
        sessions.put(session.a, session);
        sessions.put(session.b, session);
        sender.sendMessage("§aTrade started with " + target.getName() + ". Use /trade offer while holding an item, and/or /trade money <amount>.");
        target.sendMessage("§aTrade started with " + sender.getName() + ". Use /trade offer while holding an item, and/or /trade money <amount>.");
    }

    public void offer(Player player) {
        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.sendMessage("§cYou are not in a trade.");
            return;
        }
        boolean isA = player.getUniqueId().equals(session.a);
        if ((isA ? session.offerA : session.offerB) != null) {
            player.sendMessage("§cYou already offered an item.");
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            player.sendMessage("§cHold the item stack you want to offer.");
            return;
        }
        ItemStack copy = hand.clone();
        if (isA) session.offerA = copy;
        else session.offerB = copy;
        session.confirmA = false;
        session.confirmB = false;
        notify(session, "§e" + player.getName() + " offered " + copy.getAmount() + "x " + copy.getType().name()
                + ". The item stays in their inventory until both players confirm.");
    }

    public void offerMoney(Player player, long amountCents) {
        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.sendMessage("§cYou are not in a trade.");
            return;
        }
        if (amountCents <= 0) {
            player.sendMessage("§cEnter a positive amount.");
            return;
        }
        boolean isA = player.getUniqueId().equals(session.a);
        if ((isA ? session.moneyA : session.moneyB) > 0) {
            player.sendMessage("§cYou already offered money.");
            return;
        }
        if (economy.getBalanceCents(player.getUniqueId()) < amountCents) {
            player.sendMessage("§cYou do not have enough money for that offer.");
            return;
        }
        if (isA) session.moneyA = amountCents;
        else session.moneyB = amountCents;
        session.confirmA = false;
        session.confirmB = false;
        notify(session, "§e" + player.getName() + " offered $" + EconomyManager.format(amountCents)
                + ". Money moves only after both players confirm.");
    }

    public void confirm(Player player) {
        Session session = sessions.get(player.getUniqueId());
        if (session == null) {
            player.sendMessage("§cYou are not in a trade.");
            return;
        }
        if (!hasOffer(session, true) || !hasOffer(session, false)) {
            player.sendMessage("§cBoth players must offer at least one item or money.");
            return;
        }
        if (player.getUniqueId().equals(session.a)) session.confirmA = true;
        else session.confirmB = true;
        notify(session, "§e" + player.getName() + " confirmed (" + (session.confirmA ? "yes" : "no")
                + " / " + (session.confirmB ? "yes" : "no") + ").");
        if (session.confirmA && session.confirmB) complete(session);
    }

    public void cancel(Player player) {
        Session session = sessions.get(player.getUniqueId());
        if (session != null) {
            cancelSession(session, "§cTrade cancelled.");
            return;
        }
        requests.remove(player.getUniqueId());
        requests.values().removeIf(request -> request.sender().equals(player.getUniqueId()));
        player.sendMessage("§eTrade request cancelled.");
    }

    public void quit(Player player) {
        requests.remove(player.getUniqueId());
        requests.values().removeIf(request -> request.sender().equals(player.getUniqueId()));
        Session session = sessions.get(player.getUniqueId());
        if (session == null) return;
        UUID partnerId = player.getUniqueId().equals(session.a) ? session.b : session.a;
        Player partner = Bukkit.getPlayer(partnerId);
        remove(session);
        if (partner != null) partner.sendMessage("§cTrade cancelled because a player disconnected.");
    }

    private void complete(Session session) {
        Player a = Bukkit.getPlayer(session.a);
        Player b = Bukkit.getPlayer(session.b);
        if (a == null || b == null) {
            cancelSession(session, "§cTrade cancelled because a player disconnected.");
            return;
        }

        long net;
        try { net = Math.subtractExact(session.moneyA, session.moneyB); }
        catch (ArithmeticException exception) {
            cancelSession(session, "§cTrade cancelled because the money offer was invalid.");
            return;
        }
        if (!hasExactOffer(a, session.offerA) || !hasExactOffer(b, session.offerB)) {
            cancelSession(session, "§cTrade cancelled because an offered item is no longer in its owner's inventory.");
            return;
        }
        if (!removeExactOffer(a, session.offerA)) {
            cancelSession(session, "§cTrade cancelled because an offered item could not be reserved.");
            return;
        }
        if (!removeExactOffer(b, session.offerB)) {
            giveOrDrop(a, session.offerA);
            cancelSession(session, "§cTrade cancelled because an offered item could not be reserved.");
            return;
        }

        boolean moneyMoved = true;
        if (net > 0) moneyMoved = economy.transfer(session.a, session.b, net);
        else if (net < 0) moneyMoved = economy.transfer(session.b, session.a, -net);
        if (!moneyMoved) {
            giveOrDrop(a, session.offerA);
            giveOrDrop(b, session.offerB);
            cancelSession(session, "§cTrade cancelled because the money transfer could not be completed.");
            return;
        }

        remove(session);
        giveOrDrop(a, session.offerB);
        giveOrDrop(b, session.offerA);
        a.sendMessage("§aTrade completed!");
        b.sendMessage("§aTrade completed!");
    }

    private boolean hasOffer(Session session, boolean sideA) {
        return sideA ? session.offerA != null || session.moneyA > 0
                : session.offerB != null || session.moneyB > 0;
    }

    private void cancelSession(Session session, String message) {
        Player a = Bukkit.getPlayer(session.a);
        Player b = Bukkit.getPlayer(session.b);
        remove(session);
        if (a != null) a.sendMessage(message);
        if (b != null) b.sendMessage(message);
    }

    private boolean hasExactOffer(Player player, ItemStack offered) {
        if (offered == null) return true;
        int available = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack != null && stack.isSimilar(offered)) {
                available += stack.getAmount();
                if (available >= offered.getAmount()) return true;
            }
        }
        return false;
    }

    private boolean removeExactOffer(Player player, ItemStack offered) {
        if (offered == null) return true;
        if (!hasExactOffer(player, offered)) return false;
        ItemStack[] contents = player.getInventory().getStorageContents();
        int remaining = offered.getAmount();
        for (int slot = 0; slot < contents.length && remaining > 0; slot++) {
            ItemStack stack = contents[slot];
            if (stack == null || !stack.isSimilar(offered)) continue;
            int taken = Math.min(remaining, stack.getAmount());
            int left = stack.getAmount() - taken;
            if (left <= 0) contents[slot] = null;
            else stack.setAmount(left);
            remaining -= taken;
        }
        if (remaining > 0) return false;
        player.getInventory().setStorageContents(contents);
        return true;
    }

    private void giveOrDrop(Player player, ItemStack item) {
        if (item == null) return;
        for (ItemStack leftover : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }

    private void notify(Session session, String message) {
        Player a = Bukkit.getPlayer(session.a);
        Player b = Bukkit.getPlayer(session.b);
        if (a != null) a.sendMessage(message);
        if (b != null) b.sendMessage(message);
    }

    private void remove(Session session) {
        sessions.remove(session.a);
        sessions.remove(session.b);
    }
}
