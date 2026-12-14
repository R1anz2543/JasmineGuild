package dev.espi.protectionstones.jasmine;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import org.bukkit.inventory.InventoryHolder;
import java.util.UUID;
import java.util.function.Consumer;

public class GuildListener implements Listener {
    private final JasmineSiege pl;

    public GuildListener(JasmineSiege pl) {
        this.pl = pl;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;
        // รันบน tick ถัดไป เพื่อให้เปิดเมนูใหม่ได้ปลอดภัย
        Bukkit.getScheduler().runTask(pl.plugin(), () -> m.click(e));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getInventory().getHolder();
        if (h instanceof Menu || h instanceof VaultHolder) e.setCancelled(true);
    }

    /** คลังกิลด์: ยกเลิกทุกคลิกแล้วจัดการฝาก/เบิกเอง (บันทึกประวัติ + กัน dupe) */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onVaultClick(InventoryClickEvent e) {
        if (e.getInventory().getHolder() instanceof VaultHolder h) pl.vaultGui.handleClick(e, h);
    }

    /** รับข้อความที่ผู้เล่นพิมพ์ตอบ prompt (ชื่อกิลด์/แท็ก) และแชตกิลด์ */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        UUID u = p.getUniqueId();
        Consumer<String> cb = pl.guilds.takePrompt(u);
        if (cb != null) {
            e.setCancelled(true);
            String msg = e.getMessage().trim();
            Bukkit.getScheduler().runTask(pl.plugin(), () -> {
                if (msg.equalsIgnoreCase("cancel") || msg.equals("ยกเลิก")) pl.send(p, "g-cancelled");
                else cb.accept(msg);
            });
            return;
        }
        if (pl.guilds.inChatMode(u)) {
            e.setCancelled(true);
            String msg = e.getMessage();
            Bukkit.getScheduler().runTask(pl.plugin(), () -> pl.guilds.sendGuildChat(p, msg));
        }
    }

    /** เติม [TAG] ต่อท้ายชื่อในแชตสาธารณะ (ไม่แตะ prefix ของปลั๊กอินอื่น) */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPublicChat(AsyncPlayerChatEvent e) {
        if (!pl.getConfig().getBoolean("guild.chat-tag-suffix", true)) return;
        Guild g = pl.guilds.guildOf(e.getPlayer().getUniqueId());
        if (g == null) return;
        String fmt = e.getFormat();
        if (!fmt.contains("%1$s")) return;
        e.setFormat(fmt.replace("%1$s", "%1$s" + " " + g.color + "[" + g.tag + "]" + ChatColor.RESET));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        pl.guilds.onJoin(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pl.guilds.clearPrompt(e.getPlayer().getUniqueId());
        pl.guilds.leaveChatMode(e.getPlayer().getUniqueId());
    }
}
