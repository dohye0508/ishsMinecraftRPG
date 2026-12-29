package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.festival.SchoolQuests.Offer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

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

    /**
     * 받은 순서를 새로 고친다. 끝난 의뢰는 빼고 새로 받은 의뢰는 뒤에 붙인다. 동아리 전용 의뢰는 모두가 늘 갖고 있으므로,
     * 직접 골랐을 때만 여기에 들어온다.
     */
    static List<String> received(List<String> before, Collection<String> ids, List<Offer> active, String team) {
        Set<String> now = new HashSet<>(), club = new HashSet<>();
        for (Offer o : active) (o.assignedTo(team) ? club : now).add(o.id());
        List<String> out = new ArrayList<>();
        for (String id : before) if (now.contains(id) || club.contains(id)) out.add(id);
        for (String id : ids) if (now.contains(id) && !out.contains(id)) out.add(id);
        return out;
    }

    /** 가장 최근에 받은 의뢰. 받은 것이 없으면 동아리 전용 의뢰의 첫 번째, 그것도 없으면 null */
    static Offer current(List<String> received, List<Offer> active, Predicate<Offer> open) {
        for (String id : received.reversed())
            for (Offer o : active) if (o.id().equals(id) && open.test(o)) return o;
        for (Offer o : active) if (!received.contains(o.id()) && open.test(o)) return o;
        return null;
    }

    record Step(Offer offer, String station) {}

    /** 재료 순서대로 아직 없는 조각의 교환처를 찾는다. 야생 재료는 고정 위치가 없어 교환처를 안내한다. */
    static Step next(List<Offer> offers, List<Offer> active, Offer quest, Map<String, Integer> stock,
            String team, boolean knowsSecret) {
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
            if (source == null) return new Step(step, step.station());
            // 대화로 먼저 받아야 하는 조각 의뢰는 재료 교환처보다 의뢰를 주는 NPC부터 안내한다.
            if (!source.objective().isEmpty() && !active.contains(source))
                return new Step(source, source.starter());
            step = source;
        }
        return new Step(quest, quest.station());
    }
}
