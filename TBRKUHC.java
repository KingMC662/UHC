package me.tbrk.uhc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public final class TBRKUHC extends JavaPlugin {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private TeamManager teams;
    private Game game;
    private BoardManager boards;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        teams = new TeamManager(this);
        game = new Game(this);
        boards = new BoardManager(this);

        UHCCommand uhc = new UHCCommand(this);
        getCommand("uhc").setExecutor(uhc);
        getCommand("uhc").setTabCompleter(uhc);
        getCommand("team").setExecutor(new TeamCommand(this));

        getServer().getPluginManager().registerEvents(new GameListener(this), this);
        getServer().getPluginManager().registerEvents(new FeatureListener(this), this);

        boards.start();
        getLogger().info("TBRK UHC aktif.");
    }

    @Override
    public void onDisable() {
        if (boards != null) boards.stop();
        if (game != null) game.shutdown();
    }

    public void reloadAll() {
        reloadConfig();
        boards.reload();
    }

    public Game game() { return game; }
    public TeamManager teams() { return teams; }

    public static Component mm(String s) { return MM.deserialize(s); }
    public static String esc(String s) { return MM.escapeTags(s); }

    public Component prefixed(String s) {
        return mm("<red><bold>TBRK UHC</bold></red> <dark_gray>»</dark_gray> <gray>" + s);
    }

    public void broadcast(String s) { getServer().broadcast(prefixed(s)); }
    public void ok(CommandSender to, String s) { to.sendMessage(prefixed("<green>" + s)); }
    public void err(CommandSender to, String s) { to.sendMessage(prefixed("<red>" + s)); }
}
