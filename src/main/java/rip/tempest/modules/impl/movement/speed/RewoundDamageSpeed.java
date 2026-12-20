package rip.tempest.modules.impl.movement.speed;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.block.Block;
import net.minecraft.block.BlockAir;
import net.minecraft.block.BlockIce;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.BlockPackedIce;
import net.minecraft.block.material.Material;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.potion.Potion;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import rip.tempest.api.events.impl.game.PreUpdateEvent;
import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.events.impl.player.MovePlayerEvent;
import rip.tempest.api.events.impl.player.StepEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.SubMode;
import rip.tempest.modules.impl.combat.AuraModule;
import rip.tempest.utils.client.Timer;
import rip.tempest.utils.mc.MovementUtils;

import static rip.tempest.utils.Util.mc;

public final class RewoundDamageSpeed extends SubMode {
    public enum Kind { Damage, Damage2 }

    private Kind kind;
    private NumberProperty hurtTime, damageBoost, iceSpeed, moveSpeed, potMoveSpeed;
    private Property<Boolean> damageBoostEnabled, lagbackCheck;
    private Runnable disable;
    private final Timer lagbackTimer = new Timer();
    private double currentSpeed, lastDistance, stepCooldown;
    private volatile int stage;

    public RewoundDamageSpeed(Kind kind, NumberProperty hurtTime, NumberProperty damageBoost, NumberProperty iceSpeed,
                       NumberProperty moveSpeed, NumberProperty potMoveSpeed, Property<Boolean> damageBoostEnabled,
                       Property<Boolean> lagbackCheck, Runnable disable) {
        this.kind = kind;
        this.hurtTime = hurtTime;
        this.damageBoost = damageBoost;
        this.iceSpeed = iceSpeed;
        this.moveSpeed = moveSpeed;
        this.potMoveSpeed = potMoveSpeed;
        this.damageBoostEnabled = damageBoostEnabled;
        this.lagbackCheck = lagbackCheck;
        this.disable = disable;
    }

    @Override protected void onEnable() {
        if (!inGame()) return;
        currentSpeed = walkSpeed();
        stage = 2;
        stepCooldown = 0;
        mc.thePlayer.motionX = 0;
        mc.thePlayer.motionZ = 0;
        mc.timer.timerSpeed = 1F;
    }

    @Override protected void onDisable() {
        if (!inGame()) return;
        mc.timer.timerSpeed = 1F;
        mc.thePlayer.speedInAir = .02F;
    }

    @EventLink public final Listener<MotionEvent> onMotion = event -> {
        if (!event.isPre() || !inGame()) return;
        if (MovementUtils.isOnGround() && MovementUtils.isMoving() && mc.thePlayer.onGround) {
            event.setPosY(mc.thePlayer.posY + Math.random() / 1000D);
            event.setOnGround(true);
        }
    };

    @EventLink public final Listener<PreUpdateEvent> onUpdate = event -> {
        if (!inGame()) return;
        if (kind == Kind.Damage && MovementUtils.isMoving() && mc.thePlayer.onGround
                && mc.thePlayer.isCollidedVertically && !mc.thePlayer.isInLava()) {
            mc.thePlayer.motionY = MovementUtils.getJumpBoostModifier(.399999986886975D);
            currentSpeed *= 2D;
        }
        double x = mc.thePlayer.posX - mc.thePlayer.prevPosX;
        double z = mc.thePlayer.posZ - mc.thePlayer.prevPosZ;
        lastDistance = Math.sqrt(x * x + z * z);
    };

    @EventLink public final Listener<MovePlayerEvent> onMove = event -> {
        if (!inGame()) return;
        if (kind == Kind.Damage) moveDamage(event); else moveDamage2(event);
    };

    private void moveDamage(MovePlayerEvent event) {
        if (mc.thePlayer.isInLava()) return;
        if (stepCooldown > 0D) { stepCooldown -= .25D; return; }
        blockVanillaJump();
        if (Math.round((mc.thePlayer.posY - (int) mc.thePlayer.posY) * 1000D) == 138) currentSpeed *= 1.249D;

        if (stage != 2 || !MovementUtils.isMoving()) {
            if (stage == 3) {
                currentSpeed = baseSpeed() * (mc.thePlayer.isPotionActive(Potion.moveSpeed)
                        ? potMoveSpeed.getValue() + .007019999947547912D : moveSpeed.getValue() + .007019999947547912D);
            } else {
                if (aboutToCollide() || mc.thePlayer.isCollidedVertically) stage = 1;
                currentSpeed = lastDistance - lastDistance / 98.99D;
            }
        }
        apply(event, Math.max(currentSpeed, baseSpeed()));
        mc.thePlayer.stepHeight = .6F;
        stage++;
    }

    private void moveDamage2(MovePlayerEvent event) {
        Block head = mc.theWorld.getBlockState(new BlockPos(mc.thePlayer.posX, mc.thePlayer.posY + 1D, mc.thePlayer.posZ)).getBlock();
        if (head.getMaterial() == Material.water || !MovementUtils.isMoving()) return;
        blockVanillaJump();
        switch (stage) {
            case 2:
                if (mc.thePlayer.onGround && mc.thePlayer.isCollidedVertically) {
                    mc.timer.timerSpeed = 1F;
                    event.setY(mc.thePlayer.motionY = MovementUtils.getJumpBoostModifier(.4198123128D));
                    currentSpeed = baseSpeed() * 2.149D;
                }
                break;
            case 3: currentSpeed = lastDistance - .642D * (lastDistance - baseSpeed()); break;
            default:
                if (aboutToCollide() || mc.thePlayer.isCollidedVertically && mc.thePlayer.onGround) stage = 1;
                currentSpeed = lastDistance - lastDistance / 159D;
        }
        currentSpeed = Math.max(currentSpeed, baseSpeed());
        apply(event, currentSpeed);
        stage++;
    }

    private void apply(MovePlayerEvent event, double speed) {
        if (MovementUtils.isMoving()) MovementUtils.setSpeed(event, speed);
    }

    private void blockVanillaJump() {
        if (MovementUtils.isMoving() && mc.gameSettings.keyBindJump.isKeyDown()) mc.thePlayer.jumpTicks = 4;
    }

    @EventLink public final Listener<StepEvent> onStep = event -> {
        if (!event.isPre() && event.getHeightStepped() == .5D) stepCooldown = .75D;
    };

    @EventLink public final Listener<PacketReceiveEvent> onPacket = event -> {
        if (!(event.getPacket() instanceof S08PacketPlayerPosLook correction) || !inGame()) return;
        if (lagbackCheck.getValue()) {
            mc.addScheduledTask(() -> {
                if (!inGame()) return;
                mc.thePlayer.onGround = false;
                mc.thePlayer.motionX = mc.thePlayer.motionZ = 0D;
                mc.thePlayer.jumpMovementFactor = 0F;
                disable.run();
            });
        } else if (lagbackTimer.hasTimeElapsed(300)) {
            correction.setYaw(mc.thePlayer.rotationYaw);
            correction.setPitch(mc.thePlayer.rotationPitch);
        }
        stage = -4;
        lagbackTimer.reset();
    };

    private boolean aboutToCollide() {
        return !mc.theWorld.getCollidingBoundingBoxes(mc.thePlayer,
                mc.thePlayer.getEntityBoundingBox().offset(0, mc.thePlayer.motionY, 0)).isEmpty();
    }

    private double baseSpeed() {
        double speed;
        if (onIce()) speed = iceSpeed.getValue() / 10D;
        else if (inLiquid()) speed = .1283000063896179D;
        else speed = normalSpeed();

        if (damageBoostEnabled.getValue() && mc.thePlayer.hurtResistantTime > hurtTime.getValue() && AuraModule.target() != null) {
            speed = mc.thePlayer.isBurning() ? normalSpeed() : damageBoost.getValue() * .2D;
        }
        if (mc.thePlayer.isPotionActive(Potion.moveSpeed)) {
            int level = mc.thePlayer.getActivePotionEffect(Potion.moveSpeed).getAmplifier() + 1;
            int slow = mc.thePlayer.isPotionActive(Potion.moveSlowdown) ? mc.thePlayer.getActivePotionEffect(Potion.moveSlowdown).getAmplifier() + 1 : 0;
            speed *= 1D + .2D * (level - slow);
        }
        return speed;
    }

    private double normalSpeed() {
        return kind == Kind.Damage2 ? .2875D : .25897770000638964D;
    }

    private boolean inLiquid() {
        AxisAlignedBB box = mc.thePlayer.getEntityBoundingBox();
        for (int x = MathHelper.floor_double(box.minX); x <= MathHelper.floor_double(box.maxX); x++) {
            for (int z = MathHelper.floor_double(box.minZ); z <= MathHelper.floor_double(box.maxZ); z++) {
                Block block = mc.theWorld.getBlockState(new BlockPos(x, (int) box.minY, z)).getBlock();
                if (!(block instanceof BlockAir)) return block instanceof BlockLiquid;
            }
        }
        return false;
    }

    private boolean onIce() {
        Block block = mc.theWorld.getBlockState(new BlockPos(mc.thePlayer.posX, mc.thePlayer.getEntityBoundingBox().minY - 1D, mc.thePlayer.posZ)).getBlock();
        return block instanceof BlockIce || block instanceof BlockPackedIce;
    }

    private double walkSpeed() {
        double speed = .2873D;
        if (mc.thePlayer.isPotionActive(Potion.moveSpeed)) speed *= 1D + .2D * (mc.thePlayer.getActivePotionEffect(Potion.moveSpeed).getAmplifier() + 1);
        return speed;
    }
}
