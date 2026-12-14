package dev.espi.protectionstones.jasmine;

import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.Arrays;
import java.util.List;

public final class Items {
    private Items() { }

    public static ItemStack make(Material m, String name, String... lore) {
        return make(m, name, Arrays.asList(lore));
    }

    public static ItemStack make(Material m, String name, List<String> lore) {
        ItemStack i = new ItemStack(m);
        ItemMeta im = i.getItemMeta();
        if (im != null) {
            im.setDisplayName(name);
            if (lore != null && !lore.isEmpty()) im.setLore(lore);
            i.setItemMeta(im);
        }
        return i;
    }

    public static ItemStack head(OfflinePlayer p, String name, List<String> lore) {
        ItemStack i = new ItemStack(Material.PLAYER_HEAD);
        if (i.getItemMeta() instanceof SkullMeta sm) {
            sm.setOwningPlayer(p);
            sm.setDisplayName(name);
            if (lore != null && !lore.isEmpty()) sm.setLore(lore);
            i.setItemMeta(sm);
        }
        return i;
    }

    public static ItemStack glass() {
        return make(Material.GRAY_STAINED_GLASS_PANE, " ");
    }
}
