package space.notds.lifesteal;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public final class Lifesteal extends JavaPlugin implements Listener {
    private NamespacedKey heartKey, beaconKey;
    private final Map<UUID,Integer> hearts = new HashMap<>();
    private final Map<String,UUID> eliminated = new LinkedHashMap<>();
    private final Set<String> beacons = new HashSet<>();
    private final Set<UUID> pendingRevivalEffect = new HashSet<>();

    @Override public void onEnable() {
        saveDefaultConfig();
        heartKey = new NamespacedKey(this,"heart_item");
        beaconKey = new NamespacedKey(this,"revive_beacon");
        loadData();
        Bukkit.getPluginManager().registerEvents(this,this);
        registerRecipes();
        getLogger().info("Lifesteal enabled.");
    }
    @Override public void onDisable() { saveData(); }

    private void loadData() {
        for (String id : getConfig().getConfigurationSection("players") == null ? Collections.<String>emptySet() : getConfig().getConfigurationSection("players").getKeys(false)) {
            try { hearts.put(UUID.fromString(id),getConfig().getInt("players."+id, getConfig().getInt("settings.starting-hearts",10))); } catch (IllegalArgumentException ignored) {}
        }
        for (String id : getConfig().getConfigurationSection("eliminated") == null ? Collections.<String>emptySet() : getConfig().getConfigurationSection("eliminated").getKeys(false)) {
            try { eliminated.put(id,UUID.fromString(getConfig().getString("eliminated."+id))); } catch (Exception ignored) {}
        }
        beacons.addAll(getConfig().getStringList("beacons"));
        pendingRevivalEffect.addAll(getConfig().getStringList("pending-effects").stream().map(s -> { try{return UUID.fromString(s);}catch(Exception e){return null;} }).filter(Objects::nonNull).toList());
    }
    private void saveData() {
        getConfig().set("players",null); hearts.forEach((id,h)->getConfig().set("players."+id.toString(),h));
        getConfig().set("eliminated",null); eliminated.forEach((name,id)->getConfig().set("eliminated."+name,id.toString()));
        getConfig().set("beacons",new ArrayList<>(beacons));
        getConfig().set("pending-effects",pendingRevivalEffect.stream().map(UUID::toString).toList());
        saveConfig();
    }
    private int getHearts(UUID id) { return hearts.computeIfAbsent(id,k->getConfig().getInt("settings.starting-hearts",10)); }
    private int maxHearts() { return Math.max(1,getConfig().getInt("settings.max-hearts",20)); }
    private int minHearts() { return Math.max(0,getConfig().getInt("settings.min-hearts",0)); }
    private void setHearts(UUID id,int amount) {
        int value=Math.max(0,Math.min(maxHearts(),amount)); hearts.put(id,value);
        Player p=Bukkit.getPlayer(id); if(p!=null) applyHealth(p,value);
        saveData();
    }
    private void applyHealth(Player p,int amount) {
        double max=Math.max(2.0,amount*2.0);
        p.setMaxHealth(max);
        if(p.getHealth()>max) p.setHealth(max);
    }
    private ItemStack tagged(Material material,String name,String lore,NamespacedKey key) {
        ItemStack item=new ItemStack(material); ItemMeta meta=item.getItemMeta();
        meta.displayName(Component.text(name,NamedTextColor.RED));
        meta.lore(List.of(Component.text(lore,NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(key,PersistentDataType.BYTE,(byte)1);
        item.setItemMeta(meta); return item;
    }
    private boolean isTagged(ItemStack item,NamespacedKey key) {
        return item!=null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(key,PersistentDataType.BYTE);
    }
    private ItemStack heartItem(int amount) { ItemStack i=tagged(Material.NETHER_STAR,"Heart","Use to gain one heart.",heartKey); i.setAmount(Math.max(1,Math.min(64,amount))); return i; }
    private ItemStack beaconItem(int amount) { ItemStack i=tagged(Material.BEACON,"Revive Beacon","Place and interact to revive an eliminated player.",beaconKey); i.setAmount(Math.max(1,Math.min(64,amount))); return i; }

    private void registerRecipes() {
        ShapedRecipe heart=new ShapedRecipe(new NamespacedKey(this,"craft_heart"),heartItem(1));
        heart.shape("GGG","GNG","GGG"); heart.setIngredient('G',Material.GOLD_INGOT); heart.setIngredient('N',Material.NETHER_STAR); Bukkit.addRecipe(heart);
        ShapedRecipe beacon=new ShapedRecipe(new NamespacedKey(this,"craft_revive_beacon"),beaconItem(1));
        beacon.shape("DDD","DBD","DDD"); beacon.setIngredient('D',Material.DIAMOND); beacon.setIngredient('B',Material.BEACON); Bukkit.addRecipe(beacon);
    }

    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args) {
        if(command.getName().equalsIgnoreCase("withdraw")) {
            if(!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
            int amount=1;
            if(args.length>1) { p.sendMessage(ChatColor.RED+"/withdraw [amount]"); return true; }
            if(args.length==1) try { amount=Integer.parseInt(args[0]); } catch(NumberFormatException e) { p.sendMessage(ChatColor.RED+"Enter a valid amount."); return true; }
            if(amount<1 || amount>64) { p.sendMessage(ChatColor.RED+"Amount must be between 1 and 64."); return true; }
            int current=getHearts(p.getUniqueId());
            if(current-amount<Math.max(1,minHearts())) { p.sendMessage(ChatColor.RED+"You must keep at least "+Math.max(1,minHearts())+" heart(s)."); return true; }
            if(!p.getInventory().addItem(heartItem(amount)).isEmpty()) { p.sendMessage(ChatColor.RED+"Make room in your inventory first."); return true; }
            setHearts(p.getUniqueId(),current-amount);
            p.sendMessage(ChatColor.GREEN+"Withdrew "+amount+" heart(s)."); return true;
        }
        if(command.getName().equalsIgnoreCase("hearts")) {
            if(sender instanceof Player p) p.sendMessage(ChatColor.RED+"You have "+getHearts(p.getUniqueId())+" / "+maxHearts()+" hearts.");
            else sender.sendMessage("Players only.");
            return true;
        }
        if(command.getName().equalsIgnoreCase("lifesteal")) {
            if(!sender.hasPermission("lifesteal.admin")) { sender.sendMessage(ChatColor.RED+"No permission."); return true; }
            if(args.length==1 && args[0].equalsIgnoreCase("reload")) { reloadConfig(); sender.sendMessage(ChatColor.GREEN+"Lifesteal config reloaded."); return true; }
            if(args.length==3 && args[0].equalsIgnoreCase("sethearts")) {
                Player target=Bukkit.getPlayerExact(args[1]); int value;
                try { value=Integer.parseInt(args[2]); } catch(Exception e) { sender.sendMessage(ChatColor.RED+"Invalid number."); return true; }
                if(target==null) { sender.sendMessage(ChatColor.RED+"That player must be online."); return true; }
                setHearts(target.getUniqueId(),value); sender.sendMessage(ChatColor.GREEN+"Updated "+target.getName()+" to "+getHearts(target.getUniqueId())+" hearts."); return true;
            }
            sender.sendMessage(ChatColor.YELLOW+"/lifesteal reload | /lifesteal sethearts <player> <amount>"); return true;
        }
        return false;
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p=e.getPlayer(); int h=getHearts(p.getUniqueId()); applyHealth(p,h);
        if(pendingRevivalEffect.remove(p.getUniqueId())) {
            saveData();
            Bukkit.getScheduler().runTaskLater(this,()->{
                if(!p.isOnline()) return;
                p.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING,p.getLocation().add(0,1,0),100,.6,.8,.6,.2);
                p.getWorld().playSound(p.getLocation(),Sound.ITEM_TOTEM_USE,1f,1f);
            },10L);
        }
    }
    @EventHandler public void onDeath(PlayerDeathEvent e) {
        Player victim=e.getEntity(); UUID victimId=victim.getUniqueId();
        int before=getHearts(victimId);
        int after=before-1;
        Player killer=victim.getKiller();
        boolean playerKill=killer!=null && !killer.getUniqueId().equals(victimId);
        if(playerKill) {
            setHearts(killer.getUniqueId(),getHearts(killer.getUniqueId())+1);
        } else {
            // Environmental deaths drop the lost heart as a physical, usable Heart item.
            e.getDrops().add(heartItem(1));
        }
        if(after<=0) {
            hearts.put(victimId,0);
            eliminated.put(victim.getName(),victimId);
            Bukkit.getBanList(BanList.Type.NAME).addBan(victim.getName(),"You have been eliminated. A Revive Beacon can bring you back.",null,"Lifesteal");
            Bukkit.getScheduler().runTask(this,()->victim.kick(Component.text("You have been eliminated! A player must use a Revive Beacon to revive you.",NamedTextColor.RED)));
            Bukkit.broadcastMessage(ChatColor.RED+victim.getName()+" has been eliminated from the Lifesteal SMP!");
        } else {
            hearts.put(victimId,after);
            Bukkit.broadcastMessage(ChatColor.RED+victim.getName()+" lost a heart. "+after+" remaining.");
        }
        saveData();
    }

    @EventHandler public void onRespawn(PlayerRespawnEvent e) {
        Bukkit.getScheduler().runTask(this,()->applyHealth(e.getPlayer(),getHearts(e.getPlayer().getUniqueId())));
    }
    @EventHandler public void onConsume(PlayerInteractEvent e) {
        if(e.getHand()!=EquipmentSlot.HAND || !isTagged(e.getItem(),heartKey)) return;
        e.setCancelled(true); Player p=e.getPlayer(); int current=getHearts(p.getUniqueId());
        if(current>=maxHearts()) { p.sendMessage(ChatColor.RED+"You are already at the heart limit."); return; }
        ItemStack hand=p.getInventory().getItemInMainHand(); if(hand.getAmount()<=1) p.getInventory().setItemInMainHand(null); else hand.setAmount(hand.getAmount()-1);
        setHearts(p.getUniqueId(),current+1); p.sendMessage(ChatColor.GREEN+"You gained a heart!");
    }

    @EventHandler public void onPlace(BlockPlaceEvent e) {
        if(!isTagged(e.getItemInHand(),beaconKey)) return;
        Location l=e.getBlockPlaced().getLocation(); beacons.add(key(l)); saveData();
    }
    @EventHandler public void onBreak(BlockBreakEvent e) {
        String k=key(e.getBlock().getLocation()); if(!beacons.remove(k)) return;
        e.setDropItems(false); e.setCancelled(true); e.getBlock().setType(Material.AIR);
        e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation(),beaconItem(1)); saveData();
    }
    @EventHandler public void onInteract(PlayerInteractEvent e) {
        if(e.getHand()!=EquipmentSlot.HAND || e.getAction()!=Action.RIGHT_CLICK_BLOCK || e.getClickedBlock()==null) return;
        String k=key(e.getClickedBlock().getLocation()); if(!beacons.contains(k)) return;
        e.setCancelled(true); openReviveMenu(e.getPlayer(),k);
    }
    private void openReviveMenu(Player p,String beacon) {
        List<String> names=new ArrayList<>(eliminated.keySet());
        Inventory inv=Bukkit.createInventory(new BeaconHolder(beacon),54,Component.text("Choose a player to revive",NamedTextColor.DARK_PURPLE));
        int slot=0;
        for(String name:names) {
            if(slot>=54) break;
            OfflinePlayer op=Bukkit.getOfflinePlayer(eliminated.get(name));
            ItemStack head=new ItemStack(Material.PLAYER_HEAD);
            ItemMeta meta=head.getItemMeta(); meta.displayName(Component.text(name,NamedTextColor.RED));
            meta.lore(List.of(Component.text("Click to revive this player",NamedTextColor.GRAY)));
            if(meta instanceof org.bukkit.inventory.meta.SkullMeta skull) skull.setOwningPlayer(op);
            head.setItemMeta(meta); inv.setItem(slot++,head);
        }
        if(names.isEmpty()) inv.setItem(22,new ItemStack(Material.BARRIER));
        p.openInventory(inv);
    }
    @EventHandler public void onMenuClick(InventoryClickEvent e) {
        if(!(e.getView().getTopInventory().getHolder() instanceof BeaconHolder holder)) return;
        e.setCancelled(true);
        if(!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory()!=e.getView().getTopInventory()) return;
        ItemStack clicked=e.getCurrentItem(); if(clicked==null || clicked.getType()!=Material.PLAYER_HEAD || clicked.getItemMeta()==null) return;
        String name=ChatColor.stripColor(clicked.getItemMeta().getDisplayName());
        UUID id=eliminated.get(name); if(id==null) { p.sendMessage(ChatColor.RED+"That player is no longer eligible."); p.closeInventory(); return; }
        Location loc=parseKey(holder.beacon());
        if(loc==null || !beacons.contains(holder.beacon()) || loc.getBlock().getType()!=Material.BEACON) { p.sendMessage(ChatColor.RED+"This revive beacon is no longer valid."); p.closeInventory(); beacons.remove(holder.beacon()); saveData(); return; }
        beacons.remove(holder.beacon()); loc.getBlock().setType(Material.AIR);
        Bukkit.getBanList(BanList.Type.NAME).pardon(name);
        eliminated.remove(name); hearts.put(id,Math.max(1,Math.min(maxHearts(),getConfig().getInt("settings.revived-hearts",10))));
        pendingRevivalEffect.add(id); saveData();
        p.closeInventory(); p.sendMessage(ChatColor.GREEN+"Revived "+name+"! Their ban has been lifted.");
        Bukkit.broadcastMessage(ChatColor.LIGHT_PURPLE+name+" has been revived!");
    }
    @EventHandler public void onDrag(InventoryDragEvent e) {
        if(e.getView().getTopInventory().getHolder() instanceof BeaconHolder) e.setCancelled(true);
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) { saveData(); }

    private String key(Location l) { return l.getWorld().getName()+","+l.getBlockX()+","+l.getBlockY()+","+l.getBlockZ(); }
    private Location parseKey(String k) {
        try { String[] a=k.split(","); World w=Bukkit.getWorld(a[0]); return w==null?null:new Location(w,Integer.parseInt(a[1]),Integer.parseInt(a[2]),Integer.parseInt(a[3])); }
        catch(Exception ex) { return null; }
    }
    private static final class BeaconHolder implements InventoryHolder {
        private final String beacon; BeaconHolder(String beacon){this.beacon=beacon;} String beacon(){return beacon;}
        @Override public Inventory getInventory(){return null;}
    }
}