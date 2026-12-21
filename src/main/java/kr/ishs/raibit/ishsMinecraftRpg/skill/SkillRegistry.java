package kr.ishs.raibit.ishsMinecraftRpg.skill;

import org.bukkit.entity.Player;
import org.bukkit.event.Listener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 스킬 동작(핸들러) 등록부. yml 의 type 이름 → 핸들러.
 * 각 동아리 클래스(skill/club/&lt;Club&gt;Skills.java)의 register(registry) 가 서버 시작 때 한 번 호출된다.
 *
 * <p>register 안에서는 서버 기능(Bukkit.*)을 쓰지 말고 등록만 한다. (테스트가 서버 없이 등록 목록을 확인한다)
 * type 이름은 대소문자를 구분하지 않으며, 다른 동아리와 겹치지 않게 "logic_proof" 처럼 동아리 접두를 붙인다.</p>
 */
public final class SkillRegistry {

    private final Map<String, ActiveSkillHandler> actives = new LinkedHashMap<>();
    private final Map<String, PassiveSkillHandler> passives = new LinkedHashMap<>();
    private final List<Listener> listeners = new ArrayList<>();
    private final List<Consumer<Player>> cleanups = new ArrayList<>();
    private final List<Runnable> cleanupAlls = new ArrayList<>();

    private static String norm(String type) {
        return type.trim().toLowerCase(Locale.ROOT);
    }

    /** 액티브 스킬 type 등록. 같은 type 을 두 번 등록하면 IllegalStateException */
    public SkillRegistry active(String type, ActiveSkillHandler handler) {
        String t = norm(type);
        if (actives.containsKey(t)) throw new IllegalStateException("액티브 스킬 type '" + t + "' 이(가) 이미 등록되어 있습니다");
        actives.put(t, handler);
        return this;
    }

    /** 패시브 type 등록. 같은 type 을 두 번 등록하면 IllegalStateException */
    public SkillRegistry passive(String type, PassiveSkillHandler handler) {
        String t = norm(type);
        if (passives.containsKey(t)) throw new IllegalStateException("패시브 type '" + t + "' 이(가) 이미 등록되어 있습니다");
        passives.put(t, handler);
        return this;
    }

    /** 동아리 전용 Bukkit 이벤트 리스너. 서버 시작 때 플러그인이 대신 등록한다 */
    public SkillRegistry listener(Listener listener) {
        listeners.add(listener);
        return this;
    }

    /**
     * 동아리 코드가 따로 가진 일시 상태를 정리하는 훅.
     * perPlayer: 그 플레이어가 나가거나 죽을 때 (그리고 전체 정리 때 접속자마다),
     * all: 플러그인 종료 / 설정리로드 때 한 번 (null 가능)
     */
    public SkillRegistry cleanup(Consumer<Player> perPlayer, Runnable all) {
        if (perPlayer != null) cleanups.add(perPlayer);
        if (all != null) cleanupAlls.add(all);
        return this;
    }

    public ActiveSkillHandler activeHandler(String type) {
        return type == null ? null : actives.get(norm(type));
    }

    public PassiveSkillHandler passiveHandler(String type) {
        return type == null ? null : passives.get(norm(type));
    }

    public Set<String> activeTypes() {
        return Collections.unmodifiableSet(actives.keySet());
    }

    public Set<String> passiveTypes() {
        return Collections.unmodifiableSet(passives.keySet());
    }

    public List<Listener> listeners() {
        return Collections.unmodifiableList(listeners);
    }

    List<Consumer<Player>> playerCleanups() {
        return cleanups;
    }

    List<Runnable> globalCleanups() {
        return cleanupAlls;
    }
}
