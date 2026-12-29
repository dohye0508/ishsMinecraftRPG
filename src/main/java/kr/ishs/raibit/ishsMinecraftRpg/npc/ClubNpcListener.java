package kr.ishs.raibit.ishsMinecraftRpg.npc;

import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import kr.ishs.raibit.ishsMinecraftRpg.festival.SchoolQuests;
import net.citizensnpcs.api.event.NPCClickEvent;
import net.citizensnpcs.api.event.NPCLeftClickEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * 동아리 전용 NPC(의뢰가 모두 한 동아리 것인 NPC)는 그 동아리 부원하고만 대화한다.
 * BetonQuest 는 취소된 클릭을 무시하므로, 대화가 열리기 전에 여기서 막는다.
 */
public class ClubNpcListener implements Listener {

    private final SchoolQuests quests;

    public ClubNpcListener(SchoolQuests quests) {
        this.quests = quests;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onRightClick(NPCRightClickEvent event) {
        onClick(event);
    }

    /** BetonQuest 는 accept_left_click 이면 왼쪽 클릭으로도 대화를 연다. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onLeftClick(NPCLeftClickEvent event) {
        onClick(event);
    }

    private void onClick(NPCClickEvent event) {
        Object key = event.getNPC().data().get(NpcManager.DATA_KEY);
        if (key == null || quests.handedOver(String.valueOf(key))) return;
        String club = quests.clubOf(String.valueOf(key));
        if (club == null || club.equals(FestivalGame.club(event.getClicker()))) return;
        event.setCancelled(true);
        quests.brushOff(event.getClicker(), String.valueOf(key), club);
    }
}
