package kr.ishs.raibit.ishsMinecraftRpg.skill.club.raibit;

import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillCooldowns;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.ControlSession;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * RAIBIT 스킬이 직접 가진 일시 상태 (모두 서버 메인 스레드에서만 쓴다).
 * 나가기/죽음/종료/설정리로드 때 RaibitSkills 가 등록한 cleanup 훅으로 지워진다.
 */
public final class RaibitState {

    private RaibitState() {}

    /** 조종당하는 사람의 이동 입력을 어떻게 바꿀지 */
    public enum Mode {
        /** 입력 해킹: 움직인 방향을 반대로 */
        REVERSE,
        /** 원격 조종: 조종 방향 성분만 남기고 본인 입력은 없앤다 */
        STEER,
        /** 봇넷: 시전자에게서 줄 길이보다 멀어지는 이동을 막는다 */
        LEASH
    }

    /** 조종 중인 피해자 한 명의 이동 규칙 */
    public static final class Steer {
        public final Mode mode;
        public final UUID controller;
        public final double leash;
        public ControlSession session;
        /** STEER: 이번 틱에 허용하는 수평 방향 {x, z} (단위 벡터), null 이면 수평 이동 금지 */
        public double[] desired;
        /** STEER: 한 번의 이동에서 허용하는 최대 거리(블록) */
        public double maxStep = 1.0;

        public Steer(Mode mode, UUID controller, double leash) {
            this.mode = mode;
            this.controller = controller;
            this.leash = leash;
        }
    }

    /** 백도어 표식 (시전자 한 명당 마지막 하나) */
    public record Backdoor(UUID victim, long expiresAtMillis) {}

    /** 진행 중인 sudo op: 시작 시각과 시작할 때 남아 있던 쿨타임(스킬 키 → 밀리초) */
    public record AdminSession(long startMillis, Map<String, Long> snapshot) {}

    public static final Map<UUID, Steer> STEERS = new HashMap<>();
    public static final Map<UUID, Backdoor> BACKDOORS = new HashMap<>();
    public static final Map<UUID, AdminSession> ADMIN = new HashMap<>();

    /** 조종으로 시키는 공격 중인 사람과 그 대상 (공격 한 번 동안만 값이 있다) */
    private static UUID forcedAttacker;
    private static UUID forcedTarget;

    /**
     * 조종당하는 attacker 가 target 을 한 번 때리게 한다 (Player#attack).
     * 칼 휩쓸기 등으로 target 이 아닌 다른 엔티티(시전자, 아군, 몹)가 맞는 피해는 RaibitListener 가 막는다.
     */
    public static void forcedAttack(Player attacker, Player target) {
        forcedAttacker = attacker.getUniqueId();
        forcedTarget = target.getUniqueId();
        try {
            attacker.attack(target);
        } finally {
            forcedAttacker = null;
            forcedTarget = null;
        }
    }

    /** 지금 조종 공격 중인 attacker 가 target 이 아닌 entityId 를 때리는 것인지 (그런 피해는 막는다) */
    public static boolean isStrayForcedHit(UUID attackerId, UUID entityId) {
        return forcedAttacker != null && forcedAttacker.equals(attackerId) && !entityId.equals(forcedTarget);
    }

    public static void putSteer(Player victim, Steer s) {
        STEERS.put(victim.getUniqueId(), s);
    }

    /** s 가 아직 그 피해자의 규칙일 때만 지운다 (새 조종의 규칙을 지우지 않도록) */
    public static void removeSteer(Player victim, Steer s) {
        STEERS.remove(victim.getUniqueId(), s);
    }

    /** sudo op 를 끝낸다: 쿨타임 끄기를 풀고, 관리자 모드 중에 쓴 스킬의 쿨타임은 남기지 않는다 */
    public static boolean endAdmin(UUID id, SkillCooldowns cooldowns, long nowMillis) {
        AdminSession a = ADMIN.remove(id);
        if (a == null) return false;
        cooldowns.setDisabled(id, false);
        long elapsed = nowMillis - a.startMillis();
        for (Map.Entry<String, Long> e : a.snapshot().entrySet()) {
            long excess = RaibitMath.cooldownExcess(cooldowns.remainingMillis(id, e.getKey()), e.getValue(), elapsed);
            if (excess > 0) cooldowns.reduce(id, e.getKey(), excess);
        }
        return true;
    }

    /** 플레이어 한 명의 상태 정리 (나가기, 죽음, 전체 정리 때 접속자마다) */
    public static void clearPlayer(Player p, SkillCooldowns cooldowns) {
        UUID id = p.getUniqueId();
        if (cooldowns != null) endAdmin(id, cooldowns, System.currentTimeMillis());
        else ADMIN.remove(id);
        STEERS.remove(id);
        STEERS.values().removeIf(s -> s.controller.equals(id));
        BACKDOORS.remove(id);
        BACKDOORS.values().removeIf(b -> b.victim().equals(id));
    }

    /** 플러그인 종료 / 설정리로드 */
    public static void clearAll() {
        STEERS.clear();
        BACKDOORS.clear();
        ADMIN.clear();
    }
}
