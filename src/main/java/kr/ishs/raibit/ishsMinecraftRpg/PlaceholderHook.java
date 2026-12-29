package kr.ishs.raibit.ishsMinecraftRpg;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import kr.ishs.raibit.ishsMinecraftRpg.zone.Zones;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public class PlaceholderHook extends PlaceholderExpansion {

    private final IshsMinecraftRpg plugin;

    public PlaceholderHook(IshsMinecraftRpg plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "ishsrpg";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Raibit";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true; 
    }

    @Override
    public String onPlaceholderRequest(Player player, @NotNull String params) {
        if (player == null) {
            return "";
        }

        // %ishsrpg_zone% 지금 있는 구역 ID (main, school_outside, outside ... zones.yml 참고)
        // %ishsrpg_zone_name% 그 구역의 이름
        if (params.equalsIgnoreCase("zone")) return Zones.of(player).id();
        if (params.equalsIgnoreCase("zone_name")) return Zones.of(player).name();

        if (params.equalsIgnoreCase("playing")) return plugin.festival().playing(player) ? "yes" : "no";

        // %ishsrpg_secret% 이번 경기에서 지혜의 샘 비밀을 알아냈으면 yes, 아니면 no
        if (params.equalsIgnoreCase("secret")) return plugin.festival().quests.knowsSecret(player) ? "yes" : "no";

        PlayerData pd = PlayerManager.getInstance().getPlayerData(player.getUniqueId());
        if (pd == null) {
            return "";
        }

        // %ishsrpg_club%
        if (params.equalsIgnoreCase("club")) {
            return pd.hasClub() ? pd.getClub() : Messages.get("placeholder.club-none");
        }
        
        // %ishsrpg_level%
        if (params.equalsIgnoreCase("level")) {
            return String.valueOf(pd.getLevel());
        }

        return null; // 알 수 없는 플레이스홀더
    }
}
