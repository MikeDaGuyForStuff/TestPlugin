package com.mikedaguy.magic.arena;

import org.bukkit.Location;
import org.bukkit.World;

public class Arena {

    private final String name;
    private final String worldName;

    private boolean spawn1Set = false;
    private double x1, y1, z1;
    private float yaw1, pitch1;

    private boolean spawn2Set = false;
    private double x2, y2, z2;
    private float yaw2, pitch2;

    private boolean inUse = false;

    public Arena(String name, String worldName) {
        this.name = name;
        this.worldName = worldName;
    }

    public String getName() {
        return name;
    }

    public String getWorldName() {
        return worldName;
    }

    public boolean isInUse() {
        return inUse;
    }

    public void setInUse(boolean inUse) {
        this.inUse = inUse;
    }

    public boolean isReady() {
        return spawn1Set && spawn2Set;
    }

    public void setSpawn1(Location location) {
        this.x1 = location.getX();
        this.y1 = location.getY();
        this.z1 = location.getZ();
        this.yaw1 = location.getYaw();
        this.pitch1 = location.getPitch();
        this.spawn1Set = true;
    }

    public void setSpawn2(Location location) {
        this.x2 = location.getX();
        this.y2 = location.getY();
        this.z2 = location.getZ();
        this.yaw2 = location.getYaw();
        this.pitch2 = location.getPitch();
        this.spawn2Set = true;
    }

    public Location getSpawn1(World world) {
        if (!spawn1Set) return null;
        return new Location(world, x1, y1, z1, yaw1, pitch1);
    }

    public Location getSpawn2(World world) {
        if (!spawn2Set) return null;
        return new Location(world, x2, y2, z2, yaw2, pitch2);
    }

    void loadSpawn1(double x, double y, double z, float yaw, float pitch) {
        this.x1 = x;
        this.y1 = y;
        this.z1 = z;
        this.yaw1 = yaw;
        this.pitch1 = pitch;
        this.spawn1Set = true;
    }

    void loadSpawn2(double x, double y, double z, float yaw, float pitch) {
        this.x2 = x;
        this.y2 = y;
        this.z2 = z;
        this.yaw2 = yaw;
        this.pitch2 = pitch;
        this.spawn2Set = true;
    }

    boolean hasSpawn1() {
        return spawn1Set;
    }

    boolean hasSpawn2() {
        return spawn2Set;
    }

    double[] rawSpawn1() {
        return new double[]{x1, y1, z1, yaw1, pitch1};
    }

    double[] rawSpawn2() {
        return new double[]{x2, y2, z2, yaw2, pitch2};
    }
}
