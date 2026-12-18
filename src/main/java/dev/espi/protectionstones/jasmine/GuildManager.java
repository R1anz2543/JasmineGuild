package dev.espi.protectionstones.jasmine;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * ระบบกิลด์ในตัว — ใช้ "ทีม" ของ Minecraft (vanilla scoreboard team) เป็นฐาน:
 * สีชื่อ, suffix [TAG] ท้ายชื่อ, friendly fire, การมองเห็นป้ายชื่อ, การชนกัน
 */
public class GuildManager {
    public static class Invite {
        public final UUID guild, inviter;
        public final long expires;

        public Invite(UUID guild, UUID inviter, long expires) {
            this.guild = guild;
            this.inviter = inviter;
            this.expires = expires;
        }
    }

    private static final Pattern VALID = Pattern.compile("^[\\p{L}\\p{N}\\p{M}_-]+$");

    private final JasmineSiege pl;
    private final File file;
    private final Map<UUID, Guild> guilds = new LinkedHashMap<>();
    private final Map<UUID, UUID> index = new HashMap<>();
    private final Map<UUID, List<Invite>> invites = new HashMap<>();
    private final Set<UUID> chatMode = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Consumer<String>> prompts = new ConcurrentHashMap<>();

    public GuildManager(JasmineSiege pl) {
        this.pl = pl;
        this.file = new File(pl.getDataFolder(), "jasminesiege-guilds.yml");
    }

    // ---------- config helpers ----------
    public int max() { return pl.getConfig().getInt("guild.max-members", 20); }

    /** จำนวนสมาชิกสูงสุดของกิลด์นี้ (ค่าพื้นฐาน + กิลด์ทรี "ขยายสมาชิก") */
    public int maxFor(Guild g) {
        return max() + g.treeLevel("members") * pl.getConfig().getInt("guild.tree.nodes.members.per-level", 5);
    }

    public Guild.Role cfgRole(String path, Guild.Role def) {
        try {
            return Guild.Role.valueOf(pl.getConfig().getString(path, def.name()).toUpperCase());
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    /** ตำแหน่งของผู้เล่นถึงขั้นต่ำที่ตั้งไว้ใน config หรือไม่ */
    public boolean hasRole(Guild g, UUID u, String cfgPath, Guild.Role def) {
        Guild.Role r = g.roleOf(u);
        return r != null && r.rank >= cfgRole(cfgPath, def).rank;
    }

    private ChatColor defaultColor() {
        try {
            ChatColor c = ChatColor.valueOf(pl.getConfig().getString("guild.default-color", "AQUA").toUpperCase());
            if (c.isColor()) return c;
        } catch (IllegalArgumentException ignored) { }
        return ChatColor.AQUA;
    }

    // ---------- lookup ----------
    public Collection<Guild> all() { return guilds.values(); }
    public Guild get(UUID id) { return guilds.get(id); }
    public UUID guildIdOf(UUID player) { return index.get(player); }

    public Guild guildOf(UUID player) {
        UUID id = index.get(player);
        return id == null ? null : guilds.get(id);
    }

    public Guild findByName(String name) {
        for (Guild g : guilds.values()) if (g.name.equalsIgnoreCase(name)) return g;
        return null;
    }

    public boolean sameGuild(UUID a, UUID b) {
        UUID ga = index.get(a);
        return ga != null && ga.equals(index.get(b));
    }

    // ---------- chat prompt / guild chat ----------
    public void prompt(Player p, String msgKey, Consumer<String> cb) {
        p.closeInventory();
        pl.send(p, msgKey);
        prompts.put(p.getUniqueId(), cb);
    }

    public Consumer<String> takePrompt(UUID u) { return prompts.remove(u); }
    public void clearPrompt(UUID u) { prompts.remove(u); }
    public boolean inChatMode(UUID u) { return chatMode.contains(u); }
    public void leaveChatMode(UUID u) { chatMode.remove(u); }

    public boolean toggleChat(Player p) {
        UUID u = p.getUniqueId();
        if (chatMode.remove(u)) {
            pl.send(p, "g-chat-off");
            return false;
        }
        chatMode.add(u);
        pl.send(p, "g-chat-on");
        return true;
    }

    public void sendGuildChat(Player from, String message) {
        Guild g = guildOf(from.getUniqueId());
        if (g == null) return;
        String f = ChatColor.translateAlternateColorCodes('&',
                pl.getConfig().getString("guild.chat-format", "&8[&aGuild&8] &f{player}&7: &f{message}"));
        f = f.replace("{player}", from.getName()).replace("{guild}", g.name)
                .replace("{tag}", g.tag).replace("{message}", message);
        for (UUID u : g.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(f);
        }
    }

    private void broadcast(Guild g, String key, Object... kv) {
        for (UUID u : g.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) pl.send(p, key, kv);
        }
    }

    // ---------- validation ----------
    public String checkName(String n) {
        int min = pl.getConfig().getInt("guild.name-min", 3), mx = pl.getConfig().getInt("guild.name-max", 16);
        if (n.length() < min || n.length() > mx || !VALID.matcher(n).matches()) return "g-err-name";
        return findByName(n) != null ? "g-err-name-taken" : null;
    }

    public String checkTag(String t) {
        int min = pl.getConfig().getInt("guild.tag-min", 2), mx = pl.getConfig().getInt("guild.tag-max", 5);
        if (t.length() < min || t.length() > mx || !VALID.matcher(t).matches()) return "g-err-tag";
        for (Guild g : guilds.values()) if (g.tag.equalsIgnoreCase(t)) return "g-err-tag-taken";
        return null;
    }

    public String autoTag(String name) {
        int mx = pl.getConfig().getInt("guild.tag-max", 5);
        return name.substring(0, Math.min(3, Math.min(mx, name.length()))).toUpperCase();
    }

    // ---------- actions (คืน null = สำเร็จ, ไม่งั้นคืน key ข้อความ error) ----------
    public String create(Player p, String name, String tag) {
        if (guildOf(p.getUniqueId()) != null) return "g-err-in-guild";
        String e = checkName(name);
        if (e != null) return e;
        e = checkTag(tag);
        if (e != null) return e;
        double cost = pl.getConfig().getDouble("guild.create-cost", 0);
        if (cost > 0 && pl.economy() == null) return "err-eco";
        if (!pl.charge(p, cost)) return "err-no-money";

        Guild g = new Guild(UUID.randomUUID(), name, tag);
        g.color = defaultColor();
        g.friendlyFire = pl.getConfig().getBoolean("guild.friendly-fire", false);
        g.createdAt = System.currentTimeMillis();
        g.members.put(p.getUniqueId(), Guild.Role.LEADER);
        guilds.put(g.id, g);
        index.put(p.getUniqueId(), g.id);
        syncTeam(g);
        save();
        return null;
    }

    public List<Invite> invitesFor(UUID u) {
        List<Invite> l = invites.get(u);
        if (l == null) return new ArrayList<>();
        long now = System.currentTimeMillis();
        l.removeIf(i -> i.expires < now || !guilds.containsKey(i.guild));
        return new ArrayList<>(l);
    }

    public String invite(Player inviter, Player target) {
        Guild g = guildOf(inviter.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (g.roleOf(inviter.getUniqueId()) == Guild.Role.MEMBER) return "g-err-rank";
        if (inviter.getUniqueId().equals(target.getUniqueId())) return "g-err-self";
        if (guildOf(target.getUniqueId()) != null) return "g-err-target-in-guild";
        if (g.members.size() >= maxFor(g)) return "g-err-full";

        long exp = System.currentTimeMillis() + pl.getConfig().getLong("guild.invite-expire-seconds", 300) * 1000L;
        List<Invite> l = invites.computeIfAbsent(target.getUniqueId(), k -> new ArrayList<>());
        l.removeIf(i -> i.guild.equals(g.id));
        l.add(new Invite(g.id, inviter.getUniqueId(), exp));

        pl.send(inviter, "g-invite-sent", "player", target.getName());
        TextComponent line = new TextComponent(pl.msg("prefix")
                + pl.msg("g-invite-received", "guild", g.color + g.name + ChatColor.RESET, "player", inviter.getName()));
        TextComponent yes = new TextComponent(ChatColor.GREEN + " [ตอบรับ]");
        yes.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/guild accept " + g.name));
        TextComponent no = new TextComponent(ChatColor.RED + " [ปฏิเสธ]");
        no.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/guild decline " + g.name));
        line.addExtra(yes);
        line.addExtra(no);
        if (Bedrock.is(target)) { // Bedrock ไม่รองรับข้อความแชตที่คลิกได้
            target.sendMessage(pl.msg("prefix")
                    + pl.msg("g-invite-received", "guild", g.color + g.name + ChatColor.RESET, "player", inviter.getName()));
            target.sendMessage(pl.msg("prefix") + pl.msg("bedrock-invite-hint", "guild", g.name));
        } else {
            target.spigot().sendMessage(line);
        }
        return null;
    }

    public String accept(Player p, UUID gid) {
        UUID u = p.getUniqueId();
        if (guildOf(u) != null) return "g-err-in-guild";
        boolean has = false;
        for (Invite i : invitesFor(u)) if (i.guild.equals(gid)) has = true;
        if (!has) return "g-err-no-invite";
        Guild g = guilds.get(gid);
        if (g == null) return "g-err-not-found";
        if (g.members.size() >= maxFor(g)) return "g-err-full";
        if (pl.wars.guildInWar(g.id)) return "g-err-in-war";

        g.members.put(u, Guild.Role.MEMBER);
        index.put(u, g.id);
        invites.remove(u);
        syncTeam(g);
        save();
        broadcast(g, "g-joined", "player", p.getName());
        return null;
    }

    public String decline(Player p, UUID gid) {
        List<Invite> l = invites.get(p.getUniqueId());
        if (l == null || !l.removeIf(i -> i.guild.equals(gid))) return "g-err-no-invite";
        pl.send(p, "g-declined");
        return null;
    }

    public String leave(Player p) {
        Guild g = guildOf(p.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (pl.wars.guildInWar(g.id)) return "g-err-in-war";
        if (g.roleOf(p.getUniqueId()) == Guild.Role.LEADER) {
            if (g.members.size() == 1) {
                if (pl.vaults.hasItems(g.id)) return "g-err-vault-not-empty";
                disbandInternal(g);
                return null;
            }
            return "g-err-leader-leave";
        }
        removeMember(g, p.getUniqueId());
        broadcast(g, "g-left", "player", p.getName());
        pl.send(p, "g-left-you", "guild", g.name);
        return null;
    }

    public String kick(Player actor, UUID target) {
        Guild g = guildOf(actor.getUniqueId());
        if (g == null) return "g-err-no-guild";
        Guild.Role mine = g.roleOf(actor.getUniqueId());
        Guild.Role theirs = g.roleOf(target);
        if (theirs == null) return "g-err-not-found";
        if (target.equals(actor.getUniqueId())) return "g-err-self";
        if (mine == null || mine.rank <= theirs.rank) return "g-err-rank";
        if (pl.wars.guildInWar(g.id)) return "g-err-in-war";
        String name = pl.name(target);
        removeMember(g, target);
        broadcast(g, "g-kicked", "player", name);
        Player t = Bukkit.getPlayer(target);
        if (t != null) pl.send(t, "g-kicked-you", "guild", g.name);
        return null;
    }

    public String promote(Player actor, UUID target) {
        Guild g = guildOf(actor.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (g.roleOf(actor.getUniqueId()) != Guild.Role.LEADER) return "g-err-rank";
        if (g.roleOf(target) != Guild.Role.MEMBER) return "g-err-rank";
        g.members.put(target, Guild.Role.OFFICER);
        save();
        broadcast(g, "g-promoted", "player", pl.name(target));
        return null;
    }

    public String demote(Player actor, UUID target) {
        Guild g = guildOf(actor.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (g.roleOf(actor.getUniqueId()) != Guild.Role.LEADER) return "g-err-rank";
        if (g.roleOf(target) != Guild.Role.OFFICER) return "g-err-rank";
        g.members.put(target, Guild.Role.MEMBER);
        save();
        broadcast(g, "g-demoted", "player", pl.name(target));
        return null;
    }

    public String transfer(Player actor, UUID target) {
        Guild g = guildOf(actor.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (g.roleOf(actor.getUniqueId()) != Guild.Role.LEADER) return "g-err-rank";
        if (!g.members.containsKey(target) || target.equals(actor.getUniqueId())) return "g-err-not-found";
        g.members.put(target, Guild.Role.LEADER);
        g.members.put(actor.getUniqueId(), Guild.Role.OFFICER);
        save();
        broadcast(g, "g-transfer", "player", pl.name(target));
        return null;
    }

    public String disband(Player actor) {
        Guild g = guildOf(actor.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (g.roleOf(actor.getUniqueId()) != Guild.Role.LEADER) return "g-err-rank";
        if (pl.wars.guildInWar(g.id)) return "g-err-in-war";
        if (pl.vaults.hasItems(g.id)) return "g-err-vault-not-empty";
        disbandInternal(g);
        return null;
    }

    public String setColor(Player actor, ChatColor c) {
        Guild g = guildOf(actor.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (g.roleOf(actor.getUniqueId()) != Guild.Role.LEADER) return "g-err-rank";
        g.color = c;
        syncTeam(g);
        save();
        pl.send(actor, "g-color");
        return null;
    }

    public String setTag(Player actor, String tag) {
        Guild g = guildOf(actor.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (g.roleOf(actor.getUniqueId()) != Guild.Role.LEADER) return "g-err-rank";
        if (!tag.equalsIgnoreCase(g.tag)) {
            String e = checkTag(tag);
            if (e != null) return e;
        }
        g.tag = tag;
        syncTeam(g);
        save();
        pl.send(actor, "g-tag", "tag", tag);
        return null;
    }

    public String toggleFriendlyFire(Player actor) {
        Guild g = guildOf(actor.getUniqueId());
        if (g == null) return "g-err-no-guild";
        if (g.roleOf(actor.getUniqueId()) != Guild.Role.LEADER) return "g-err-rank";
        g.friendlyFire = !g.friendlyFire;
        syncTeam(g);
        save();
        broadcast(g, g.friendlyFire ? "g-ff-on" : "g-ff-off");
        return null;
    }

    private void removeMember(Guild g, UUID u) {
        pl.flags.onMemberRemoved(g, u); // ยกเลิกสิทธิ์ใช้ธงของคนที่ออก/ถูกเตะทันที
        g.members.remove(u);
        index.remove(u);
        chatMode.remove(u);
        removeEntry(u);
        syncTeam(g);
        save();
    }

    private void disbandInternal(Guild g) {
        broadcast(g, "g-disbanded", "guild", g.name);
        pl.flags.onGuildDisband(g); // ยกเลิกสิทธิ์ใช้ธงทันที (ลบ region ธงของกิลด์ตาม config)
        for (UUID u : new ArrayList<>(g.members.keySet())) {
            Player op = Bukkit.getPlayer(u);
            if (op != null) pl.flags.stripItems(op, g); // ลบไอเทมธงที่ผูกกับกิลด์นี้
            index.remove(u);
            chatMode.remove(u);
            removeEntry(u);
        }
        Team t = board().getTeam(g.teamName());
        if (t != null) t.unregister();
        pl.vaults.delete(g.id);
        guilds.remove(g.id);
        save();
    }

    // ---------- vanilla team ----------
    private Scoreboard board() {
        return Bukkit.getScoreboardManager().getMainScoreboard();
    }

    private Team.OptionStatus status(String key, String def) {
        try {
            return Team.OptionStatus.valueOf(pl.getConfig().getString(key, def).toUpperCase());
        } catch (IllegalArgumentException e) {
            return Team.OptionStatus.ALWAYS;
        }
    }

    public void syncTeam(Guild g) {
        Scoreboard sb = board();
        Team t = sb.getTeam(g.teamName());
        if (t == null) t = sb.registerNewTeam(g.teamName());
        // ไม่แตะ prefix เพื่อไม่ให้ชนกับ prefix ของ LuckPerms/ปลั๊กอินตกแต่งชื่อ — ใช้ suffix แทน
        t.setColor(pl.getConfig().getBoolean("guild.color-name", true) ? g.color : ChatColor.RESET);
        t.setSuffix(" " + g.color + "[" + g.tag + "]");
        t.setAllowFriendlyFire(g.friendlyFire);
        t.setCanSeeFriendlyInvisibles(true);
        t.setOption(Team.Option.NAME_TAG_VISIBILITY, status("guild.nametag-visibility", "ALWAYS"));
        t.setOption(Team.Option.COLLISION_RULE, status("guild.collision", "ALWAYS"));

        Set<String> want = new HashSet<>();
        for (UUID u : g.members.keySet()) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(u);
            if (op.getName() != null) want.add(op.getName());
        }
        for (String e : new ArrayList<>(t.getEntries())) if (!want.contains(e)) t.removeEntry(e);
        for (String n : want) if (!t.hasEntry(n)) t.addEntry(n);
    }

    private void removeEntry(UUID u) {
        String n = Bukkit.getOfflinePlayer(u).getName();
        if (n == null) return;
        Team t = board().getEntryTeam(n);
        if (t != null && (t.getName().startsWith("js_") || t.getName().startsWith("cs_"))) t.removeEntry(n);
    }

    public void syncAll() {
        Set<String> valid = new HashSet<>();
        for (Guild g : guilds.values()) {
            syncTeam(g);
            valid.add(g.teamName());
        }
        for (Team t : new ArrayList<>(board().getTeams())) {
            if ((t.getName().startsWith("js_") || t.getName().startsWith("cs_")) && !valid.contains(t.getName())) t.unregister();
        }
    }

    public void onJoin(Player p) {
        Guild g = guildOf(p.getUniqueId());
        if (g != null) syncTeam(g);
        else removeEntry(p.getUniqueId());
        int n = invitesFor(p.getUniqueId()).size();
        if (n > 0) pl.send(p, "g-pending-invites", "count", n);
    }

    // ---------- persistence ----------
    private static String str(Object o) { return String.valueOf(o); }

    public void load() {
        guilds.clear();
        index.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (Map<?, ?> m : y.getMapList("guilds")) {
            try {
                Guild g = new Guild(UUID.fromString(str(m.get("id"))), str(m.get("name")), str(m.get("tag")));
                try { g.color = ChatColor.valueOf(str(m.get("color"))); } catch (Exception ignored) { }
                g.friendlyFire = Boolean.parseBoolean(str(m.get("ff")));
                try { g.createdAt = Long.parseLong(str(m.get("created"))); } catch (Exception ignored) { }
                try { g.bank = Double.parseDouble(str(m.get("bank"))); } catch (Exception ignored) { }
                String fw = str(m.get("flagw")), fr = str(m.get("flagr"));
                if (!fw.isEmpty() && !fw.equals("null") && !fr.isEmpty() && !fr.equals("null")) {
                    g.flagWorld = fw;
                    g.flagRegion = fr;
                }
                g.flagIssued = Boolean.parseBoolean(str(m.get("flagi")));
                Object tr = m.get("tree");
                if (tr instanceof Map<?, ?> tm) {
                    for (Map.Entry<?, ?> en : tm.entrySet()) {
                        try { g.tree.put(str(en.getKey()), Integer.parseInt(str(en.getValue()))); } catch (Exception ignored) { }
                    }
                }
                Object dn = m.get("donated");
                if (dn instanceof Map<?, ?> dm) {
                    for (Map.Entry<?, ?> en : dm.entrySet()) {
                        try { g.donated.put(UUID.fromString(str(en.getKey())), Double.parseDouble(str(en.getValue()))); } catch (Exception ignored) { }
                    }
                }
                Object mm = m.get("members");
                if (mm instanceof Map<?, ?> mp) {
                    for (Map.Entry<?, ?> en : mp.entrySet()) {
                        UUID u = UUID.fromString(str(en.getKey()));
                        g.members.put(u, Guild.Role.valueOf(str(en.getValue())));
                        index.put(u, g.id);
                    }
                }
                guilds.put(g.id, g);
            } catch (Exception ex) {
                pl.getLogger().warning("ข้ามข้อมูลกิลด์ที่เสียหาย: " + ex.getMessage());
            }
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Guild g : guilds.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", g.id.toString());
            m.put("name", g.name);
            m.put("tag", g.tag);
            m.put("color", g.color.name());
            m.put("ff", g.friendlyFire);
            m.put("created", g.createdAt);
            m.put("bank", g.bank);
            m.put("flagw", g.flagWorld == null ? "" : g.flagWorld);
            m.put("flagr", g.flagRegion == null ? "" : g.flagRegion);
            m.put("flagi", g.flagIssued);
            m.put("tree", new LinkedHashMap<>(g.tree));
            Map<String, Double> don = new LinkedHashMap<>();
            for (Map.Entry<UUID, Double> en : g.donated.entrySet()) don.put(en.getKey().toString(), en.getValue());
            m.put("donated", don);
            Map<String, String> mem = new LinkedHashMap<>();
            for (Map.Entry<UUID, Guild.Role> e : g.members.entrySet()) mem.put(e.getKey().toString(), e.getValue().name());
            m.put("members", mem);
            list.add(m);
        }
        y.set("guilds", list);
        try {
            pl.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            pl.getLogger().severe("บันทึกไฟล์กิลด์ไม่สำเร็จ: " + e.getMessage());
        }
    }
}
