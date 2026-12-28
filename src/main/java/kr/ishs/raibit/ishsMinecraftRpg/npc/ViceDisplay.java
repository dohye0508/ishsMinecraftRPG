package kr.ishs.raibit.ishsMinecraftRpg.npc;

import com.destroystokyo.paper.profile.ProfileProperty;
import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.util.NMS;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static kr.ishs.raibit.ishsMinecraftRpg.npc.ViceModel.UNIT;

/**
 * 교감선생님 NPC 위에 여섯 개의 서명된 머리 큐브를 띄우는 실행 모형.
 * 원래 Citizens NPC 는 투명하게만 만들어 클릭과 대화는 그대로 둔다.
 * 베드락에는 큐브(ItemDisplay)가 나오지 않으므로, 베드락 플레이어에게만 원래 몸이 보이게 한다.
 */
final class ViceDisplay {
    private final NPC npc;
    private final List<ViceModel.Part> parts;
    private final List<ItemDisplay> displays = new ArrayList<>();
    private Entity hidden;
    private final BukkitTask task;
    private int ticks;

    ViceDisplay(IshsMinecraftRpg plugin, NPC npc, NpcConfig.Npc def) {
        this.npc = npc;
        parts = ViceModel.parts(def);
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try {
                tick();
            } catch (RuntimeException ex) {
                remove();
                plugin.getLogger().warning("[npcs.yml] " + def.key + " 모형을 표시할 수 없어 기본 스킨으로 돌아갑니다: " + ex);
            }
        }, 1L, 2L);
    }

    void remove() {
        task.cancel();
        clear();
    }

    private void clear() {
        for (ItemDisplay d : displays) d.remove();
        displays.clear();
        if (hidden != null && hidden.isValid()) hidden.setInvisible(false);
        hidden = null;
    }

    private void tick() {
        Entity entity = npc.isSpawned() ? npc.getEntity() : null;
        if (!(entity instanceof Player) || !entity.isValid()) {
            clear();
            return;
        }
        if (hidden != entity || displays.stream().anyMatch(d -> !d.isValid() || d.getWorld() != entity.getWorld())) clear();

        Location feet = entity.getLocation();
        feet.setYaw(Location.normalizeYaw(NMS.getHeadYaw(entity)));
        for (int i = 0; i < parts.size(); i++) {
            ViceModel.Part part = parts.get(i);
            boolean head = part.name().equals("head");
            Location at = feet.clone();
            if (head) {
                at.add(0, part.y() * UNIT, 0);
                at.setPitch(Math.clamp(at.getPitch(), -15f, 15f));
            } else {
                at.setPitch(0);
            }
            if (i == displays.size()) {
                displays.add(spawn(at, part, head));
            } else {
                ItemDisplay d = displays.get(i);
                Location old = d.getLocation();
                float yawDelta = Math.abs(Location.normalizeYaw(old.getYaw() - at.getYaw()));
                if (old.distanceSquared(at) > 0.000001 || yawDelta > 0.1f || Math.abs(old.getPitch() - at.getPitch()) > 0.1f) {
                    d.teleport(at);
                }
            }
        }
        // 모형을 전부 만든 뒤에만 원래 몸을 감춘다. 클릭·대화는 기존 Citizens NPC가 처리한다.
        hidden = entity;
        if (!entity.isInvisible()) entity.setInvisible(true);
        if (ticks++ % 5 == 0) showToBedrock(entity); // 0.5초마다. 다가오거나 다시 접속한 사람에게도 곧 보인다
    }

    private static void showToBedrock(Entity entity) {
        for (Player viewer : entity.getTrackedBy()) {
            if (BedrockSupport.typeOf(viewer).isBedrockFamily()) VisibleBody.send(viewer, entity);
        }
    }

    private static ItemDisplay spawn(Location at, ViceModel.Part p, boolean head) {
        var profile = Bukkit.createProfileExact(UUID.nameUUIDFromBytes(p.texture().getBytes(StandardCharsets.UTF_8)), "ishs_" + p.name());
        profile.setProperty(new ProfileProperty("textures", p.texture(), p.signature()));
        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        skull.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(profile));
        ItemDisplay display = at.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setItemStack(skull);
            d.setTeleportDuration(2);
            d.setTransformation(new Transformation(new Vector3f(p.x(), head ? 0 : p.y(), p.z()).mul(UNIT), new AxisAngle4f(),
                    new Vector3f(p.width(), p.height(), p.depth()).mul(2 * UNIT), new AxisAngle4f()));
        });
        if (!display.isValid()) throw new IllegalStateException("ItemDisplay 생성 실패");
        return display;
    }
}
