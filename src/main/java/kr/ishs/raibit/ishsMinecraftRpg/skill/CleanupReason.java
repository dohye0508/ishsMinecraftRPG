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
    DISABLE
}
