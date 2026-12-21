package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * 동아리 스킬 파일 하나 (skills/&lt;동아리 소문자&gt;.yml) 를 읽은 결과.
 * 액티브 스킬, 패시브, 그 동아리 전용 문구(messages)를 가진다.
 */
public final class ClubSkillFile {

    /** 동아리 ID (대문자) */
    public final String club;
    /** 파일 이름 (예: logic.yml) */
    public final String file;
    /** 스킬 ID → 정의 (파일에 적은 순서) */
    public final Map<String, SkillDef> skills;
    /** 패시브 ID → 정의 (파일에 적은 순서) */
    public final Map<String, PassiveDef> passives;
    /**
     * 스태프 키트인지 (파일 맨 위 staff-kit: true). 스태프 키트는 그 동아리원에게 주지 않고, /스태프스킬 로 받은
     * 스태프에게 동아리와 상관없이 준다. 등급(해금 시간) 없이 모두 쓸 수 있고 같은 칸 전환을 허용한다.
     */
    public final boolean staffKit;

    private final ConfigurationSection messages; // null 이면 문구 없음
    private final Logger log;
    private final Set<String> warned = ConcurrentHashMap.newKeySet();

    ClubSkillFile(String club, String file, Map<String, SkillDef> skills, Map<String, PassiveDef> passives,
                  ConfigurationSection messages, Logger log) {
        this(club, file, skills, passives, messages, log, false);
    }

    ClubSkillFile(String club, String file, Map<String, SkillDef> skills, Map<String, PassiveDef> passives,
                  ConfigurationSection messages, Logger log, boolean staffKit) {
        this.staffKit = staffKit;
        this.club = club;
        this.file = file;
        this.skills = Collections.unmodifiableMap(new LinkedHashMap<>(skills));
        this.passives = Collections.unmodifiableMap(new LinkedHashMap<>(passives));
        this.messages = messages;
        this.log = log;
    }

    /** 이 파일의 messages 에 key 문구가 있는지 */
    public boolean hasMessage(String key) {
        return messages != null && messages.contains(key);
    }

    /**
     * 동아리 전용 문구 (messages.&lt;key&gt;). 색상과 {자리표시자}를 적용한다. 목록이면 줄바꿈으로 잇는다.
     * 없으면 키 이름을 그대로 돌려주고 "[skills/logic.yml] messages.key 문구가 없습니다" 경고를 한 번 남긴다.
     */
    public String message(String key, Object... pairs) {
        return String.join("\n", messageLines(key, pairs));
    }

    /** 동아리 전용 문구를 줄 목록으로 */
    public List<String> messageLines(String key, Object... pairs) {
        List<String> out = new ArrayList<>();
        if (!hasMessage(key)) {
            if (log != null && warned.add(key)) {
                log.warning("[skills/" + file + "] messages." + key + " 문구가 없습니다. 키 이름이 그대로 표시됩니다.");
            }
            out.add(key);
            return out;
        }
        if (messages.isList(key)) {
            for (String line : messages.getStringList(key)) out.add(Messages.apply(line, pairs));
        } else {
            out.add(Messages.apply(messages.getString(key, key), pairs));
        }
        return out;
    }
}
