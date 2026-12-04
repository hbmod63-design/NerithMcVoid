package me.nerith.mcvoid;

import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

public class Region {

    public final String world;
    public final int minX, minY, minZ, maxX, maxY, maxZ;

    public Region(String world, int x1, int y1, int z1, int x2, int y2, int z2) {
        this.world = world;
        this.minX = Math.min(x1, x2);
        this.minY = Math.min(y1, y2);
        this.minZ = Math.min(z1, z2);
        this.maxX = Math.max(x1, x2);
        this.maxY = Math.max(y1, y2);
        this.maxZ = Math.max(z1, z2);
    }

    public static Region of(Location a, Location b) {
        return new Region(a.getWorld().getName(),
                a.getBlockX(), a.getBlockY(), a.getBlockZ(),
                b.getBlockX(), b.getBlockY(), b.getBlockZ());
    }

    public boolean contains(Location l) {
        if (l == null || l.getWorld() == null) return false;
        if (!l.getWorld().getName().equals(world)) return false;
        int x = l.getBlockX(), y = l.getBlockY(), z = l.getBlockZ();
        return x >= minX && x <= maxX
                && y >= minY && y <= maxY
                && z >= minZ && z <= maxZ;
    }

    public BoundingBox box() {
        return BoundingBox.of(new Vector(minX, minY, minZ),
                new Vector(maxX + 1, maxY + 1, maxZ + 1));
    }

    public void save(ConfigurationSection s) {
        s.set("world", world);
        s.set("minX", minX);
        s.set("minY", minY);
        s.set("minZ", minZ);
        s.set("maxX", maxX);
        s.set("maxY", maxY);
        s.set("maxZ", maxZ);
    }

    public static Region load(ConfigurationSection s) {
        if (s == null) return null;
        String w = s.getString("world");
        if (w == null) return null;
        return new Region(w,
                s.getInt("minX"), s.getInt("minY"), s.getInt("minZ"),
                s.getInt("maxX"), s.getInt("maxY"), s.getInt("maxZ"));
    }
}
