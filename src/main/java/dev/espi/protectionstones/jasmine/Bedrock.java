package dev.espi.protectionstones.jasmine;

import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * ตรวจว่าเป็นผู้เล่น Bedrock หรือไม่ (เข้าผ่าน Geyser + Floodgate)
 * Floodgate สร้าง UUID ของผู้เล่น Bedrock โดย 64 บิตแรกเป็น 0 เสมอ (ขึ้นต้น 00000000-0000-0000-)
 * วิธีนี้ไม่ต้องมี dependency เพิ่ม และทำงานได้แม้ไม่ได้ติดตั้ง Floodgate (จะได้ false)
 */
public final class Bedrock {
    private Bedrock() { }

    public static boolean is(UUID u) {
        return u != null && u.getMostSignificantBits() == 0L;
    }

    public static boolean is(Player p) {
        return p != null && is(p.getUniqueId());
    }
}
