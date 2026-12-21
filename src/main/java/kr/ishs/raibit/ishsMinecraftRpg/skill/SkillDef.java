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
    /** 핫바 칸 (4~8). 같은 칸의 스킬은 Shift+우클릭으로 전환한다 */
    public final int slot;
    /** 이 레벨부터 쓸 수 있다 */
    public final int unlockLevel;
    /** 소모 마나 */
    public final double mana;
    /** 쿨타임(초) */
    public final double cooldown;
    /** 핸들러 ID (SkillRegistry 에 등록된 이름) */
    public final String type;
    /** 핸들러가 읽는 자유 형식 수치 */
    public final SkillParams params;

    public SkillDef(String club, String id, String file, String name, List<String> lore, Material material, int slot,
                    int unlockLevel, double mana, double cooldown, String type, SkillParams params) {
        this.club = club;
        this.id = id;
        this.file = file;
        this.name = name;
        this.lore = List.copyOf(lore);
        this.material = material;
        this.slot = slot;
        this.unlockLevel = unlockLevel;
        this.mana = mana;
        this.cooldown = cooldown;
        this.type = type;
        this.params = params;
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
