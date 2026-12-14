package dev.espi.protectionstones.jasmine;

import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/**
 * ช่วงสงคราม WorldGuard flag ของเขตถูกเปิดเป็น ALLOW (WarManager)
 * ที่นี่เราจำกัดให้เฉพาะผู้เข้าร่วมสงครามเท่านั้น และกันธงอาณาเขตไม่ให้พัง
 */
public class WarListener implements Listener {
    private final JasmineSiege pl;

    public WarListener(JasmineSiege pl) {
        this.pl = pl;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent e) {
        War w = pl.wars.activeWarAt(e.getBlock().getLocation());
        if (w == null) return;
        Player p = e.getPlayer();
        if (pl.wars.isCoreBlock(e.getBlock())) {
            e.setCancelled(true);
            pl.send(p, "err-break-core");
        } else if (!pl.wars.isParticipant(p.getUniqueId(), w)) {
            e.setCancelled(true);
            pl.send(p, "err-not-participant");
        }
    }

    /** นับบล็อกที่ฝ่ายโจมตีทุบสำเร็จ (เข้าคะแนนสงคราม) */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreakCount(BlockBreakEvent e) {
        pl.wars.onBlockBreak(e.getPlayer(), e.getBlock().getLocation());
    }

    /** นับการสังหารระหว่างสองฝ่าย (เข้าคะแนนสงคราม) */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.getUniqueId().equals(victim.getUniqueId())) return;
        pl.wars.onKill(killer, victim);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlace(BlockPlaceEvent e) {
        War w = pl.wars.activeWarAt(e.getBlock().getLocation());
        if (w == null) return;
        if (!pl.wars.isParticipant(e.getPlayer().getUniqueId(), w)) {
            e.setCancelled(true);
            pl.send(e.getPlayer(), "err-not-participant");
        }
    }

    /** คนนอกเปิดหีบในเขตสงครามไม่ได้ */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        Block b = e.getClickedBlock();
        War w = pl.wars.activeWarAt(b.getLocation());
        if (w == null || pl.wars.isParticipant(e.getPlayer().getUniqueId(), w)) return;
        if (b.getState(false) instanceof Container) {
            e.setCancelled(true);
            pl.send(e.getPlayer(), "err-not-participant");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(pl.wars::isCoreBlock);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(pl.wars::isCoreBlock);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        if (e.getBlocks().stream().anyMatch(pl.wars::isCoreBlock)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        if (e.getBlocks().stream().anyMatch(pl.wars::isCoreBlock)) e.setCancelled(true);
    }
}
