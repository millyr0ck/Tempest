package rip.tempest.modules.impl.player.scaffold;

import net.minecraft.block.Block;
import net.minecraft.block.BlockBed;
import net.minecraft.block.BlockCake;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockSand;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.BlockWorkbench;
import net.minecraft.block.material.Material;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EntitySelectors;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

import java.util.ArrayList;
import java.util.List;

import static rip.tempest.utils.Util.mc;

public final class RewoundNewScaffold {

    public enum Rotation {
        WTF("WTF"),
        Normal("Normal"),
        Backwards("Backwards (180°)");

        private final String display;

        Rotation(String display) {
            this.display = display;
        }

        @Override
        public String toString() {
            return display;
        }
    }

    public interface Placer {
        boolean place(BlockPos pos, EnumFacing face, Vec3 hitVec);
    }

    private static final double SEARCH_RADIUS = 3.5;
    private static final float EDGE_BOX = 0.25F;
    private static final float RANGE = 4.5F;
    private static final float ROTATION_SPEED = 180.0F;

    private static final List<float[]> SPIRAL = new ArrayList<>();
    private static final List<int[]> SEARCH = new ArrayList<>();

    static {
        float i = 0.0F;
        for (float radius = 0.0F; radius < 90.0F; radius = MathHelper.sqrt_float(++i)) {
            float angle = (float) (1.61803398875 * (float) (Math.PI * 2) * i);
            SPIRAL.add(new float[]{MathHelper.sin(angle) * radius, MathHelper.cos(angle) * radius});
        }
        for (int x = -5; x <= 5; x++) {
            for (int y = 0; y > -3; y--) {
                for (int z = -5; z <= 5; z++) {
                    SEARCH.add(new int[]{x, y, z});
                }
            }
        }
    }

    private double baseY;
    private BlockPos foundPos;
    private EnumFacing foundFace;

    private float yaw, pitch, targetYaw, targetPitch;

    public void enable() {
        baseY = mc.thePlayer.getEntityBoundingBox().minY;
        yaw = targetYaw = mc.thePlayer.rotationYaw - 180.0F;
        pitch = targetPitch = 84.0F;
        foundPos = null;
        foundFace = null;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public BlockPos foundPos() {
        return foundPos;
    }

    public EnumFacing foundFace() {
        return foundFace;
    }

    public int tick(boolean keepY, boolean towering, Rotation mode, Placer placer) {
        boolean moving = mc.thePlayer.movementInput.moveForward != 0.0F || mc.thePlayer.movementInput.moveStrafe != 0.0F;
        if (mc.thePlayer.onGround || towering && mc.gameSettings.keyBindJump.isKeyDown() && !moving || !keepY || !moving) {
            baseY = Math.floor(mc.thePlayer.getEntityBoundingBox().minY);
        }

        BlockPos below = new BlockPos(mc.thePlayer.posX, baseY - 0.5, mc.thePlayer.posZ);
        boolean needed = replaceable(below);
        if (needed || !onEdgeBox()) {
            search(below);
            if (needed && foundPos != null) computeRotation(foundPos, foundFace, mode);
        }

        yaw = step(yaw, targetYaw);
        pitch = step(pitch, targetPitch);

        int placed = 0;
        if ((replaceable(below) || !onEdgeBox()) && foundPos != null) {
            for (int attempt = 0; attempt < 3; attempt++) {
                if (!hits(foundPos, foundFace, yaw, pitch)) break;
                MovingObjectPosition over = rayTrace(yaw, pitch, mc.playerController.getBlockReachDistance(), false);
                Vec3 hitVec = over == null ? new Vec3(foundPos.getX(), foundPos.getY(), foundPos.getZ()) : over.hitVec;
                if (placer.place(foundPos, foundFace, hitVec)) placed++;
                if (onEdgeBox()) break;
                search(below);
                if (foundPos == null) break;
            }
        }
        return placed;
    }

    private boolean replaceable(BlockPos pos) {
        return mc.theWorld.getBlockState(pos).getBlock().isReplaceable(mc.theWorld, pos);
    }

    private boolean onEdgeBox() {
        double dy = -0.1;
        AxisAlignedBB box = new AxisAlignedBB(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ,
                mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ).expand(EDGE_BOX, 0.0, EDGE_BOX);
        for (AxisAlignedBB bb : mc.theWorld.getCollidingBoundingBoxes(mc.thePlayer, box.addCoord(0.0, dy, 0.0))) {
            dy = bb.calculateYOffset(box, dy);
        }
        return dy == 0.0;
    }

    private void search(BlockPos target) {
        BlockPos best = null;
        double bestDistance = Integer.MAX_VALUE;
        Vec3 feet = mc.thePlayer.getPositionVector();
        for (int[] o : SEARCH) {
            BlockPos pos = target.add(o[0], o[1], o[2]);
            double distance = feet.distanceTo(new Vec3(pos.getX() + 0.5F, pos.getY() + 0.5F, pos.getZ() + 0.5F));
            if (distance <= SEARCH_RADIUS && distance < bestDistance && solid(mc.theWorld.getBlockState(pos).getBlock(), pos)) {
                best = pos;
                bestDistance = distance;
            }
        }
        if (best != null) {
            EnumFacing face = EnumFacing.getFacingFromVector(target.getX() - best.getX(), target.getY() - best.getY(), target.getZ() - best.getZ());
            if (face != null) {
                foundPos = best;
                foundFace = face;
                return;
            }
        }
        foundPos = null;
        foundFace = null;
    }

    private static boolean solid(Block block, BlockPos pos) {
        if (block instanceof BlockContainer || block instanceof BlockWorkbench || block instanceof BlockTrapDoor
                || block instanceof BlockFenceGate || block instanceof BlockDoor || block instanceof BlockBed || block instanceof BlockCake) {
            return false;
        }
        if (block instanceof BlockFalling) {
            if (!(block instanceof BlockSand)) return false;
            Block under = mc.theWorld.getBlockState(pos.down()).getBlock();
            return under.getMaterial() != Material.air && !(under instanceof BlockFalling);
        }
        return block.getMaterial().blocksMovement();
    }

    private void computeRotation(BlockPos pos, EnumFacing face, Rotation mode) {
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        float faceY = face.getFrontOffsetY() * 0.5F + 0.5F;
        float px = pos.getX() + 0.5F + face.getFrontOffsetX() * 0.5F;
        float py = pos.getY() + 0.5F + faceY;
        float pz = pos.getZ() + 0.5F + face.getFrontOffsetZ() * 0.5F;
        float dx = px - (float) eyes.xCoord, dy = py - (float) eyes.yCoord, dz = pz - (float) eyes.zCoord;
        float flat = MathHelper.sqrt_float(dx * dx + dz * dz);
        targetYaw = (float) Math.atan2(dz, dx) * (180.0F / (float) Math.PI) - 90.0F;
        targetPitch = -(float) Math.atan2(dy, flat) * (180.0F / (float) Math.PI);

        float currentYaw = yaw;
        switch (mode) {
            case Normal -> {
                for (float[] o : SPIRAL) {
                    float y = currentYaw + o[0];
                    float p = MathHelper.clamp_float(pitch + o[1], -90.0F, 90.0F);
                    if (hits(pos, face, y, p)) {
                        targetYaw = y;
                        targetPitch = p;
                        break;
                    }
                }
            }
            case Backwards -> {
                targetYaw = mc.thePlayer.rotationYaw - 180.0F;
                scanPitch(pos, face);
            }
            case WTF -> {
            }
        }
    }

    private void scanPitch(BlockPos pos, EnumFacing face) {
        for (float p = 65.0F; p <= 84.0F; p = (float) (p + 0.005)) {
            if (hits(pos, face, targetYaw, p)) {
                targetPitch = p;
                return;
            }
        }
    }

    private static float step(float from, float to) {
        float delta = MathHelper.wrapAngleTo180_float(to - from);
        if (delta > ROTATION_SPEED) delta = ROTATION_SPEED;
        if (delta < -ROTATION_SPEED) delta = -ROTATION_SPEED;
        return from + delta;
    }

    private static boolean hits(BlockPos pos, EnumFacing face, float yaw, float pitch) {
        MovingObjectPosition over = rayTrace(yaw, pitch, RANGE, true);
        return over != null && over.getBlockPos() != null && over.sideHit != null
                && over.getBlockPos().equals(pos) && over.sideHit == face;
    }

    private static Vec3 look(float yaw, float pitch) {
        float cosYaw = MathHelper.cos(-yaw * 0.017453292F - (float) Math.PI);
        float sinYaw = MathHelper.sin(-yaw * 0.017453292F - (float) Math.PI);
        float cosPitch = -MathHelper.cos(-pitch * 0.017453292F);
        float sinPitch = MathHelper.sin(-pitch * 0.017453292F);
        return new Vec3(sinYaw * cosPitch, sinPitch, cosYaw * cosPitch);
    }

    private static MovingObjectPosition rayTrace(float yaw, float pitch, float range, boolean entities) {
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        Vec3 dir = look(yaw, pitch);
        Vec3 end = eyes.addVector(dir.xCoord * range, dir.yCoord * range, dir.zCoord * range);
        MovingObjectPosition result = mc.theWorld.rayTraceBlocks(eyes, end, false);
        if (!entities) return result;

        double blockDistance = result != null ? result.hitVec.distanceTo(eyes) : range;
        Entity hitEntity = null;
        Vec3 hitVec = null;
        double closest = blockDistance;
        List<Entity> nearby = mc.theWorld.getEntitiesInAABBexcluding(mc.thePlayer,
                mc.thePlayer.getEntityBoundingBox().addCoord(dir.xCoord * range, dir.yCoord * range, dir.zCoord * range).expand(1.0, 1.0, 1.0),
                e -> EntitySelectors.NOT_SPECTATING.apply(e) && e.canBeCollidedWith());
        for (Entity entity : nearby) {
            float border = entity.getCollisionBorderSize();
            AxisAlignedBB bb = entity.getEntityBoundingBox().expand(border, border, border);
            MovingObjectPosition intercept = bb.calculateIntercept(eyes, end);
            if (bb.isVecInside(eyes)) {
                if (closest >= 0.0) {
                    hitEntity = entity;
                    hitVec = intercept == null ? eyes : intercept.hitVec;
                    closest = 0.0;
                }
            } else if (intercept != null) {
                double distance = eyes.distanceTo(intercept.hitVec);
                if (distance < closest || closest == 0.0) {
                    if (entity == entity.ridingEntity) {
                        if (closest == 0.0) {
                            hitEntity = entity;
                            hitVec = intercept.hitVec;
                        }
                    } else {
                        hitEntity = entity;
                        hitVec = intercept.hitVec;
                        closest = distance;
                    }
                }
            }
        }
        if (hitEntity != null && (closest < blockDistance || result == null)) {
            result = new MovingObjectPosition(hitEntity, hitVec);
        }
        return result;
    }
}
