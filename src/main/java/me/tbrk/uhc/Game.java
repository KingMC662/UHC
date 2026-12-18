package me.tbrk.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.*;

public final class Game {

    public enum Phase { LOBBY, STARTING, RUNNING, ENDING }

    private static final Set<Material> UNSAFE = EnumSet.of(
            Material.CACTUS, Material.MAGMA_BLOCK, Material.CAMPFIRE, Material.SOUL_CAMPFIRE,
            Material.SWEET_BERRY_BUSH, Material.POWDER_SNOW);

    private final TBRKUHC plugin;
    private final Random random = new Random();

    private final Set<UUID> participants = new LinkedHashSet<>();
    private final Set<UUID> alive = new HashSet<>();
    private final Set<UUID> admins = new HashSet<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    private final Map<UUID, Location> deathLocs = new HashMap<>();

    private Phase phase = Phase.LOBBY;
    private int elapsed;
    private boolean shrinking;
    private boolean deathmatch;
    private BukkitTask tickTask, startTask, endTask;

    public Game(TBRKUHC plugin) {
        this.plugin = plugin;
    }

    private FileConfiguration cfg() { return plugin.getConfig(); }

    private int mins(String key) { return Math.max(1, cfg().getInt(key, 1)); }

    // ---------- accessors ----------

    public Phase getPhase() { return phase; }
    public int getElapsed() { return elapsed; }
    public boolean isRunning() { return phase == Phase.RUNNING; }
    public boolean isTeamMode() { return "team".equalsIgnoreCase(cfg().getString("mode", "team")); }
    public boolean isParticipant(UUID id) { return participants.contains(id); }
    public boolean isAlive(UUID id) { return alive.contains(id); }
    public boolean isAdmin(UUID id) { return admins.contains(id); }
    public Set<UUID> participants() { return Collections.unmodifiableSet(participants); }
    public int kills(UUID id) { return kills.getOrDefault(id, 0); }
    public String name(UUID id) { return names.getOrDefault(id, "?"); }
    public Location deathLoc(UUID id) { return deathLocs.get(id); }
    public int aliveCount() { return alive.size(); }

    public boolean isDeadParticipant(UUID id) {
        return (phase == Phase.RUNNING || phase == Phase.ENDING) && participants.contains(id) && !alive.contains(id);
    }

    public boolean isGrace() {
        return phase == Phase.RUNNING && elapsed < mins("times.grace") * 60;
    }

    public boolean showsBoard(UUID id) {
        return participants.contains(id) || admins.contains(id) || spectators.contains(id);
    }

    public World gameWorld() { return Bukkit.getWorld(cfg().getString("world", "world")); }

    public Location lobby() {
        ConfigurationSection s = cfg().getConfigurationSection("lobby");
        if (s != null) {
            World w = Bukkit.getWorld(s.getString("world", "world"));
            if (w != null) {
                return new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
            }
        }
        return Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    public void setLobby(Location l) {
        cfg().set("lobby.world", l.getWorld().getName());
        cfg().set("lobby.x", l.getX());
        cfg().set("lobby.y", l.getY());
        cfg().set("lobby.z", l.getZ());
        cfg().set("lobby.yaw", l.getYaw());
        cfg().set("lobby.pitch", l.getPitch());
        plugin.saveConfig();
    }

    public int aliveTeamCount() {
        Set<String> units = new HashSet<>();
        for (UUID u : alive) units.add(unitKey(u));
        return units.size();
    }

    public boolean sameTeam(UUID a, UUID b) {
        if (!isTeamMode()) return false;
        TeamManager.UTeam ta = plugin.teams().get(a);
        return ta != null && ta == plugin.teams().get(b);
    }

    public Integer teamIdOf(UUID id) {
        TeamManager.UTeam t = plugin.teams().get(id);
        return t == null ? null : t.id;
    }

    /** Daftar kills semua pemain, terbanyak dulu. */
    public List<Map.Entry<UUID, Integer>> killBoard() {
        List<Map.Entry<UUID, Integer>> list = new ArrayList<>();
        for (UUID u : participants) list.add(Map.entry(u, kills(u)));
        list.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        return list;
    }

    private String unitKey(UUID id) {
        if (isTeamMode()) {
            TeamManager.UTeam t = plugin.teams().get(id);
            if (t != null) return "t" + t.id;
        }
        return "p" + id;
    }

    // ---------- join / leave ----------

    public String join(Player p) {
        UUID id = p.getUniqueId();
        if (phase != Phase.LOBBY) return "Game sedang berjalan.";
        if (admins.contains(id)) return "Matikan mode admin dulu (/uhc admin).";
        if (!participants.add(id)) return "Kamu sudah join.";
        names.put(id, p.getName());
        kills.put(id, 0);
        resetPlayer(p);
        p.teleport(lobby());
        return null;
    }

    public String leave(Player p) {
        UUID id = p.getUniqueId();
        if (phase != Phase.LOBBY) return "Tidak bisa keluar saat game berjalan.";
        if (!participants.remove(id)) return "Kamu belum join.";
        plugin.teams().leave(id);
        kills.remove(id);
        return null;
    }

    public String toggleAdmin(Player p) {
        UUID id = p.getUniqueId();
        if (participants.contains(id)) return "Kamu sedang jadi pemain. /uhc leave dulu.";
        if (admins.remove(id)) {
            p.setGameMode(GameMode.SURVIVAL);
            p.sendMessage(plugin.prefixed("<yellow>Mode admin spectator: <red>OFF"));
        } else {
            admins.add(id);
            p.setGameMode(GameMode.SPECTATOR);
            p.sendMessage(plugin.prefixed("<yellow>Mode admin spectator: <green>ON"));
        }
        return null;
    }

    public void handleJoin(Player p) {
        UUID id = p.getUniqueId();
        if (phase == Phase.LOBBY) return;
        if (admins.contains(id)) {
            p.setGameMode(GameMode.SPECTATOR);
            return;
        }
        if (alive.contains(id)) return;
        if (!participants.contains(id)) spectators.add(id);
        p.setGameMode(GameMode.SPECTATOR);
        Location l = deathLocs.get(id);
        if (l == null) {
            World w = gameWorld();
            l = w != null ? w.getSpawnLocation() : lobby();
        }
        p.teleport(l);
    }

    public void handleQuit(Player p) {
        UUID id = p.getUniqueId();
        if (phase == Phase.LOBBY) {
            if (participants.remove(id)) {
                plugin.teams().leave(id);
                kills.remove(id);
            }
            return;
        }
        if (!alive.contains(id)) return;

        if (phase == Phase.RUNNING) {
            Location loc = p.getLocation();
            for (ItemStack i : p.getInventory().getContents()) {
                if (i != null && i.getType() != Material.AIR) loc.getWorld().dropItemNaturally(loc, i);
            }
            p.getInventory().clear();
            plugin.broadcast("<red>" + TBRKUHC.esc(p.getName()) + " <gray>keluar dan tereliminasi.");
            handleDeath(p, null, loc);
        } else {
            alive.remove(id);
        }
    }

    // ---------- start ----------

    public String start() {
        if (phase != Phase.LOBBY) return "Game sudah berjalan.";
        participants.removeIf(u -> Bukkit.getPlayer(u) == null);
        int min = cfg().getInt("min-players", 2);
        if (participants.size() < min) return "Pemain kurang (minimal " + min + ").";
        World w = gameWorld();
        if (w == null) return "World game tidak ditemukan (cek 'world' di config.yml).";

        phase = Phase.STARTING;
        elapsed = 0;
        shrinking = false;
        deathmatch = false;
        alive.clear();
        alive.addAll(participants);
        deathLocs.clear();
        for (UUID u : participants) kills.put(u, 0);

        WorldBorder b = w.getWorldBorder();
        b.setCenter(0, 0);
        b.setSize(cfg().getDouble("border.start-size", 2000));
        b.setDamageAmount(cfg().getDouble("border.damage", 1.0));
        b.setDamageBuffer(cfg().getDouble("border.damage-buffer", 2.0));
        w.setTime(1000);
        w.setStorm(false);

        Map<String, List<Player>> groups = new LinkedHashMap<>();
        for (UUID u : participants) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) groups.computeIfAbsent(unitKey(u), k -> new ArrayList<>()).add(p);
        }

        int countdown = Math.max(1, cfg().getInt("scatter.countdown-seconds", 5));
        int freezeTicks = (countdown + 3) * 20;
        List<Location> used = new ArrayList<>();

        for (List<Player> group : groups.values()) {
            Location base = findSpot(w, used);
            used.add(base);
            for (Player p : group) {
                resetPlayer(p);
                p.teleport(nearby(w, base));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, freezeTicks, 255, false, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, freezeTicks, 128, false, false, false));
            }
        }

        plugin.broadcast("<yellow>Semua pemain di-scatter! Game mulai sebentar lagi...");

        int[] left = {countdown};
        startTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (phase != Phase.STARTING) {
                    cancel();
                    return;
                }
                if (left[0] <= 0) {
                    cancel();
                    begin();
                    return;
                }
                Title t = Title.title(
                        Component.text(String.valueOf(left[0]), NamedTextColor.RED),
                        Component.text("Bersiap!", NamedTextColor.GRAY),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(100)));
                for (UUID u : participants) {
                    Player p = Bukkit.getPlayer(u);
                    if (p == null) continue;
                    p.showTitle(t);
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                }
                left[0]--;
            }
        }.runTaskTimer(plugin, 20L, 20L);
        return null;
    }

    private void begin() {
        alive.removeIf(u -> Bukkit.getPlayer(u) == null);
        phase = Phase.RUNNING;
        elapsed = 0;

        int heads = cfg().getInt("golden-head.start-amount", 3);
        Title t = Title.title(
                Component.text("UHC DIMULAI!", NamedTextColor.RED),
                Component.text("Semoga beruntung", NamedTextColor.GRAY));

        for (UUID u : alive) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            p.removePotionEffect(PotionEffectType.SLOWNESS);
            p.removePotionEffect(PotionEffectType.JUMP_BOOST);
            if (heads > 0) {
                p.getInventory().addItem(GoldenHead.create(plugin, heads)).values()
                        .forEach(i -> p.getWorld().dropItem(p.getLocation(), i));
            }
            p.showTitle(t);
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1f);
        }
        plugin.broadcast("<green>UHC dimulai! PvP aktif setelah <white>" + mins("times.grace") + " menit<green>.");

        tickTask = new BukkitRunnable() {
            @Override
            public void run() {
                tick();
            }
        }.runTaskTimer(plugin, 20L, 20L);
        checkWin();
    }

    // ---------- tick ----------

    private void tick() {
        if (phase != Phase.RUNNING) return;
        elapsed++;
        World w = gameWorld();
        if (w == null) return;
        WorldBorder b = w.getWorldBorder();
        double finalSize = cfg().getDouble("border.final-size", 100);

        int grace = mins("times.grace") * 60;
        int borderStart = mins("times.border-start") * 60;
        int dm = mins("times.deathmatch") * 60;

        if (elapsed == grace) {
            plugin.broadcast("<red><bold>Grace period selesai!</bold> <gray>PvP sekarang aktif.");
            for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 1f);
        }

        if (!shrinking) {
            if (borderStart > 60 && elapsed == borderStart - 60) {
                plugin.broadcast("<yellow>Border mulai menyempit dalam <white>1 menit<yellow>!");
            }
            if (elapsed >= borderStart) {
                shrinking = true;
                b.setSize(finalSize, Math.max(1, mins("times.border-duration") * 60L));
                plugin.broadcast("<red><bold>Border mulai menyempit!</bold> <gray>Ukuran akhir: <white>" + (int) finalSize);
            }
        }

        if (!deathmatch && elapsed >= dm) {
            deathmatch = true;
            plugin.broadcast("<dark_red><bold>DEATHMATCH!</bold> <gray>Tidak ada tempat bersembunyi lagi.");
            if (b.getSize() > finalSize + 1) b.setSize(finalSize, 30);
        }
    }

    public String phaseName() {
        return switch (phase) {
            case LOBBY -> "Lobby";
            case STARTING -> "Scatter";
            case ENDING -> "Selesai";
            case RUNNING -> {
                if (deathmatch) yield "Deathmatch";
                if (shrinking) yield "Border menyempit";
                if (isGrace()) yield "Grace period";
                yield "PvP";
            }
        };
    }

    public String nextInfo() {
        if (phase != Phase.RUNNING) return "-";
        int grace = mins("times.grace") * 60;
        int bs = mins("times.border-start") * 60;
        int dm = mins("times.deathmatch") * 60;
        if (elapsed < grace) return "PvP aktif dalam " + fmt(grace - elapsed);
        if (!shrinking) return "Border menyempit dalam " + fmt(Math.max(0, bs - elapsed));
        if (!deathmatch) return "Deathmatch dalam " + fmt(Math.max(0, dm - elapsed));
        return "-";
    }

    public static String fmt(int sec) {
        int h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%02d:%02d", m, s);
    }

    // ---------- death / win ----------

    public void handleDeath(Player victim, Player killer, Location loc) {
        UUID id = victim.getUniqueId();
        if (!alive.remove(id)) return;
        deathLocs.put(id, loc);
        if (killer != null && !killer.getUniqueId().equals(id) && participants.contains(killer.getUniqueId())) {
            kills.merge(killer.getUniqueId(), 1, Integer::sum);
        }
        checkWin();
    }

    private void checkWin() {
        if (phase != Phase.RUNNING) return;
        Set<String> units = new HashSet<>();
        for (UUID u : alive) units.add(unitKey(u));
        if (units.size() > 1) return;

        if (units.isEmpty()) {
            end("<yellow>Seri! Tidak ada pemenang.");
            return;
        }
        StringJoiner sj = new StringJoiner(", ");
        for (UUID u : alive) sj.add(TBRKUHC.esc(name(u)));
        end("<gold><bold>PEMENANG:</bold> <white>" + sj);
    }

    private void end(String winnerMini) {
        if (phase == Phase.ENDING || phase == Phase.LOBBY) return;
        phase = Phase.ENDING;
        cancelTasks();

        plugin.broadcast(winnerMini);
        Title t = Title.title(TBRKUHC.mm("<gold><bold>GAME SELESAI"), TBRKUHC.mm(winnerMini));
        for (UUID u : everyone()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.showTitle(t);
        }
        long delay = Math.max(1, cfg().getInt("end-delay-seconds", 10)) * 20L;
        endTask = Bukkit.getScheduler().runTaskLater(plugin, this::finish, delay);
    }

    public String stop() {
        if (phase == Phase.LOBBY) return "Tidak ada game yang berjalan.";
        cancelTasks();
        plugin.broadcast("<red>Game dihentikan oleh admin.");
        finish();
        return null;
    }

    private Set<UUID> everyone() {
        Set<UUID> all = new HashSet<>(participants);
        all.addAll(admins);
        all.addAll(spectators);
        return all;
    }

    private void finish() {
        cancelTasks();
        World w = gameWorld();
        if (w != null) w.getWorldBorder().reset();
        Location lobby = lobby();
        for (UUID u : everyone()) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            resetPlayer(p);
            p.teleport(lobby);
        }
        participants.clear();
        alive.clear();
        admins.clear();
        spectators.clear();
        kills.clear();
        deathLocs.clear();
        names.clear();
        plugin.teams().clear();
        phase = Phase.LOBBY;
        elapsed = 0;
        shrinking = false;
        deathmatch = false;
    }

    private void cancelTasks() {
        if (tickTask != null) tickTask.cancel();
        if (startTask != null) startTask.cancel();
        if (endTask != null) endTask.cancel();
        tickTask = startTask = endTask = null;
    }

    public void shutdown() {
        cancelTasks();
        if (phase != Phase.LOBBY) {
            World w = gameWorld();
            if (w != null) w.getWorldBorder().reset();
        }
    }

    // ---------- helpers ----------

    public void resetPlayer(Player p) {
        p.setGameMode(GameMode.SURVIVAL);
        p.getInventory().clear();
        p.getInventory().setArmorContents(new ItemStack[4]);
        p.getInventory().setItemInOffHand(null);
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        p.setAbsorptionAmount(0);
        p.setHealth(20.0);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setExp(0);
        p.setLevel(0);
        p.setFireTicks(0);
        p.setFallDistance(0);
    }

    private Location surface(World w, int x, int z) {
        Block top = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        Material m = top.getType();
        if (top.isLiquid() || !m.isSolid() || UNSAFE.contains(m)
                || Tag.LOGS.isTagged(m) || Tag.LEAVES.isTagged(m)) return null;
        return top.getLocation().add(0.5, 1, 0.5);
    }

    private Location findSpot(World w, List<Location> used) {
        int r = Math.max(10, (int) (w.getWorldBorder().getSize() / 2) - 25);
        double minDist = cfg().getDouble("scatter.min-distance", 100);
        Location best = null;
        for (int i = 0; i < 80; i++) {
            int x = random.nextInt(r * 2 + 1) - r;
            int z = random.nextInt(r * 2 + 1) - r;
            Location loc = surface(w, x, z);
            if (loc == null) continue;
            best = loc;
            double need = i < 50 ? minDist : minDist / 4;
            boolean ok = true;
            for (Location u : used) {
                double dx = u.getX() - loc.getX(), dz = u.getZ() - loc.getZ();
                if (dx * dx + dz * dz < need * need) {
                    ok = false;
                    break;
                }
            }
            if (ok) return loc;
        }
        return best != null ? best : w.getSpawnLocation();
    }

    private Location nearby(World w, Location base) {
        for (int i = 0; i < 10; i++) {
            Location l = surface(w, base.getBlockX() + random.nextInt(7) - 3, base.getBlockZ() + random.nextInt(7) - 3);
            if (l != null) return l;
        }
        return base.clone();
    }
}
