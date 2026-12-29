package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static kr.ishs.raibit.ishsMinecraftRpg.festival.SchoolQuests.affords;
import static kr.ishs.raibit.ishsMinecraftRpg.festival.SchoolQuests.display;
import static kr.ishs.raibit.ishsMinecraftRpg.festival.SchoolQuests.stationName;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import kr.ishs.raibit.ishsMinecraftRpg.festival.SchoolQuests.Offer;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.NamespacedKey;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.function.Function;

/** Completion and opt-out persist. An unfinished guide resumes from the player's actual inventory. */
public final class FestivalTutorial implements Listener, CommandExecutor {
    enum Step { GATHER, EXCHANGE, ATTACK }

    // Only changes in availability matter. A countdown would repeat the same hint every second.
    record Hint(Step step, Offer offer, SchoolSupply.Block block) {}

    private final FestivalGame game;
    private final NamespacedKey finished;
    private final Map<UUID, Hint> shown = new HashMap<>();
    private final Set<UUID> changed = new HashSet<>();
    // A timed explosive or a cart may land its first hit after the player disconnects.
    private final Set<UUID> pendingHits = new HashSet<>();
    private int round = -1;

    FestivalTutorial(FestivalGame game) {
        this.game = game;
        finished = new NamespacedKey(game.plugin, "festival_tutorial_finished");
    }

    /** Prefer a ready recipe, then an NPC trade with few ingredient types. Never reveal hidden quests. */
    static Hint next(String team, List<Offer> offers, FestivalSettings settings, Map<String, Integer> stock,
            Function<Offer, SchoolSupply.Block> blockedBy) {
        for (String item : stock.keySet())
            if (team.equals(settings.weapons.get(item)) || settings.legendary.contains(item))
                return new Hint(Step.ATTACK, null, null);

        Offer choice = offers.stream()
                .filter(o -> o.assignedTo(team) && !o.secret() && team.equals(settings.weapons.get(o.result())))
                .min(Comparator.comparing((Offer o) -> !affords(o, stock))
                        .thenComparing(o -> blockedBy.apply(o) != null)
                        .thenComparing(Offer::craft)
                        .thenComparingInt(o -> o.cost().size()))
                .orElse(null);
        if (choice == null || !affords(choice, stock)) return new Hint(Step.GATHER, choice, null);
        return new Hint(Step.EXCHANGE, choice, blockedBy.apply(choice));
    }

    @EventHandler
    public void inventoryChanged(PlayerInventorySlotChangeEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        if (shown.containsKey(id)) changed.add(id);
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        shown.remove(id);
        changed.remove(id);
    }

    /** Coalesce pickups, crafting and trades into one inventory check per second at most. */
    public void tick(Player p) {
        if (!game.playing(p) || p.isDead()) return;
        UUID id = p.getUniqueId();
        if (p.getPersistentDataContainer().has(finished)) return;
        // Ingredients temporarily leave storage while the player fills a trade or crafting grid.
        var top = p.getOpenInventory().getTopInventory();
        if (top.getType() == InventoryType.MERCHANT || !p.getItemOnCursor().isEmpty()) return;
        if (top instanceof CraftingInventory crafting)
            for (var item : crafting.getMatrix()) if (item != null && !item.isEmpty()) return;

        // A teammate can start a cooldown even when this player's inventory stays the same.
        Hint last = shown.get(id);
        if (round == game.match.round() && !changed.remove(id) && last != null && last.step() != Step.EXCHANGE) return;
        guide(p, false);
    }

    private void guide(Player p, boolean requested) {
        if (round != game.match.round()) {
            round = game.match.round();
            shown.clear();
            changed.clear();
        }
        UUID id = p.getUniqueId();
        Hint hint = next(game.match.team(id), game.quests.offers(), game.settings(), SchoolQuests.countIngredients(p),
                o -> game.quests.check(p, o).block());
        Hint last = shown.put(id, hint);
        if (!requested && hint.equals(last)) return;
        Offer offer = hint.offer();
        switch (hint.step()) {
            case GATHER -> {
                p.sendMessage(Component.text(
                        "[1/3 채집] 이동의 별을 우클릭하세요. 백운산 아이콘을 가방으로 옮기고 " + game.settings().warmupSeconds + "초간 제자리에 서 계세요.",
                        NamedTextColor.AQUA));
                if (offer != null) {
                    Component cost = Component.text("모을 재료", NamedTextColor.YELLOW);
                    for (var entry : offer.cost().entrySet())
                        cost = cost.append(Component.space()).append(display(entry.getKey()))
                                .append(Component.text(" " + entry.getValue() + "개"));
                    p.sendMessage(cost);
                }
                p.sendMessage("다른 의뢰와 재료는 /퀘스트에서 확인하세요.");
            }
            case EXCHANGE -> {
                Component line = Component.text("[2/3 교환] ", NamedTextColor.AQUA);
                SchoolSupply.Check check = game.quests.check(p, offer);
                if (!check.allowed()) {
                    p.sendMessage(line.append(display(offer.result())).append(Component.text(
                            " · " + SchoolQuests.reason(check, offer.limit()), NamedTextColor.YELLOW)));
                    break;
                }
                if (offer.craft())
                    line = line.append(Component.text("조합대에 재료를 넣고 "));
                else
                    line = line.append(Component.text("/학교로 돌아가 ")).append(stationName(offer.station()))
                            .append(Component.text(" NPC를 우클릭해 거래하기를 누르고 "));
                p.sendMessage(line.append(display(offer.result())).append(Component.text(" 아이템을 받으세요.")));
            }
            case ATTACK -> p.sendMessage(Component.text(
                    "[3/3 거점 공격] 적 섬으로 다리를 놓고 특수 아이템을 든 채 적 신호기를 우클릭하세요. 체력 확인은 /축제 상태",
                    NamedTextColor.AQUA));
        }
        if (last == null)
            p.sendMessage(Component.text("다시 보기 /튜토리얼 · 안내 끄기 /튜토리얼 건너뛰기", NamedTextColor.GRAY));
    }

    @EventHandler
    public void join(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (pendingHits.remove(player.getUniqueId())) hit(player.getUniqueId(), player);
    }

    void hit(UUID attacker, Player p) {
        if (p == null) {
            pendingHits.add(attacker);
            return;
        }
        if (p.getPersistentDataContainer().has(finished)) return;
        stop(p);
        p.sendMessage(Component.text("적 거점에 피해를 줬습니다! 튜토리얼을 마쳤습니다.", NamedTextColor.GREEN));
    }

    private void stop(Player p) {
        p.getPersistentDataContainer().set(finished, PersistentDataType.BOOLEAN, true);
        shown.remove(p.getUniqueId());
        changed.remove(p.getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p) || !game.auth(p)) {
            sender.sendMessage("인증한 플레이어만 사용할 수 있습니다.");
            return true;
        }
        if (args.length > 1) return false;
        switch (args.length == 0 ? "" : args[0]) {
            case "건너뛰기" -> {
                stop(p);
                p.sendMessage("안내를 껐습니다. 다시 켜기 /튜토리얼 다시");
                return true;
            }
            case "다시" -> p.getPersistentDataContainer().remove(finished);
            case "" -> {}
            default -> { return false; }
        }
        if (p.getPersistentDataContainer().has(finished)) p.sendMessage("튜토리얼이 꺼져 있습니다. 다시 켜기 /튜토리얼 다시");
        else if (!game.playing(p)) p.sendMessage("경기에 참가하면 채집, 교환, 거점 공격을 안내합니다.");
        else guide(p, true);
        return true;
    }
}
