package dev.espi.protectionstones.jasmine;

import org.bukkit.inventory.ItemStack;

import java.util.*;

/** ข้อมูลคลังของกิลด์หนึ่งกิลด์ (ช่องไอเทมแบบ sparse + ประวัติ) */
public class GuildVault {
    public final UUID guildId;
    public final Map<Integer, ItemStack> items = new TreeMap<>();
    /** ไอเทมที่อ่านไม่ออกตอนโหลด เก็บข้อความดิบไว้เขียนกลับ จะได้ไม่หายแม้อ่านไม่ได้ชั่วคราว */
    public final Map<String, String> unreadable = new LinkedHashMap<>();
    public final List<VaultLogEntry> log = new ArrayList<>(); // เก่า -> ใหม่

    public GuildVault(UUID guildId) {
        this.guildId = guildId;
    }

    public int used() { return items.size() + unreadable.size(); }

    private Set<Integer> reserved() {
        Set<Integer> r = new HashSet<>();
        for (String k : unreadable.keySet()) {
            try { r.add(Integer.parseInt(k)); } catch (NumberFormatException ignored) { }
        }
        return r;
    }

    /** ใส่ไอเทม: รวมกองเดิมก่อน แล้วค่อยลงช่องว่าง @return จำนวนที่ใส่ไม่ได้ */
    public int deposit(ItemStack in, int capacity) {
        return deposit(items, reserved(), in, capacity);
    }

    static int deposit(Map<Integer, ItemStack> map, Set<Integer> reserved, ItemStack in, int capacity) {
        int remaining = in.getAmount();
        int max = in.getMaxStackSize();
        for (int i = 0; i < capacity && remaining > 0; i++) {
            ItemStack s = map.get(i);
            if (s != null && s.isSimilar(in) && s.getAmount() < max) {
                int add = Math.min(max - s.getAmount(), remaining);
                s.setAmount(s.getAmount() + add);
                remaining -= add;
            }
        }
        for (int i = 0; i < capacity && remaining > 0; i++) {
            if (!map.containsKey(i) && !reserved.contains(i)) { // ช่องที่อ่านไม่ออกถือว่าไม่ว่าง
                int put = Math.min(max, remaining);
                ItemStack n = in.clone();
                n.setAmount(put);
                map.put(i, n);
                remaining -= put;
            }
        }
        return remaining;
    }

    /** ทดลองใส่ทั้งชุดโดยไม่แตะของจริง */
    public boolean canFitAll(List<ItemStack> stacks, int capacity) {
        Map<Integer, ItemStack> copy = new TreeMap<>();
        for (Map.Entry<Integer, ItemStack> e : items.entrySet()) copy.put(e.getKey(), e.getValue().clone());
        Set<Integer> res = reserved();
        for (ItemStack s : stacks) {
            if (deposit(copy, res, s, capacity) > 0) return false;
        }
        return true;
    }

    /** หยิบออกจากช่อง (สูงสุด amount ชิ้น) @return ไอเทมที่หยิบ หรือ null */
    public ItemStack take(int slot, int amount) {
        ItemStack s = items.get(slot);
        if (s == null) return null;
        int n = Math.min(amount, s.getAmount());
        ItemStack out = s.clone();
        out.setAmount(n);
        if (n >= s.getAmount()) items.remove(slot);
        else s.setAmount(s.getAmount() - n);
        return out;
    }

    public void addLog(VaultLogEntry e, int max) {
        log.add(e);
        while (log.size() > Math.max(1, max)) log.remove(0);
    }
}
