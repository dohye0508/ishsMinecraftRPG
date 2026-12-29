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
                for (Offer o : offers) {
                    if (o.result().equals(cost.getKey()) && visible(o, team, knowsSecret)) {
                        source = o;
                        break;
                    }
                }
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

    /** 사전 색인된 의뢰 맵을 사용해 스트림 할당 없이 다음 교환처를 찾는다. */
    static Step next(Map<String, List<Offer>> byResult, List<Offer> active, Offer quest, Map<String, Integer> stock,
            String team, boolean knowsSecret) {
        Set<String> visited = new HashSet<>();
        Offer step = quest;
        while (visited.add(step.id())) {
            Offer source = null;
            for (var cost : step.cost().entrySet()) {
                if (stock.getOrDefault(cost.getKey(), 0) >= cost.getValue()) continue;
                List<Offer> candidates = byResult.getOrDefault(cost.getKey(), List.of());
                for (Offer o : candidates) {
                    if (visible(o, team, knowsSecret)) {
                        source = o;
                        break;
                    }
                }
                if (source != null) break;
            }
            if (source == null) return new Step(step, step.station());
            if (!source.objective().isEmpty() && !active.contains(source))
                return new Step(source, source.starter());
            step = source;
        }
        return new Step(quest, quest.station());
    }
}
