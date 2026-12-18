package me.tbrk.uhc;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

public final class FeatureListener implements Listener {

    private static final Map<Material, Material> SMELT = new EnumMap<>(Material.class);

    static {
        // drop mentah -> ingot
        SMELT.put(Material.RAW_IRON, Material.IRON_INGOT);
        SMELT.put(Material.RAW_GOLD, Material.GOLD_INGOT);
        SMELT.put(Material.RAW_COPPER, Material.COPPER_INGOT);
        SMELT.put(Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP);
        // kalau ditambang dengan Silk Touch
        SMELT.put(Material.IRON_ORE, Material.IRON_INGOT);
        SMELT.put(Material.DEEPSLATE_IRON_ORE, Material.IRON_INGOT);
        SMELT.put(Material.GOLD_ORE, Material.GOLD_INGOT);
        SMELT.put(Material.DEEPSLATE_GOLD_ORE, Material.GOLD_INGOT);
        SMELT.put(Material.COPPER_ORE, Material.COPPER_INGOT);
        SMELT.put(Material.DEEPSLATE_COPPER_ORE, Material.COPPER_INGOT);
    }

    private static final Set<Material> XP_ORES = EnumSet.of(
            Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
            Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
            Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE);

    private final TBRKUHC plugin;
    private final Game game;
    private final Random random = new Random();

    public FeatureListener(TBRKUHC plugin) {
        this.plugin = plugin;
        this.game = plugin.game();
    }

    private FileConfiguration cfg() { return plugin.getConfig(); }

    private boolean active(World w) {
        if (cfg().getBoolean("features.always-on", false)) return true;
        return game.getPhase() == Game.Phase.RUNNING && w.equals(game.gameWorld());
    }

    // ---------- CutClean: ore langsung jadi ingot ----------

    @EventHandler(ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        if (!cfg().getBoolean("features.cutclean", true) || !active(e.getBlock().getWorld())) return;
        for (Item item : e.getItems()) {
            ItemStack s = item.getItemStack();
            Material to = SMELT.get(s.getType());
            if (to != null) item.setItemStack(new ItemStack(to, s.getAmount()));
        }
    }

    // ---------- Break: xp ore, apel, timber ----------

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        Player p = e.getPlayer();
        if (!active(b.getWorld()) || p.getGameMode() == GameMode.CREATIVE) return;

        Material m = b.getType();

        if (cfg().getBoolean("features.cutclean", true)) {
            if (XP_ORES.contains(m)) e.setExpToDrop(Math.max(e.getExpToDrop(), 1));
            else if (m == Material.ANCIENT_DEBRIS) e.setExpToDrop(Math.max(e.getExpToDrop(), 2));
        }

        if (Tag.LEAVES.isTagged(m)) {
            maybeApple(b);
            return;
        }

        if (cfg().getBoolean("features.timber", true) && Tag.LOGS.isTagged(m)) {
            timber(b, p);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDecay(LeavesDecayEvent e) {
        if (!active(e.getBlock().getWorld())) return;
        maybeApple(e.getBlock());
    }

    private void maybeApple(Block leaf) {
        Material t = leaf.getType();
        boolean all = cfg().getBoolean("features.apple-all-leaves", false);
        if (!all && t != Material.OAK_LEAVES && t != Material.DARK_OAK_LEAVES) return;
        double chance = cfg().getDouble("features.apple-chance", 0.05);
        if (random.nextDouble() < chance) {
            leaf.getWorld().dropItemNaturally(leaf.getLocation().add(0.5, 0.5, 0.5), new ItemStack(Material.APPLE));
        }
    }

    private void timber(Block start, Player p) {
        Material type = start.getType();
        int max = Math.max(1, cfg().getInt("features.timber-max-logs", 250));

        Set<Block> logs = new LinkedHashSet<>();
        Deque<Block> queue = new ArrayDeque<>();
        logs.add(start);
        queue.add(start);
        boolean natural = false;

        while (!queue.isEmpty() && logs.size() < max) {
            Block c = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        Block n = c.getRelative(dx, dy, dz);
                        if (n.getType() == type) {
                            if (logs.size() < max && logs.add(n)) queue.add(n);
                        } else if (Tag.LEAVES.isTagged(n.getType())
                                && n.getBlockData() instanceof Leaves lv && !lv.isPersistent()) {
                            natural = true;
                        }
                    }
                }
            }
        }

        // hanya pohon asli (ada daun alami), supaya rumah dari log tidak ikut hancur
        if (!natural) return;

        ItemStack tool = p.getInventory().getItemInMainHand();

        if (cfg().getBoolean("features.timber-break-leaves", true)) {
            Set<Block> leaves = new LinkedHashSet<>();
            for (Block log : logs) {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dy = -2; dy <= 2; dy++) {
                        for (int dz = -2; dz <= 2; dz++) {
                            Block n = log.getRelative(dx, dy, dz);
                            if (Tag.LEAVES.isTagged(n.getType())
                                    && n.getBlockData() instanceof Leaves lv && !lv.isPersistent()) {
                                leaves.add(n);
                            }
                        }
                    }
                }
                if (leaves.size() > 1500) break;
            }
            for (Block leaf : leaves) {
                maybeApple(leaf);
                leaf.breakNaturally();
            }
        }

        for (Block log : logs) {
            if (!log.equals(start)) log.breakNaturally(tool);
        }
        p.playSound(start.getLocation(), Sound.BLOCK_WOOD_BREAK, 1f, 0.7f);
    }

    // ---------- Golden Head ----------

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        EquipmentSlot hand = e.getHand();
        if (hand == null) return;
        Player p = e.getPlayer();
        ItemStack held = p.getInventory().getItem(hand);
        if (!GoldenHead.is(plugin, held)) return;

        e.setCancelled(true);

        held.setAmount(held.getAmount() - 1);
        p.getInventory().setItem(hand, held.getAmount() <= 0 ? null : held);

        FileConfiguration c = cfg();
        p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,
                c.getInt("golden-head.regen-seconds", 9) * 20,
                c.getInt("golden-head.regen-amplifier", 1)));
        p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION,
                c.getInt("golden-head.absorption-seconds", 120) * 20,
                c.getInt("golden-head.absorption-amplifier", 1)));
        p.setFoodLevel(Math.min(20, p.getFoodLevel() + c.getInt("golden-head.food", 4)));
        p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EAT, 1f, 1f);
    }
}
