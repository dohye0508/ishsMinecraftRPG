package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /스태프스킬 &lt;지급|회수|확인&gt; [플레이어]: 스태프 키트(staff-kit: true 인 skills/ 파일, 기본 raibit.yml)를
 * 동아리와 상관없이 스태프에게 주거나 거둔다. 쓰는 사람과 받는 사람 모두 ishsrpg.skill.staff 권한(기본 OP)이 필요하다.
 * 받은 표시는 플레이어 데이터에 남아 다시 접속해도 유지되고, 권한을 잃으면 키트도 사라진다.
 */
public final class StaffSkillCommand implements CommandExecutor, TabCompleter {

    private final SkillService service;

    public StaffSkillCommand(SkillService service) {
        this.service = service;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(SkillService.STAFF_PERMISSION)) {
            Messages.send(sender, "skill.staff-no-permission");
            return true;
        }
        if (args.length == 0) {
            Messages.send(sender, "skill.staff-usage");
            return true;
        }
        String op = args[0];
        Player target;
        if (args.length >= 2) {
            target = BedrockSupport.findOnline(args[1]);
            if (target == null) {
                Messages.send(sender, "skill.staff-not-found", "player", args[1]);
                return true;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            Messages.send(sender, "skill.staff-usage");
            return true;
        }
        ClubSkillFile kit = SkillConfig.staffKit();
        switch (op) {
            case "지급", "give", "on" -> {
                if (kit == null) {
                    Messages.send(sender, "skill.staff-no-kit");
                    return true;
                }
                if (!target.hasPermission(SkillService.STAFF_PERMISSION)) {
                    Messages.send(sender, "skill.staff-target-no-permission", "player", target.getName());
                    return true;
                }
                service.setStaffKit(target, true);
                Messages.send(sender, "skill.staff-given", "player", target.getName());
                if (!service.hasStaffKit(target)) Messages.send(sender, "skill.staff-participant", "player", target.getName());
                if (target != sender) Messages.send(target, "skill.staff-received");
            }
            case "회수", "take", "off" -> {
                service.setStaffKit(target, false);
                Messages.send(sender, "skill.staff-taken", "player", target.getName());
                if (target != sender) Messages.send(target, "skill.staff-removed");
            }
            case "확인", "status" -> Messages.send(sender, service.hasStaffKit(target) ? "skill.staff-status-on"
                            : service.hasStaffKitFlag(target) ? "skill.staff-participant" : "skill.staff-status-off",
                    "player", target.getName());
            default -> Messages.send(sender, "skill.staff-usage");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission(SkillService.STAFF_PERMISSION)) return out;
        if (args.length == 1) {
            for (String s : List.of("지급", "회수", "확인")) if (s.startsWith(args[0])) out.add(s);
        } else if (args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
            }
        }
        return out;
    }
}
