package com.selyux.smpcore;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Persistent Auction House, Friends/Teams, Shards and Crates module. */
public final class ExtraModules implements Listener {
    private final JavaPlugin plugin;
    private final File ahFile, socialFile, crateFile;
    private final YamlConfiguration ah, social, crates;
    private final Map<UUID, String> teamInvites = new HashMap<>();

    public ExtraModules(JavaPlugin plugin) {
        this.plugin = plugin;
        ahFile = new File(plugin.getDataFolder(), "auction.yml");
        socialFile = new File(plugin.getDataFolder(), "social.yml");
        crateFile = new File(plugin.getDataFolder(), "crates.yml");
        ah = YamlConfiguration.loadConfiguration(ahFile);
        social = YamlConfiguration.loadConfiguration(socialFile);
        crates = YamlConfiguration.loadConfiguration(crateFile);
    }

    public void register() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        command("ah", this::auction);
        command("friend", this::friend);
        command("team", this::team);
        command("shards", this::shards);
        command("crate", this::crate);
    }

    private void command(String name, CommandExecutor executor) {
        PluginCommand c = plugin.getCommand(name);
        if (c != null) c.setExecutor(executor);
        else plugin.getLogger().warning("Missing command in plugin.yml: " + name);
    }
    private String cc(String s) { return ChatColor.translateAlternateColorCodes('&', s == null ? "" : s); }
    private void say(CommandSender s, String m) { s.sendMessage(cc("&8[&bSelyuX&8] &r" + m)); }
    private boolean isPlayer(CommandSender s) {
        if (s instanceof Player) return true;
        say(s, "&cThis command is only available in-game."); return false;
    }
    private void save(YamlConfiguration y, File f) {
        try { y.save(f); } catch (IOException e) { plugin.getLogger().severe("Cannot save " + f.getName() + ": " + e.getMessage()); }
    }
    private String key() { return UUID.randomUUID().toString().substring(0, 8); }
    private String playerName(String id) {
        try { String n = Bukkit.getOfflinePlayer(UUID.fromString(id)).getName(); return n == null ? id : n; }
        catch (Exception e) { return id; }
    }
    private File playerFile(UUID id) { return new File(new File(plugin.getDataFolder(), "players"), id + ".yml"); }
    private int shards(UUID id) { return crates.getInt("players." + id + ".shards", 0); }
    private void setShards(UUID id, int n) { crates.set("players." + id + ".shards", Math.max(0, n)); save(crates, crateFile); }
    private void give(Player p, ItemStack item) {
        p.getInventory().addItem(item).values().forEach(x -> p.getWorld().dropItemNaturally(p.getLocation(), x));
    }

    // Auction House: /ah, /ah sell <price>, /ah buy <id>, /ah cancel <id>
    private boolean auction(CommandSender sender, Command cmd, String label, String[] args) {
        if (!isPlayer(sender)) return true;
        Player p = (Player)sender;
        if (args.length == 0) { showAuction(p); return true; }
        if (args[0].equalsIgnoreCase("sell") && args.length == 2) {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) { say(p, "&cHold an item first."); return true; }
            double price;
            try { price = Double.parseDouble(args[1]); } catch (Exception e) { say(p, "&cInvalid price."); return true; }
            if (!Double.isFinite(price) || price <= 0) { say(p, "&cPrice must be positive."); return true; }
            String id = key(), path = "listings." + id;
            ah.set(path + ".seller", p.getUniqueId().toString());
            ah.set(path + ".price", price); ah.set(path + ".item", hand.clone());
            ah.set(path + ".created", System.currentTimeMillis());
            p.getInventory().setItemInMainHand(null); save(ah, ahFile);
            say(p, "&aListed item for &e" + price + "&a. ID: &f" + id); return true;
        }
        if (args[0].equalsIgnoreCase("buy") && args.length == 2) { buy(p, args[1]); return true; }
        if (args[0].equalsIgnoreCase("cancel") && args.length == 2) {
            String path = "listings." + args[1];
            if (!ah.contains(path)) { say(p, "&cListing not found."); return true; }
            if (!p.getUniqueId().toString().equals(ah.getString(path + ".seller"))) { say(p, "&cNot your listing."); return true; }
            ItemStack item = ah.getItemStack(path + ".item"); if (item != null) give(p, item);
            ah.set(path, null); save(ah, ahFile); say(p, "&aListing cancelled; item returned."); return true;
        }
        say(p, "&e/ah &7| &e/ah sell <price> &7| &e/ah buy <id> &7| &e/ah cancel <id>");
        return true;
    }
    private void showAuction(Player p) {
        Inventory inv = Bukkit.createInventory(new AuctionHolder(), 54, cc("&8SelyuX Auction House"));
        ConfigurationSection all = ah.getConfigurationSection("listings");
        if (all != null) {
            int slot = 0;
            for (String id : all.getKeys(false)) {
                if (slot >= 45) break;
                ItemStack item = ah.getItemStack("listings." + id + ".item");
                if (item == null || item.getType().isAir()) continue;
                ItemStack display = item.clone(); ItemMeta meta = display.getItemMeta();
                List<String> lore = meta.hasLore() && meta.getLore() != null ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                lore.add(cc("&7Seller: &f" + playerName(ah.getString("listings." + id + ".seller"))));
                lore.add(cc("&7Price: &a" + ah.getDouble("listings." + id + ".price")));
                lore.add(cc("&8Listing: " + id)); lore.add(cc("&e/ah buy " + id));
                meta.setLore(lore); display.setItemMeta(meta); inv.setItem(slot++, display);
            }
        }
        p.openInventory(inv);
    }
    private void buy(Player buyer, String id) {
        String path = "listings." + id;
        if (!ah.contains(path)) { say(buyer, "&cListing not found."); return; }
        UUID seller;
        try { seller = UUID.fromString(ah.getString(path + ".seller")); }
        catch (Exception e) { say(buyer, "&cInvalid listing data."); return; }
        if (seller.equals(buyer.getUniqueId())) { say(buyer, "&cYou cannot buy your own item."); return; }
        double price = ah.getDouble(path + ".price");
        File buyerFile = playerFile(buyer.getUniqueId()), sellerFile = playerFile(seller);
        YamlConfiguration by = YamlConfiguration.loadConfiguration(buyerFile);
        YamlConfiguration sy = YamlConfiguration.loadConfiguration(sellerFile);
        double start = plugin.getConfig().getDouble("economy.starting-balance", 100);
        if (by.getDouble("balance", start) < price) { say(buyer, "&cInsufficient balance."); return; }
        ItemStack item = ah.getItemStack(path + ".item");
        if (item == null) { say(buyer, "&cItem data missing."); return; }
        by.set("balance", by.getDouble("balance", start) - price);
        sy.set("balance", sy.getDouble("balance", start) + price);
        try { by.save(buyerFile); sy.save(sellerFile); }
        catch (IOException e) { say(buyer, "&cPayment save failed; contact an admin."); return; }
        give(buyer, item); ah.set(path, null); save(ah, ahFile);
        say(buyer, "&aPurchase complete for &e" + price + "&a.");
        Player online = Bukkit.getPlayer(seller); if (online != null) say(online, "&aYour auction sold for &e" + price + "&a.");
    }

    // Friends: /friend list | add <player> | accept <player> | remove <player>
    private boolean friend(CommandSender sender, Command cmd, String label, String[] args) {
        if (!isPlayer(sender)) return true;
        Player p = (Player)sender; UUID me = p.getUniqueId();
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            List<String> list = social.getStringList("friends." + me);
            say(p, "&bFriends (&f" + list.size() + "&b): &f" +
                list.stream().map(this::playerName).reduce((a,b)->a+", "+b).orElse("None")); return true;
        }
        if (args.length != 2) { say(p, "&c/friend <add|accept|remove> <player>"); return true; }
        String action = args[0].toLowerCase(Locale.ROOT);
        Player online = Bukkit.getPlayerExact(args[1]);
        if (action.equals("add")) {
            if (online == null || online.equals(p)) { say(p, "&cPlayer must be online and cannot be yourself."); return true; }
            List<String> req = social.getStringList("requests." + online.getUniqueId());
            if (!req.contains(me.toString())) req.add(me.toString());
            social.set("requests." + online.getUniqueId(), req); save(social, socialFile);
            say(p, "&aFriend request sent."); say(online, "&e" + p.getName() + " requested to be friends. /friend accept " + p.getName()); return true;
        }
        UUID target = online != null ? online.getUniqueId() : cachedId(args[1]);
        if (target == null) { say(p, "&cPlayer not found; they must have joined before."); return true; }
        if (action.equals("accept")) {
            List<String> req = social.getStringList("requests." + me);
            if (!req.remove(target.toString())) { say(p, "&cNo request from that player."); return true; }
            addFriend(me, target); addFriend(target, me);
            social.set("requests." + me, req); save(social, socialFile); say(p, "&aYou are now friends with " + playerName(target.toString()) + "."); return true;
        }
        if (action.equals("remove")) {
            removeFriend(me, target); removeFriend(target, me); say(p, "&aFriend removed."); return true;
        }
        say(p, "&c/friend <add|accept|remove> <player>"); return true;
    }
    private UUID cachedId(String name) {
        OfflinePlayer op = Bukkit.getOfflinePlayerIfCached(name);
        return op != null && op.hasPlayedBefore() ? op.getUniqueId() : null;
    }
    private void addFriend(UUID a, UUID b) {
        List<String> l = social.getStringList("friends." + a); if (!l.contains(b.toString())) l.add(b.toString());
        social.set("friends." + a, l); save(social, socialFile);
    }
    private void removeFriend(UUID a, UUID b) {
        List<String> l = social.getStringList("friends." + a); l.remove(b.toString());
        social.set("friends." + a, l); save(social, socialFile);
    }

    // Teams: /team create <name> | invite <player> | accept | leave | info
    private boolean team(CommandSender sender, Command cmd, String label, String[] args) {
        if (!isPlayer(sender)) return true;
        Player p = (Player)sender; UUID me = p.getUniqueId();
        if (args.length == 0 || args[0].equalsIgnoreCase("info")) {
            String team = social.getString("team-of." + me);
            if (team == null) { say(p, "&7You are not in a team."); return true; }
            List<String> members = social.getStringList("teams." + team + ".members");
            say(p, "&bTeam &f" + team + "&b: &f" + members.stream().map(this::playerName).reduce((a,b)->a+", "+b).orElse("None")); return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                if (args.length != 2) { say(p, "&c/team create <name>"); return true; }
                if (social.contains("team-of." + me)) { say(p, "&cLeave your current team first."); return true; }
                String n = args[1].replaceAll("[^A-Za-z0-9_-]", "");
                if (n.length() < 3 || n.length() > 16 || social.contains("teams." + n)) { say(p, "&cName must be 3-16 characters and unique."); return true; }
                social.set("teams." + n + ".owner", me.toString());
                social.set("teams." + n + ".members", List.of(me.toString()));
                social.set("team-of." + me, n); save(social, socialFile); say(p, "&aTeam created: &f" + n); return true;
            }
            case "invite" -> {
                if (args.length != 2) { say(p, "&c/team invite <player>"); return true; }
                String n = social.getString("team-of." + me);
                if (n == null || !me.toString().equals(social.getString("teams." + n + ".owner"))) { say(p, "&cOnly the team owner can invite."); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null || target.equals(p)) { say(p, "&cPlayer must be online."); return true; }
                teamInvites.put(target.getUniqueId(), n); say(p, "&aInvite sent."); say(target, "&eInvited to team &f" + n + "&e. Use /team accept."); return true;
            }
            case "accept" -> {
                String n = teamInvites.remove(me);
                if (n == null || !social.contains("teams." + n)) { say(p, "&cNo pending invite."); return true; }
                if (social.contains("team-of." + me)) { say(p, "&cLeave your current team first."); return true; }
                List<String> members = social.getStringList("teams." + n + ".members");
                if (members.size() >= 10) { say(p, "&cTeam is full (10 players)."); return true; }
                members.add(me.toString()); social.set("teams." + n + ".members", members);
                social.set("team-of." + me, n); save(social, socialFile); say(p, "&aJoined team &f" + n); return true;
            }
            case "leave" -> {
                String n = social.getString("team-of." + me);
                if (n == null) { say(p, "&cYou are not in a team."); return true; }
                List<String> members = social.getStringList("teams." + n + ".members"); members.remove(me.toString());
                social.set("team-of." + me, null);
                if (members.isEmpty() || me.toString().equals(social.getString("teams." + n + ".owner"))) social.set("teams." + n, null);
                else social.set("teams." + n + ".members", members);
                save(social, socialFile); say(p, "&aYou left the team."); return true;
            }
            default -> { say(p, "&e/team create <name> &7| &e/team invite <player> &7| &e/team accept &7| &e/team leave &7| &e/team info"); return true; }
        }
    }

    // Shards are virtual crate keys. Admin: /shards give <player> <amount>
    private boolean shards(CommandSender sender, Command cmd, String label, String[] args) {
        if (!isPlayer(sender)) return true;
        Player p = (Player)sender;
        if (args.length == 3 && args[0].equalsIgnoreCase("give") && p.hasPermission("selyux.admin")) {
            Player target = Bukkit.getPlayerExact(args[1]); int amount;
            try { amount = Integer.parseInt(args[2]); } catch (Exception e) { say(p, "&cAmount must be a number."); return true; }
            if (target == null || amount < 1 || amount > 10000) { say(p, "&cUse an online player and amount 1-10000."); return true; }
            setShards(target.getUniqueId(), shards(target.getUniqueId()) + amount);
            say(p, "&aGave " + amount + " shards to " + target.getName()); say(target, "&dYou received " + amount + " shards."); return true;
        }
        say(p, "&dShards: &f" + shards(p.getUniqueId()) + " &7| /crate open"); return true;
    }
    private boolean crate(CommandSender sender, Command cmd, String label, String[] args) {
        if (!isPlayer(sender)) return true;
        Player p = (Player)sender;
        if (args.length == 2 && args[0].equalsIgnoreCase("give") && p.hasPermission("selyux.admin")) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) { say(p, "&cPlayer must be online."); return true; }
            setShards(target.getUniqueId(), shards(target.getUniqueId()) + 1); say(p, "&aGave one crate key."); return true;
        }
        if (args.length != 1 || !args[0].equalsIgnoreCase("open")) { say(p, "&e/crate open &7| &e/crate give <player> (admin)"); return true; }
        int count = shards(p.getUniqueId());
        if (count < 1) { say(p, "&cYou need one shard. Check /shards."); return true; }
        setShards(p.getUniqueId(), count - 1);
        int roll = ThreadLocalRandom.current().nextInt(100);
        if (roll < 55) {
            Material[] pool = {Material.IRON_INGOT, Material.GOLD_INGOT, Material.DIAMOND};
            Material m = pool[ThreadLocalRandom.current().nextInt(pool.length)];
            int amount = m == Material.DIAMOND ? 2 : 8;
            give(p, new ItemStack(m, amount)); say(p, "&aCrate reward: &f" + amount + "x " + m.name());
        } else if (roll < 85) {
            int amount = 2 + ThreadLocalRandom.current().nextInt(4);
            setShards(p.getUniqueId(), shards(p.getUniqueId()) + amount); say(p, "&dCrate reward: &f" + amount + " bonus shards!");
        } else {
            int amount = 1 + ThreadLocalRandom.current().nextInt(3);
            give(p, new ItemStack(Material.NETHERITE_INGOT, amount)); say(p, "&6RARE REWARD: &f" + amount + "x Netherite Ingot!");
        }
        return true;
    }

    private static final class AuctionHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
    @EventHandler public void onAuctionClick(InventoryClickEvent e) {
        if (e.getInventory().getHolder(false) instanceof AuctionHolder) e.setCancelled(true);
    }
}
