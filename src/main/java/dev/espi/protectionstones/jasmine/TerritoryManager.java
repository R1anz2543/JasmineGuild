package dev.espi.protectionstones.jasmine;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import dev.espi.protectionstones.PSProtectBlock;
import dev.espi.protectionstones.PSRegion;
import dev.espi.protectionstones.ProtectionStones;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class TerritoryManager {
    private final JasmineSiege pl;

    public TerritoryManager(JasmineSiege pl) {
        this.pl = pl;
    }

    // ---------- lookup ----------
    public boolean isTerritory(PSRegion r) {
        if (r == null) return false;
        PSProtectBlock o = r.getTypeOptions();
        return o != null && o.alias != null
                && o.alias.equalsIgnoreCase(pl.getConfig().getString("territory-block-alias", "jasmine_flag"));
    }

    /** คืน region ถ้าบล็อกนี้คือบล็อกธงอาณาเขตจริง ๆ */
    public PSRegion atFlag(Block b) {
        if (!ProtectionStones.isProtectBlock(b)) return null;
        PSRegion r = PSRegion.fromLocation(b.getLocation());
        if (!isTerritory(r)) return null;
        Block core = r.getProtectBlock();
        if (core == null || core.getX() != b.getX() || core.getY() != b.getY() || core.getZ() != b.getZ()) return null;
        return r;
    }

    public PSRegion region(String world, String id) {
        World w = Bukkit.getWorld(world);
        if (w == null) return null;
        RegionManager rm = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(w));
        if (rm == null) return null;
        ProtectedRegion pr = rm.getRegion(id);
        if (pr == null) return null;
        return PSRegion.fromWGRegion(w, pr);
    }

    public DataStore.TData data(PSRegion r) {
        return pl.data.territory(r.getWorld().getName(), r.getId());
    }

    // ---------- numbers ----------
    public int max() { return pl.getConfig().getInt("expansion.max-level", 10); }
    public int step() { return pl.getConfig().getInt("expansion.radius-per-level", 16); }

    public long price(int currentLevel) {
        double base = pl.getConfig().getDouble("expansion.base-price", 10000);
        double mul = pl.getConfig().getDouble("expansion.price-multiplier", 1.5);
        return Math.round(base * Math.pow(mul, currentLevel));
    }

    private int radiusX(PSRegion r, int level) { return r.getTypeOptions().xRadius + level * step(); }
    private int radiusZ(PSRegion r, int level) { return r.getTypeOptions().zRadius + level * step(); }

    // ---------- expand ----------
    /** @return null ถ้าสำเร็จ หรือ key ของข้อความ error */
    public String expand(Player p, PSRegion r) {
        if (!isTerritory(r)) return "err-not-territory";
        String ferr = pl.flags.canExpand(p, r); // ต้องอยู่กิลด์ (+ตำแหน่ง) ถึงจะใช้ธงอาณาเขตได้
        if (ferr != null) return ferr;
        if (pl.wars.warFor(r.getWorld().getName(), r.getId()) != null) return "err-war-locked";

        DataStore.TData d = data(r);
        if (d.level >= max()) return "err-max";

        ProtectedRegion old = r.getWGRegion();
        if (!(old instanceof ProtectedCuboidRegion)) return "err-region-type";
        Block core = r.getProtectBlock();
        if (core == null) return "err-region-type";

        int next = d.level + 1;
        int rx = radiusX(r, next);
        int rz = radiusZ(r, next);
        BlockVector3 omin = old.getMinimumPoint();
        BlockVector3 omax = old.getMaximumPoint();
        BlockVector3 min = BlockVector3.at(core.getX() - rx, omin.getBlockY(), core.getZ() - rz);
        BlockVector3 max = BlockVector3.at(core.getX() + rx, omax.getBlockY(), core.getZ() + rz);

        RegionManager rm = r.getWGRegionManager();
        ProtectedCuboidRegion test = new ProtectedCuboidRegion(old.getId(), min, max);
        for (ProtectedRegion other : rm.getApplicableRegions(test).getRegions()) {
            if (!other.getId().equals(old.getId())) return "err-overlap";
        }

        long price = price(d.level);
        if (price > 0 && pl.economy() == null) return "err-eco";
        if (!pl.charge(p, price)) return "err-no-money";

        ProtectedCuboidRegion nr = new ProtectedCuboidRegion(old.getId(), min, max);
        nr.setOwners(old.getOwners());
        nr.setMembers(old.getMembers());
        nr.setFlags(old.getFlags());
        nr.setPriority(old.getPriority());
        try {
            if (old.getParent() != null) nr.setParent(old.getParent());
        } catch (ProtectedRegion.CircularInheritanceException ignored) { }
        rm.addRegion(nr); // แทนที่ region เดิมที่มี id เดียวกัน

        d.level = next;
        pl.data.save();
        return null;
    }

    // ---------- GUI ----------
    private ItemStack item(Material m, String name, List<String> lore) {
        ItemStack i = new ItemStack(m);
        ItemMeta im = i.getItemMeta();
        if (im != null) {
            im.setDisplayName(name);
            if (lore != null) im.setLore(lore);
            i.setItemMeta(im);
        }
        return i;
    }

    public void openGui(Player p, PSRegion r) {
        DataStore.TData d = data(r);
        int lvl = d.level;
        int curSize = radiusX(r, lvl) * 2 + 1;

        TerritoryGui g = new TerritoryGui(r.getWorld().getName(), r.getId(), pl.msg("gui-title"));
        Inventory inv = g.getInventory();
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ", null);
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);

        List<String> info = new ArrayList<>();
        info.add(pl.msg("gui-level", "level", lvl, "max", max()));
        info.add(pl.msg("gui-size", "size", curSize));
        inv.setItem(11, item(Material.PAPER, pl.msg("gui-info-name"), info));

        if (lvl >= max()) {
            inv.setItem(13, item(Material.BARRIER, pl.msg("gui-max"), null));
        } else {
            List<String> buy = new ArrayList<>();
            buy.add(pl.msg("gui-next", "size", radiusX(r, lvl + 1) * 2 + 1));
            buy.add(pl.msg("gui-price", "price", price(lvl)));
            buy.add(pl.msg("gui-click"));
            inv.setItem(13, item(Material.EMERALD, pl.msg("gui-buy-name"), buy));
        }

        List<String> war = new ArrayList<>();
        War w = pl.wars.warFor(r.getWorld().getName(), r.getId());
        long now = System.currentTimeMillis();
        if (w != null) {
            long left = w.state == War.State.PENDING ? w.acceptDeadline - now
                    : w.state == War.State.SCHEDULED ? w.startAt - now : w.endAt - now;
            war.add(pl.msg("gui-war-state", "state", pl.msg("state-" + w.state.name()), "time", JasmineSiege.fmt(left)));
        } else if (d.shieldUntil > now) {
            war.add(pl.msg("gui-war-shield", "time", JasmineSiege.fmt(d.shieldUntil - now)));
        } else {
            war.add(pl.msg("gui-war-none"));
        }
        inv.setItem(15, item(Material.CLOCK, pl.msg("gui-war-name"), war));

        inv.setItem(22, item(Material.BARRIER, pl.msg("gui-close"), null));

        p.openInventory(inv);
    }
}
