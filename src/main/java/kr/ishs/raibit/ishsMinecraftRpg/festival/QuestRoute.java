package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.festival.SchoolQuests.Offer;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** /퀘스트 목록과 추적 명령 모두 같은 공개 조건을 사용한다. */
final class QuestRoute {
    private QuestRoute() {}

    private static boolean visible(Offer o, String team, boolean knowsSecret) {
        return (!o.secret() || knowsSecret) && (o.team().isEmpty() || o.team().equals(team));
    }

    static List<Offer> active(List<Offer> offers, Set<String> accepted, String team, boolean knowsSecret) {
        return offers.stream()
                .filter(o -> visible(o, team, knowsSecret) && (accepted.contains(o.id()) || o.assignedTo(team)))
                .toList();
    }

    /** 재료 순서대로 아직 없는 조각의 교환처를 찾는다. 야생 재료는 고정 위치가 없어 교환처를 안내한다. */
    static Offer next(List<Offer> offers, Offer quest, Map<String, Integer> stock, String team, boolean knowsSecret) {
        Set<String> visited = new HashSet<>();
        Offer step = quest;
        while (visited.add(step.id())) {
            Offer source = null;
            for (var cost : step.cost().entrySet()) {
                if (stock.getOrDefault(cost.getKey(), 0) >= cost.getValue()) continue;
                source = offers.stream()
                        .filter(o -> o.result().equals(cost.getKey()) && visible(o, team, knowsSecret))
                        .findFirst().orElse(null);
                if (source != null) break;
            }
            if (source == null) return step;
            step = source;
        }
        return quest;
    }
}
