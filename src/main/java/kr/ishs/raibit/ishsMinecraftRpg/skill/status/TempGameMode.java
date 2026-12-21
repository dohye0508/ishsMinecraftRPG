package kr.ishs.raibit.ishsMinecraftRpg.skill.status;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.Locale;

/**
 * 스킬이 잠깐 바꾼 게임모드를 서버가 꺼져도 되돌릴 수 있게 하는 도우미.
 * 바꾸기 전에 원래 게임모드와 위치를 플레이어 PDC(플레이어 파일에 함께 저장됨)에 적어 두고,
 * 정상 종료/나가기/죽음/플러그인 종료/설정리로드 때 되돌린다. 서버가 갑자기 꺼졌으면 다음 접속 때 되돌린다.
 */
public final class TempGameMode {

    private final NamespacedKey modeKey;
    private final NamespacedKey locKey;

    public TempGameMode(Plugin plugin) {
        this.modeKey = new NamespacedKey(plugin, "skill_tmp_gamemode");
        this.locKey = new NamespacedKey(plugin, "skill_tmp_location");
    }

    /** 저장된 원래 상태가 있는지 (= 지금 임시 게임모드 중) */
    public boolean isActive(Player p) {
        return p.getPersistentDataContainer().has(modeKey, PersistentDataType.STRING);
    }

    /** 원래 상태를 (아직 저장되어 있지 않을 때만) 저장하고 게임모드를 바꾼다. 겹쳐 걸어도 맨 처음 상태가 남는다 */
    public void apply(Player p, GameMode mode) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        if (!pdc.has(modeKey, PersistentDataType.STRING)) {
            Location l = p.getLocation();
            pdc.set(modeKey, PersistentDataType.STRING, p.getGameMode().name());
            pdc.set(locKey, PersistentDataType.STRING, encode(l.getWorld() == null ? "" : l.getWorld().getName(),
                    l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch()));
            p.saveData(); // 바로 파일에 남겨 서버가 갑자기 꺼져도 되돌릴 수 있게 한다
        }
        p.setGameMode(mode);
    }

    /**
     * 저장된 원래 게임모드로 되돌린다. teleportBack 이면 원래 위치로도 옮긴다.
     * @return 되돌릴 것이 있었으면 true
     */
    public boolean restore(Player p, boolean teleportBack) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        String mode = pdc.get(modeKey, PersistentDataType.STRING);
        if (mode == null) return false;
        String loc = pdc.get(locKey, PersistentDataType.STRING);
        pdc.remove(modeKey);
        pdc.remove(locKey);
        GameMode gm;
        try {
            gm = GameMode.valueOf(mode.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            gm = GameMode.SURVIVAL;
        }
        p.setGameMode(gm);
        if (teleportBack && loc != null) {
            Saved s = decode(loc);
            World w = s == null ? null : Bukkit.getWorld(s.world);
            if (w != null) p.teleport(new Location(w, s.x, s.y, s.z, s.yaw, s.pitch));
        }
        return true;
    }

    // ===== 위치 글자 변환 (서버 없이 테스트 가능) =====

    /** 저장된 위치 */
    public record Saved(String world, double x, double y, double z, float yaw, float pitch) {}

    public static String encode(String world, double x, double y, double z, float yaw, float pitch) {
        return world + ";" + x + ";" + y + ";" + z + ";" + yaw + ";" + pitch;
    }

    /** 형식이 틀리면 null */
    public static Saved decode(String text) {
        if (text == null) return null;
        String[] p = text.split(";");
        if (p.length != 6 || p[0].isEmpty()) return null;
        try {
            return new Saved(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                    Float.parseFloat(p[4]), Float.parseFloat(p[5]));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
