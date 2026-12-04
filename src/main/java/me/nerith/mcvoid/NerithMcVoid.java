package me.nerith.mcvoid;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class NerithMcVoid extends JavaPlugin implements Listener, CommandExecutor {

    private static final String PERM = "nerithmcvoid.admin";

    private NamespacedKey wandKey;

    private final Map<UUID, Location[]> selections = new HashMap<>();
    private final Map<UUID, List<ItemStack>> stored = new HashMap<>();
    private final Map<UUID, Integer> baseline = new HashMap<>();
    private final Set<UUID> inFireworkZone = new HashSet<>();
    private final Set<UUID> voidDeaths = new HashSet<>();

    private Region fireworkZone;
    private Region dieZone;
    private Location lootLoc;

    @Override
    public void onEnable() {
        wandKey = new NamespacedKey(this, "void_wand");
        loadData();

        Bukkit.getPluginManager().registerEvents(this, this);
        for (String cmd : new String[]{"voidwand", "voidset", "voiddie", "voidlootdrop"}) {
            if (getCommand(cmd) != null) getCommand(cmd).setExecutor(this);
        }

        Bukkit.getScheduler().runTaskTimer(this, this::tick, 20L, 2L);
        getLogger().info("NerithMcVoid enabled.");
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            release(p);
        }
    }

    // ------------------------------------------------------------ data

    private void loadData() {
        reloadConfig();
        fireworkZone = Region.load(getConfig().getConfigurationSection("firework-zone"));
        dieZone = Region.load(getConfig().getConfigurationSection("die-zone"));

        ConfigurationSection l = getConfig().getConfigurationSection("loot-location");
        if (l != null && l.getString("world") != null) {
            World w = Bukkit.getWorld(l.getString("world"));
            if (w != null) {
                lootLoc = new Location(w, l.getDouble("x"), l.getDouble("y"), l.getDouble("z"));
            }
        }
    }

    private void saveData() {
        getConfig().set("firework-zone", null);
        getConfig().set("die-zone", null);
        getConfig().set("loot-location", null);

        if (fireworkZone != null) fireworkZone.save(getConfig().createSection("firework-zone"));
        if (dieZone != null) dieZone.save(getConfig().createSection("die-zone"));
        if (lootLoc != null) {
            ConfigurationSection s = getConfig().createSection("loot-location");
            s.set("world", lootLoc.getWorld().getName());
            s.set("x", lootLoc.getX());
            s.set("y", lootLoc.getY());
            s.set("z", lootLoc.getZ());
        }
        saveConfig();
    }

    // ------------------------------------------------------------ commands

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Players only.");
            return true;
        }
        if (!p.hasPermission(PERM)) {
            p.sendMessage(Component.text("You don't have permission.", NamedTextColor.RED));
            return true;
        }

        switch (cmd.getName().toLowerCase()) {
            case "voidwand" -> {
                p.getInventory().addItem(createWand());
                p.sendMessage(Component.text("Left click = Pos1 | Right click = Pos2", NamedTextColor.GREEN));
            }
            case "voidset" -> {
                Region r = selectionOf(p);
                if (r == null) return true;
                fireworkZone = r;
                saveData();
                p.sendMessage(Component.text("Firework zone has been set.", NamedTextColor.GREEN));
            }
            case "voiddie" -> {
                Region r = selectionOf(p);
                if (r == null) return true;
                dieZone = r;
                saveData();
                p.sendMessage(Component.text("Void death zone has been set.", NamedTextColor.GREEN));
            }
            case "voidlootdrop" -> {
                lootLoc = p.getLocation().clone();
                saveData();
                p.sendMessage(Component.text("Loot drop location saved.", NamedTextColor.GREEN));
            }
        }
        return true;
    }

    private Region selectionOf(Player p) {
        Location[] sel = selections.get(p.getUniqueId());
        if (sel == null || sel[0] == null || sel[1] == null) {
            p.sendMessage(Component.text("Select Pos1 and Pos2 with the wand first.", NamedTextColor.RED));
            return null;
        }
        if (!sel[0].getWorld().equals(sel[1].getWorld())) {
            p.sendMessage(Component.text("Both positions must be in the same world.", NamedTextColor.RED));
            return null;
        }
        return Region.of(sel[0], sel[1]);
    }

    private ItemStack createWand() {
        ItemStack item = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Void Wand", NamedTextColor.LIGHT_PURPLE));
        meta.lore(List.of(
                Component.text("Left click: Pos1", NamedTextColor.GRAY),
                Component.text("Right click: Pos2", NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isWand(ItemStack item) {
        if (item == null || item.getType() != Material.BLAZE_ROD || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }

    // ------------------------------------------------------------ wand selection

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getClickedBlock() == null) return;
        if (!isWand(e.getItem())) return;

        Player p = e.getPlayer();
        if (!p.hasPermission(PERM)) return;

        Action a = e.getAction();
        if (a != Action.LEFT_CLICK_BLOCK && a != Action.RIGHT_CLICK_BLOCK) return;

        e.setCancelled(true);
        Location[] sel = selections.computeIfAbsent(p.getUniqueId(), k -> new Location[2]);
        Location loc = e.getClickedBlock().getLocation();

        if (a == Action.LEFT_CLICK_BLOCK) {
            sel[0] = loc;
            p.sendMessage(Component.text("Pos1 set: " + loc.getBlockX() + ", "
                    + loc.getBlockY() + ", " + loc.getBlockZ(), NamedTextColor.AQUA));
        } else {
            sel[1] = loc;
            p.sendMessage(Component.text("Pos2 set: " + loc.getBlockX() + ", "
                    + loc.getBlockY() + ", " + loc.getBlockZ(), NamedTextColor.AQUA));
        }
    }

    // ------------------------------------------------------------ main loop

    private void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR) continue;
            Location loc = p.getLocation();
            UUID id = p.getUniqueId();

            // Instant death zone
            if (dieZone != null && dieZone.contains(loc) && !voidDeaths.contains(id)) {
                voidDeaths.add(id);
                p.setHealth(0.0);
                continue;
            }

            // Firework zone
            boolean in = fireworkZone != null && fireworkZone.contains(loc);
            boolean was = inFireworkZone.contains(id);

            if (in) {
                if (!was) {
                    // just entered: remember how many fireworks he already had
                    inFireworkZone.add(id);
                    baseline.put(id, countFireworks(p));
                } else {
                    enforceZone(p);
                }
                absorbNearbyItems(p);
            } else if (was) {
                inFireworkZone.remove(id);
                baseline.remove(id);
                release(p); // drops only what was taken inside the zone
            }
        }

        moveLootFromDieZone();
    }

    private boolean isFirework(ItemStack item) {
        return item != null && item.getType() == Material.FIREWORK_ROCKET;
    }

    private int countFireworks(Player p) {
        int total = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            if (isFirework(it)) total += it.getAmount();
        }
        return total;
    }

    /** Removes any fireworks gained after entering the zone (from any source). */
    private void enforceZone(Player p) {
        UUID id = p.getUniqueId();
        int base = baseline.getOrDefault(id, 0);
        int current = countFireworks(p);

        if (current <= base) {
            baseline.put(id, current); // he used some, lower the baseline
            return;
        }

        int excess = current - base;
        PlayerInventory inv = p.getInventory();
        ItemStack[] contents = inv.getContents();

        for (int i = contents.length - 1; i >= 0 && excess > 0; i--) {
            ItemStack it = contents[i];
            if (!isFirework(it)) continue;

            int take = Math.min(excess, it.getAmount());
            ItemStack part = it.clone();
            part.setAmount(take);
            store(p, part);

            if (take >= it.getAmount()) {
                inv.setItem(i, null);
            } else {
                it.setAmount(it.getAmount() - take);
                inv.setItem(i, it);
            }
            excess -= take;
        }
    }

    private void store(Player p, ItemStack item) {
        stored.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>()).add(item.clone());
    }

    /** Picks up fireworks lying near the player inside the zone, even with a full inventory. */
    private void absorbNearbyItems(Player p) {
        for (Entity en : p.getNearbyEntities(1.5, 1.5, 1.5)) {
            if (en instanceof Item item && isFirework(item.getItemStack())
                    && item.getPickupDelay() <= 0) {
                store(p, item.getItemStack());
                item.remove();
            }
        }
    }

    /** Hides the firework instead of letting it enter the inventory. */
    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Item item = e.getItem();
        if (fireworkZone == null || !isFirework(item.getItemStack())) return;
        if (!fireworkZone.contains(p.getLocation())) return;

        e.setCancelled(true);
        store(p, item.getItemStack());
        item.remove();
    }

    /** Drops only the fireworks the player took inside the zone. */
    private void release(Player p) {
        List<ItemStack> list = stored.remove(p.getUniqueId());
        if (list == null || list.isEmpty()) return;
        Location loc = p.getLocation();
        for (ItemStack it : list) {
            Item dropped = loc.getWorld().dropItem(loc, it);
            dropped.setPickupDelay(20);
        }
    }

    // ------------------------------------------------------------ death message

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        inFireworkZone.remove(p.getUniqueId());
        baseline.remove(p.getUniqueId());
        release(p);

        if (voidDeaths.remove(p.getUniqueId())) {
            e.deathMessage(Component.text(p.getName() + " falling in the Void", NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        inFireworkZone.remove(p.getUniqueId());
        baseline.remove(p.getUniqueId());
        voidDeaths.remove(p.getUniqueId());
        release(p);
    }

    // ------------------------------------------------------------ loot drop

    @EventHandler
    public void onItemSpawn(ItemSpawnEvent e) {
        if (dieZone == null || lootLoc == null) return;
        Item item = e.getEntity();
        if (!dieZone.contains(item.getLocation())) return;
        Bukkit.getScheduler().runTask(this, () -> moveItem(item));
    }

    private void moveLootFromDieZone() {
        if (dieZone == null || lootLoc == null) return;
        World w = Bukkit.getWorld(dieZone.world);
        if (w == null) return;
        for (Entity en : w.getNearbyEntities(dieZone.box())) {
            if (en instanceof Item item) moveItem(item);
        }
    }

    private void moveItem(Item item) {
        if (lootLoc == null || !item.isValid()) return;
        if (item.getWorld().equals(lootLoc.getWorld())
                && item.getLocation().distanceSquared(lootLoc) < 2.25) {
            return;
        }
        item.teleport(lootLoc);
        item.setVelocity(new Vector(0, 0, 0));
        item.setUnlimitedLifetime(true);
    }
}
