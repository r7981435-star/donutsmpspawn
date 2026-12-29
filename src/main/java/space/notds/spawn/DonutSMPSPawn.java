package space.notds.spawn;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class DonutSMPSPawn extends JavaPlugin implements Listener {
    private static final int PAGE_SIZE = 45;
    private static final int MENU_SIZE = 54;
    private final Map<UUID, PendingTeleport> pending = new HashMap<>();
    private final Map<String, SpawnPoint> spawns = new HashMap<>();
    private File dataFile;
    private YamlConfiguration data;

    @Override
    public void onEnable() {
        dataFile = new File(getDataFolder(), "spawns.yml");
        loadSpawns();
        Bukkit.getPluginManager().registerEvents(this, this);
        getCommand("spawn").setExecutor((sender, command, label, args) -> {
            if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
            if (!player.hasPermission("donutspawn.use")) { player.sendMessage(color("&cYou don't have permission to use this.")); return true; }
            openMenu(player, 0);
            return true;
        });
        getCommand("setspawn").setExecutor((sender, command, label, args) -> {
            if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
            if (!player.hasPermission("donutspawn.admin")) { player.sendMessage(color("&cYou don't have permission to do this.")); return true; }
            if (args.length != 1) { player.sendMessage(color("&cUsage: /setspawn <name>")); return true; }
            String key = normalize(args[0]);
            if (!key.matches("[a-z0-9_-]{1,32}")) { player.sendMessage(color("&cNames may only contain letters, numbers, _ and - (max 32).")); return true; }
            spawns.put(key, new SpawnPoint(args[0], player.getLocation().clone()));
            saveSpawns();
            player.sendMessage(color("&aSpawn &f" + args[0] + " &asaved at your location."));
            return true;
        });
        getCommand("delspawn").setExecutor((sender, command, label, args) -> {
            if (!(sender instanceof Player player)) { sender.sendMessage("Players only."); return true; }
            if (!player.hasPermission("donutspawn.admin")) { player.sendMessage(color("&cYou don't have permission to do this.")); return true; }
            if (args.length != 1) { player.sendMessage(color("&cUsage: /delspawn <name>")); return true; }
            SpawnPoint removed = spawns.remove(normalize(args[0]));
            if (removed == null) player.sendMessage(color("&cNo spawn named &f" + args[0] + "&c exists."));
            else { saveSpawns(); player.sendMessage(color("&aDeleted spawn &f" + removed.name() + "&a.")); }
            return true;
        });
        getLogger().info("Enabled with " + spawns.size() + " spawn point(s).");
    }

    @Override
    public void onDisable() {
        for (PendingTeleport teleport : new ArrayList<>(pending.values())) teleport.task().cancel();
        pending.clear();
        saveSpawns();
    }

    private void loadSpawns() {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) getLogger().severe("Could not create plugin data folder.");
        data = YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection section = data.getConfigurationSection("spawns");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            String path = "spawns." + key + ".";
            String worldName = data.getString(path + "world");
            World world = worldName == null ? null : Bukkit.getWorld(worldName);
            if (world == null) { getLogger().warning("Skipping spawn '" + key + "': world '" + worldName + "' is not loaded."); continue; }
            Location location = new Location(world, data.getDouble(path + "x"), data.getDouble(path + "y"), data.getDouble(path + "z"),
                    (float) data.getDouble(path + "yaw"), (float) data.getDouble(path + "pitch"));
            spawns.put(normalize(key), new SpawnPoint(data.getString(path + "display", key), location));
        }
    }

    private void saveSpawns() {
        if (data == null) return;
        data.set("spawns", null);
        for (Map.Entry<String, SpawnPoint> entry : spawns.entrySet()) {
            String path = "spawns." + entry.getKey() + ".";
            SpawnPoint point = entry.getValue();
            Location loc = point.location();
            data.set(path + "display", point.name());
            data.set(path + "world", loc.getWorld().getName());
            data.set(path + "x", loc.getX()); data.set(path + "y", loc.getY()); data.set(path + "z", loc.getZ());
            data.set(path + "yaw", loc.getYaw()); data.set(path + "pitch", loc.getPitch());
        }
        try { data.save(dataFile); }
        catch (IOException exception) { getLogger().severe("Could not save spawns.yml: " + exception.getMessage()); }
    }

    private void openMenu(Player player, int page) {
        List<Map.Entry<String, SpawnPoint>> entries = sortedSpawns();
        int pages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int currentPage = Math.max(0, Math.min(page, pages - 1));
        SpawnMenuHolder holder = new SpawnMenuHolder(currentPage);
        Inventory inventory = Bukkit.createInventory(holder, MENU_SIZE, Component.text("Select a spawn", NamedTextColor.DARK_GREEN).decorate(TextDecoration.BOLD));
        holder.setInventory(inventory);
        int start = currentPage * PAGE_SIZE;
        for (int i = start; i < Math.min(start + PAGE_SIZE, entries.size()); i++) {
            SpawnPoint point = entries.get(i).getValue();
            ItemStack item = new ItemStack(Material.COMPASS);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text(point.name(), NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("Click to teleport", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                    Component.text(point.location().getWorld().getName(), NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false)));
            item.setItemMeta(meta);
            inventory.setItem(i - start, item);
        }
        if (currentPage > 0) inventory.setItem(45, menuItem(Material.ARROW, "&aPrevious page"));
        inventory.setItem(49, menuItem(Material.PAPER, "&7Page " + (currentPage + 1) + "/" + pages));
        if (currentPage + 1 < pages) inventory.setItem(53, menuItem(Material.ARROW, "&aNext page"));
        if (entries.isEmpty()) inventory.setItem(22, menuItem(Material.BARRIER, "&cNo spawn locations configured"));
        player.openInventory(inventory);
    }

    private List<Map.Entry<String, SpawnPoint>> sortedSpawns() {
        return spawns.entrySet().stream().sorted(Comparator.comparing(entry -> entry.getValue().name(), String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private ItemStack menuItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(ChatColor.stripColor(color(name))).decoration(TextDecoration.ITALIC, false));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SpawnMenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getClickedInventory() != event.getView().getTopInventory()) return;
        int slot = event.getRawSlot();
        if (slot == 45 && holder.page() > 0) { openMenu(player, holder.page() - 1); return; }
        if (slot == 53) { openMenu(player, holder.page() + 1); return; }
        if (slot < 0 || slot >= PAGE_SIZE) return;
        List<Map.Entry<String, SpawnPoint>> entries = sortedSpawns();
        int index = holder.page() * PAGE_SIZE + slot;
        if (index >= entries.size()) return;
        SpawnPoint point = entries.get(index).getValue();
        player.closeInventory();
        beginTeleport(player, point);
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SpawnMenuHolder) event.setCancelled(true);
    }

    private void beginTeleport(Player player, SpawnPoint point) {
        cancelTeleport(player, null);
        Location start = player.getLocation().clone();
        String destination = point.name();
        player.sendMessage(color("&aTeleporting to &f" + destination + "&a in &f5 seconds&a. Don't move or take damage."));
        final int[] seconds = {5};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!player.isOnline()) { cancelTeleport(player, null); return; }
            PendingTeleport current = pending.get(player.getUniqueId());
            if (current == null) return;
            if (seconds[0] <= 0) {
                pending.remove(player.getUniqueId());
                current.task().cancel();
                player.teleport(point.location().clone());
                player.sendMessage(color("&aTeleported to &f" + destination + "&a."));
                return;
            }
            player.sendActionBar(Component.text("Teleporting in " + seconds[0] + "s  •  Don't move", NamedTextColor.GREEN));
            seconds[0]--;
        }, 0L, 20L);
        pending.put(player.getUniqueId(), new PendingTeleport(start, task));
    }

    private void cancelTeleport(Player player, String reason) {
        PendingTeleport old = pending.remove(player.getUniqueId());
        if (old == null) return;
        old.task().cancel();
        if (reason != null) {
            player.sendActionBar(Component.text("Teleport cancelled: " + reason, NamedTextColor.RED));
            player.sendMessage(color("&cTeleport cancelled: " + reason + "."));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!pending.containsKey(event.getPlayer().getUniqueId()) || event.getTo() == null) return;
        Location from = event.getFrom(), to = event.getTo();
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) cancelTeleport(event.getPlayer(), "you moved");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && pending.containsKey(player.getUniqueId())) cancelTeleport(player, "you took damage");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) { cancelTeleport(event.getPlayer(), null); }

    private static String normalize(String input) { return input.toLowerCase(Locale.ROOT); }
    private static String color(String input) { return ChatColor.translateAlternateColorCodes('&', input); }

    private record SpawnPoint(String name, Location location) {}
    private record PendingTeleport(Location start, BukkitTask task) {}

    private static final class SpawnMenuHolder implements InventoryHolder {
        private final int page;
        private Inventory inventory;
        private SpawnMenuHolder(int page) { this.page = page; }
        int page() { return page; }
        void setInventory(Inventory inventory) { this.inventory = inventory; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
