package rip.tempest.modules.impl.movement.speed;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S27PacketExplosion;
import net.minecraft.potion.Potion;
import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.events.impl.player.MovePlayerEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.utils.mc.MovementUtils;

import static rip.tempest.utils.Util.mc;

public final class RewoundOldSpeed extends SpeedBase {

    private final Property<Boolean> damageBoost;
    private final NumberProperty damageBoostStrength;
    private final Property<Boolean> scaffoldSlowdown;

    private boolean wasOnGround;
    private boolean knocked;
    private double knockSpeed;

    public RewoundOldSpeed(Property<Boolean> damageBoost, NumberProperty damageBoostStrength, Property<Boolean> scaffoldSlowdown) {
        this.damageBoost = damageBoost;
        this.damageBoostStrength = damageBoostStrength;
        this.scaffoldSlowdown = scaffoldSlowdown;
    }

    @EventLink
    public final Listener<MotionEvent> onMotion = this::update;

    @EventLink
    public final Listener<MovePlayerEvent> onMove = this::move;

    @EventLink
    public final Listener<PacketReceiveEvent> onReceive = this::receive;

    @Override
    protected void onEnable() {
        super.onEnable();
        moveSpeed = 0.0D;
    }

    @Override
    protected void move(MovePlayerEvent e) {
        if (!inGame()) return;
        boolean speed = mc.thePlayer.isPotionActive(Potion.moveSpeed);
        double previous = lastDist;
        if (!MovementUtils.isMoving()) return;

        if (scaffoldSlowdown.getValue() && scaffold() && mc.gameSettings.keyBindJump.isKeyDown()) {
            wasOnGround = false;
            knocked = false;
            return;
        }

        double base = baseSpeed();
        if (mc.thePlayer.onGround && !wasOnGround) {
            double boost = speed ? 2.63F : 2.2;
            moveSpeed = base * boost;
            double jump = 0.4F;
            if (mc.thePlayer.isPotionActive(Potion.jump)) {
                jump += (mc.thePlayer.getActivePotionEffect(Potion.jump).getAmplifier() + 1) * 0.101F;
            }
            e.setY(mc.thePlayer.motionY = jump);
            wasOnGround = true;
        } else if (wasOnGround) {
            wasOnGround = false;
            double drop = speed ? 0.57F : 0.64F;
            moveSpeed = previous - drop * (previous - base);
        } else {
            moveSpeed = previous - previous / 159.9;
        }

        if (knocked) {
            if (damageBoost.getValue()) {
                moveSpeed = Math.max(moveSpeed, knockSpeed * damageBoostStrength.getValue().floatValue());
            }
            knocked = false;
        }

        moveSpeed = Math.max(moveSpeed, base);
        MovementUtils.setSpeed(e, moveSpeed);
    }

    @Override
    protected void receive(PacketReceiveEvent e) {
        super.receive(e);
        if (e.getPacket() instanceof S27PacketExplosion explosion) {
            float x = explosion.func_149149_c();
            float z = explosion.func_149147_e();
            knocked = x != 0.0F || explosion.func_149144_d() != 0.0F || z != 0.0F;
            knockSpeed = Math.hypot(x, z);
        } else if (e.getPacket() instanceof S12PacketEntityVelocity velocity) {
            if (mc.thePlayer == null || velocity.getEntityID() != mc.thePlayer.getEntityId()) return;
            double x = velocity.getMotionX() / 8000.0;
            double z = velocity.getMotionZ() / 8000.0;
            knocked = x != 0.0 || z != 0.0 || velocity.getMotionY() != 0;
            knockSpeed = Math.hypot(x, z);
        }
    }
}
