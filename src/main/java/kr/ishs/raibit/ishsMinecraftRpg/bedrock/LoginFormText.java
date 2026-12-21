package kr.ishs.raibit.ishsMinecraftRpg.bedrock;

/** 로그인 창에 들어가는 문구 (messages.yml 의 auth.form.*) */
public record LoginFormText(String title, String intro, String idLabel, String idHint,
                            String passwordLabel, String passwordHint) {}
