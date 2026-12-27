package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.festival.TravelStar;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 동아리 스킬 핫바 아이템. 4~8번 칸에 고정되며 PDC 표시(skill = "LOGIC:proof")로 구별한다.
 * 버리기/옮기기/왼손 교체/상자·액자 넣기/죽을 때 떨어뜨리기는 SkillListener 가 막는다.
 */
public final class SkillHotbar {

    private final NamespacedKey skillKey;

    public SkillHotbar(Plugin plugin) {
        this.skillKey = new NamespacedKey(plugin, "skill");
    }

    /** 스킬 핫바 아이템인지 */
    public boolean isSkillItem(ItemStack item) {
        return skillKeyOf(item) != null;
    }

    /** 핫바에 고정된 아이템인지: 스킬 아이템과 이동의 별. 버리기/옮기기/상자 넣기 등을 막을 때 쓴다 */
    public boolean isFixed(ItemStack item) {
        return isSkillItem(item) || TravelStar.is(item);
    }

    /** 아이템 정보(책 편집 전 정보 등)에 스킬 표시가 있는지 */
    public boolean isSkillMeta(ItemMeta meta) {
        return meta != null && meta.getPersistentDataContainer().has(skillKey, PersistentDataType.STRING);
    }

    /** inv 안에 고정 아이템이 하나라도 있는지 */
    public boolean containsFixed(org.bukkit.inventory.Inventory inv) {
        if (inv == null) return false;
        for (ItemStack it : inv.getContents()) if (isFixed(it)) return true;
        return false;
    }

    /** inv 안의 고정 아이템을 모두 지운다 (제작대/거래 칸 등에 들어간 것. 핫바는 refresh 와 TravelStar.keep 이 다시 만든다). @return 지운 것이 있으면 true */
    public boolean purge(org.bukkit.inventory.Inventory inv) {
        if (inv == null) return false;
        boolean any = false;
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (isFixed(contents[i])) {
                inv.setItem(i, null);
                any = true;
            }
        }
        return any;
    }

    /** 아이템에 붙은 스킬 키 ("LOGIC:proof"). 스킬 아이템이 아니면 null */
    public String skillKeyOf(ItemStack item) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(skillKey, PersistentDataType.STRING);
    }

    /** 플레이어의 칸별 스킬 목록 (키트와 경기 시간 해금 기준). 관전/탈락/인증 전이면 비어 있다 */
    public Map<Integer, List<SkillDef>> loadout(Player p) {
        SkillService service = SkillService.get();
        PlayerData pd = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (service == null || pd == null || !service.eligible(p)) return Collections.emptyMap();
        ClubSkillFile file = service.kitOf(p);
        if (file == null) return Collections.emptyMap();
        return SkillLoadout.group(file.skills.values(), service::isUnlocked, MapConfig.showLockedSkills);
    }

    /**
     * 핫바를 동아리/레벨에 맞게 다시 맞춘다. 칸을 차지한 일반 아이템은 빈 칸으로 옮기고(없으면 발밑에 떨어뜨림),
     * 맞지 않는 스킬 아이템(다른 동아리, 다른 칸, 커서/왼손/갑옷 칸 등)은 지운다. 선택한 스킬은 유지한다.
     */
    public void refresh(Player p) {
        PlayerData pd = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (pd == null) return;
        Map<Integer, List<SkillDef>> groups = loadout(p);
        PlayerInventory inv = p.getInventory();

        // 잘못된 위치의 스킬 아이템 지우기
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            String key = skillKeyOf(it);
            if (key == null) continue;
            List<SkillDef> g = groups.get(i);
            if (g == null || g.stream().noneMatch(s -> s.key().equals(key))) {
                // 같은 칸의 다른 스킬로 전환할 수 있으면 아래에서 다시 만든다
                if (g == null || i < SkillConfig.MIN_SLOT || i > SkillConfig.MAX_SLOT) inv.setItem(i, null);
            }
        }
        if (isSkillItem(p.getItemOnCursor())) p.setItemOnCursor(null);

        for (int slot = SkillConfig.MIN_SLOT; slot <= SkillConfig.MAX_SLOT; slot++) {
            List<SkillDef> g = groups.get(slot);
            if (g == null || g.isEmpty()) continue;
            ItemStack cur = inv.getItem(slot);
            String curKey = skillKeyOf(cur);
            if (cur != null && cur.getType() != Material.AIR && curKey == null) {
                inv.setItem(slot, null);
                displace(p, cur);
            }
            SkillDef selected = SkillLoadout.selectedOrFirst(g, curKey);
            inv.setItem(slot, build(selected, g));
        }
    }

    /** 같은 칸의 다음 스킬로 바꾼다. @return 바뀐 스킬 (바꿀 것이 없으면 null) */
    public SkillDef cycle(Player p, int slot) {
        List<SkillDef> g = loadout(p).get(slot);
        if (g == null || g.size() < 2) return null;
        SkillDef next = SkillLoadout.next(g, skillKeyOf(p.getInventory().getItem(slot)));
        p.getInventory().setItem(slot, build(next, g));
        return next;
    }

    /** 일반 아이템을 다른 빈 칸(9~35, 그다음 0~3)으로 옮기고, 자리가 없으면 발밑에 떨어뜨린다 */
    private void displace(Player p, ItemStack item) {
        PlayerInventory inv = p.getInventory();
        List<Integer> order = new ArrayList<>();
        for (int i = 9; i <= 35; i++) order.add(i);
        for (int i = 0; i < SkillConfig.MIN_SLOT; i++) order.add(i);
        for (int i : order) {
            ItemStack at = inv.getItem(i);
            if (at == null || at.getType() == Material.AIR) {
                inv.setItem(i, item);
                return;
            }
        }
        p.getWorld().dropItemNaturally(p.getLocation(), item);
    }

    /**
     * 스킬 아이템 만들기. 설명 아래에 등급/마나/쿨타임/해금 시각과 사용법을 붙인다 (문구는 messages.yml 의 skill.item-*).
     * 잠긴 스킬은 이름 앞에 자물쇠가 붙고, 궁극기는 반짝인다.
     */
    @SuppressWarnings("deprecation")
    ItemStack build(SkillDef def, List<SkillDef> group) {
        SkillService service = SkillService.get();
        boolean unlocked = service == null || service.isUnlocked(def);
        ItemStack item = new ItemStack(def.material, 1);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(unlocked ? Messages.color(def.name)
                : Messages.get("skill.item-locked-name", "skill", org.bukkit.ChatColor.stripColor(Messages.color(def.name))));
        List<String> lore = new ArrayList<>();
        if (def.tier != null) lore.add(Messages.color(SkillTiers.of(def.tier).label()));
        for (String line : def.lore) lore.add(Messages.color(line));
        if (!lore.isEmpty()) lore.add("");
        lore.add(Messages.get("skill.item-mana", "mana", SkillService.format(def.mana)));
        lore.add(Messages.get("skill.item-cooldown", "seconds", SkillService.format(def.cooldown)));
        if (def.tier != null) {
            int minutes = SkillTiers.of(def.tier).unlockMinutes();
            lore.add(minutes <= 0 ? Messages.get("skill.item-unlock-start")
                    : Messages.get("skill.item-unlock", "minutes", minutes));
            if (!unlocked) lore.add(Messages.get("skill.item-locked", "minutes", minutes));
        }
        lore.add(Messages.get("skill.item-use"));
        if (group.size() > 1) {
            lore.add(Messages.get("skill.item-cycle", "index", group.indexOf(def) + 1, "count", group.size()));
        }
        meta.setLore(lore);
        meta.setUnbreakable(true);
        if (def.tier == SkillTier.ULTIMATE && unlocked) meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.values());
        meta.setMaxStackSize(1);
        meta.getPersistentDataContainer().set(skillKey, PersistentDataType.STRING, def.key());
        item.setItemMeta(meta);
        return item;
    }
}
