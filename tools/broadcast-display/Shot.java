package kr.ishs.raibit.display;

import kr.ishs.raibit.broadcast.CameraAccess;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.viewport.ViewportProvider;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import net.caffeinemc.mods.sodium.mixin.core.render.world.FrustumAccessor;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.phys.Vec3;

/** 한 장면의 카메라와 지형. 화면 칸이 바뀌어도 함께 옮겨 다녀서 이미 만든 지형을 다시 만들지 않는다. */
final class Shot {
    private static final int SETTLED = 3;
    private static final long PATIENCE = 600;
    final int id;
    final SodiumWorldRenderer terrain;
    final Camera camera = new Camera();
    private final ClientLevel level;
    String caption;
    private int settled;
    private long since;

    Shot(int id, SodiumWorldRenderer terrain, ClientLevel level) {
        this.id = id;
        this.terrain = terrain;
        this.level = level;
        camera.setLevel(level);
    }

    /** 서버 카메라 없이 한 곳에 세워 둔다. */
    void stand(Vec3 at, float yaw) {
        Entity tripod = new Marker(EntityTypes.MARKER, level);
        tripod.snapTo(at, yaw, 20);
        tripod.setOldPosAndRot();
        camera.setEntity(tripod);
    }

    void aim() {
        Entity entity = level.getEntity(id);
        if (entity != null && entity != camera.entity()) {
            camera.setEntity(entity);
            // 새 장면이 선수의 발밑에서 떠오르지 않게 눈높이부터 시작한다.
            var access = (CameraAccess) camera;
            access.eyeHeight(entity.getEyeHeight());
            access.eyeHeightOld(entity.getEyeHeight());
        }
        // 먼저 사라진 카메라는 다음 장면이 준비될 때까지 마지막 자리에 세워 둔다.
        if (camera.entity() != null && camera.entity().isRemoved()) camera.entity().setOldPosAndRot();
    }

    /** 화면에 올리기 전에 보이는 지형을 미리 만든다. */
    boolean warm(DeltaTracker delta, FogParameters fog) {
        aim();
        if (camera.entity() == null) return false;
        if (since == 0) since = Util.getMillis();
        return build(delta, fog) || Util.getMillis() - since > PATIENCE;
    }

    boolean build(DeltaTracker delta, FogParameters fog) {
        camera.update(delta);
        var frustum = camera.getCullFrustum();
        terrain.setupTerrain(camera, ((ViewportProvider) frustum).sodium$createViewport(), fog, true, false,
                ((FrustumAccessor) frustum).sodium$getMatrix());
        terrain.endFrame();
        settled = terrain.isTerrainRenderComplete() ? settled + 1 : 0;
        return settled >= SETTLED;
    }
}
