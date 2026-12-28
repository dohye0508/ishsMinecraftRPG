package kr.ishs.raibit.ishsMinecraftRpg.gui;

import static kr.ishs.raibit.ishsMinecraftRpg.gui.MenuPick.Result.*;
import static org.bukkit.event.inventory.InventoryAction.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.bukkit.event.inventory.InventoryAction;
import org.junit.jupiter.api.Test;

class MenuPickTest {
    @Test
    void liftingOrSwappingIconsInTheMenuChoosesNothing() {
        assertEquals(ALLOW, MenuPick.decide(PICKUP_ALL, true, true, false));
        assertEquals(ALLOW, MenuPick.decide(PICKUP_HALF, true, true, false));
        assertEquals(ALLOW, MenuPick.decide(SWAP_WITH_CURSOR, true, true, true));
        assertEquals(ALLOW, MenuPick.decide(PLACE_ALL, true, false, true));
    }

    @Test
    void movingAnIconToTheOwnInventoryChoosesIt() {
        assertEquals(PICK_CURSOR, MenuPick.decide(PLACE_ALL, false, false, true));
        assertEquals(PICK_CURSOR, MenuPick.decide(PLACE_ONE, false, false, true));
        // A full inventory still works: the icon goes onto an occupied slot.
        assertEquals(PICK_CURSOR, MenuPick.decide(SWAP_WITH_CURSOR, false, false, true));
        assertEquals(PICK_CURRENT, MenuPick.decide(MOVE_TO_OTHER_INVENTORY, true, true, false));
    }

    @Test
    void ownItemsNeverMoveWhileTheMenuIsOpen() {
        for (InventoryAction action : InventoryAction.values())
            for (boolean top : new boolean[] {true, false})
                assertEquals(DENY, MenuPick.decide(action, top, false, false), action + " " + top);
    }

    @Test
    void iconsCannotLeaveTheMenuAnotherWay() {
        for (InventoryAction action : new InventoryAction[] {
            DROP_ALL_CURSOR, DROP_ONE_CURSOR, DROP_ALL_SLOT, DROP_ONE_SLOT, HOTBAR_SWAP, CLONE_STACK, COLLECT_TO_CURSOR
        })
            for (boolean top : new boolean[] {true, false}) {
                assertEquals(DENY, MenuPick.decide(action, top, true, false), action.name());
                assertEquals(DENY, MenuPick.decide(action, top, true, true), action.name());
            }
    }
}
