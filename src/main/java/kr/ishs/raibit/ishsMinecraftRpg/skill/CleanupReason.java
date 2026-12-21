package kr.ishs.raibit.ishsMinecraftRpg.skill;

/** 스킬 일시 상태를 정리하는 이유 */
public enum CleanupReason {
    /** 서버에서 나감 */
    QUIT,
    /** 죽음 (임시 게임모드는 되돌리되 원래 위치로 옮기지는 않는다) */
    DEATH,
    /** /설정리로드 */
    RELOAD,
    /** 플러그인 종료 (서버 종료 포함) */
    DISABLE,
    /** /축제 초기화 (새 경기 준비) */
    RESET,
    /** 다른 월드로 이동 (시전자의 예약 작업, 소환물, 조종만 끝낸다. 걸린 상태 효과는 남는다) */
    WORLD_CHANGE,
    /** 관전 모드가 됨 (탈락 등) */
    SPECTATE,
    /** 스태프 키트 켜기/끄기 */
    KIT_CHANGE;

    /** 임시 게임모드를 되돌릴 때 원래 자리로도 옮기는지 (죽음, 월드 이동, 관전, 초기화는 옮기지 않는다) */
    public boolean teleportsBack() {
        return this == QUIT || this == RELOAD || this == DISABLE || this == KIT_CHANGE;
    }
}
