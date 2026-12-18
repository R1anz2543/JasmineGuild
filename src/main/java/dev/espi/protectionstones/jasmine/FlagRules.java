package dev.espi.protectionstones.jasmine;

import com.sk89q.worldguard.domains.DefaultDomain;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import dev.espi.protectionstones.PSProtectBlock;
import dev.espi.protectionstones.PSRegion;
import dev.espi.protectionstones.ProtectionStones;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;

/**
 * กติกาของธง (ธงอาณาเขต + ธง Raid)
 *  - ธงอาณาเขต: 1 ชิ้นต่อกิลด์ (รวมที่ปักแล้ว + ไอเทมที่ซื้อ/ได้มาแต่ยังไม่ปัก) ไม่ว่าจะซื้อเองหรือซื้อในร้านกิลด์
 *  - ใช้ธงได้เฉพาะสมาชิกกิลด์ ไอเทมธงผูกกับกิลด์ (PDC) → ยุบกิลด์/ออกจากกิลด์ = ใช้ไม่ได้ทันที และลบไอเทมของคนที่ออนไลน์
 */
public class FlagRules {
    private final JasmineSiege pl;
    public final NamespacedKey guildTag;

    public FlagRules(JasmineSiege pl) {
        this.pl = pl;
        this.guildTag = new NamespacedKey(pl.plugin(), "flag_guild");
    }

    // ---------- ตรวจชนิดบล็อก ----------
    public boolean isTerritoryBlock(PSProtectBlock b) {
        return b != null && b.alias != null
                && b.alias.equalsIgnoreCase(pl.getConfig().getString("territory-block-alias", "jasmine_flag"));
    }

    // ---------- ผูกไอเทมกับกิลด์ ----------
    public ItemStack tag(ItemStack it, Guild g) {
        if (it == null || g == null) return it;
        ItemMeta m = it.getItemMeta();
        if (m == null) return it;
        m.getPersistentDataContainer().set(guildTag, PersistentDataType.STRING, g.id.toString());
        it.setItemMeta(m);
        return it;
    }

    public UUID tagOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        ItemMeta m = it.getItemMeta();
        if (m == null) return null;
        String s = m.getPersistentDataContainer().get(guildTag, PersistentDataType.STRING);
        if (s == null) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ---------- ค้นหา / ซ่อมแซมข้อมูล ----------
    public Guild findGuildByFlag(String world, String regionId) {
        for (Guild g : pl.guilds.all()) {
            if (g.flagRegion != null && g.flagRegion.equals(regionId) && world.equals(g.flagWorld)) return g;
        }
        return null;
    }

    /** ถ้า region ของธงที่บันทึกไว้หายไปแล้ว (เช่นลบด้วยคำสั่งอื่น) ให้ล้างบันทึก กันกิลด์ติดสถานะค้าง */
    private void heal(Guild g) {
        if (g.flagRegion == null || g.flagWorld == null || Bukkit.getWorld(g.flagWorld) == null) return;
        if (pl.territories.region(g.flagWorld, g.flagRegion) == null) {
            g.flagRegion = null;
            g.flagWorld = null;
            pl.guilds.save();
        }
    }

    // ---------- ได้รับ / ซื้อ / ปัก ธงอาณาเขต ----------
    /** ก่อนซื้อ/ได้รับ(/ps get) ธงอาณาเขต @return key error หรือ null */
    public String checkAcquire(Player p) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) return "flag-err-need-guild";
        if (!pl.guilds.hasRole(g, p.getUniqueId(), "guild.flag.min-role-place", Guild.Role.OFFICER)) return "flag-err-rank";
        heal(g);
        if (g.flagRegion != null || g.flagIssued) return "flag-err-limit";
        return null;
    }

    /** ก่อนปักธงอาณาเขต (PSCreateEvent) @return key error หรือ null */
    public String checkPlace(Player p) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) return "flag-err-need-guild";
        if (!pl.guilds.hasRole(g, p.getUniqueId(), "guild.flag.min-role-place", Guild.Role.OFFICER)) return "flag-err-rank";
        heal(g);
        if (g.flagRegion != null) return "flag-err-limit";
        for (ItemStack hand : new ItemStack[]{p.getInventory().getItemInMainHand(), p.getInventory().getItemInOffHand()}) {
            if (ProtectionStones.isProtectBlockItem(hand)) {
                UUID t = tagOf(hand);
                if (t != null && !t.equals(g.id)) return "flag-err-foreign"; // ไอเทมของกิลด์อื่น
            }
        }
        return null;
    }

    /** /ps get สำเร็จ → นับว่ากิลด์ได้รับไอเทมธงแล้ว */
    public void onItemIssued(Player p) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) return;
        g.flagIssued = true;
        pl.guilds.save();
    }

    public void onPlaced(Player p, PSRegion r) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null || g.flagRegion != null) return;
        g.flagWorld = r.getWorld().getName();
        g.flagRegion = r.getId();
        g.flagIssued = false;
        pl.guilds.save();
        pl.send(p, "flag-placed", "guild", g.name);
    }

    /**
     * region ธงอาณาเขตถูกลบ
     * remover != null (ผู้เล่นทุบ/unclaim) → PS คืนไอเทมให้ผู้เล่น จึงนับว่ายังมีไอเทมอยู่ (ซื้อเพิ่มไม่ได้)
     */
    public void onRegionRemoved(PSRegion r, Player remover) {
        Guild g = findGuildByFlag(r.getWorld().getName(), r.getId());
        if (g == null) return;
        PSProtectBlock o = r.getTypeOptions();
        boolean itemReturned = remover != null && (o == null || !o.noDrop);
        g.flagRegion = null;
        g.flagWorld = null;
        g.flagIssued = itemReturned;
        pl.guilds.save();
    }

    // ---------- ใช้ธง ----------
    /** ตรวจสิทธิ์ใช้ธง Raid (ต้องเป็นสมาชิกกิลด์ และธงต้องเป็นของกิลด์ตัวเอง) */
    public String checkRaidUse(Player p, ItemStack it) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) return "flag-err-need-guild";
        UUID t = tagOf(it);
        if (t != null && !t.equals(g.id)) return "flag-err-foreign";
        return null;
    }

    /** ตรวจสิทธิ์ขยายที่ดิน/ใช้ธงอาณาเขต */
    public String canExpand(Player p, PSRegion r) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) return "flag-err-need-guild";
        Guild fg = findGuildByFlag(r.getWorld().getName(), r.getId());
        if (fg != null) {
            if (!fg.id.equals(g.id)) return "flag-err-foreign";
            if (!pl.guilds.hasRole(g, p.getUniqueId(), "guild.flag.min-role-use", Guild.Role.OFFICER)) return "flag-err-rank";
            return null;
        }
        return r.isOwner(p.getUniqueId()) ? null : "err-not-owner"; // ธงเดิมที่ไม่ได้ผูกกับกิลด์: เจ้าของเท่านั้น
    }

    public boolean isGuildFlagOf(PSRegion r, Player p) {
        Guild g = pl.guilds.guildOf(p.getUniqueId());
        if (g == null) return false;
        Guild fg = findGuildByFlag(r.getWorld().getName(), r.getId());
        return fg != null && fg.id.equals(g.id);
    }

    // ---------- ออกจากกิลด์ / ยุบกิลด์ ----------
    private int[] strip(Inventory inv, UUID gid) {
        int total = 0, territory = 0;
        ItemStack[] c = inv.getContents();
        for (int i = 0; i < c.length; i++) {
            ItemStack it = c[i];
            if (it == null) continue;
            UUID t = tagOf(it);
            if (t != null && t.equals(gid)) {
                if (ProtectionStones.isProtectBlockItem(it)) territory++;
                total++;
                inv.setItem(i, null);
            }
        }
        return new int[]{total, territory};
    }

    /** ลบไอเทมธงที่ผูกกับกิลด์นี้ออกจากกระเป๋า + Ender Chest ของผู้เล่นที่ออนไลน์ */
    public int stripItems(Player p, Guild g) {
        int[] a = strip(p.getInventory(), g.id);
        int[] b = strip(p.getEnderChest(), g.id);
        if (a[1] + b[1] > 0) { // ไอเทมธงอาณาเขตหายไป → ให้กิลด์ซื้อ/ได้รับใหม่ได้
            g.flagIssued = false;
            pl.guilds.save();
        }
        p.updateInventory();
        return a[0] + b[0];
    }

    /** สมาชิกออก/ถูกเตะ: ลบธงที่ผูกกิลด์ + ถ้าเป็นเจ้าของ region ธงของกิลด์ ให้โอนให้หัวหน้า */
    public void onMemberRemoved(Guild g, UUID u) {
        Player p = Bukkit.getPlayer(u);
        if (p != null) {
            stripItems(p, g);
            pl.send(p, "flag-revoked-member", "guild", g.name);
        }
        if (g.flagRegion == null || g.flagWorld == null) return;
        PSRegion r = pl.territories.region(g.flagWorld, g.flagRegion);
        if (r == null) return;
        ProtectedRegion pr = r.getWGRegion();
        DefaultDomain owners = pr.getOwners();
        DefaultDomain members = pr.getMembers();
        boolean wasOwner = owners.contains(u);
        owners.removePlayer(u);
        members.removePlayer(u);
        UUID leader = g.leader();
        if (wasOwner && leader != null && !leader.equals(u)) owners.addPlayer(leader);
        pr.setOwners(owners);
        pr.setMembers(members);
    }

    /** ยุบกิลด์: ยกเลิกสิทธิ์การใช้ธงทันที (ลบ region ธงของกิลด์ตาม config) */
    public void onGuildDisband(Guild g) {
        String mode = pl.getConfig().getString("guild.flag.on-disband", "REMOVE");
        if (g.flagRegion != null && g.flagWorld != null && mode.equalsIgnoreCase("REMOVE")) {
            PSRegion r = pl.territories.region(g.flagWorld, g.flagRegion);
            if (r != null) r.deleteRegion(true);
        }
        for (UUID u : g.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) pl.send(p, "flag-revoked", "guild", g.name);
        }
    }

    /** แอดมินผูก region ธงอาณาเขตที่ปักไว้ก่อนอัปเดต (ยังไม่เคยผูกกับกิลด์) เข้ากับกิลด์ @return key error หรือ null */
    public String adopt(Guild g, PSRegion r) {
        Guild other = findGuildByFlag(r.getWorld().getName(), r.getId());
        if (other != null && !other.id.equals(g.id)) return "flag-err-foreign";
        g.flagWorld = r.getWorld().getName();
        g.flagRegion = r.getId();
        g.flagIssued = false;
        pl.guilds.save();
        return null;
    }

    /** แอดมินรีเซ็ตสถานะธงอาณาเขตของกิลด์ (กรณีไอเทมหายไปและกิลด์ซื้อใหม่ไม่ได้) */
    public void resetFlag(Guild g) {
        g.flagIssued = false;
        if (g.flagRegion != null && g.flagWorld != null && pl.territories.region(g.flagWorld, g.flagRegion) == null) {
            g.flagRegion = null;
            g.flagWorld = null;
        }
        pl.guilds.save();
    }
}
