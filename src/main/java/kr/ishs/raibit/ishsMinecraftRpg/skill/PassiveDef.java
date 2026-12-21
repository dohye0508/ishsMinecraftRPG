package kr.ishs.raibit.ishsMinecraftRpg.skill;

import java.util.List;

/**
 * 패시브 하나의 정의 (skills/&lt;동아리&gt;.yml 의 passives.&lt;id&gt;).
 * 그 동아리 소속이고 unlock-level 에 도달한 플레이어에게 항상 적용된다.
 * 실제 동작은 {@link #type} 으로 등록된 {@link PassiveSkillHandler} 가 맡는다.
 */
public final class PassiveDef {

    public final String club;
    public final String id;
    public final String file;
    public final String name;
    public final List<String> lore;
    /** 이 레벨부터 적용 (생략하면 1) */
    public final int unlockLevel;
    public final String type;
    public final SkillParams params;

    public PassiveDef(String club, String id, String file, String name, List<String> lore, int unlockLevel,
                      String type, SkillParams params) {
        this.club = club;
        this.id = id;
        this.file = file;
        this.name = name;
        this.lore = List.copyOf(lore);
        this.unlockLevel = unlockLevel;
        this.type = type;
        this.params = params;
    }

    public String key() {
        return club + ":" + id;
    }

    @Override
    public String toString() {
        return key();
    }
}
