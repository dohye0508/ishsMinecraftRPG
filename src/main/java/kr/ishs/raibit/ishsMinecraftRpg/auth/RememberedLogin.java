package kr.ishs.raibit.ishsMinecraftRpg.auth;

import kr.ishs.raibit.ishsMinecraftRpg.bedrock.ClientType;

import java.util.List;
import java.util.UUID;

/** 플레이어 데이터에 저장한 리로스쿨 인증 결과를 같은 계정에서만 사용한다. */
record RememberedLogin(UUID uuid, ClientType type, String tenant) {
    static RememberedLogin forAccount(boolean enabled, boolean onlineMode, UUID uuid, ClientType type, String tenant) {
        if (!enabled || !onlineMode) return null;
        if (type == ClientType.EDUCATION && (tenant == null || tenant.isBlank())) return null;
        return new RememberedLogin(uuid, type, type == ClientType.EDUCATION ? tenant : "");
    }

    List<String> encode(PlayerAuthData data) {
        return List.of(uuid.toString(), type.name(), tenant, data.getRealName(),
                data.getStudentId(), data.getGeneration(), data.isStudent() ? "student" : "teacher");
    }

    PlayerAuthData restore(List<String> saved, String playerName) {
        if (saved == null || saved.size() != 7 || !uuid.toString().equals(saved.get(0))
                || !type.name().equals(saved.get(1)) || !tenant.equals(saved.get(2))
                || saved.get(3).isBlank() || saved.get(4).isBlank() || saved.get(5).isBlank()) return null;
        String role = saved.get(6);
        if (!role.equals("student") && !role.equals("teacher")) return null;
        return new PlayerAuthData(playerName, saved.get(3), saved.get(4), saved.get(5), role.equals("student"));
    }
}
