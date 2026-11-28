package dev.moneysmp;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class EconomyManager {
    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;
    private final long startingBalanceCents;
    private int rewardMultiplier = 1;

    public EconomyManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "balances.yml");
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            throw new IllegalStateException("Could not create plugin data folder.");
        }
        this.data = YamlConfiguration.loadConfiguration(file);
        BigDecimal startingBalance = BigDecimal.valueOf(plugin.getConfig().getDouble("starting-balance", 100.00));
        this.startingBalanceCents = toCents(startingBalance);
        if (startingBalanceCents < 0) throw new IllegalArgumentException("starting-balance cannot be negative.");
    }

    public synchronized void initialize(Player player) { ensureAccount(player.getUniqueId()); }

    public synchronized long getBalanceCents(UUID uuid) {
        return ensureAccount(uuid) ? Math.max(0L, data.getLong(uuid.toString(), startingBalanceCents)) : 0L;
    }

    public synchronized Map<UUID, Long> getKnownBalances() {
        Map<UUID, Long> balances = new LinkedHashMap<>();
        for (String key : data.getKeys(false)) {
            try { balances.put(UUID.fromString(key), Math.max(0L, data.getLong(key))); }
            catch (IllegalArgumentException ignored) { }
        }
        return balances;
    }

    public synchronized boolean setBalance(UUID uuid, long amountCents) {
        if (amountCents < 0 || !ensureAccount(uuid)) return false;
        String path = uuid.toString();
        long previous = data.getLong(path, startingBalanceCents);
        data.set(path, amountCents);
        if (save()) return true;
        data.set(path, previous);
        return false;
    }

    public synchronized void setRewardMultiplier(int multiplier) {
        rewardMultiplier = Math.max(1, multiplier);
    }

    public synchronized long applyRewardMultiplier(long amountCents) {
        if (amountCents <= 0) return amountCents;
        try { return Math.multiplyExact(amountCents, rewardMultiplier); }
        catch (ArithmeticException exception) { return Long.MAX_VALUE; }
    }

    public synchronized boolean deposit(UUID uuid, long amountCents) {
        if (amountCents <= 0 || !ensureAccount(uuid)) return false;
        String path = uuid.toString();
        long current = Math.max(0L, data.getLong(path, startingBalanceCents));
        if (current > Long.MAX_VALUE - amountCents) return false;
        data.set(path, current + amountCents);
        if (save()) return true;
        data.set(path, current);
        return false;
    }

    public synchronized boolean withdraw(UUID uuid, long amountCents) {
        if (amountCents <= 0 || !ensureAccount(uuid)) return false;
        String path = uuid.toString();
        long current = Math.max(0L, data.getLong(path, startingBalanceCents));
        if (current < amountCents) return false;
        data.set(path, current - amountCents);
        if (save()) return true;
        data.set(path, current);
        return false;
    }

    public synchronized boolean transfer(UUID sender, UUID recipient, long amountCents) {
        if (amountCents <= 0 || sender.equals(recipient)
                || !ensureAccount(sender) || !ensureAccount(recipient)) return false;
        String senderPath = sender.toString(), recipientPath = recipient.toString();
        long senderBalance = Math.max(0L, data.getLong(senderPath, startingBalanceCents));
        long recipientBalance = Math.max(0L, data.getLong(recipientPath, startingBalanceCents));
        if (senderBalance < amountCents || recipientBalance > Long.MAX_VALUE - amountCents) return false;
        data.set(senderPath, senderBalance - amountCents);
        data.set(recipientPath, recipientBalance + amountCents);
        if (save()) return true;
        data.set(senderPath, senderBalance);
        data.set(recipientPath, recipientBalance);
        return false;
    }

    private boolean ensureAccount(UUID uuid) {
        String path = uuid.toString();
        if (data.contains(path)) return true;
        data.set(path, startingBalanceCents);
        if (save()) return true;
        data.set(path, null);
        return false;
    }

    public synchronized boolean save() {
        try { data.save(file); return true; }
        catch (IOException exception) {
            plugin.getLogger().severe("Could not save balances.yml: " + exception.getMessage());
            return false;
        }
    }

    private static long toCents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    public static String format(long cents) {
        return BigDecimal.valueOf(cents, 2).setScale(2).toPlainString();
    }
}
