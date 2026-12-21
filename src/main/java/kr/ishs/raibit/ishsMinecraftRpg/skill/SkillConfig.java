package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.config.Constants;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * 동아리별 스킬 파일(skills/&lt;동아리 소문자&gt;.yml)을 읽어 보관한다. 서버 없이도 읽기(parse)를 테스트할 수 있다.
 *
 * <pre>
 * skills:
 *   &lt;id&gt;: { name, lore, material, slot(4~8), unlock-level, mana, cooldown, type, params: {...} }
 * passives:
 *   &lt;id&gt;: { name, lore, unlock-level(생략 시 1), type, params: {...} }
 * messages:
 *   &lt;key&gt;: "문구"
 * </pre>
 */
public final class SkillConfig {

    private SkillConfig() {}

    /** 플러그인 폴더 안 스킬 파일 폴더 이름 */
    public static final String FOLDER = "skills";
    /** 동아리 스킬이 쓸 수 있는 핫바 칸 (0~3 은 무기/음식용으로 비워 둔다) */
    public static final int MIN_SLOT = 4;
    public static final int MAX_SLOT = 8;

    private static final Map<String, ClubSkillFile> FILES = new LinkedHashMap<>();

    /** 동아리 ID → 파일 이름 (예: LOGIC → logic.yml) */
    public static String fileNameFor(String clubId) {
        return clubId.trim().toLowerCase(Locale.ROOT) + ".yml";
    }

    /** 플러그인 폴더 기준 경로 (예: skills/logic.yml) */
    public static String pathFor(String clubId) {
        return FOLDER + "/" + fileNameFor(clubId);
    }

    /**
     * 동아리 스킬 파일 하나를 읽는다. 형식이 틀린 스킬은 경고 후 건너뛴다.
     * 경고는 "[skills/logic.yml] skills.proof: ..." 형식이다.
     */
    public static ClubSkillFile parse(String clubId, FileConfiguration c, Logger log) {
        String club = clubId.trim().toUpperCase(Locale.ROOT);
        String file = fileNameFor(club);
        String tag = "[skills/" + file + "] ";

        Map<String, SkillDef> skills = new LinkedHashMap<>();
        ConfigurationSection section = c.getConfigurationSection("skills");
        if (section == null) {
            warn(log, tag + "skills 항목이 없습니다. 이 동아리는 액티브 스킬이 없습니다. (비워 두려면 skills: {} 로 적으세요)");
        } else {
            for (String id : section.getKeys(false)) {
                ConfigurationSection s = section.getConfigurationSection(id);
                String where = tag + "skills." + id + ": ";
                if (s == null) {
                    warn(log, where + "항목 형식이 아니어서 건너뜁니다.");
                    continue;
                }
                SkillDef def = parseSkill(club, id, file, s, where, tag, log);
                if (def != null) skills.put(id, def);
            }
        }

        Map<String, PassiveDef> passives = new LinkedHashMap<>();
        ConfigurationSection ps = c.getConfigurationSection("passives");
        if (ps != null) {
            for (String id : ps.getKeys(false)) {
                ConfigurationSection s = ps.getConfigurationSection(id);
                String where = tag + "passives." + id + ": ";
                if (s == null) {
                    warn(log, where + "항목 형식이 아니어서 건너뜁니다.");
                    continue;
                }
                String type = s.getString("type", "").trim();
                if (type.isEmpty()) {
                    warn(log, where + "type 이 비어 있어 건너뜁니다.");
                    continue;
                }
                int unlock = s.getInt("unlock-level", 1);
                if (unlock < 1) {
                    warn(log, where + "unlock-level 은 1 이상이어야 합니다. 1 로 씁니다.");
                    unlock = 1;
                }
                passives.put(id, new PassiveDef(club, id, file, s.getString("name", id), s.getStringList("lore"),
                        unlock, type, new SkillParams(s.getConfigurationSection("params"),
                        tag + "passives." + id + ".params", log)));
            }
        }

        return new ClubSkillFile(club, file, skills, passives, c.getConfigurationSection("messages"), log);
    }

    private static SkillDef parseSkill(String club, String id, String file, ConfigurationSection s,
                                       String where, String tag, Logger log) {
        String type = s.getString("type", "").trim();
        if (type.isEmpty()) {
            warn(log, where + "type 이 비어 있어 건너뜁니다.");
            return null;
        }
        String materialName = s.getString("material", "");
        Material material = Material.matchMaterial(materialName);
        if (material == null || Constants.isAir(material)) {
            warn(log, where + "material '" + materialName + "' 을(를) 찾을 수 없어 건너뜁니다. (영어 대문자 재료 이름인지 확인하세요)");
            return null;
        }
        int slot = s.getInt("slot", -1);
        if (slot < MIN_SLOT || slot > MAX_SLOT) {
            warn(log, where + "slot " + slot + " 이(가) " + MIN_SLOT + "~" + MAX_SLOT + " 범위를 벗어나 건너뜁니다.");
            return null;
        }
        if (!s.contains("name")) warn(log, where + "name 이 없어 스킬 ID 를 이름으로 씁니다.");
        int unlock = s.getInt("unlock-level", 1);
        if (unlock < 1) {
            warn(log, where + "unlock-level 은 1 이상이어야 합니다. 1 로 씁니다.");
            unlock = 1;
        }
        double mana = s.getDouble("mana", 0.0);
        if (mana < 0) {
            warn(log, where + "mana 는 0 이상이어야 합니다. 0 으로 씁니다.");
            mana = 0;
        }
        double cooldown = s.getDouble("cooldown", 0.0);
        if (cooldown < 0) {
            warn(log, where + "cooldown 은 0 이상이어야 합니다. 0 으로 씁니다.");
            cooldown = 0;
        }
        return new SkillDef(club, id, file, s.getString("name", id), s.getStringList("lore"), material, slot,
                unlock, mana, cooldown, type,
                new SkillParams(s.getConfigurationSection("params"), tag + "skills." + id + ".params", log));
    }

    private static void warn(Logger log, String msg) {
        if (log != null) log.warning(msg);
    }

    // ===== 읽은 결과 보관 =====

    /** 읽은 파일들로 교체한다. (동아리 ID → 파일) */
    public static synchronized void set(Collection<ClubSkillFile> files) {
        FILES.clear();
        for (ClubSkillFile f : files) FILES.put(f.club, f);
    }

    /** 동아리의 스킬 파일 (없으면 null) */
    public static synchronized ClubSkillFile club(String clubId) {
        return clubId == null ? null : FILES.get(clubId.trim().toUpperCase(Locale.ROOT));
    }

    /** 읽은 모든 동아리 스킬 파일 */
    public static synchronized List<ClubSkillFile> all() {
        return new ArrayList<>(FILES.values());
    }

    /** "LOGIC:proof" 키로 스킬 찾기 (없으면 null) */
    public static synchronized SkillDef skill(String key) {
        if (key == null) return null;
        int i = key.indexOf(':');
        if (i < 0) return null;
        ClubSkillFile f = FILES.get(key.substring(0, i));
        return f == null ? null : f.skills.get(key.substring(i + 1));
    }

    /** 동아리 ID 와 스킬 ID 로 찾기 (없으면 null) */
    public static synchronized SkillDef skill(String clubId, String skillId) {
        ClubSkillFile f = club(clubId);
        return f == null ? null : f.skills.get(skillId);
    }

    /** 전체 액티브 스킬 수 */
    public static synchronized int skillCount() {
        int n = 0;
        for (ClubSkillFile f : FILES.values()) n += f.skills.size();
        return n;
    }
}
