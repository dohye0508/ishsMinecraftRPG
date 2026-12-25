package kr.ishs.raibit.ishsMinecraftRpg.npc;

import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import net.citizensnpcs.Settings;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCRegistry;
import net.citizensnpcs.api.trait.trait.MobType;
import net.citizensnpcs.trait.LookClose;
import net.citizensnpcs.trait.SneakTrait;
import net.citizensnpcs.trait.SkinTrait;
import net.citizensnpcs.trait.versioned.CatTrait;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import kr.ishs.raibit.ishsMinecraftRpg.config.Constants;

/**
 * npcs.yml 의 내용대로 Citizens NPC 를 만들고, 옮기고, 지운다. (YAML 이 기준이고 게임 안 NPC 는 결과물이다)
 *
 * <ul>
 *   <li>이 플러그인이 만든 NPC 는 Citizens 데이터에 키({@value #DATA_KEY})가 적혀 있어서 번호가 바뀌어도 찾을 수 있다.</li>
 *   <li>npcs.yml 에서 빠진 NPC 는 게임에서도 삭제된다. 키가 없는 NPC(직접 만든 것)는 건드리지 않는다.</li>
 *   <li>BetonQuest 에는 NPC 키와 Citizens 번호의 연결을 파일({@value #BQ_FILE})로 만들어 알려 준다.</li>
 * </ul>
 */
public final class NpcManager {

    static final String DATA_KEY = "ishsrpg-key";
    /** 직접 만든 스킨(skin-texture)을 이 플러그인이 넣었다는 표시. 스킨을 지웠을 때 되돌리는 데 쓴다. */
    static final String CUSTOM_SKIN_KEY = "ishsrpg-custom-skin";
    static final String BQ_FILE = "npcs_generated.yml";

    private final IshsMinecraftRpg plugin;
    private final List<ViceDisplay> models = new ArrayList<>();

    public NpcManager(IshsMinecraftRpg plugin) {
        this.plugin = plugin;
    }

    /** npcs.yml 의 키로 지금 게임에 서 있는 NPC 를 찾는다. Citizens 가 없거나 아직 나타나지 않았으면 null */
    public static Entity entity(String key) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Citizens")) return null;
        for (NPC npc : CitizensAPI.getNPCRegistry())
            if (key.equals(npc.data().get(DATA_KEY))) return npc.isSpawned() ? npc.getEntity() : null;
        return null;
    }

    /** 교감선생님 모형이 쓰던 표시 엔티티를 지우고 원래 NPC 몸을 다시 보이게 한다. */
    public void removeModels() {
        for (ViceDisplay model : models) model.remove();
        models.clear();
    }

    /** @return 반영된 NPC 수. Citizens 가 없으면 -1 */
    public int sync() {
        removeModels();
        if (!Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
            plugin.getLogger().warning("[npcs.yml] Citizens 플러그인이 없어 NPC 를 만들지 못했습니다.");
            return -1;
        }

        Map<String, NpcConfig.Npc> defs = NpcConfig.all();
        NPCRegistry registry = CitizensAPI.getNPCRegistry();

        // 1. 이 플러그인이 만든 NPC 를 키별로 모으고, 목록에서 빠졌거나 중복된 것은 삭제한다
        Map<String, NPC> existing = new HashMap<>();
        List<NPC> stale = new ArrayList<>();
        for (NPC npc : registry) {
            Object key = npc.data().get(DATA_KEY);
            if (key == null) continue;
            if (!defs.containsKey(String.valueOf(key)) || existing.putIfAbsent(String.valueOf(key), npc) != null) {
                stale.add(npc);
            }
        }
        for (NPC npc : stale) npc.destroy();

        // 2. 목록의 NPC 를 만들거나 갱신한다
        Map<String, Integer> ids = new LinkedHashMap<>();
        for (NpcConfig.Npc def : defs.values()) {
            try {
            World world = def.world.isEmpty() ? defaultWorld() : Bukkit.getWorld(def.world);
            if (!FestivalGame.isMain(world)) {
                plugin.getLogger().warning("[npcs.yml] '" + def.key + "' 의 월드 '" + def.world + "' 를 찾을 수 없어 건너뜁니다.");
                continue;
            }
            Location loc = new Location(world, def.x, def.y, def.z, def.yaw, def.pitch);

            NPC npc = existing.get(def.key);
            if (npc == null) {
                npc = registry.createNPC(def.type, Messages.color(def.name));
                npc.data().setPersistent(DATA_KEY, def.key);
            } else {
                npc.setName(Messages.color(def.name));
                if (npc.getOrAddTrait(MobType.class).getType() != def.type) {
                    npc.setBukkitEntityType(def.type); // 형태가 바뀌었으면 다시 만들어진다
                }
            }

            // 교감선생님 모형은 원래 몸을 감추므로 이름만 홀로그램으로 남긴다. 일반 NPC 는 예전 저장값을 되돌린다.
            npc.setAlwaysUseNameHologram(def.viceModel);

            if (!npc.isSpawned()) {
                npc.spawn(loc);
            } else if (moved(npc.getStoredLocation(), loc)) {
                npc.teleport(loc, PlayerTeleportEvent.TeleportCause.PLUGIN);
            }

            npc.getOrAddTrait(LookClose.class).lookClose(def.lookAtPlayer);
            if (def.type == EntityType.PLAYER) applySkin(npc, def);
            // 웅크린 자세는 사람 NPC 에만. 껐을 때 되돌릴 수 있게 이미 붙은 경우에도 값을 맞춘다
            if (def.sneaking || npc.hasTrait(SneakTrait.class)) {
                npc.getOrAddTrait(SneakTrait.class).setSneaking(def.sneaking && def.type == EntityType.PLAYER);
            }
            if (def.type == EntityType.CAT) applyCat(npc, def);
            ids.put(def.key, npc.getId());
            if (def.viceModel) models.add(new ViceDisplay(plugin, npc, def));
            } catch (RuntimeException e) {
                // 한 NPC 의 오류가 다른 NPC 와 BetonQuest 연결까지 막지 않도록 그 NPC 만 건너뛴다
                plugin.getLogger().warning("[npcs.yml] '" + def.key + "' 를 만드는 중 오류로 건너뜁니다: " + e);
            }
        }

        writeBetonQuestBindings(ids, defs);
        return ids.size();
    }

    /**
     * 사람 NPC 의 스킨. skin-texture/skin-signature 가 있으면 그 텍스처를 저장해 두고 쓴다(인터넷 조회 없음).
     * 없으면 skin 닉네임의 스킨을 Citizens 가 가져온다.
     */
    private void applySkin(NPC npc, NpcConfig.Npc def) {
        if (def.hasCustomSkin()) {
            SkinTrait skin = npc.getOrAddTrait(SkinTrait.class);
            // 같은 값이면 다시 넣지 않는다 (/설정리로드 할 때마다 스킨을 다시 보내지 않도록)
            if (!def.skinTexture.equals(skin.getTexture()) || !def.skinSignature.equals(skin.getSignature())) {
                skin.setSkinPersistent(def.key, def.skinSignature, def.skinTexture);
            }
            npc.data().setPersistent(CUSTOM_SKIN_KEY, true);
            return;
        }
        if (npc.data().has(CUSTOM_SKIN_KEY)) {
            // 직접 만든 스킨을 지웠다: 저장된 텍스처를 지우고 닉네임 스킨(없으면 기본 모습)으로 돌아간다
            SkinTrait skin = npc.getOrAddTrait(SkinTrait.class);
            skin.clearTexture();
            skin.setShouldUpdateSkins(Settings.Setting.NPC_SKIN_USE_LATEST.asBoolean());
            npc.data().remove(CUSTOM_SKIN_KEY);
            if (!def.skin.isEmpty()) skin.setSkinName(def.skin, true);
            return;
        }
        if (!def.skin.isEmpty()) {
            npc.getOrAddTrait(SkinTrait.class).setSkinName(def.skin);
        }
    }

    /** 고양이 NPC 의 무늬와 자세. variant 는 Cat.Type 이름(예: BRITISH_SHORTHAIR) */
    private void applyCat(NPC npc, NpcConfig.Npc def) {
        CatTrait trait = npc.getOrAddTrait(CatTrait.class);
        if (!def.variant.isEmpty()) {
            Cat.Type variant = Constants.find(Cat.Type.class, def.variant);
            if (variant != null) {
                trait.setType(variant);
            } else {
                plugin.getLogger().warning("[npcs.yml] '" + def.key + "' 의 variant '" + def.variant + "' 를 찾을 수 없어 무시합니다. (예: TABBY, BLACK, SIAMESE, BRITISH_SHORTHAIR, CALICO)");
            }
        }
        trait.setSitting(def.sitting);
    }

    private World defaultWorld() {
        return FestivalGame.mainWorld();
    }

    private static boolean moved(Location a, Location b) {
        return a == null || a.getWorld() != b.getWorld() || a.distanceSquared(b) > 0.0001
                || Math.abs(a.getYaw() - b.getYaw()) > 0.5f;
    }

    /** BetonQuest 가 NPC 키로 Citizens NPC 를 찾을 수 있게 연결 파일을 쓰고, 내용이 바뀌었으면 BetonQuest 를 다시 읽게 한다. */
    private void writeBetonQuestBindings(Map<String, Integer> ids, Map<String, NpcConfig.Npc> defs) {
        File dir = new File(plugin.getDataFolder().getParentFile(), "BetonQuest/QuestPackages/default");
        if (!dir.isDirectory()) return;

        File file = new File(dir, BQ_FILE);
        String content = NpcConfig.betonQuestBindings(ids, defs);
        try {
            String old = file.exists() ? Files.readString(file.toPath(), StandardCharsets.UTF_8) : "";
            if (old.equals(content)) return;
            Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().warning("[npcs.yml] BetonQuest 연결 파일을 쓰지 못했습니다: " + e.getMessage());
            return;
        }

        if (Bukkit.getPluginManager().isPluginEnabled("BetonQuest")) {
            Bukkit.getScheduler().runTask(plugin, () ->
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "bq reload"));
        }
    }
}
