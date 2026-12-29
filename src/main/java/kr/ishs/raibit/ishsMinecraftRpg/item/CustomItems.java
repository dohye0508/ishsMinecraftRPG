package kr.ishs.raibit.ishsMinecraftRpg.item;

import io.papermc.paper.datacomponent.DataComponentTypes;
import kr.ishs.raibit.ishsMinecraftRpg.config.Constants;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * 커스텀 아이템. 이름, 재료, 설명과 효과(effects)는 모두 items.yml에서 읽는다.
 * (기획팀이 코드 없이 수정 가능) 효과 발동은 CustomItemListener 가 담당한다.
 */
public class CustomItems {

    private static NamespacedKey key;
    private static Logger logger;

    /** items.yml에서 읽은 아이템 정의 (ID는 소문자) */
    private static Map<String, Def> definitions = Map.of();

    /** IDs whose texture is in the resource pack. New copies of these items use the pack's item model. */
    private static Set<String> textured = Set.of();

    /** Namespace of the item models and textures in the plugin's resource pack. */
    public static final String MODEL_NAMESPACE = "ishsrpg";

    /** What the resource pack needs to know about one item. {@code name} keeps its color codes. */
    public record Appearance(String id, Material material, String name, boolean handheld) {}

    private static class Def {
        final Material material;
        final String name;
        final List<String> lore;
        final boolean unbreakable;
        final boolean cosmetic;
        final boolean handheld;
        final List<ItemEffect> effects;

        Def(Material material, String name, List<String> lore, boolean unbreakable, boolean cosmetic, boolean handheld,
                List<ItemEffect> effects) {
            this.material = material;
            this.name = name;
            this.lore = lore;
            this.unbreakable = unbreakable;
            this.cosmetic = cosmetic;
            this.handheld = handheld;
            this.effects = effects;
        }
    }

    public static void init(Plugin plugin) {
        key = new NamespacedKey(plugin, "ishsrpg_item");
        logger = plugin.getLogger();
    }

    public static NamespacedKey getKey() {
        return key;
    }

    /** items.yml의 items 항목을 읽어 아이템 정의를 갱신합니다. */
    public static void load(FileConfiguration config) {
        load(config, ids -> {});
    }

    /** Publish only after festival weapons and quest recipes accept the new item IDs. */
    public static void load(FileConfiguration config, Consumer<Set<String>> validate) {
        Map<String, Def> next = readDefinitions(config);
        validate.accept(Set.copyOf(next.keySet()));
        definitions = next;
    }

    private static Map<String, Def> readDefinitions(FileConfiguration config) {
        Map<String, Def> next = new LinkedHashMap<>();
        ConfigurationSection items = config.getConfigurationSection("items");
        if (items == null) {
            if (logger != null) logger.warning("[items.yml] items 항목이 없습니다. 커스텀 아이템이 없습니다.");
            return next;
        }

        for (String id : items.getKeys(false)) {
            ConfigurationSection section = items.getConfigurationSection(id);
            if (section == null) continue;

            String materialName = section.getString("material", "");
            Material material = Material.matchMaterial(materialName);
            if (material == null || Constants.isAir(material)) {
                if (logger != null) {
                    logger.warning("[items.yml] '" + id + "' 아이템의 material '" + materialName
                            + "' 을(를) 찾을 수 없어 건너뜁니다. (영어 대문자 재료 이름인지 확인하세요)");
                }
                continue;
            }

            String name = color(section.getString("name", id));
            List<String> lore = new ArrayList<>();
            for (String line : section.getStringList("lore")) lore.add(color(line));

            List<ItemEffect> effects = new ArrayList<>();
            for (Map<?, ?> rawEffect : section.getMapList("effects")) {
                ItemEffect effect = ItemEffect.parse(id, rawEffect, logger);
                if (effect != null) effects.add(effect);
            }

            next.put(id.toLowerCase(Locale.ROOT), new Def(material, name, lore, section.getBoolean("unbreakable", false),
                    section.getBoolean("cosmetic", false), section.getBoolean("handheld", false), List.copyOf(effects)));
        }
        return next;
    }

    /** 아이템 ID에 설정된 효과 목록 (없으면 빈 목록) */
    public static List<ItemEffect> getEffects(String id) {
        if (id == null) return List.of();
        Def def = definitions.get(id.toLowerCase(Locale.ROOT));
        return def == null ? List.of() : def.effects;
    }

    /** 아이템 ID의 표시 이름 (ItemStack 할당 없이 조회, 없으면 null) */
    public static String getDisplayName(String id) {
        if (id == null) return null;
        Def def = definitions.get(id.toLowerCase(Locale.ROOT));
        return def == null ? null : def.name;
    }

    /** 지급 가능한 아이템 ID 목록 */
    public static List<String> getIds() {
        return new ArrayList<>(definitions.keySet());
    }

    /** Material, name and grip of every item, for building the resource pack. */
    public static List<Appearance> appearances() {
        List<Appearance> list = new ArrayList<>();
        definitions.forEach((id, def) -> list.add(new Appearance(id, def.material, def.name, def.handheld)));
        return list;
    }

    /** Items created after this call use the resource pack's model when their ID is in {@code ids}. */
    public static void setTextured(Set<String> ids) {
        textured = Set.copyOf(ids);
    }

    /** The item model a new copy of this item gets, or null when it keeps the plain Minecraft look. */
    public static NamespacedKey itemModel(String id) {
        if (id == null || !textured.contains(id.toLowerCase(Locale.ROOT))) return null;
        return new NamespacedKey(MODEL_NAMESPACE, id.toLowerCase(Locale.ROOT));
    }

    public static ItemStack create(String id) {
        if (id == null) return null;
        Def def = definitions.get(id.toLowerCase(Locale.ROOT));
        if (def == null) return null;
        return build(def, id.toLowerCase(Locale.ROOT));
    }

    @SuppressWarnings("deprecation")
    private static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }

    @SuppressWarnings("deprecation")
    private static ItemStack build(Def def, String id) {
        ItemStack item = new ItemStack(def.material, 1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(def.name);
        meta.setLore(new ArrayList<>(def.lore));
        meta.setUnbreakable(def.unbreakable);
        // 일반 바닐라 아이템과 구별되도록 마법부여 반짝임 테두리 효과를 부여 (실제 마법부여는 없음)
        meta.setEnchantmentGlintOverride(true);
        NamespacedKey model = itemModel(id);
        if (model != null) meta.setItemModel(model);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        if (def.cosmetic) item.unsetData(DataComponentTypes.ATTRIBUTE_MODIFIERS);
        return item;
    }

    public static String getId(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || key == null) return null;
        return item.getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }
}
