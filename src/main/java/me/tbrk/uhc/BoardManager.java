package me.tbrk.uhc;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.*;

import static me.tbrk.uhc.TBRKUHC.mm;

public final class BoardManager {

    private static final int MAX_LINES = 15;

    private final TBRKUHC plugin;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private TitleAnimator animator;
    private BukkitTask animTask, lineTask;

    public BoardManager(TBRKUHC plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        buildAnimator();
        int speed = Math.max(1, plugin.getConfig().getInt("animation.speed-ticks", 2));
        animTask = Bukkit.getScheduler().runTaskTimer(plugin, this::animate, 0L, speed);
        lineTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refresh, 0L, 20L);
    }

    public void stop() {
        if (animTask != null) animTask.cancel();
        if (lineTask != null) lineTask.cancel();
        animTask = lineTask = null;
        for (UUID u : boards.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
        boards.clear();
    }

    public void reload() {
        start();
    }

    private void buildAnimator() {
        var section = plugin.getConfig().getConfigurationSection("animation");
        if (section == null) section = plugin.getConfig().createSection("animation");
        animator = new TitleAnimator(section);
    }

    private void animate() {
        Component title = animator.next();
        Component header = Component.newline().append(title).append(Component.newline());
        Component footer = Component.newline()
                .append(mm(plugin.getConfig().getString("tab.footer", "")))
                .append(Component.newline());

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendPlayerListHeaderAndFooter(header, footer);
            Scoreboard sb = boards.get(p.getUniqueId());
            if (sb != null) {
                Objective o = sb.getObjective("uhc");
                if (o != null) o.displayName(title);
            }
        }
    }

    private void refresh() {
        Game g = plugin.game();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (!g.showsBoard(id)) {
                if (boards.remove(id) != null) {
                    p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                }
                continue;
            }
            Scoreboard sb = boards.computeIfAbsent(id, k -> create());
            if (p.getScoreboard() != sb) p.setScoreboard(sb);
            update(sb, lines(p));
        }
        boards.keySet().removeIf(u -> Bukkit.getPlayer(u) == null);
    }

    private Scoreboard create() {
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective o = sb.registerNewObjective("uhc", Criteria.DUMMY, animator.next());
        o.setDisplaySlot(DisplaySlot.SIDEBAR);
        for (int i = 0; i < MAX_LINES; i++) {
            Team t = sb.registerNewTeam("l" + i);
            t.addEntry(entry(i));
        }
        return sb;
    }

    private static String entry(int i) {
        return "§" + Integer.toHexString(i) + "§r";
    }

    private void update(Scoreboard sb, List<Component> lines) {
        Objective o = sb.getObjective("uhc");
        if (o == null) return;
        for (int i = 0; i < MAX_LINES; i++) {
            if (i < lines.size()) {
                Team t = sb.getTeam("l" + i);
                if (t != null) t.prefix(lines.get(i));
                o.getScore(entry(i)).setScore(MAX_LINES - i);
            } else {
                sb.resetScores(entry(i));
            }
        }
    }

    private List<Component> lines(Player p) {
        Game g = plugin.game();
        List<Component> l = new ArrayList<>();

        if (g.getPhase() == Game.Phase.LOBBY) {
            l.add(mm("<gray>Status: <yellow>Menunggu"));
            l.add(mm("<gray>Pemain: <white>" + g.participants().size()));
            l.add(mm("<gray>Mode: <white>" + (g.isTeamMode()
                    ? "Team (maks " + plugin.getConfig().getInt("team-size", 4) + ")" : "Solo")));
            return l;
        }

        World w = g.gameWorld();
        String border = w == null ? "-" : "±" + (int) (w.getWorldBorder().getSize() / 2);
        boolean admin = g.isAdmin(p.getUniqueId());

        l.add(mm("<gray>Alive: <white>" + g.aliveCount()));
        if (g.isTeamMode()) l.add(mm("<gray>Teams: <white>" + g.aliveTeamCount()));
        l.add(mm("<gray>Border: <white>" + border));

        if (!admin) {
            l.add(mm("<gray>Kills: <white>" + g.kills(p.getUniqueId())));
            l.add(mm("<gray>Timer: <white>" + Game.fmt(g.getElapsed())));
            return l;
        }

        l.add(mm("<gray>Timer: <white>" + Game.fmt(g.getElapsed())));
        l.add(Component.text(" "));
        l.add(mm("<red><bold>Kills Pemain"));
        for (Map.Entry<UUID, Integer> e : g.killBoard()) {
            if (l.size() >= MAX_LINES) break;
            String color = g.isAlive(e.getKey()) ? "<white>" : "<dark_gray>";
            Integer tid = g.isTeamMode() ? g.teamIdOf(e.getKey()) : null;
            String tag = tid != null ? "<gray>[T" + tid + "] " : "";
            l.add(mm(tag + color + TBRKUHC.esc(g.name(e.getKey())) + "<gray>: <yellow>" + e.getValue()));
        }
        return l;
    }
}
