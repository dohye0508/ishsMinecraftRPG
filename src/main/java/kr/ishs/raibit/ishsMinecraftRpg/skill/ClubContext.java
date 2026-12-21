package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.StatusService;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * 액티브({@link SkillContext})와 패시브({@link PassiveContext}) 핸들러가 함께 쓰는 도구 모음.
 * "주인"은 {@link #player()} 이며, 예약 작업과 소환 엔티티는 주인이 나가거나 죽을 때 자동으로 정리된다.
 */
public abstract class ClubContext {

    protected final SkillService service;
    protected final Player player;
    protected final PlayerData data;
    protected final ClubSkillFile file;

    protected ClubContext(SkillService service, Player player, PlayerData data, ClubSkillFile file) {
        this.service = service;
        this.player = player;
        this.data = data;
        this.file = file;
    }

    /** 스킬을 쓰는(패시브를 가진) 플레이어 */
    public Player player() {
        return player;
    }

    /** 그 플레이어의 RPG 데이터 (레벨, 스탯, HP/MP) */
    public PlayerData data() {
        return data;
    }

    /** 이 동아리의 스킬 파일 (다른 스킬 정의, 문구) */
    public ClubSkillFile clubFile() {
        return file;
    }

    /** 이 스킬/패시브의 params */
    public abstract SkillParams params();

    public SkillService service() {
        return service;
    }

    /** 상태 효과 (침묵, 빙결, 무적, 대상 지정 불가, 조종, 해킹 화면, 임시 게임모드) */
    public StatusService status() {
        return service.status();
    }

    /** 대상 찾기 / 대상 판정 */
    public SkillTargets targets() {
        return service.targets();
    }

    /** 쿨타임 (다른 스킬 쿨타임 줄이기, 쿨타임 끄기 등) */
    public SkillCooldowns cooldowns() {
        return service.cooldowns();
    }

    // ===== 문구 =====

    /** 동아리 파일의 messages.&lt;key&gt; (색상, {자리표시자} 적용) */
    public String message(String key, Object... pairs) {
        return file.message(key, pairs);
    }

    /** 동아리 파일 문구를 이 플레이어에게 보낸다 */
    public void send(String key, Object... pairs) {
        send(player, key, pairs);
    }

    /** 동아리 파일 문구를 to 에게 보낸다 */
    public void send(Player to, String key, Object... pairs) {
        for (String line : file.messageLines(key, pairs)) to.sendMessage(line);
    }

    /** 동아리 파일 문구를 액션바(화면 아래)에 띄운다. 잠시 동안 평소 HP/MP 액션바가 덮어쓰지 않는다 */
    public void actionBar(Player to, String key, Object... pairs) {
        service.actionBar(to, file.message(key, pairs));
    }

    // ===== 피해 / 회복 =====

    /**
     * target 에게 이 플레이어가 준 피해 amount 를 준다. 정당한 대상이 아니거나(같은 동아리, 면역, 안전 구역 등)
     * 무적이면 아무 일도 하지 않고 false. 피해는 커스텀 HP 로 들어간다 (target.damage(amount, 시전자)).
     */
    public boolean damage(Player target, double amount) {
        return service.damage(player, target, amount);
    }

    /**
     * params.&lt;key&gt; 의 스탯 비례 수치 (피해량, 회복량):
     * <pre>
     * damage:
     *   base: 18        기본값
     *   per-stat: 0.5   스탯 1당 추가
     *   stat: intel     str | dex | intel | hp | wis (시전자 스탯)
     *   max: 24         스탯이 높아도 이 값을 넘지 않음
     * </pre>
     */
    public double scaled(String key) {
        SkillParams s = params().sub(key);
        double base = s.getDouble("base", 0);
        return SkillParams.scaledValue(base, s.getDouble("per-stat", 0), statValue(s.getString("stat", "str")),
                s.getDouble("max", base));
    }

    /** 스탯 이름 → 이 플레이어의 스탯 값 (모르는 이름이면 0) */
    public int statValue(String stat) {
        return switch (stat == null ? "" : stat.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "str" -> data.getStr();
            case "dex" -> data.getDex();
            case "intel", "int" -> data.getIntel();
            case "hp" -> data.getHpStat();
            case "wis" -> data.getWis();
            default -> 0;
        };
    }

    /** target 의 커스텀 HP 를 amount 만큼 회복. 실제 회복량을 돌려준다 */
    public double heal(Player target, double amount) {
        return service.heal(target, amount);
    }

    /** 이 플레이어 주변 radius 블록 안의 정당한 공격 대상 (가까운 순) */
    public List<Player> hostilesInRadius(double radius) {
        return targets().hostilesInRadius(player, player.getLocation(), radius);
    }

    /** 이 플레이어 주변 radius 블록 안의 아군 (가까운 순) */
    public List<Player> alliesInRadius(double radius, boolean includeSelf) {
        return targets().alliesInRadius(player, player.getLocation(), radius, includeSelf);
    }

    // ===== 예약 작업 / 소환 엔티티 (자동 정리) =====

    public BukkitTask runLater(long delayTicks, Runnable body) {
        return service.tasks().runLater(player.getUniqueId(), delayTicks, body);
    }

    public BukkitTask runTimer(long delayTicks, long periodTicks, Consumer<BukkitTask> body) {
        return service.tasks().runTimer(player.getUniqueId(), delayTicks, periodTicks, body);
    }

    public BukkitTask repeat(long delayTicks, long periodTicks, int times, IntConsumer body) {
        return service.tasks().repeat(player.getUniqueId(), delayTicks, periodTicks, times, body);
    }

    /** 소환한 엔티티를 등록한다 (주인 정리 때 제거, 서버 저장 안 됨) */
    public <T extends Entity> T track(T entity) {
        return service.tasks().track(player.getUniqueId(), entity);
    }
}
