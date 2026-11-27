package kr.ishs.raibit.ishsMinecraftRpg.auth;

/**
 * 리로스쿨 로그인 시도의 결과.
 * 실패 원인을 구분해서, 네트워크 문제를 "비밀번호 오류"로 잘못 안내하거나 실패 횟수를 깎지 않도록 한다.
 */
public final class RiroLoginResult {

    public enum Status {
        /** 인증 성공 */
        SUCCESS,
        /** 리로스쿨이 아이디/비밀번호가 틀렸다고 응답함 (실패 횟수에 포함) */
        BAD_CREDENTIALS,
        /** 리로스쿨이 해외 IP/VPN 등의 이유로 서버의 네트워크를 차단함 */
        NETWORK_BLOCKED,
        /** HTML 등 예상하지 못한 응답 (사이트 구조 변경, 점검 페이지 등) */
        UNEXPECTED_RESPONSE,
        /** 리로스쿨에 연결하지 못함 (시간 초과, TLS 오류, DNS 실패 등) */
        CONNECTION_FAILED
    }

    private final Status status;
    private final PlayerAuthData data;

    private RiroLoginResult(Status status, PlayerAuthData data) {
        this.status = status;
        this.data = data;
    }

    public static RiroLoginResult success(PlayerAuthData data) {
        return new RiroLoginResult(Status.SUCCESS, data);
    }

    public static RiroLoginResult failure(Status status) {
        if (status == Status.SUCCESS) throw new IllegalArgumentException("failure() 에 SUCCESS 를 넘길 수 없습니다");
        return new RiroLoginResult(status, null);
    }

    public Status getStatus() { return status; }

    /** 성공일 때만 값이 있다. */
    public PlayerAuthData getData() { return data; }

    public boolean isSuccess() { return status == Status.SUCCESS; }

    /** 플레이어의 입력이 틀린 경우에만 실패 횟수를 센다. 서버 쪽 네트워크 문제는 플레이어 잘못이 아니다. */
    public boolean countsAsFailedAttempt() { return status == Status.BAD_CREDENTIALS; }
}
