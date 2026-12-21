package kr.ishs.raibit.ishsMinecraftRpg.skill;

import org.bukkit.Material;

import java.util.List;

/**
 * 액티브 스킬 하나의 정의 (skills/&lt;동아리&gt;.yml 의 skills.&lt;id&gt;). 값은 모두 기획팀이 yml 에서 정한다.
 * 실제 동작은 {@link #type} 으로 등록된 {@link ActiveSkillHandler} 가 맡는다.
 */
public final class SkillDef {

    /** 동아리 ID (대문자, 예: LOGIC) */
    public final String club;
    /** 스킬 ID (yml 의 키, 동아리 안에서 유일) */
    public final String id;
    /** 파일 이름 (예: logic.yml). 경고 메시지에 쓴다 */
    public final String file;
    /** 표시 이름 (색상 코드 &amp; 를 그대로 둔 원문) */
    public final String name;
    /** 아이템 설명 줄 (색상 코드 원문) */
    public final List<String> lore;
    /** 핫바 아이템 재료 */
    public final Material material;
    /** 핫바 칸 (4~8). 같은 칸의 스킬은 스태프 키트에서만 Shift+우클릭으로 전환한다 */
    public final int slot;
    /** 등급 (경기 시간으로 해금). null 이면 언제나 쓸 수 있다 (스태프 키트) */
    public final SkillTier tier;
    /** 소모 마나 */
    public final double mana;
    /** 쿨타임(초) */
    public final double cooldown;
    /** 핸들러 ID (SkillRegistry 에 등록된 이름) */
    public final String type;
    /** 핸들러가 읽는 자유 형식 수치 */
    public final SkillParams params;
    /** 한 번 쓸 때 한 사람에게 줄 수 있는 스킬 피해 합계. 0 이면 직접 피해 없음 (넘는 피해는 잘린다) */
    public final double damageCap;
    /** 피해가 들어간 상대에게 거는 해로운 효과 */
    public final List<HitEffect> hitEffects;

    public SkillDef(String club, String id, String file, String name, List<String> lore, Material material, int slot,
                    SkillTier tier, double mana, double cooldown, String type, SkillParams params) {
        this(club, id, file, name, lore, material, slot, tier, mana, cooldown, type, params, 0, List.of());
    }

    public SkillDef(String club, String id, String file, String name, List<String> lore, Material material, int slot,
                    SkillTier tier, double mana, double cooldown, String type, SkillParams params,
                    double damageCap, List<HitEffect> hitEffects) {
        this.club = club;
        this.id = id;
        this.file = file;
        this.name = name;
        this.lore = List.copyOf(lore);
        this.material = material;
        this.slot = slot;
        this.tier = tier;
        this.mana = mana;
        this.cooldown = cooldown;
        this.type = type;
        this.params = params;
        this.damageCap = Math.max(0, damageCap);
        this.hitEffects = List.copyOf(hitEffects);
    }

    /** "LOGIC:proof" 처럼 전체 서버에서 유일한 키 (쿨타임, 아이템 태그에 쓴다) */
    public String key() {
        return club + ":" + id;
    }

    @Override
    public String toString() {
        return key();
    }
}
