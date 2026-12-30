package kr.ishs.raibit.ishsMinecraftRpg;

import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;
import kr.ishs.raibit.ishsMinecraftRpg.listener.MapBorderListener;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

/**
 * /설정리로드 - 모든 설정 파일을 다시 읽어 서버 재시작 없이 적용합니다. (관리자 전용)
 * 기획팀이 config/gameplay/clubs/items/achievements/help/messages.yml 을 고친 뒤 사용합니다.
 */
public class ReloadCommand implements CommandExecutor {

    private final IshsMinecraftRpg plugin;
    private final MapBorderListener mapBorderListener;

    public ReloadCommand(IshsMinecraftRpg plugin, MapBorderListener mapBorderListener) {
        this.plugin = plugin;
        this.mapBorderListener = mapBorderListener;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("ishsrpg.reload.admin")) {
            Messages.send(sender, "common.no-permission");
            return true;
        }

        int npcs;
        try {
            npcs = apply(null);
        } catch (IllegalArgumentException error) {
            sender.sendMessage("설정을 적용하지 못했습니다. " + error.getMessage());
            return true;
        }

        Messages.send(sender, "reload.done");
        Messages.send(sender, "reload.auth", "state",
                MapConfig.authEnabled ? Messages.get("reload.auth-on") : Messages.get("reload.auth-off"));
        var area = mapBorderListener.activeArea();
        Messages.send(sender, "reload.border", "state", MapConfig.borderEnabled
                ? Messages.get("reload.border-range",
                        "min-x", area.minX(), "max-x", area.maxX(),
                        "min-z", area.minZ(), "max-z", area.maxZ())
                : Messages.get("reload.border-off"));
        Messages.send(sender, "reload.spawn",
                "x", (int) Math.floor(MapConfig.spawnX), "y", (int) Math.floor(MapConfig.spawnY), "z", (int) Math.floor(MapConfig.spawnZ));
        Messages.send(sender, "reload.content",
                "items", CustomItems.getIds().size(), "achievements", AchievementConfig.all().size(), "clubs", ClubConfig.all().size());
        if (plugin.itemPacks() != null && !plugin.itemPacks().summary().isEmpty())
            sender.sendMessage(plugin.itemPacks().summary());
        if (npcs >= 0) Messages.send(sender, "reload.npc", "count", npcs);
        else Messages.send(sender, "reload.npc-missing");
        Messages.send(sender, "reload.betonquest");
        return true;
    }

    /**
     * 모든 설정 파일을 다시 읽어 적용합니다. 경기, 점수, 맵은 그대로 둡니다.
     * 형식이 잘못된 파일이 있으면 그 파일이 기본값으로 바뀌지 않도록 아무것도 적용하지 않습니다.
     *
     * @param changed 고친 파일 하나의 이름. null 이면 지도와 아이템 그림까지 모두 다시 만듭니다
     * @return 반영된 NPC 수 (Citizens 가 없으면 -1)
     */
    public int apply(String changed) {
        plugin.manage().requireReadable();
        plugin.reloadAll(changed);
        for (World world : Bukkit.getWorlds()) {
            plugin.applyWorldSettings(world); // 게임 규칙, 월드 스폰 지점 다시 적용
        }
        mapBorderListener.refresh(); // 맵 경계 표시/범위 다시 적용
        return plugin.reloadNpcs();
    }
}
