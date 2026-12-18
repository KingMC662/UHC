package me.tbrk.uhc;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.UUID;

public final class GoldenHead {

    private GoldenHead() {}

    private static NamespacedKey key(TBRKUHC plugin) {
        return new NamespacedKey(plugin, "golden_head");
    }

    public static ItemStack create(TBRKUHC plugin, int amount) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD, amount);
        SkullMeta meta = (SkullMeta) item.getItemMeta();

        String tex = plugin.getConfig().getString("golden-head.texture", "");
        if (tex != null && !tex.isBlank()) {
            PlayerProfile profile = Bukkit.createProfile(UUID.randomUUID());
            profile.setProperty(new ProfileProperty("textures", tex));
            meta.setPlayerProfile(profile);
        }

        meta.displayName(TBRKUHC.mm("<gold><bold>Golden Head</bold>")
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.<Component>of(
                TBRKUHC.mm("<gray>Klik kanan untuk makan").decoration(TextDecoration.ITALIC, false),
                TBRKUHC.mm("<yellow>Regeneration + Absorption").decoration(TextDecoration.ITALIC, false)
        ));
        meta.getPersistentDataContainer().set(key(plugin), PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public static boolean is(TBRKUHC plugin, ItemStack item) {
        if (item == null || item.getType() != Material.PLAYER_HEAD || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key(plugin), PersistentDataType.BYTE);
    }
}
