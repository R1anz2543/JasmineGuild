package dev.espi.protectionstones.jasmine;

import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.UUID;

public class VaultHolder implements InventoryHolder {
    public final UUID guildId;
    public final int page;
    public Runnable back;
    private final Inventory inv;

    public VaultHolder(UUID guildId, int page, String title) {
        this.guildId = guildId;
        this.page = page;
        this.inv = Bukkit.createInventory(this, 54, title);
    }

    @Override
    public Inventory getInventory() { return inv; }
}
