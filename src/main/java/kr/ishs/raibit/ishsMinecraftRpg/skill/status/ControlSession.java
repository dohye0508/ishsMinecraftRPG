package kr.ishs.raibit.ishsMinecraftRpg.skill.status;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillService;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * 진행 중인 조종 하나. 피해자를 움직이는 방법은 이 클래스의 메서드뿐이며, 모든 이동에 지형 안전 규칙이 적용된다.
 * (용암/불/공허 쪽이나 허용 낙차보다 높은 곳으로 떨어지는 쪽이면 수평 속도가 0 이 된다)
 */
public final class ControlSession {

    private final StatusService service;
    private final Player controller;
    private final Player victim;
    private final ControlHandler handler;
    private final int durationTicks;
    private int elapsed;
    private boolean ended;

    ControlSession(StatusService service, Player controller, Player victim, ControlHandler handler, int durationTicks) {
        this.service = service;
        this.controller = controller;
        this.victim = victim;
        this.handler = handler;
        this.durationTicks = durationTicks;
    }

    public Player controller() {
        return controller;
    }

    public Player victim() {
        return victim;
    }

    /** 시작 후 지난 틱 */
    public int elapsedTicks() {
        return elapsed;
    }

    /** 남은 틱 */
    public int remainingTicks() {
        return Math.max(0, durationTicks - elapsed);
    }

    public boolean isEnded() {
        return ended;
    }

    /** 조종을 바로 끝낸다 (피해자는 조종 면역 시간을 얻는다) */
    public void end() {
        service.endControl(victim);
    }

    /**
     * 수평 방향 direction 으로 초당이 아닌 "틱당 속도" speed 만큼 걷게 한다. (0.2 ≈ 보통 걷기)
     * 위험한 방향이면 수평 속도가 0 이 된다. 세로 속도는 그대로 둔다.
     */
    public void walk(Vector direction, double speed) {
        Vector d = direction.clone().setY(0);
        if (d.lengthSquared() < 1e-9) {
            stop();
            return;
        }
        d.normalize().multiply(speed);
        Vector v = new Vector(d.getX(), victim.getVelocity().getY(), d.getZ());
        victim.setVelocity(TerrainSafety.safeVelocity(victim.getLocation(), v, MapConfig.controlMaxDrop));
    }

    /** 수평 이동을 멈춘다 */
    public void stop() {
        Vector v = victim.getVelocity();
        victim.setVelocity(new Vector(0, v.getY(), 0));
    }

    /** 땅에 서 있으면 power 만큼 위로 뛰게 한다 (0.42 ≈ 보통 점프) */
    @SuppressWarnings("deprecation")
    public void jump(double power) {
        if (!victim.isOnGround()) return;
        Vector v = victim.getVelocity();
        victim.setVelocity(TerrainSafety.safeVelocity(victim.getLocation(), new Vector(v.getX(), power, v.getZ()),
                MapConfig.controlMaxDrop));
    }

    /** 바라보는 방향을 바꾼다 (제자리 순간이동이므로 그 틱의 속도는 초기화된다) */
    public void look(float yaw, float pitch) {
        Location l = victim.getLocation();
        l.setYaw(yaw);
        l.setPitch(pitch);
        victim.teleport(l);
    }

    /** target 쪽을 바라보게 한다 */
    public void lookAt(Location target) {
        Location eye = victim.getEyeLocation();
        Vector dir = target.toVector().subtract(eye.toVector());
        if (dir.lengthSquared() < 1e-9) return;
        Location l = victim.getLocation();
        l.setDirection(dir);
        look(l.getYaw(), l.getPitch());
    }

    /**
     * 피해자 자신의 스킬(skillId, 피해자 동아리 파일 기준)을 강제로 쓰게 한다. 쿨타임/마나는 무시한다.
     * facing 이 null 이면 피해자가 보는 방향으로 쓴다. @return 발동했으면 true
     */
    public boolean castSkill(String skillId, Vector facing) {
        return SkillService.get().forceCast(victim, skillId, facing);
    }

    void tick() {
        handler.tick(this);
        elapsed++;
    }

    boolean expired() {
        return elapsed >= durationTicks;
    }

    void markEnded() {
        if (ended) return;
        ended = true;
        try {
            handler.onEnd(this);
        } catch (RuntimeException e) {
            service.logError("조종 종료 처리 중 오류", e);
        }
    }
}
