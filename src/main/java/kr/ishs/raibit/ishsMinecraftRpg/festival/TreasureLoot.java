package kr.ishs.raibit.ishsMinecraftRpg.festival;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.*;

/** What one kind of treasure chest holds, from festival.yml {@code treasure-chests}. */
public record TreasureLoot(int minStacks, int maxStacks, List<Entry> entries) {
    /** Slots of a single chest. */
    static final int SLOTS = 27;

    /** One possible stack. {@code potion} is {@code null} for anything but potions and tipped arrows. */
    public record Entry(
            Material item, int min, int max, int weight, PotionType potion, Map<String, Integer> enchants) {
        ItemStack create(Random random) {
            ItemStack stack = new ItemStack(item, random.nextInt(min, max + 1));
            if (potion == null && enchants.isEmpty()) return stack;
            ItemMeta meta = stack.getItemMeta();
            if (potion != null) {
                if (!(meta instanceof PotionMeta brewed))
                    throw new IllegalArgumentException("treasure-chests: potion 을 쓸 수 없는 아이템입니다: " + item);
                brewed.setBasePotionType(potion);
            }
            var registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
            enchants.forEach(
                    (name, level) -> {
                        Enchantment enchant = registry.get(NamespacedKey.minecraft(name.toLowerCase(Locale.ROOT)));
                        if (enchant == null)
                            throw new IllegalArgumentException("treasure-chests: 마법 부여 이름을 확인하세요: " + name);
                        meta.addEnchant(enchant, level, true);
                    });
            stack.setItemMeta(meta);
            return stack;
        }
    }

    static TreasureLoot read(ConfigurationSection cfg, String path) {
        List<Integer> stacks = cfg.getIntegerList(path + ".stacks");
        if (stacks.size() != 2 || stacks.get(0) < 1 || stacks.get(0) > stacks.get(1) || stacks.get(1) > SLOTS)
            throw new IllegalArgumentException(path + ".stacks 는 [최소, 최대] 이고 1~" + SLOTS + " 이어야 합니다");
        List<Entry> entries = new ArrayList<>();
        for (Map<?, ?> line : cfg.getMapList(path + ".loot")) entries.add(entry(line, path + ".loot"));
        if (entries.isEmpty()) throw new IllegalArgumentException(path + ".loot 에 아이템을 하나 이상 적으세요");
        return new TreasureLoot(stacks.get(0), stacks.get(1), List.copyOf(entries));
    }

    private static Entry entry(Map<?, ?> line, String path) {
        String name = String.valueOf(line.get("item"));
        Material item = Material.getMaterial(name);
        if (item == null || item.isLegacy() || item == Material.AIR)
            throw new IllegalArgumentException(path + " 아이템 이름을 확인하세요 (대문자 영어 이름): " + name);
        int min = 1, max = 1;
        if (line.get("amount") instanceof List<?> range && range.size() == 2) {
            min = whole(range.get(0), path, name);
            max = whole(range.get(1), path, name);
        } else if (line.get("amount") != null) min = max = whole(line.get("amount"), path, name);
        if (min > max || max > 64)
            throw new IllegalArgumentException(path + " " + name + " 의 amount 는 [최소, 최대] 이고 1~64 여야 합니다");
        PotionType potion = null;
        if (line.get("potion") != null)
            try {
                potion = PotionType.valueOf(String.valueOf(line.get("potion")));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(path + " 물약 이름을 확인하세요: " + line.get("potion"));
            }
        Map<String, Integer> enchants = new LinkedHashMap<>();
        if (line.get("enchants") instanceof Map<?, ?> listed)
            listed.forEach((key, level) -> enchants.put(String.valueOf(key), whole(level, path, name)));
        return new Entry(item, min, max, whole(line.get("weight"), path, name), potion, Map.copyOf(enchants));
    }

    private static int whole(Object value, String path, String name) {
        if (value instanceof Integer n && n >= 1) return n;
        throw new IllegalArgumentException(path + " " + name + " 의 숫자는 1 이상의 정수여야 합니다: " + value);
    }

    /** Builds every entry once, so a wrong name is reported when the settings load. Needs a running server. */
    void check() {
        for (Entry entry : entries) {
            if (!entry.item.isItem() || entry.max > entry.item.getMaxStackSize())
                throw new IllegalArgumentException("treasure-chests: 한 칸에 담을 수 없는 아이템이나 개수입니다: " + entry.item);
            entry.create(new Random());
        }
    }

    /** The entries of one chest. The same entry may come up more than once. */
    List<Entry> draw(Random random) {
        int total = entries.stream().mapToInt(Entry::weight).sum();
        List<Entry> drawn = new ArrayList<>();
        for (int left = random.nextInt(minStacks, maxStacks + 1); left > 0; left--) {
            int at = random.nextInt(total);
            for (Entry entry : entries) {
                at -= entry.weight;
                if (at < 0) {
                    drawn.add(entry);
                    break;
                }
            }
        }
        return drawn;
    }

    /** The contents of a freshly filled chest, scattered over its slots. */
    ItemStack[] roll(Random random) {
        ItemStack[] contents = new ItemStack[SLOTS];
        List<Entry> drawn = draw(random);
        for (int i = 0; i < drawn.size(); i++) contents[i] = drawn.get(i).create(random);
        Collections.shuffle(Arrays.asList(contents), random);
        return contents;
    }
}
