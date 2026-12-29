package kr.ishs.raibit.display;

import net.minecraft.client.renderer.CloudRenderer;

/** 리소스를 다시 읽지 않고 주 화면의 구름 모양을 가져온다. */
public interface Clouds {
    void share(CloudRenderer from);
}
