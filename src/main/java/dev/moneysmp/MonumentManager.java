package dev.moneysmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class MonumentManager {
    private final JavaPlugin plugin;
    private final TeamManager teams;
    private final SeasonPointsManager seasonPoints;
    private final File file;
    private final YamlConfiguration data;
    private final Map<String, Integer> captureTicks = new HashMap<>();
    private final Map<String, String> capturingTeams = new HashMap<>();
    private final Map<String, Integer> rewardTicks = new HashMap<>();
    private final int radius;
    private final int captureSeconds;
    private final int rewardIntervalSeconds;
    private final int rewardPoints;

    public MonumentManager(JavaPlugin plugin, TeamManager teams, SeasonPointsManager seasonPoints) {
        this.plugin = plugin;
        this.teams = teams;
        this.seasonPoints = seasonPoints;
        this.file = new File(plugin.getDataFolder(), "monuments.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        this.radius = Math.max(2, plugin.getConfig().getInt("monuments.radius", 7));
        this.captureSeconds = Math.max(5, plugin.getConfig().getInt("monuments.capture-seconds", 45));
        this.rewardIntervalSeconds = Math.max(10, plugin.getConfig().getInt("monuments.reward-interval-seconds", 180));
        this.rewardPoints = Math.max(1, plugin.getConfig().getInt("monuments.reward-points", 5));
    }

    public synchronized boolean set(String name, Location location) {
        if (!validName(name) || location == null || location.getWorld() == null) return false;
        String snapshot = data.saveToString();
        String key = key(name);
        String path = "monuments." + key;
        data.set(path + ".name", name);
        data.set(path + ".world", location.getWorld().getName());
        data.set(path + ".x", location.getX());
        data.set(path + ".y", location.getY());
        data.set(path + ".z", location.getZ());
        data.set(path + ".owner", null);
        captureTicks.remove(key);
        capturingTeams.remove(key);
        rewardTicks.remove(key);
        if(save())return true;
        restore(snapshot);
        return false;
    }

    public synchronized boolean remove(String name) {
        if (!exists(name)) return false;
        String snapshot=data.saveToString();
        data.set("monuments."+key(name),null);
        if(!save()){restore(snapshot);return false;}
        captureTicks.remove(key(name));capturingTeams.remove(key(name));rewardTicks.remove(key(name));
        return true;
    }

    public synchronized List<String> names() {
        ConfigurationSection section = data.getConfigurationSection("monuments");
        if (section == null) return List.of();
        return section.getKeys(false).stream().sorted().toList();
    }

    public synchronized String status(String name) {
        String key = key(name);
        if (!exists(name)) return null;
        String owner = data.getString("monuments." + key + ".owner");
        String capturing = capturingTeams.get(key);
        int progress = captureTicks.getOrDefault(key, 0);
        return "§e" + data.getString("monuments." + key + ".name", key)
                + " §7| Owner: §b" + (owner == null ? "Neutral" : owner)
                + (capturing == null ? "" : " §7| Capturing: §b" + capturing + " §7(" + progress + "/" + captureSeconds + "s)");
    }

    public synchronized void tick() {
        for (String key : names()) {
            Location center = location(key);
            if (center == null || center.getWorld() == null) continue;
            Set<String> present = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            for (Player player : center.getWorld().getPlayers()) {
                if (player.getLocation().distanceSquared(center) > radius * radius) continue;
                String team = teams.getTeam(player.getUniqueId());
                if (team != null) present.add(team);
            }

            if (present.size() != 1) {
                captureTicks.remove(key);
                capturingTeams.remove(key);
                rewardTicks.put(key, 0);
                continue;
            }

            String presentTeam = present.iterator().next();
            String owner = data.getString("monuments." + key + ".owner");
            if (owner == null || !owner.equalsIgnoreCase(presentTeam)) {
                rewardTicks.put(key, 0);
                if (!presentTeam.equalsIgnoreCase(capturingTeams.getOrDefault(key, ""))) {
                    capturingTeams.put(key, presentTeam);
                    captureTicks.put(key, 0);
                }
                int progress = captureTicks.merge(key, 1, Integer::sum);
                if (progress >= captureSeconds) {
                    data.set("monuments." + key + ".owner", presentTeam);
                    if (save()) {
                        captureTicks.remove(key);
                        capturingTeams.remove(key);
                        rewardTicks.put(key, 0);
                        Bukkit.broadcastMessage("§d[Monuments] §b" + presentTeam + " §fclaimed §e"
                                + data.getString("monuments." + key + ".name", key) + "§f!");
                    } else {
                        data.set("monuments." + key + ".owner", owner);
                        captureTicks.remove(key);
                        capturingTeams.remove(key);
                    }
                }
                continue;
            }

            int elapsed = rewardTicks.getOrDefault(key, 0) + 1;
            if (elapsed >= rewardIntervalSeconds) {
                if (seasonPoints.award(owner, rewardPoints)) {
                    rewardTicks.put(key, 0);
                    Bukkit.broadcastMessage("§d[Monuments] §b" + owner + " §fearned §e" + rewardPoints
                            + " season points §ffor holding §e" + data.getString("monuments." + key + ".name", key) + "§f.");
                } else {
                    rewardTicks.put(key, rewardIntervalSeconds - 1);
                    plugin.getLogger().warning("Could not award monument points for " + key + " to " + owner + "; will retry.");
                }
            } else rewardTicks.put(key, elapsed);
        }
    }

    private Location location(String key) {
        String path = "monuments." + key;
        World world = Bukkit.getWorld(data.getString(path + ".world", ""));
        return world == null ? null : new Location(world, data.getDouble(path + ".x"),
                data.getDouble(path + ".y"), data.getDouble(path + ".z"));
    }

    private boolean exists(String name) {
        return validName(name) && data.contains("monuments." + key(name));
    }

    private boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9_-]{1,24}");
    }

    private String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private void restore(String snapshot){try{data.loadFromString(snapshot);}catch(InvalidConfigurationException ex){plugin.getLogger().severe("Could not restore monument data: "+ex.getMessage());}}

    private boolean save() {
        try {
            data.save(file);
            return true;
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save monuments.yml: " + exception.getMessage());
            return false;
        }
    }
}
