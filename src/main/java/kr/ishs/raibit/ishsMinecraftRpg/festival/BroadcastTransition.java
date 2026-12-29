package kr.ishs.raibit.ishsMinecraftRpg.festival;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;

/** 중계 계정에만 전환 화면을 보낸다. 실제 장비와 인벤토리는 건드리지 않는다. */
final class BroadcastTransition {
    private final Player viewer;
    private final ItemStack cover = ItemStack.of(Material.CARVED_PUMPKIN);
    private Location destination;
    private int age;
    private int sentTicks;

    BroadcastTransition(Player viewer) {
        this.viewer = viewer;
        cover.editMeta(meta -> {
            var equipment = meta.getEquippable();
            equipment.setSlot(EquipmentSlot.HEAD);
            equipment.setCameraOverlay(NamespacedKey.minecraft("block/black_concrete"));
            meta.setEquippable(equipment);
        });
    }

    void begin(Location to, String scene) {
        if (destination == null && sent(to)) return;
        destination = to.clone();
        age = sentTicks = 0;
        viewer.sendEquipmentChange(viewer, EquipmentSlot.HEAD, cover);
        viewer.showTitle(Title.title(
                Component.text(scene, NamedTextColor.WHITE, TextDecoration.BOLD),
                Component.text("곰솔제 중계", NamedTextColor.GOLD),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(850), Duration.ofMillis(350))));
    }

    void frame() {
        if (destination == null) return;
        // 전송 뒤에도 클라이언트가 주변 청크를 그릴 시간을 준다. 이동 실패 시에도 3초 안에 해제한다.
        sentTicks = sent(destination) ? sentTicks + 1 : 0;
        // 월드를 옮기면 클라이언트가 장비를 새로 만들므로 도착한 다음 틱에 다시 덮는다.
        if (++age == 1) viewer.sendEquipmentChange(viewer, EquipmentSlot.HEAD, cover);
        if (age >= 60 || (age >= 20 && sentTicks >= 10)) close();
    }

    /** 주변 청크가 클라이언트에 도착했는지 확인한다. */
    private boolean sent(Location at) {
        if (viewer.getWorld() != at.getWorld()) return false;
        int x = at.getBlockX() >> 4;
        int z = at.getBlockZ() >> 4;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                if (!viewer.isChunkSent(Chunk.getChunkKey(x + dx, z + dz))) return false;
        return true;
    }

    void close() {
        if (destination == null) return;
        destination = null;
        if (viewer.isOnline()) viewer.sendEquipmentChange(viewer, EquipmentSlot.HEAD, viewer.getInventory().getHelmet());
    }
}
