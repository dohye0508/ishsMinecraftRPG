package kr.ishs.raibit.ishsMinecraftRpg.skill;

import java.util.List;

/**
 * 패시브 하나의 정의 (skills/&lt;동아리&gt;.yml 의 passives.&lt;id&gt;).
 * 그 키트(동아리 스킬 또는 스태프 키트)를 가진 플레이어에게 항상 적용된다.
 * 실제 동작은 {@link #type} 으로 등록된 {@link PassiveSkillHandler} 가 맡는다.
 */
public final class PassiveDef {

    public final String club;
    public final String id;
    public final String file;
    public final String name;
    public final List<String> lore;
    public final String type;
    public final SkillParams params;

    public PassiveDef(String club, String id, String file, String name, List<String> lore,
                      String type, SkillParams params) {
        this.club = club;
        this.id = id;
        this.file = file;
        this.name = name;
        this.lore = List.copyOf(lore);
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
