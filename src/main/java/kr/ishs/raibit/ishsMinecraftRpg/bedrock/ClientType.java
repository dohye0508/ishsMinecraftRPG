package kr.ishs.raibit.ishsMinecraftRpg.bedrock;

/** 플레이어가 어떤 마인크래프트로 접속했는지 */
public enum ClientType {
    /** 자바 에디션 (PC) */
    JAVA,
    /** 베드락 에디션 (모바일, 태블릿, 콘솔, Windows 베드락). Geyser + Floodgate 로 들어온다 */
    BEDROCK,
    /** 마인크래프트 교육용 에디션. EduGeyser + EduFloodgate 로 들어온다 */
    EDUCATION;

    /** 자바가 아닌 클라이언트(폼을 띄울 수 있음)인지 */
    public boolean isBedrockFamily() {
        return this != JAVA;
    }
}
