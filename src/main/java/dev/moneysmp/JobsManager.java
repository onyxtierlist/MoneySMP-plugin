package dev.moneysmp;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class JobsManager {
    public enum Job { MINER, FARMER, HUNTER, FISHER }

    private final JavaPlugin plugin;
    private final EconomyManager economy;
    private final File file;
    private final YamlConfiguration data;
    private final File placedFile;
    private final YamlConfiguration placedData;
    private final Set<String> playerPlacedOres = new HashSet<>();

    public JobsManager(JavaPlugin plugin, EconomyManager economy) {
        this.plugin = plugin;
        this.economy = economy;
        this.file = new File(plugin.getDataFolder(), "jobs.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        this.placedFile = new File(plugin.getDataFolder(), "placed-job-ores.yml");
        this.placedData = YamlConfiguration.loadConfiguration(placedFile);
        playerPlacedOres.addAll(placedData.getStringList("blocks"));
    }

    public Job getJob(UUID player) {
        String value = data.getString(player.toString(), "");
        if (value.isBlank()) return null;
        try {
            return Job.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    public void join(Player player, String requested) {
        Job job;
        try {
            job = Job.valueOf(requested.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            player.sendMessage("§cUnknown job. Choose Miner, Farmer, Hunter, or Fisher.");
            return;
        }
        data.set(player.getUniqueId().toString(), job.name());
        if (save()) player.sendMessage("§aYou are now a §e" + title(job) + "§a. Earn money by doing that job's activities!");
        else player.sendMessage("§cYour job could not be saved. Please try again.");
    }

    public void leave(Player player) {
        if (getJob(player.getUniqueId()) == null) {
            player.sendMessage("§eYou do not currently have a job.");
            return;
        }
        String previous = data.getString(player.getUniqueId().toString());
        data.set(player.getUniqueId().toString(), null);
        if (save()) player.sendMessage("§aYou left your job.");
        else {
            data.set(player.getUniqueId().toString(), previous);
            player.sendMessage("§cYour job could not be changed because saving failed.");
        }
    }

    public void info(Player player) {
        Job job = getJob(player.getUniqueId());
        if (job == null) player.sendMessage("§eYou have no job. Use §6/job join <miner|farmer|hunter|fisher>§e.");
        else player.sendMessage("§aCurrent job: §e" + title(job) + "§a. Use §e/job leave§a to leave or §e/job join <job>§a to switch.");
    }

    public boolean hasJob(Player player, Job job) {
        return getJob(player.getUniqueId()) == job;
    }

    public synchronized void markPlacedOre(Block block) {
        if (!isOre(block.getType())) return;
        String key = blockKey(block);
        if (playerPlacedOres.add(key)) savePlaced();
    }

    public synchronized boolean consumePlacedOre(Block block) {
        String key = blockKey(block);
        if (!playerPlacedOres.remove(key)) return false;
        savePlaced();
        return true;
    }

    public void reward(Player player, String activity) {
        Job job = getJob(player.getUniqueId());
        if (job == null) return;
        String path = "jobs.rewards." + job.name().toLowerCase(Locale.ROOT) + "." + activity;
        String configured = plugin.getConfig().getString(path, "0.00");
        long cents = parseCents(configured);
        if (cents <= 0L) return;
        if (economy.deposit(player.getUniqueId(), cents)) player.sendMessage("§a+$" + EconomyManager.format(cents) + " §7(" + title(job) + ")");
    }

    private static String blockKey(Block block) {
        return block.getWorld().getUID() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
    }

    private static long parseCents(String value) {
        try {
            return new BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
        } catch (RuntimeException exception) {
            return -1L;
        }
    }

    public static boolean isOre(Material type) {
        return switch (type) {
            case COAL_ORE, DEEPSLATE_COAL_ORE, COPPER_ORE, DEEPSLATE_COPPER_ORE,
                    IRON_ORE, DEEPSLATE_IRON_ORE, GOLD_ORE, DEEPSLATE_GOLD_ORE,
                    REDSTONE_ORE, DEEPSLATE_REDSTONE_ORE, LAPIS_ORE, DEEPSLATE_LAPIS_ORE,
                    DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE, EMERALD_ORE, DEEPSLATE_EMERALD_ORE,
                    NETHER_GOLD_ORE, NETHER_QUARTZ_ORE, ANCIENT_DEBRIS -> true;
            default -> false;
        };
    }

    private static String title(Job job) {
        String name = job.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private boolean save() {
        try { data.save(file); return true; }
        catch (IOException exception) {
            plugin.getLogger().severe("Could not save jobs.yml: " + exception.getMessage());
            return false;
        }
    }

    private boolean savePlaced() {
        placedData.set("blocks", playerPlacedOres.stream().sorted().toList());
        try { placedData.save(placedFile); return true; }
        catch (IOException exception) {
            plugin.getLogger().severe("Could not save placed-job-ores.yml: " + exception.getMessage());
            return false;
        }
    }
}
