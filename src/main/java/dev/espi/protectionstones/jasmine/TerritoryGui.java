package dev.espi.protectionstones.jasmine;

import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public class TerritoryGui implements InventoryHolder {
    public final String world;
    public final String regionId;
    private final Inventory inv;

    public TerritoryGui(String world, String regionId, String title) {
        this.world = world;
        this.regionId = regionId;
        this.inv = Bukkit.createInventory(this, 27, title);
    }

    @Override
    public Inventory getInventory() {
        return inv;
    }
}
