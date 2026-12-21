package kr.ishs.raibit.ishsMinecraftRpg.skill.status;

/** 스킬로 거는 일시 상태. 모두 나가기/죽음/플러그인 종료/설정리로드 때 풀린다. */
public enum Status {
    /** 침묵: 스킬을 쓸 수 없다 (방해 효과) */
    SILENCE(true),
    /** 빙결: 수평 이동과 점프, 스킬 사용이 막힌다 (떨어지는 것은 막지 않는다) (방해 효과) */
    FREEZE(true),
    /** 해킹 화면: 화면 가운데 제목 글자가 떠 있다 (방해 효과) */
    HACKED_SCREEN(true),
    /** 무적: 모든 피해를 받지 않는다 (이로운 효과) */
    INVULNERABLE(false),
    /** 대상 지정 불가: 다른 사람 스킬의 대상이 되지 않는다 (이로운 효과) */
    UNTARGETABLE(false);

    /** true 면 방해 효과. OP/면역 권한/안전 구역 안의 플레이어에게는 걸리지 않는다 */
    public final boolean hostile;

    Status(boolean hostile) {
        this.hostile = hostile;
    }
}
