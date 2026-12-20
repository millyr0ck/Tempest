package rip.tempest.modules.impl.combat.aura;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import org.lwjgl.util.vector.Vector2f;
import rip.tempest.modules.impl.combat.AuraModule;
import rip.tempest.processes.RotationProcess;


import static rip.tempest.utils.Util.mc;

public final class Aim {
    private static final float MOUSE_STEP = 0.15F;

    private final AuraModule aura;
    private float yaw, pitch;
    private float cameraYaw, cameraPitch, cameraProgress;
    private boolean cameraTurning;
    private boolean returning;

    public Aim(AuraModule aura) {
        this.aura = aura;
    }

    public boolean returning() {
        return returning;
    }

    public void reset() {
        cameraTurning = false;
        returning = false;
        if (mc.thePlayer == null) return;
        boolean silent = RotationProcess.isActive() && RotationProcess.lastRotations != null;
        yaw = silent ? RotationProcess.lastRotations.x : mc.thePlayer.rotationYaw;
        pitch = silent ? RotationProcess.lastRotations.y : mc.thePlayer.rotationPitch;
    }

    public void update(EntityLivingBase target) {
        if (target == null) {
            if (returning && aura.preventBackSnap.getValue()) turnBack();
            else reset();
            return;
        }
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        if (aura.minimalRotations.getValue() && looksAt(target, eyes)) return;
        if (aura.holdInside.getValue() && target.getEntityBoundingBox().isVecInside(eyes)) return;
        Vec3 point = aura.targets().aimPoint(target);
        if (point == null) return;
        turn(point.subtract(eyes));
        returning = true;
    }

    private void turnBack() {
        float speed = aura.turnSpeed.getValue().floatValue();
        float yawLeft = MathHelper.wrapAngleTo180_float(mc.thePlayer.rotationYaw - yaw);
        float pitchLeft = mc.thePlayer.rotationPitch - pitch;
        yaw += MathHelper.clamp_float(yawLeft, -speed, speed);
        pitch += MathHelper.clamp_float(pitchLeft, -speed, speed);
        if (Math.abs(yawLeft) <= speed && Math.abs(pitchLeft) <= speed) returning = false;
    }

    private boolean looksAt(EntityLivingBase target, Vec3 eyes) {
        float yawCos = MathHelper.cos(-yaw * 0.017453292F - (float) Math.PI), yawSin = MathHelper.sin(-yaw * 0.017453292F - (float) Math.PI);
        float pitchCos = -MathHelper.cos(-pitch * 0.017453292F), pitchSin = MathHelper.sin(-pitch * 0.017453292F);
        Vec3 end = eyes.addVector(yawSin * pitchCos * 6.0, pitchSin * 6.0, yawCos * pitchCos * 6.0);
        float border = target.getCollisionBorderSize();
        AxisAlignedBB box = target.getEntityBoundingBox().expand(border, border, border);
        if (box.isVecInside(eyes)) return true;
        MovingObjectPosition hit = box.calculateIntercept(eyes, end);
        if (hit == null) return false;
        MovingObjectPosition block = mc.theWorld.rayTraceBlocks(eyes, end, false, false, true);
        return block == null || block.hitVec == null || block.hitVec.distanceTo(eyes) > hit.hitVec.distanceTo(eyes);
    }

    private void turn(Vec3 direction) {
        double flat = Math.sqrt(direction.xCoord * direction.xCoord + direction.zCoord * direction.zCoord);
        float yawTurn = limit((float) Math.toDegrees(Math.atan2(direction.zCoord, direction.xCoord)) - 90.0F - yaw);
        float pitchTurn = limit((float) -Math.toDegrees(Math.atan2(direction.yCoord, flat)) - pitch);
        yaw += step(yawTurn);
        pitch = MathHelper.clamp_float(pitch + step(pitchTurn), -90.0F, 90.0F);
    }

    private float limit(float turn) {
        float speed = aura.turnSpeed.getValue().floatValue();
        return MathHelper.clamp_float(MathHelper.wrapAngleTo180_float(turn), -speed, speed);
    }

    private static float step(float turn) {
        return (int) (MathHelper.wrapAngleTo180_float(turn) / MOUSE_STEP) * MOUSE_STEP;
    }

    public Vector2f rotation() {
        return new Vector2f(yaw, pitch);
    }

    public void turnCamera() {
        cameraYaw = MathHelper.wrapAngleTo180_float(yaw - mc.thePlayer.rotationYaw);
        cameraPitch = pitch - mc.thePlayer.rotationPitch;
        cameraProgress = 0.0F;
        cameraTurning = true;
    }

    public void moveCamera(float progress) {
        if (!cameraTurning) return;
        float share = progress - cameraProgress;
        cameraProgress = progress;
        mc.thePlayer.rotationYaw += cameraYaw * share;
        mc.thePlayer.prevRotationYaw += cameraYaw * share;
        float before = mc.thePlayer.rotationPitch;
        mc.thePlayer.rotationPitch = MathHelper.clamp_float(before + cameraPitch * share, -90.0F, 90.0F);
        mc.thePlayer.prevRotationPitch += mc.thePlayer.rotationPitch - before;
    }

    public void finishCamera() {
        moveCamera(1.0F);
        cameraTurning = false;
    }
}
