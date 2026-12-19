package com.selyux.smpcore;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class SelyuXSmpCore extends JavaPlugin implements Listener {
    private final Map<UUID, UUID> tpaRequests = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> pendingTeleports = new ConcurrentHashMap<>();
    private File playerFolder;

    @Override public void onEnable() {
        saveDefaultConfig();
        playerFolder = new File(getDataFolder(), "players");
        if (!playerFolder.exists() && !playerFolder.mkdirs()) getLogger().warning("Could not create player data folder.");
        getServer().getPluginManager().registerEvents(this, this);
        new ExtraModules(this).register();
        getLogger().info("SelyuXSmpCore 1.0.0 enabled on Paper " + Bukkit.getMinecraftVersion());
    }

    @Override public void onDisable() {
        pendingTeleports.values().forEach(BukkitTask::cancel);
        pendingTeleports.clear();
    }

    private String color(String input) {
        if (input == null) return "";
        String translated = ChatColor.translateAlternateColorCodes('&', input);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("&#([A-Fa-f0-9]{6})").matcher(translated);
        StringBuffer out = new StringBuffer();
        while (m.find()) m.appendReplacement(out, net.md_5.bungee.api.ChatColor.of("#" + m.group(1)).toString());
        m.appendTail(out);
        return out.toString();
    }
    private void msg(CommandSender sender, String text) {
        sender.sendMessage(color(getConfig().getString("prefix", "") + text));
    }
    private boolean playerOnly(CommandSender sender) {
        if (sender instanceof Player) return false;
        msg(sender, "&cPerintah ini hanya bisa digunakan pemain."); return true;
    }
    private File dataFile(UUID uuid) { return new File(playerFolder, uuid + ".yml"); }
    private YamlConfiguration data(UUID uuid) { return YamlConfiguration.loadConfiguration(dataFile(uuid)); }
    private void saveData(UUID uuid, YamlConfiguration data) {
        try { data.save(dataFile(uuid)); } catch (IOException ex) { getLogger().severe("Failed saving " + uuid + ": " + ex.getMessage()); }
    }
    private double balance(UUID uuid) {
        YamlConfiguration y = data(uuid);
        if (!y.contains("balance")) { y.set("balance", getConfig().getDouble("economy.starting-balance", 100)); saveData(uuid, y); }
        return y.getDouble("balance");
    }
    private void setBalance(UUID uuid, double amount) { YamlConfiguration y = data(uuid); y.set("balance", Math.max(0, amount)); saveData(uuid, y); }
    private String money(double amount) { return String.format(Locale.US, "%,.2f", amount); }
    private String currency(double amount) { return getConfig().getString(amount == 1 ? "economy.currency-singular" : "economy.currency-plural", "Dollars"); }
    private Location readLocation(ConfigurationSection s) {
        if (s == null) return null;
        World w = Bukkit.getWorld(s.getString("world", ""));
        if (w == null) return null;
        return new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float)s.getDouble("yaw"), (float)s.getDouble("pitch"));
    }
    private void writeLocation(ConfigurationSection s, Location l) {
        s.set("world", l.getWorld().getName()); s.set("x", l.getX()); s.set("y", l.getY()); s.set("z", l.getZ()); s.set("yaw", l.getYaw()); s.set("pitch", l.getPitch());
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        switch (cmd) {
            case "selyu" -> {
                if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                    if (!sender.hasPermission("selyux.admin")) { msg(sender, getConfig().getString("messages.no-permission")); return true; }
                    reloadConfig(); msg(sender, "&aConfiguration reloaded."); return true;
                }
                if (args.length > 0 && args[0].equalsIgnoreCase("setspawn")) {
                    if (!sender.hasPermission("selyux.admin")) { msg(sender, getConfig().getString("messages.no-permission")); return true; }
                    if (playerOnly(sender)) return true;
                    getConfig().set("spawn.location", null);
                    ConfigurationSection sec = getConfig().createSection("spawn.location"); writeLocation(sec, ((Player)sender).getLocation()); saveConfig(); msg(sender, "&aSpawn location saved."); return true;
                }
                msg(sender, "&bSelyuXSmpCore &7v1.0.0 &8| &f/selyu reload, /selyu setspawn"); return true;
            }
            case "balance" -> {
                if (playerOnly(sender)) return true;
                Player p = (Player)sender; double b = balance(p.getUniqueId()); msg(p, "&fBalance: &a" + money(b) + " " + currency(b)); return true;
            }
            case "pay" -> {
                if (args.length != 2) { msg(sender, "&cUsage: /pay <player> <amount>"); return true; }
                if (!(sender instanceof Player from)) { msg(sender, "&cOnly players can pay."); return true; }
                Player to = Bukkit.getPlayerExact(args[0]);
                if (to == null) { msg(from, "&cPlayer is not online."); return true; }
                if (to.equals(from)) { msg(from, "&cYou cannot pay yourself."); return true; }
                double amount; try { amount = Double.parseDouble(args[1]); } catch (NumberFormatException e) { msg(from, "&cInvalid amount."); return true; }
                if (!Double.isFinite(amount) || amount <= 0) { msg(from, "&cAmount must be greater than zero."); return true; }
                double fromBal = balance(from.getUniqueId()); if (fromBal < amount) { msg(from, "&cInsufficient balance."); return true; }
                setBalance(from.getUniqueId(), fromBal - amount); setBalance(to.getUniqueId(), balance(to.getUniqueId()) + amount);
                msg(from, "&aSent " + money(amount) + " to " + to.getName() + "."); msg(to, "&aReceived " + money(amount) + " from " + from.getName() + ".");
                from.playSound(from.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f); return true;
            }
            case "sethome" -> {
                if (playerOnly(sender)) return true;
                Player p = (Player)sender; String name = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "home";
                YamlConfiguration y = data(p.getUniqueId()); ConfigurationSection homes = y.getConfigurationSection("homes");
                int count = homes == null ? 0 : homes.getKeys(false).size(); int limit = p.hasPermission("selyux.homes.multiple") ? getConfig().getInt("homes.admin-limit",20) : getConfig().getInt("homes.default-limit",2);
                if ((homes == null || !homes.contains(name)) && count >= limit) { msg(p, "&cYou reached your home limit (" + limit + ")."); return true; }
                ConfigurationSection home = y.getConfigurationSection("homes." + name); if (home == null) home = y.createSection("homes." + name);
                writeLocation(home, p.getLocation()); saveData(p.getUniqueId(), y); msg(p, "&aHome '&f" + name + "&a' saved."); return true;
            }
            case "home" -> {
                if (playerOnly(sender)) return true;
                Player p = (Player)sender; String name = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "home";
                Location loc = readLocation(data(p.getUniqueId()).getConfigurationSection("homes." + name));
                if (loc == null) { msg(p, "&cHome not found or its world is unavailable."); return true; }
                scheduleTeleport(p, loc, "home"); return true;
            }
            case "delhome" -> {
                if (playerOnly(sender)) return true;
                Player p = (Player)sender; String name = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "home";
                YamlConfiguration y = data(p.getUniqueId()); if (!y.contains("homes." + name)) { msg(p, "&cHome not found."); return true; }
                y.set("homes." + name, null); saveData(p.getUniqueId(), y); msg(p, "&aHome deleted."); return true;
            }
            case "spawn" -> {
                if (playerOnly(sender)) return true;
                Player p = (Player)sender; Location loc = readLocation(getConfig().getConfigurationSection("spawn.location"));
                if (loc == null) { msg(p, "&cSpawn has not been set. Ask an admin to use /selyu setspawn."); return true; }
                scheduleTeleport(p, loc, "spawn"); return true;
            }
            case "tpa" -> {
                if (playerOnly(sender)) return true;
                if (args.length != 1) { msg(sender, "&cUsage: /tpa <player>"); return true; }
                Player from = (Player)sender, target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { msg(from, "&cPlayer is not online."); return true; }
                if (target.equals(from)) { msg(from, "&cYou cannot request yourself."); return true; }
                tpaRequests.put(target.getUniqueId(), from.getUniqueId());
                msg(from, "&aTeleport request sent to " + target.getName() + ".");
                msg(target, "&e" + from.getName() + " &fwants to teleport to you. Use &a/tpaccept &fto accept.");
                Bukkit.getScheduler().runTaskLater(this, () -> tpaRequests.remove(target.getUniqueId(), from.getUniqueId()), getConfig().getLong("tpa.timeout-seconds",60) * 20L);
                return true;
            }
            case "tpaccept" -> {
                if (playerOnly(sender)) return true;
                Player target = (Player)sender; UUID requesterId = tpaRequests.remove(target.getUniqueId());
                Player requester = requesterId == null ? null : Bukkit.getPlayer(requesterId);
                if (requester == null) { msg(target, "&cNo active teleport request."); return true; }
                msg(target, "&aAccepted teleport request from " + requester.getName() + "."); msg(requester, "&aYour request was accepted.");
                scheduleTeleport(requester, target.getLocation(), "tpa"); return true;
            }
            case "shop" -> { if (playerOnly(sender)) return true; openShop((Player)sender); return true; }
        }
        return false;
    }

    private void scheduleTeleport(Player player, Location destination, String reason) {
        BukkitTask old = pendingTeleports.remove(player.getUniqueId()); if (old != null) old.cancel();
        int seconds = Math.max(0, getConfig().getInt("tpa.warmup-seconds", 3));
        Location start = player.getLocation().clone();
        if (seconds == 0) { player.teleportAsync(destination); msg(player, "&aTeleported."); return; }
        msg(player, "&eTeleporting in " + seconds + " seconds. Do not move.");
        BukkitTask task = Bukkit.getScheduler().runTaskLater(this, () -> {
            pendingTeleports.remove(player.getUniqueId());
            if (!player.isOnline()) return;
            if (player.getLocation().distanceSquared(start) > 0.25) { msg(player, "&cTeleport cancelled because you moved."); return; }
            player.teleportAsync(destination); msg(player, "&aTeleported.");
        }, seconds * 20L);
        pendingTeleports.put(player.getUniqueId(), task);
    }

    private static final class Menu implements InventoryHolder {
        final String type, category;
        Menu(String type, String category) { this.type = type; this.category = category; }
        @Override public Inventory getInventory() { return null; }
    }
    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material); ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(color(name)); if (lore != null) meta.setLore(lore.stream().map(this::color).toList()); stack.setItemMeta(meta); return stack;
    }
    private void openShop(Player p) {
        ConfigurationSection categories = getConfig().getConfigurationSection("shop.categories");
        if (categories == null) { msg(p, "&cNo shop categories configured."); return; }
        Inventory inv = Bukkit.createInventory(new Menu("categories", ""), 27, Component.text(color("&8SelyuX Shop")));
        for (String key : categories.getKeys(false)) {
            ConfigurationSection cat = categories.getConfigurationSection(key); if (cat == null) continue;
            Material mat = Material.matchMaterial(cat.getString("icon", "CHEST")); if (mat == null) mat = Material.CHEST;
            int slot = Math.floorMod(categories.getKeys(false).stream().toList().indexOf(key) + 10, 27);
            inv.setItem(slot, item(mat, cat.getString("title", key), List.of("&7Click to open")));
        }
        p.openInventory(inv);
    }
    private void openCategory(Player p, String key) {
        ConfigurationSection cat = getConfig().getConfigurationSection("shop.categories." + key);
        if (cat == null) return;
        Inventory inv = Bukkit.createInventory(new Menu("items", key), 54, Component.text(color("&8Shop: " + cat.getString("title", key))));
        ConfigurationSection items = cat.getConfigurationSection("items"); if (items != null) {
            int slot = 0;
            for (String id : items.getKeys(false)) {
                ConfigurationSection entry = items.getConfigurationSection(id); if (entry == null || slot >= 45) continue;
                Material mat = Material.matchMaterial(entry.getString("material", "STONE")); if (mat == null) continue;
                double price = entry.getDouble("price", 0); int amount = Math.max(1, Math.min(64, entry.getInt("amount", 1)));
                inv.setItem(slot++, item(mat, entry.getString("name", id), List.of("&7Price: &a" + money(price), "&eClick to buy")));
            }
        }
        inv.setItem(49, item(Material.ARROW, "&cBack", List.of("&7Return to categories")));
        p.openInventory(inv);
    }
    @EventHandler public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p) || !(event.getInventory().getHolder(false) instanceof Menu menu)) return;
        event.setCancelled(true); int slot = event.getRawSlot(); if (slot < 0 || slot >= event.getInventory().getSize()) return;
        if (menu.type.equals("categories")) {
            List<String> keys = new ArrayList<>(Objects.requireNonNull(getConfig().getConfigurationSection("shop.categories")).getKeys(false));
            int idx = slot - 10; if (idx >= 0 && idx < keys.size()) openCategory(p, keys.get(idx));
        } else if (menu.type.equals("items")) {
            if (slot == 49) { openShop(p); return; }
            ConfigurationSection items = getConfig().getConfigurationSection("shop.categories." + menu.category + ".items");
            if (items == null) return; List<String> keys = new ArrayList<>(items.getKeys(false));
            if (slot < 0 || slot >= keys.size()) return;
            String id = keys.get(slot); ConfigurationSection entry = items.getConfigurationSection(id); if (entry == null) return;
            double price = entry.getDouble("price", 0); if (balance(p.getUniqueId()) < price) { msg(p, "&cNot enough money."); return; }
            Material mat = Material.matchMaterial(entry.getString("material", "STONE")); if (mat == null) return;
            int amount = Math.max(1, Math.min(64, entry.getInt("amount", 1)));
            setBalance(p.getUniqueId(), balance(p.getUniqueId()) - price);
            Map<Integer, ItemStack> overflow = p.getInventory().addItem(new ItemStack(mat, amount));
            overflow.values().forEach(stack -> p.getWorld().dropItemNaturally(p.getLocation(), stack));
            msg(p, "&aPurchased " + amount + "x " + mat.name() + " for " + money(price) + ".");
        }
    }
    @EventHandler public void onJoin(PlayerJoinEvent event) { balance(event.getPlayer().getUniqueId()); }
}
