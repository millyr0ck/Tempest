package rip.tempest.modules.impl.client;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Reset VL", category = ModuleCategory.CLIENT, description = "Does a run of tiny hops to lower your violations, then turns itself off")
public final class ResetVLModule extends Module {
    private static final int LAST_JUMP = 25;

    private int jumps;

    @EventLink
    public final Listener<MotionEvent> onMotion = event -> {
        mc.thePlayer.cameraYaw = mc.thePlayer.cameraPitch = 0.1F;
        if (mc.thePlayer.onGround && jumps <= LAST_JUMP) {
            mc.thePlayer.motionY = 0.11;
            jumps++;
        }
        if (jumps > LAST_JUMP) {
            toggle();
            return;
        }
        double floor = (int) mc.thePlayer.posY;
        if (mc.thePlayer.posY - floor < 0.2) mc.thePlayer.posY = floor;
    };

    @Override
    public void onEnable() {
        jumps = 0;
        super.onEnable();
    }
}
