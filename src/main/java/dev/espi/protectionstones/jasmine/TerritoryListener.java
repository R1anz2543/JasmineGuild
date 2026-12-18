package dev.espi.protectionstones.jasmine;

import dev.espi.protectionstones.PSRegion;
import dev.espi.protectionstones.event.PSBreakProtectBlockEvent;
import dev.espi.protectionstones.event.PSCreateEvent;
import dev.espi.protectionstones.event.PSRemoveEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public class TerritoryListener implements Listener {
    private final JasmineSiege pl;

    public TerritoryListener(JasmineSiege pl) {
        this.pl = pl;
    }

    /** คลิกขวาด้วยธง Raid ในเขตศัตรู = ประกาศสงคราม */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRaidFlagUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        if (e.getClickedBlock() == null || !pl.isRaidFlag(e.getItem())) return;
        e.setCancelled(true);

        Player p = e.getPlayer();
        PSRegion r = PSRegion.fromLocation(e.getClickedBlock().getLocation());
        if (r == null || !pl.territories.isTerritory(r)) {
            pl.send(p, "err-not-territory");
            return;
        }
        String fe = pl.flags.checkRaidUse(p, e.getItem()); // ต้องเป็นสมาชิกกิลด์ + ธงต้องเป็นของกิลด์ตัวเอง
        if (fe != null) {
            pl.send(p, fe);
            return;
        }
        String err = pl.wars.declare(p, r);
        if (err != null) {
            pl.send(p, err);
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand().clone();
        hand.setAmount(hand.getAmount() - 1);
        p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRaidFlagPlace(BlockPlaceEvent e) {
        if (pl.isRaidFlag(e.getItemInHand())) e.setCancelled(true);
    }

    /** คลิกขวาที่ธงอาณาเขต = เปิดเมนูขยายที่ดิน */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFlagClick(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        if (e.getClickedBlock() == null || e.getPlayer().isSneaking() || e.isBlockInHand()) return;
        PSRegion r = pl.territories.atFlag(e.getClickedBlock());
        if (r == null) return;

        Player p = e.getPlayer();
        boolean ok = r.isOwner(p.getUniqueId()) || r.isMember(p.getUniqueId()) || p.hasPermission("jasminesiege.admin")
                || pl.flags.isGuildFlagOf(r, p);
        e.setCancelled(true);
        if (!ok) {
            pl.send(p, "err-not-member");
            return;
        }
        pl.territories.openGui(p, r);
    }

    @EventHandler
    public void onGuiClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof TerritoryGui g)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getRawSlot() == 22) { // ปุ่มออกจากเมนู
            Bukkit.getScheduler().runTask(pl.plugin(), () -> p.closeInventory());
            return;
        }
        if (e.getRawSlot() != 13) return;

        PSRegion r = pl.territories.region(g.world, g.regionId);
        if (r == null) {
            p.closeInventory();
            return;
        }
        String err = pl.territories.expand(p, r);
        if (err != null) {
            pl.send(p, err);
        } else {
            PSRegion nr = pl.territories.region(g.world, g.regionId);
            if (nr != null) {
                int lvl = pl.territories.data(nr).level;
                int size = (nr.getTypeOptions().xRadius + lvl * pl.territories.step()) * 2 + 1;
                pl.send(p, "expand-ok", "size", size, "level", lvl);
            }
        }
        Bukkit.getScheduler().runTask(pl.plugin(), () -> {
            PSRegion again = pl.territories.region(g.world, g.regionId);
            if (again != null && p.isOnline()) pl.territories.openGui(p, again);
        });
    }

    @EventHandler
    public void onGuiDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof TerritoryGui) e.setCancelled(true);
    }

    /**
     * กันทุบธงอาณาเขตระหว่างสงคราม "ก่อน" ที่ PS จะแจกไอเทมคืนให้ผู้เล่น
     * (ถ้ารอให้ PSRemoveEvent ยกเลิกทีหลัง ผู้เล่นจะได้ไอเทมแต่ธงไม่หาย = dupe)
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onBreakProtect(PSBreakProtectBlockEvent e) {
        PSRegion r = e.getRegion();
        if (!pl.territories.isTerritory(r)) return;
        War w = pl.wars.warFor(r.getWorld().getName(), r.getId());
        if (w == null || w.state == War.State.PENDING) return;
        Player p = e.getPlayer();
        if (p != null && p.hasPermission("jasminesiege.admin")) return;
        e.setCancelled(true);
        if (p != null) pl.send(p, "err-war-locked");
    }

    /** ปักธงอาณาเขต: ต้องเป็นสมาชิกกิลด์ และกิลด์ละ 1 ธงเท่านั้น */
    @EventHandler(priority = EventPriority.HIGH)
    public void onCreateCheck(PSCreateEvent e) {
        PSRegion r = e.getRegion();
        Player p = e.getPlayer();
        if (p == null || !pl.territories.isTerritory(r) || p.hasPermission("jasminesiege.admin")) return;
        String err = pl.flags.checkPlace(p);
        if (err != null) {
            e.setCancelled(true);
            pl.send(p, err);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCreated(PSCreateEvent e) {
        PSRegion r = e.getRegion();
        Player p = e.getPlayer();
        if (p != null && pl.territories.isTerritory(r)) pl.flags.onPlaced(p, r);
    }

    /** กันหนีสงครามด้วยการ unclaim */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRemoveCheck(PSRemoveEvent e) {
        PSRegion r = e.getRegion();
        if (!pl.territories.isTerritory(r)) return;
        War w = pl.wars.warFor(r.getWorld().getName(), r.getId());
        if (w == null || w.state == War.State.PENDING) return;
        Player p = e.getPlayer();
        if (p != null && p.hasPermission("jasminesiege.admin")) return;
        e.setCancelled(true);
        if (p != null) pl.send(p, "err-war-locked");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRemoved(PSRemoveEvent e) {
        PSRegion r = e.getRegion();
        if (!pl.territories.isTerritory(r)) return;
        pl.flags.onRegionRemoved(r, e.getPlayer());
        pl.wars.onTerritoryRemoved(r.getWorld().getName(), r.getId());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(pl.plugin(), () -> {
            if (!p.isOnline()) return;
            for (War w : pl.wars.pendingFor(p.getUniqueId(), null)) {
                pl.send(p, "pending-join", "attacker", pl.name(w.attacker),
                        "time", JasmineSiege.fmt(w.acceptDeadline - System.currentTimeMillis()));
            }
        }, 40L);
    }
}
