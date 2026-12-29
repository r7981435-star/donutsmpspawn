package space.notds.spawn;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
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

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public final class DonutRTP extends JavaPlugin implements Listener {
    private static final int MENU_SIZE = 27;
    private static final int MAX_ATTEMPTS = 80;
    private final Random random = new Random();
    private final Map<UUID, PendingTeleport> pending = new HashMap<>();
    private final Map<UUID, UUID> activeSearches = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("DonutRTP enabled.");
    }

    @Override
    public void onDisable() {
        for (PendingTeleport teleport : pending.values()) teleport.task().cancel();
        pending.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used by a player.");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (!player.hasPermission("donutrtp.admin")) {
                player.sendMessage(color("&cYou don't have permission to do this."));
                return true;
            }
            reloadConfig();
            player.sendMessage(color("&aDonutRTP configuration reloaded."));
            return true;
        }
        if (!player.hasPermission("donutrtp.use")) {
            player.sendMessage(color("&cYou don't have permission to use RTP."));
            return true;
        }
        if (args.length == 0) {
            openMenu(player);
            return true;
        }
        String dimension = args[0].toLowerCase(Locale.ROOT);
        if (!List.of("overworld", "nether", "end").contains(dimension)) {
            player.sendMessage(color("&cUsage: /rtp [overworld|nether|end]"));
            return true;
        }
        startSearch(player, dimension);
        return true;
    }

    private void openMenu(Player player) {
        RtpMenuHolder holder = new RtpMenuHolder();
        Inventory inventory = Bukkit.createInventory(holder, MENU_SIZE,
                Component.text("RTP Menu", NamedTextColor.DARK_GRAY).decorate(TextDecoration.BOLD));
        holder.setInventory(inventory);
        inventory.setItem(11, dimensionItem("overworld", Material.GRASS_BLOCK, "&aOverworld"));
        inventory.setItem(13, dimensionItem("nether", Material.NETHERRACK, "&cNether"));
        inventory.setItem(15, dimensionItem("end", Material.END_STONE, "&5End"));
        player.openInventory(inventory);
    }

    private ItemStack dimensionItem(String key, Material material, String displayName) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(ChatColor.stripColor(color(displayName))).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("Click to randomly teleport", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("Safe location search", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false)
        ));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof RtpMenuHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || event.getClickedInventory() != event.getView().getTopInventory()) return;
        String dimension = switch (event.getRawSlot()) {
            case 11 -> "overworld";
            case 13 -> "nether";
            case 15 -> "end";
            default -> null;
        };
        if (dimension == null) return;
        player.closeInventory();
        startSearch(player, dimension);
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof RtpMenuHolder) event.setCancelled(true);
    }

    private void startSearch(Player player, String dimension) {
        cancelPending(player, null);
        String base = "dimensions." + dimension + ".";
        if (!getConfig().getBoolean(base + "enabled", true)) {
            player.sendMessage(color("&cThat RTP destination is currently disabled."));
            return;
        }
        World world = Bukkit.getWorld(getConfig().getString(base + "world", defaultWorld(dimension)));
        if (world == null) {
            player.sendMessage(color("&cThat dimension is unavailable. Ask an administrator to check the RTP config."));
            return;
        }
        long cooldownSeconds = getConfig().getLong("settings.cooldown-seconds", 0);
        long remaining = cooldownSeconds - ((System.currentTimeMillis() - cooldowns.getOrDefault(player.getUniqueId(), 0L)) / 1000);
        if (remaining > 0 && !player.hasPermission("donutrtp.bypass.cooldown")) {
            player.sendMessage(color("&cYou must wait &f" + remaining + "s &cbefore using RTP again."));
            return;
        }
        UUID searchId = UUID.randomUUID();
        activeSearches.put(player.getUniqueId(), searchId);
        player.sendMessage(color("&eFinding a safe location in the &f" + dimensionName(dimension) + "&e..."));
        searchAttempt(player, dimension, world, searchId, 1);
    }

    private void searchAttempt(Player player, String dimension, World world, UUID searchId, int attempt) {
        if (!player.isOnline() || !searchId.equals(activeSearches.get(player.getUniqueId()))) return;
        if (attempt > MAX_ATTEMPTS) {
            activeSearches.remove(player.getUniqueId(), searchId);
            player.sendMessage(color("&cCouldn't find a safe location. Please try again."));
            return;
        }
        String base = "dimensions." + dimension + ".";
        int radius = Math.max(128, getConfig().getInt(base + "radius", 10000));
        int centerX = getConfig().getInt(base + "center-x", 0);
        int centerZ = getConfig().getInt(base + "center-z", 0);
        int x = centerX + random.nextInt(radius * 2 + 1) - radius;
        int z = centerZ + random.nextInt(radius * 2 + 1) - radius;
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        Location borderCheck = new Location(world, x, world.getMinHeight(), z);
        if (!world.getWorldBorder().isInside(borderCheck)) {
            searchAttempt(player, dimension, world, searchId, attempt + 1);
            return;
        }

        world.getChunkAtAsync(chunkX, chunkZ, true).whenComplete((chunk, error) ->
                Bukkit.getScheduler().runTask(this, () -> {
                    if (!player.isOnline() || !searchId.equals(activeSearches.get(player.getUniqueId()))) return;
                    if (error != null || chunk == null) {
                        searchAttempt(player, dimension, world, searchId, attempt + 1);
                        return;
                    }
                    Location safe = findSafeLocation(world, x, z, dimension);
                    if (safe == null) {
                        searchAttempt(player, dimension, world, searchId, attempt + 1);
                        return;
                    }
                    activeSearches.remove(player.getUniqueId(), searchId);
                    beginWarmup(player, safe, dimension);
                }));
    }

    private Location findSafeLocation(World world, int x, int z, String dimension) {
        int minY = world.getMinHeight() + 5;
        int maxY = world.getMaxHeight() - 5;
        if (dimension.equals("nether")) {
            // Avoid the bedrock roof and search for a clear, standable pocket.
            int start = Math.min(maxY, 118);
            for (int y = start; y >= minY; y--) {
                if (isSafe(world, x, y, z)) return new Location(world, x + 0.5, y, z + 0.5);
            }
            return null;
        }
        int y = world.getHighestBlockYAt(x, z) + 1;
        if (y < minY || y > maxY || !isSafe(world, x, y, z)) return null;
        return new Location(world, x + 0.5, y, z + 0.5);
    }

    private boolean isSafe(World world, int x, int y, int z) {
        Block floor = world.getBlockAt(x, y - 1, z);
        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);
        Material ground = floor.getType();
        if (!ground.isSolid() || ground == Material.BEDROCK || ground == Material.MAGMA_BLOCK
                || ground == Material.CACTUS || ground == Material.CAMPFIRE || ground == Material.SOUL_CAMPFIRE
                || ground == Material.FIRE || ground == Material.SOUL_FIRE || ground == Material.POWDER_SNOW) return false;
        if (!feet.isPassable() || !head.isPassable()) return false;
        if (feet.isLiquid() || head.isLiquid()) return false;
        String biome = world.getBiome(x, y, z).name();
        return !biome.contains("OCEAN") && !biome.contains("RIVER");
    }

    private void beginWarmup(Player player, Location destination, String dimension) {
        if (!player.isOnline()) return;
        Location start = player.getLocation().clone();
        player.sendMessage(color("&aSafe location found! Teleporting in &f5 seconds&a. Don't move or take damage."));
        final int[] seconds = {5};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!player.isOnline()) {
                cancelPending(player, null);
                return;
            }
            PendingTeleport active = pending.get(player.getUniqueId());
            if (active == null) return;
            if (seconds[0] <= 0) {
                pending.remove(player.getUniqueId());
                active.task().cancel();
                boolean success = player.teleport(destination);
                if (success) {
                    cooldowns.put(player.getUniqueId(), System.currentTimeMillis());
                    player.sendMessage(color("&aRandomly teleported to the &f" + dimensionName(dimension) + "&a."));
                } else {
                    player.sendMessage(color("&cTeleport failed. Please try again."));
                }
                return;
            }
            player.sendActionBar(Component.text("Teleporting in " + seconds[0] + "s  •  Don't move", NamedTextColor.GREEN));
            seconds[0]--;
        }, 0L, 20L);
        pending.put(player.getUniqueId(), new PendingTeleport(start, task));
    }

    private void cancelPending(Player player, String reason) {
        activeSearches.remove(player.getUniqueId());
        PendingTeleport old = pending.remove(player.getUniqueId());
        if (old == null) return;
        old.task().cancel();
        if (reason != null) {
            player.sendActionBar(Component.text("RTP cancelled: " + reason, NamedTextColor.RED));
            player.sendMessage(color("&cRTP cancelled: " + reason + "."));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!pending.containsKey(event.getPlayer().getUniqueId()) || event.getTo() == null) return;
        Location from = event.getFrom(), to = event.getTo();
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            cancelPending(event.getPlayer(), "you moved");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && pending.containsKey(player.getUniqueId())) {
            cancelPending(player, "you took damage");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        cancelPending(event.getPlayer(), null);
    }

    private String defaultWorld(String dimension) {
        return switch (dimension) {
            case "nether" -> "world_nether";
            case "end" -> "world_the_end";
            default -> "world";
        };
    }

    private String dimensionName(String dimension) {
        return switch (dimension) {
            case "nether" -> "Nether";
            case "end" -> "End";
            default -> "Overworld";
        };
    }

    private static String color(String input) {
        return ChatColor.translateAlternateColorCodes('&', input);
    }

    private record PendingTeleport(Location start, BukkitTask task) {}

    private static final class RtpMenuHolder implements InventoryHolder {
        private Inventory inventory;
        void setInventory(Inventory inventory) { this.inventory = inventory; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
