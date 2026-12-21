package kr.ishs.raibit.ishsMinecraftRpg.skill.status;

/**
 * 조종(컨트롤) 효과의 동작. {@link StatusService#control} 에 넘기면 조종이 끝날 때까지 매 틱 {@link #tick} 이 불린다.
 * 피해자의 캐릭터는 {@link ControlSession} 의 메서드로만 움직인다. (채팅/명령어/인벤토리/아이템은 건드리지 않는다)
 */
@FunctionalInterface
public interface ControlHandler {

    /** 매 틱 (조종 시작 틱 포함) */
    void tick(ControlSession session);

    /** 조종이 끝날 때 한 번 (시간 종료, 안전 구역 진입, 나가기, 죽음, 종료/리로드 모두) */
    default void onEnd(ControlSession session) {}
}
