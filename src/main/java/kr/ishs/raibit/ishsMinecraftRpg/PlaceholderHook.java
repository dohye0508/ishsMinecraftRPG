package kr.ishs.raibit.ishsMinecraftRpg;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillService;
import kr.ishs.raibit.ishsMinecraftRpg.task.RpgUpdateTask;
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

        // %ishsrpg_skill% 손에 든 스킬 이름 (색상 없음, 없으면 빈 글자)
        // %ishsrpg_skill_cooldown% 손에 든 스킬의 남은 쿨타임(초, 없거나 준비되면 0)
        // %ishsrpg_skill_status% 사이드바의 {cooldown} 과 같은 글자
        SkillService skills = plugin.getSkillService();
        if (skills != null) {
            if (params.equalsIgnoreCase("skill")) {
                SkillDef held = skills.heldSkill(player);
                return held == null ? "" : org.bukkit.ChatColor.stripColor(Messages.color(held.name));
            }
            if (params.equalsIgnoreCase("skill_cooldown")) {
                return String.valueOf(skills.remainingCooldownSeconds(player, skills.heldSkill(player)));
            }
            if (params.equalsIgnoreCase("skill_status")) {
                return RpgUpdateTask.cooldownText(skills, player);
            }
        }

        return null; // 알 수 없는 플레이스홀더
    }
}
