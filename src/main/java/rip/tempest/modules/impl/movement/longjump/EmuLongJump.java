package rip.tempest.modules.impl.movement.longjump;

import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.events.impl.player.MovePlayerEvent;
import rip.tempest.api.events.impl.world.WorldLoadEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.SubMode;
import rip.tempest.utils.mc.MovementUtils;
import rip.tempest.utils.mc.PacketUtils;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.block.Block;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.potion.Potion;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;

import static rip.tempest.utils.Util.mc;

public final class EmuLongJump extends SubMode {
    private Module module;
    private NumberProperty airSpeed, glide, timer;
    private Property<Boolean> selfDamage, autoDisable, waitForDamage;

    private int offGround, emuStage, emuWaitTicks, mvStage, mvAirTicks, mvPrimeCount;
    private double emuMoveSpeed, emuLastDist, mvNextHBase, mvNextVHigh, mvHBuffer, mvVBuffer, mvLastTargetSpeed, mvLastActualHDist;
    private float mvSlip = 0.6F;
    private boolean emuDamaged, mvPriming, mvWasGround, mvHitObstacle;
    private int previousHurtTime, previousHurtResistantTime;
    private float previousHealth;
    private Object world;

    public EmuLongJump(Module module, NumberProperty airSpeed, NumberProperty glide, NumberProperty timer,
                       Property<Boolean> selfDamage, Property<Boolean> autoDisable, Property<Boolean> waitForDamage) {
        this.module = module;
        this.airSpeed = airSpeed;
        this.glide = glide;
        this.timer = timer;
        this.selfDamage = selfDamage;
        this.autoDisable = autoDisable;
        this.waitForDamage = waitForDamage;
    }

    private boolean isMovementOnly() {
        return !selfDamage.getValue() && !waitForDamage.getValue();
    }

    private boolean waitingForDamage() {
        return waitForDamage.getValue() && !emuDamaged;
    }

    private void disable() {
        module.setEnabled(false);
    }

    private void reset() {
        offGround = emuStage = emuWaitTicks = mvStage = mvAirTicks = mvPrimeCount = 0;
        emuMoveSpeed = emuLastDist = mvNextHBase = mvNextVHigh = mvLastTargetSpeed = mvLastActualHDist = 0.0D;
        mvHBuffer = 0.145D;
        mvVBuffer = 0.055D;
        mvSlip = 0.6F;
        emuDamaged = mvPriming = mvWasGround = mvHitObstacle = false;
    }

    private void damageBaseline() {
        previousHurtTime = mc.thePlayer.hurtTime;
        previousHurtResistantTime = mc.thePlayer.hurtResistantTime;
        previousHealth = mc.thePlayer.getHealth();
    }

    private static double baseMoveSpeed() {
        double base = mc.thePlayer.capabilities.getWalkSpeed() * 2.873D;
        if (mc.thePlayer.isPotionActive(Potion.moveSlowdown)) {
            base /= 1.0D + 0.2D * (mc.thePlayer.getActivePotionEffect(Potion.moveSlowdown).getAmplifier() + 1);
        }
        if (mc.thePlayer.isPotionActive(Potion.moveSpeed)) {
            base *= 1.0D + 0.2D * (mc.thePlayer.getActivePotionEffect(Potion.moveSpeed).getAmplifier() + 1);
        }
        return base;
    }

    private static double jumpMotion() {
        return 0.42F + (mc.thePlayer.isPotionActive(Potion.jump)
                ? (mc.thePlayer.getActivePotionEffect(Potion.jump).getAmplifier() + 1) * 0.1F : 0);
    }

    private static float blockSlipUnder(double x, double y, double z) {
        if (mc.theWorld == null) return 0.6F;
        BlockPos pos = new BlockPos(MathHelper.floor_double(x), MathHelper.floor_double(y) - 1, MathHelper.floor_double(z));
        if (!mc.theWorld.isBlockLoaded(pos)) return 0.6F;
        Block b = mc.theWorld.getBlockState(pos).getBlock();
        return b == null ? 0.6F : b.slipperiness;
    }

    private static double[] moveDirection() {
        float yaw = mc.thePlayer.rotationYaw;
        float forward = mc.thePlayer.movementInput != null ? mc.thePlayer.movementInput.moveForward : 1.0F;
        float strafe = mc.thePlayer.movementInput != null ? mc.thePlayer.movementInput.moveStrafe : 0.0F;
        if (forward != 0.0F) {
            if (strafe > 0.0F) yaw += (forward > 0.0F ? -45.0F : 45.0F);
            else if (strafe < 0.0F) yaw += (forward > 0.0F ? 45.0F : -45.0F);
            strafe = 0.0F;
            forward = forward > 0.0F ? 1.0F : -1.0F;
        }
        if (strafe > 0.0F) strafe = 1.0F;
        else if (strafe < 0.0F) strafe = -1.0F;
        double rad = Math.toRadians(yaw + 90.0F);
        double mx = Math.cos(rad), mz = Math.sin(rad);
        double dx = forward * mx + strafe * mz;
        double dz = forward * mz - strafe * mx;
        double len = Math.hypot(dx, dz);
        if (len < 1.0E-6D) return new double[]{-Math.sin(Math.toRadians(yaw)), Math.cos(Math.toRadians(yaw))};
        return new double[]{dx / len, dz / len};
    }

    private static double maxSupportAhead(double maxCheck) {
        if (mc.thePlayer == null || mc.theWorld == null) return 0.0D;
        double[] dir = moveDirection();
        double dx = dir[0], dz = dir[1];
        AxisAlignedBB bb = mc.thePlayer.getEntityBoundingBox();
        double best = 0.0D;
        for (double d = 0.04D; d <= maxCheck; d += 0.02D) {
            if (mc.theWorld.getCollidingBoundingBoxes(mc.thePlayer, bb.offset(dx * d, -0.15D, dz * d)).isEmpty()) break;
            if (!mc.theWorld.getCollidingBoundingBoxes(mc.thePlayer, bb.offset(dx * d, 0.08D, dz * d)).isEmpty()) break;
            best = d;
        }
        return best;
    }

    private void startJump() {
        emuDamaged = false;
        emuWaitTicks = 0;
        damageBaseline();
        if (selfDamage.getValue()) selfDamage();
        emuStage = 1;
        if (!waitingForDamage()) mc.thePlayer.motionY = jumpMotion();
    }

    private static void selfDamage() {
        if (mc.thePlayer == null) return;
        double x = mc.thePlayer.posX, y = mc.thePlayer.posY, z = mc.thePlayer.posZ;
        int pairs = 56 + (mc.thePlayer.isPotionActive(Potion.jump)
                ? (mc.thePlayer.getActivePotionEffect(Potion.jump).getAmplifier() + 1) * 18 : 0);
        for (int i = 0; i < pairs; i++) {
            double high = 0.0565D + Math.random() * 0.0025D;
            double low = (i == pairs - 1) ? 0.0D : (Math.random() * 0.00010D);
            PacketUtils.sendPacketNoEvent(new C03PacketPlayer.C04PacketPlayerPosition(x, y + high, z, false));
            PacketUtils.sendPacketNoEvent(new C03PacketPlayer.C04PacketPlayerPosition(x, y + low, z, false));
        }
        PacketUtils.sendPacketNoEvent(new C03PacketPlayer(true));
    }

    @Override
    protected void onEnable() {
        reset();
        world = mc.theWorld;
        if (mc.thePlayer == null || world == null) return;
        damageBaseline();
        if (!isMovementOnly() && (mc.thePlayer.onGround || waitForDamage.getValue())) {
            mc.timer.timerSpeed = 1F;
            startJump();
        }
    }

    @Override
    protected void onDisable() {
        if (mc.thePlayer != null) {
            mc.thePlayer.motionX *= 0.2;
            mc.thePlayer.motionZ *= 0.2;
        }
        reset();
        world = null;
        mc.timer.timerSpeed = 1F;
    }

    @EventLink
    public final Listener<WorldLoadEvent> onWorldLoad = event -> disable();

    @EventLink
    public final Listener<PacketReceiveEvent> onReceive = event -> {
        if (mc.thePlayer == null || mc.theWorld != world) return;
        if (event.getPacket() instanceof S08PacketPlayerPosLook) {
            if ((isMovementOnly() && mvStage >= 3 && mvAirTicks >= 2) || (!isMovementOnly() && emuStage >= 2 && offGround >= 3)) {
                mc.timer.timerSpeed = 1F;
                mc.thePlayer.motionX = mc.thePlayer.motionZ = 0;
                disable();
            }
            return;
        }
        if (event.getPacket() instanceof S19PacketEntityStatus s) {
            if (s.getEntity(mc.theWorld) == mc.thePlayer && s.getOpCode() == 2) emuDamaged = true;
        } else if (event.getPacket() instanceof S12PacketEntityVelocity v) {
            if (!waitForDamage.getValue() && v.getEntityID() == mc.thePlayer.getEntityId()
                    && (v.getMotionX() != 0 || v.getMotionY() != 0 || v.getMotionZ() != 0)) emuDamaged = true;
        } else if (event.getPacket() instanceof S06PacketUpdateHealth h) {
            if (h.getHealth() < mc.thePlayer.getHealth()) emuDamaged = true;
        }
    };

    @EventLink
    public final Listener<MotionEvent> onMotion = event -> {
        if (mc.thePlayer == null || mc.theWorld != world || mc.thePlayer.isDead || mc.thePlayer.getHealth() <= 0) {
            disable();
            return;
        }

        if (isMovementOnly()) {
            if (!event.isPre()) return;
            double actualHDist = Math.hypot(mc.thePlayer.posX - mc.thePlayer.prevPosX, mc.thePlayer.posZ - mc.thePlayer.prevPosZ);
            double actualDy = mc.thePlayer.posY - mc.thePlayer.prevPosY;
            emuLastDist = actualHDist;
            mvLastActualHDist = actualHDist;
            double frictionAfter = mvWasGround ? (mvSlip * 0.91D) : 0.91D;
            double carried = mvLastTargetSpeed > 0.0D ? Math.min(actualHDist, mvLastTargetSpeed) : actualHDist;
            mvNextHBase = carried * frictionAfter;
            if (mvLastTargetSpeed > 0.0D && actualHDist <= mvLastTargetSpeed + 1.0E-6D) {
                mvHBuffer = Math.min(0.145D, mvHBuffer + 0.002D);
            }
            mvNextVHigh = (actualDy - 0.08D) * 0.98D;
            if (Math.abs(mvNextVHigh) < 0.005D) mvNextVHigh = Math.max(mvNextVHigh, 0.0D);
            if (mc.thePlayer.onGround) mvNextVHigh = -0.0784D;
            if (mc.thePlayer.isCollidedHorizontally || (mc.thePlayer.isCollidedVertically && !mc.thePlayer.onGround)) {
                mvHitObstacle = true;
            }
            if (mc.thePlayer.onGround) {
                if (!mvPriming && mvStage >= 3 && mvAirTicks >= 1) {
                    double base = baseMoveSpeed();
                    if (MovementUtils.isMoving()) MovementUtils.setSpeed(Math.min(base, 0.22D));
                    else mc.thePlayer.motionX = mc.thePlayer.motionZ = 0;
                    mc.timer.timerSpeed = 1F;
                    reset();
                    if (autoDisable.getValue()) disable();
                } else if (!MovementUtils.isMoving()) {
                    mc.timer.timerSpeed = 1F;
                }
            } else {
                if (MovementUtils.isMoving() && !mc.thePlayer.isInWater() && !mc.thePlayer.isInLava()) {
                    float req = timer.getValue().floatValue();
                    mc.timer.timerSpeed = Math.max(1.0F, Math.min(req, 1.20F));
                } else {
                    mc.timer.timerSpeed = 1F;
                }
            }
            return;
        }

        if (!event.isPre()) {
            emuLastDist = Math.hypot(mc.thePlayer.posX - mc.thePlayer.prevPosX, mc.thePlayer.posZ - mc.thePlayer.prevPosZ);
            return;
        }
        if (waitForDamage.getValue()) {
            if (mc.thePlayer.hurtTime > previousHurtTime || mc.thePlayer.getHealth() < previousHealth
                    || mc.thePlayer.hurtResistantTime > previousHurtResistantTime && mc.thePlayer.hurtResistantTime >= 18)
                emuDamaged = true;
        } else if (mc.thePlayer.hurtTime > 0 || mc.thePlayer.hurtResistantTime >= 18) emuDamaged = true;
        damageBaseline();
        if (waitingForDamage()) {
            mc.thePlayer.motionX = mc.thePlayer.motionZ = 0;
            mc.timer.timerSpeed = 1;
            return;
        }
        if (mc.thePlayer.onGround) {
            if (offGround > 0 && (emuStage >= 2 || offGround > 6)) {
                offGround = 0;
                emuStage = 0;
                emuWaitTicks = 0;
                emuDamaged = false;
                double base = baseMoveSpeed();
                if (MovementUtils.isMoving()) MovementUtils.setSpeed(Math.min(base, 0.22));
                else mc.thePlayer.motionX = mc.thePlayer.motionZ = 0;
                mc.timer.timerSpeed = 1F;
                if (autoDisable.getValue()) disable();
            }
        } else {
            offGround++;
            if (selfDamage.getValue() && emuStage == 1) {
                emuWaitTicks++;
                mc.thePlayer.motionY = 0;
                mc.timer.timerSpeed = 1F;
            } else {
                double g = glide.getValue().doubleValue();
                if (g > 0 && mc.thePlayer.motionY < -0.04D && mc.thePlayer.fallDistance < 4.5) {
                    mc.thePlayer.motionY += Math.min(g, 0.0315D);
                }
                mc.timer.timerSpeed = Math.min(timer.getValue().floatValue(), 1.35F);
            }
        }
    };

    @EventLink
    public final Listener<MovePlayerEvent> onMove = event -> {
        if (mc.thePlayer == null || mc.theWorld != world) return;

        if (isMovementOnly()) {
            if (mc.thePlayer.isInWater() || mc.thePlayer.isInLava() || mc.thePlayer.isOnLadder()) {
                mc.timer.timerSpeed = 1F;
                mvLastTargetSpeed = 0.0D;
                return;
            }
            if (!MovementUtils.isMoving()) {
                emuMoveSpeed = 0;
                mvLastTargetSpeed = 0.0D;
                event.setX(mc.thePlayer.motionX = 0);
                event.setZ(mc.thePlayer.motionZ = 0);
                return;
            }
            mvWasGround = mc.thePlayer.onGround;
            mvSlip = blockSlipUnder(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
            mc.thePlayer.setSprinting(true);
            double walkBase = mc.thePlayer.capabilities != null ? Math.max(0.05D, mc.thePlayer.capabilities.getWalkSpeed()) : 0.1D;
            int speedAmp = mc.thePlayer.isPotionActive(Potion.moveSpeed) ? mc.thePlayer.getActivePotionEffect(Potion.moveSpeed).getAmplifier() + 1 : 0;
            double moveSpeed = walkBase * (speedAmp > 0 ? 1.0D + 0.2D * speedAmp : 1.0D) * 1.300000011920929D;
            double groundAccel = moveSpeed * (0.16277136D / Math.pow(mvSlip * 0.91D, 3));
            double airAccel = 0.026D;
            double jumpPot = mc.thePlayer.isPotionActive(Potion.jump) ? (mc.thePlayer.getActivePotionEffect(Potion.jump).getAmplifier() + 1) * 0.1D : 0.0D;
            double speed;
            if (mvStage == 0) {
                if (!mc.thePlayer.onGround) {
                    mvLastTargetSpeed = 0.0D;
                    return;
                }
                double limit0 = (mvNextHBase + groundAccel + 0.2D) * 1.003D;
                double support = maxSupportAhead(0.60D);
                mvHitObstacle = false;
                if (support >= 0.12D) {
                    speed = Math.min(limit0 - 0.001D, Math.max(0.04D, (support - 0.032D) / 1.56D));
                    event.setY(mc.thePlayer.motionY = 0.075D);
                    mvPriming = true;
                    mvPrimeCount = 1;
                    mvStage = 1;
                    mvAirTicks = 0;
                } else {
                    speed = limit0 - 0.001D;
                    event.setY(mc.thePlayer.motionY = 0.42D + jumpPot);
                    mvPriming = false;
                    mvPrimeCount = 0;
                    mvStage = 3;
                    mvAirTicks = 0;
                }
            } else if (mvStage == 1) {
                double support1 = maxSupportAhead(0.45D);
                if (support1 >= 0.04D) {
                    event.setY(mc.thePlayer.motionY = -0.0784D);
                    double limit1 = (mvNextHBase + airAccel) * 1.003D;
                    speed = Math.min(limit1 - 0.001D, Math.max(0.03D, support1 - 0.005D));
                    mvStage = 2;
                } else {
                    mvPriming = false;
                    mvStage = 4;
                    mvAirTicks = 1;
                    double baseLimit = (mvNextHBase + airAccel) * 1.003D + 0.0015D;
                    speed = baseLimit - 0.0005D;
                }
            } else if (mvStage == 2) {
                if (mc.thePlayer.onGround) {
                    double limit2 = (mvNextHBase + groundAccel + 0.2D) * 1.003D;
                    double support2 = maxSupportAhead(0.92D);
                    if (mvPrimeCount < 3 && support2 >= 0.35D) {
                        speed = Math.min(limit2 - 0.001D, Math.max(0.08D, (support2 - 0.032D) / 1.56D));
                        event.setY(mc.thePlayer.motionY = 0.075D);
                        mvPriming = true;
                        mvPrimeCount++;
                        mvStage = 1;
                        mvAirTicks = 0;
                    } else {
                        speed = limit2 - 0.001D;
                        event.setY(mc.thePlayer.motionY = 0.42D + jumpPot);
                        mvPriming = false;
                        mvStage = 3;
                        mvAirTicks = 0;
                    }
                } else {
                    mvPriming = false;
                    mvStage = 4;
                    mvAirTicks = 1;
                    double baseLimit = (mvNextHBase + airAccel) * 1.003D + 0.0015D;
                    speed = baseLimit - 0.0005D;
                }
            } else if (mvStage == 3) {
                mvAirTicks = 1;
                double baseLimit = (mvNextHBase + airAccel) * 1.003D + 0.0015D;
                double hBoost = mvHitObstacle ? -0.001D : Math.min(0.141D, mvHBuffer);
                speed = baseLimit + hBoost;
                if (hBoost > 0.0D) mvHBuffer = Math.max(0.0D, mvHBuffer - hBoost);
                double dy = mvNextVHigh + (mvHitObstacle ? 0.0005D : 0.0175D);
                if (!mvHitObstacle) mvVBuffer = Math.max(0.0D, mvVBuffer - 0.0165D);
                event.setY(mc.thePlayer.motionY = dy);
                mvStage = 4;
            } else {
                mvAirTicks++;
                double baseLimit = (mvNextHBase + airAccel) * 1.003D + 0.0015D;
                speed = baseLimit - 0.0005D;
                if (!mvHitObstacle && mvNextVHigh < -0.001D && speed < 0.452D && (0.4525D - speed) <= Math.min(0.015D, mvHBuffer)) {
                    double extra = 0.4525D - speed;
                    speed += extra;
                    mvHBuffer = Math.max(0.0D, mvHBuffer - extra);
                }
                double dy;
                if (mvAirTicks <= 3 && !mvHitObstacle && mvVBuffer >= 0.017D) {
                    dy = mvNextVHigh + 0.0175D;
                    mvVBuffer = Math.max(0.0D, mvVBuffer - 0.0165D);
                } else if (mvNextVHigh < -0.001D && mvLastActualHDist >= 0.451D && !mvHitObstacle && mc.thePlayer.fallDistance < 4.5F) {
                    double g = Math.min(glide.getValue().doubleValue(), 0.0315D);
                    dy = Math.min(-0.0005D, mvNextVHigh + g);
                } else {
                    dy = mvNextVHigh + 0.0005D;
                }
                event.setY(mc.thePlayer.motionY = dy);
            }
            emuMoveSpeed = speed;
            mvLastTargetSpeed = speed;
            MovementUtils.setSpeed(event, speed);
            mc.thePlayer.motionX = event.getX();
            mc.thePlayer.motionZ = event.getZ();
            return;
        }

        if (waitingForDamage() && emuStage == 0 && mc.thePlayer.onGround && MovementUtils.isMoving()) startJump();
        if (waitingForDamage()) {
            event.setX(mc.thePlayer.motionX = 0);
            event.setZ(mc.thePlayer.motionZ = 0);
            mc.timer.timerSpeed = 1;
            return;
        }
        double base = baseMoveSpeed();
        if (!MovementUtils.isMoving()) {
            emuMoveSpeed = 0;
            event.setX(mc.thePlayer.motionX = 0);
            event.setZ(mc.thePlayer.motionZ = 0);
            return;
        }
        double targetDmgAir = Math.min(airSpeed.getValue().doubleValue(), 1.60D);
        if (mc.thePlayer.onGround && emuStage == 0) {
            startJump();
            event.setY(mc.thePlayer.motionY);
            emuMoveSpeed = Math.min(base * 1.35D, 0.54D);
        } else if (emuStage == 1) {
            boolean hurtReady = waitForDamage.getValue() ? emuDamaged
                    : emuDamaged || mc.thePlayer.hurtTime > 0 || mc.thePlayer.hurtResistantTime >= 18 || emuWaitTicks >= 3;
            if (hurtReady) {
                event.setY(mc.thePlayer.motionY = jumpMotion());
                emuMoveSpeed = targetDmgAir;
                emuStage = 2;
            } else {
                emuMoveSpeed = Math.min(base * 1.35D, 0.54D);
            }
        } else if (emuStage == 2) {
            emuStage = 3;
            emuMoveSpeed = targetDmgAir - 0.01D;
        } else {
            emuStage++;
            double prev = emuLastDist > 0 ? emuLastDist : emuMoveSpeed;
            emuMoveSpeed = prev - prev / 159.0D;
        }
        emuMoveSpeed = Math.max(emuMoveSpeed, base);
        MovementUtils.setSpeed(event, emuMoveSpeed);
        mc.thePlayer.motionX = event.getX();
        mc.thePlayer.motionZ = event.getZ();
    };
}
