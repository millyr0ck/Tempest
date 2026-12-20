package rip.tempest.modules.impl.movement.longjump;

import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.packet.PacketSendEvent;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.events.impl.player.StrafeEvent;
import rip.tempest.api.events.impl.render.Render2DEvent;
import rip.tempest.api.notifications.NotificationManager;
import rip.tempest.api.notifications.NotificationType;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.SubMode;
import rip.tempest.processes.ColorProcess;
import rip.tempest.utils.mc.MovementUtils;
import rip.tempest.utils.mc.PacketUtils;
import rip.tempest.utils.mc.PlayerUtils;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.client.C13PacketPlayerAbilities;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S12PacketEntityVelocity;
import net.minecraft.network.play.server.S27PacketExplosion;
import net.minecraft.potion.Potion;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;

import java.awt.Color;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import static rip.tempest.utils.Util.mc;

public final class RewoundLongJump extends SubMode {
    private Module module;
    private Property<Boolean> toggleOnLand, fastFly, progress, bowMode, c13, choke;
    private NumberProperty boost, bowSpeed, velBoost, chokeTicks, startTimer;

    private final Queue<Packet<?>> packetList = new ConcurrentLinkedQueue<>();

    private double speed = 0.27999999999999997;
    private double distance;
    private double lastPosX, lastPosZ, sentX, sentY, sentZ;
    private boolean hasLastPos;
    private volatile double velocityBoost;
    private volatile boolean stop;
    private boolean onGroundLastTick, wasOnGround;
    private int zoom, bowTicks, blinkTicks, delay, bruhTick;
    private long boostStart, waitTimer;

    public RewoundLongJump(Module module, Property<Boolean> toggleOnLand, NumberProperty boost, Property<Boolean> fastFly,
                           Property<Boolean> progress, Property<Boolean> bowMode, NumberProperty bowSpeed, Property<Boolean> c13,
                           Property<Boolean> choke, NumberProperty velBoost, NumberProperty chokeTicks, NumberProperty startTimer) {
        this.module = module;
        this.toggleOnLand = toggleOnLand;
        this.boost = boost;
        this.fastFly = fastFly;
        this.progress = progress;
        this.bowMode = bowMode;
        this.bowSpeed = bowSpeed;
        this.c13 = c13;
        this.choke = choke;
        this.velBoost = velBoost;
        this.chokeTicks = chokeTicks;
        this.startTimer = startTimer;
    }

    @Override
    protected void onEnable() {
        stop = false;
        EntityPlayerSP p = mc.thePlayer;
        if (p == null) return;
        velocityBoost = 0;
        distance = 0;
        bruhTick = 0;
        packetList.clear();
        bowTicks = 0;
        sentX = p.posX;
        sentY = p.posY;
        sentZ = p.posZ;

        long cooldown = bowMode.getValue() ? 1000L : 1500L;
        long sinceLast = System.currentTimeMillis() - waitTimer;
        if (sinceLast < cooldown) {
            quit("Please wait " + String.format("%.1f", (cooldown - sinceLast) / 1000.0) + " s before enabling.");
            return;
        }

        delay = 1;
        mc.timer.timerSpeed = 1.0F;
        speed = defaultSpeed();
        onGroundLastTick = false;
        wasOnGround = false;
        hasLastPos = false;

        if (fastFly.getValue()) {
            if (!p.onGround && !p.isCollidedVertically) {
                quit("Disabled to prevent in air flag.");
                return;
            }
            if (bowMode.getValue()) {
                if (!checkBowItems()) return;
                bowTicks = 20;
            } else {
                PlayerUtils.damagePlayer();
            }

            zoom = 40;
            blinkTicks = chokeTicks.getValue().intValue();
            delay = 8;
            boostStart = System.currentTimeMillis();
            p.motionX = 0;
            p.motionZ = 0;
        }
        sendC13();
        waitTimer = System.currentTimeMillis();
    }

    @Override
    protected void onDisable() {
        EntityPlayerSP p = mc.thePlayer;
        velocityBoost = 0;
        bowTicks = 0;
        bruhTick = 0;
        mc.timer.timerSpeed = 1.0F;
        if (p == null) {
            packetList.clear();
            return;
        }
        if (System.currentTimeMillis() - waitTimer >= 2500L) waitTimer = System.currentTimeMillis();
        if (p.onGround && !p.isCollidedVertically) p.onGround = false;
        flushPackets();
    }

    private void quit(String text) {
        NotificationManager.post(NotificationType.WARNING, "Long Jump", text);
        stop = true;
    }

    @EventLink
    public final Listener<StrafeEvent> onStrafe = event -> {
        EntityPlayerSP p = mc.thePlayer;
        if (stop || p == null || mc.theWorld == null) return;
        if (move(p)) event.setCancelled();
        checkLanding(p);
    };

    private boolean move(EntityPlayerSP p) {
        distance = hasLastPos ? Math.hypot(p.posX - lastPosX, p.posZ - lastPosZ) : 0.0;
        lastPosX = p.posX;
        lastPosZ = p.posZ;
        hasLastPos = true;

        if (bowTicks > 0) {
            p.motionX = 0;
            p.motionY = 0;
            p.motionZ = 0;
            return true;
        }

        boolean fast = fastFly.getValue();
        double boostValue = boost.getValue();
        float timerBoost = startTimer.getValue().floatValue();
        boolean hasInput = hasInput(p);

        mc.timer.timerSpeed = 5.0F + (float) (1.005325F * Math.random());
        if (hasInput) delay--;

        if (fast && delay > 5) {
            p.motionX = 0;
            p.motionZ = 0;
            boostStart = System.currentTimeMillis();
            return true;
        }

        if (!hasInput || p.isInWater() || p.isInLava()) {
            speed = defaultSpeed();
            if (fast && !p.onGround) {
                p.motionX = 0;
                p.motionY = 0;
                p.motionZ = 0;
                return true;
            }
            return false;
        }

        if (p.onGround) {
            if (onGroundLastTick) {
                speed *= 1.83949644F;
                p.motionY = 0.42F - 0.07840000152587834;
            } else {
                double baseSpeed = 0.25999999999999997;
                if (p.isPotionActive(Potion.moveSpeed)) {
                    int amplifier = p.getActivePotionEffect(Potion.moveSpeed).getAmplifier();
                    baseSpeed *= 1.0D + 0.105D * (amplifier + 1);
                }
                speed = (boostValue + 0.0000000011324D * Math.random()) * baseSpeed;
            }
        } else if (onGroundLastTick) {
            if (distance < 1.73949644) distance = 1.73949644;
            p.motionY = 0;
            p.onGround = false;
            double difference = 0.66D * (distance - defaultSpeed());
            speed = distance - (float) difference;
            if (bowMode.getValue()) speed = bowSpeed.getValue() / 20.0D;
            wasOnGround = true;
        } else {
            double c = distance - (distance - defaultSpeed()) / 50;
            if (distance - distance / 160D < c) speed = c - 0.0000125F;
            else speed = distance - distance / 160D - 0.0000125F;

            if (fast) {
                if (delay <= 4) {
                    if (zoom > 0 && System.currentTimeMillis() - boostStart < 5000L) {
                        mc.timer.timerSpeed = 1 + (timerBoost + (float) (0.005325F * Math.random()));
                        if (zoom < 10) {
                            float percent = zoom / 10;
                            if (percent > 0.5) percent = 1;
                            mc.timer.timerSpeed = 1 + ((timerBoost + (float) (0.015325F * Math.random())) * percent);
                        }
                    } else {
                        mc.timer.timerSpeed = 0.95F + (float) (0.3F * Math.random());
                    }
                    zoom--;
                }
                p.motionY = 0;
                wasOnGround = false;
            }
        }

        onGroundLastTick = p.onGround;
        speed = Math.max(speed, defaultSpeed());

        if (velocityBoost != 0) {
            speed += velocityBoost;
            velocityBoost *= 0.66;
        }

        MovementUtils.setSpeed(speed);
        return true;
    }

    private void checkLanding(EntityPlayerSP p) {
        if (!toggleOnLand.getValue() || fastFly.getValue()) return;
        if (!onGroundLastTick
                && (p.isCollidedVertically || p.motionY < 0
                && mc.theWorld.getBlockState(new BlockPos(p.posX, p.posY + p.motionY, p.posZ)).getBlock() != Blocks.air)
                && wasOnGround) {
            stop = true;
            return;
        }
        if (!wasOnGround && hasInput(p)) wasOnGround = true;
    }

    @EventLink
    public final Listener<PacketReceiveEvent> onReceive = event -> {
        if (stop || mc.thePlayer == null || !fastFly.getValue()) return;
        Packet<?> packet = event.getPacket();

        if (packet instanceof S08PacketPlayerPosLook) {
            NotificationManager.post(NotificationType.WARNING, "Long Jump", "Flagged, turning off.");
            packetList.clear();
            stop = true;
            return;
        }
        if (delay < 0 && packet instanceof S12PacketEntityVelocity v && v.getEntityID() == mc.thePlayer.getEntityId()) {
            double x = v.getMotionX() / 8000.0D, y = v.getMotionY() / 8000.0D, z = v.getMotionZ() / 8000.0D;
            if (x != 0 && y != 0 && z != 0) velocityBoost = Math.sqrt(x * x + z * z) * velBoost.getValue();
        }
        if (!bowMode.getValue() && delay < 0 && packet instanceof S27PacketExplosion e) {
            double x = e.func_149149_c(), y = e.func_149144_d(), z = e.func_149147_e();
            if (x != 0 && y != 0 && z != 0) velocityBoost = Math.sqrt(x * x + z * z) * velBoost.getValue();
        }
    };

    @EventLink
    public final Listener<PacketSendEvent> onSend = event -> {
        if (stop || mc.thePlayer == null || !(event.getPacket() instanceof C03PacketPlayer pkt)) return;
        if (bowTicks > 0) {
            remember(pkt);
            return;
        }
        EntityPlayerSP p = mc.thePlayer;
        boolean fast = fastFly.getValue();
        boolean moving = pkt instanceof C03PacketPlayer.C04PacketPlayerPosition || pkt instanceof C03PacketPlayer.C06PacketPlayerPosLook;

        double outY = pkt.getPositionY();
        boolean outGround = pkt.isOnGround();
        boolean modified = false, up = false;

        if (!p.isCollidedVertically) blinkTicks--;
        if (fast && !packetList.isEmpty() && blinkTicks == 0) {
            flushPackets();
            blinkTicks = chokeTicks.getValue().intValue();
        }

        if (fast && !p.isCollidedVertically && !p.onGround && delay < 3) {
            float min = 0.00000014F, max = 0.00000043F;
            float rnd = (float) (min + (max - min) * Math.random());
            int tickPassed = bruhTick % 5;
            float bruh = switch (tickPassed) {
                case 0, 2 -> 0.000014F + rnd;
                case 1, 3 -> 0.000024F + rnd;
                default -> 0.000017F + rnd;
            };
            up = tickPassed == 1 || tickPassed == 3;
            bruhTick++;

            if (moving) {
                double dx = p.posX - sentX, dy = pkt.getPositionY() + bruh - sentY, dz = p.posZ - sentZ;
                if (dx * dx + dy * dy + dz * dz <= 0.00090D) {
                    switch (tickPassed) {
                        case 1 -> bruh += 0.00022F;
                        case 2 -> bruh -= 0.00061F;
                        case 3 -> bruh += 0.00032F;
                        case 4 -> bruh -= 0.00032F;
                        default -> {
                        }
                    }
                }
            }
            if (c13.getValue() && bruhTick % (20 * 6) == 0) {
                sendC13();
                distance = 0;
            }
            if (moving) outY = pkt.getPositionY() + bruh;
            outGround = false;
            modified = true;
        }

        if (moving && pkt.getPositionY() % 0.015625 == 0 && delay == 6 && p.onGround) {
            event.setCancelled();
            send(new C03PacketPlayer.C04PacketPlayerPosition(pkt.getPositionX(), pkt.getPositionY() + 0.00625101F, pkt.getPositionZ(), false));
            return;
        }
        if (moving && p.motionY > 0.23) {
            outGround = true;
            outY = pkt.getPositionY() + 0.07840000152587834;
            modified = true;
        }
        if (delay < 1) {
            outGround = delay == 0 || up;
            modified = true;
        }

        C03PacketPlayer out = modified ? rebuild(pkt, outY, outGround) : pkt;

        if (fast && choke.getValue() && hasInput(p) && !p.isCollidedVertically && blinkTicks > 0) {
            packetList.add(out);
            remember(out);
            event.setCancelled();
        } else if (modified) {
            event.setCancelled();
            send(out);
        } else {
            remember(out);
        }
    };

    private void remember(C03PacketPlayer packet) {
        if (packet instanceof C03PacketPlayer.C04PacketPlayerPosition || packet instanceof C03PacketPlayer.C06PacketPlayerPosLook) {
            sentX = packet.getPositionX();
            sentY = packet.getPositionY();
            sentZ = packet.getPositionZ();
        }
    }

    private void send(Packet<?> packet) {
        if (packet instanceof C03PacketPlayer c03) remember(c03);
        PacketUtils.sendPacketNoEvent(packet);
    }

    private static C03PacketPlayer rebuild(C03PacketPlayer pkt, double y, boolean ground) {
        if (pkt instanceof C03PacketPlayer.C06PacketPlayerPosLook)
            return new C03PacketPlayer.C06PacketPlayerPosLook(pkt.getPositionX(), y, pkt.getPositionZ(), pkt.getYaw(), pkt.getPitch(), ground);
        if (pkt instanceof C03PacketPlayer.C04PacketPlayerPosition)
            return new C03PacketPlayer.C04PacketPlayerPosition(pkt.getPositionX(), y, pkt.getPositionZ(), ground);
        if (pkt instanceof C03PacketPlayer.C05PacketPlayerLook)
            return new C03PacketPlayer.C05PacketPlayerLook(pkt.getYaw(), pkt.getPitch(), ground);
        return new C03PacketPlayer(ground);
    }

    private void flushPackets() {
        Packet<?> packet;
        while ((packet = packetList.poll()) != null) PacketUtils.sendPacketNoEvent(packet);
    }

    private void sendC13() {
        if (!c13.getValue()) return;
        PlayerCapabilities pc = mc.thePlayer.capabilities;
        PlayerCapabilities spoofed = new PlayerCapabilities();
        spoofed.isCreativeMode = pc.isCreativeMode;
        spoofed.disableDamage = pc.disableDamage;
        spoofed.allowEdit = pc.allowEdit;
        spoofed.allowFlying = true;
        spoofed.isFlying = true;
        spoofed.setFlySpeed(pc.getFlySpeed() * (float) (5 * Math.random()));
        spoofed.setPlayerWalkSpeed(pc.getWalkSpeed() * (float) (5 * Math.random()));
        PacketUtils.sendPacketNoEvent(new C13PacketPlayerAbilities(spoofed));
    }

    private boolean checkBowItems() {
        EntityPlayerSP p = mc.thePlayer;
        boolean bowFound = false, arrowsFound = false;
        for (int i = 9; i < 45; i++) {
            if (!p.inventoryContainer.getSlot(i).getHasStack()) continue;
            Item item = p.inventoryContainer.getSlot(i).getStack().getItem();
            if (i >= 36 && item instanceof ItemBow) bowFound = true;
            if (item == Items.arrow) arrowsFound = true;
        }
        if (!bowFound) {
            quit("Place a bow in your hotbar.");
            return false;
        }
        if (!arrowsFound) {
            quit("You are out of arrows.");
            return false;
        }
        return true;
    }

    private void drawBow(EntityPlayerSP p) {
        for (int i = 36; i < 45; i++) {
            if (!p.inventoryContainer.getSlot(i).getHasStack()) continue;
            ItemStack is = p.inventoryContainer.getSlot(i).getStack();
            if (is.getItem() instanceof ItemBow) {
                PacketUtils.sendPacketNoEvent(new C09PacketHeldItemChange(i - 36));
                PacketUtils.sendPacketNoEvent(new C08PacketPlayerBlockPlacement(is));
                return;
            }
        }
    }

    private void releaseBow(EntityPlayerSP p) {
        PacketUtils.sendPacketNoEvent(new C07PacketPlayerDigging(C07PacketPlayerDigging.Action.RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN));
        PacketUtils.sendPacketNoEvent(new C09PacketHeldItemChange(p.inventory.currentItem));
    }

    @EventLink
    public final Listener<MotionEvent> onMotion = event -> {
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || mc.theWorld == null) return;
        if (stop) {
            if (event.isPre()) {
                stop = false;
                module.setEnabled(false);
            }
            return;
        }
        if (bowTicks <= 0) return;

        if (event.isPre()) {
            if (bowTicks > 4 && p.hurtTime != 0) {
                if (bowTicks >= 16 && bowTicks < 19) releaseBow(p);
                bowTicks = 0;
                return;
            }
            if (bowTicks == 19) drawBow(p);
            if (bowTicks == 17) event.setPitch(-89.5F);
            if (bowTicks == 16) releaseBow(p);
        } else if (bowTicks > 1 || p.hurtTime != 0) {
            bowTicks--;
        }
    };

    @EventLink
    public final Listener<Render2DEvent> onRender2D = event -> {
        if (!fastFly.getValue() || !progress.getValue() || mc.thePlayer == null) return;
        float value;
        if (bowTicks > 0) {
            value = MathHelper.clamp_float(bowTicks / 20.0F, 0.0F, 1.0F);
        } else if (choke.getValue()) {
            int length = Math.max(1, chokeTicks.getValue().intValue());
            value = MathHelper.clamp_float(1.0F - (float) blinkTicks / length, 0.0F, 1.0F);
        } else {
            return;
        }
        ScaledResolution sr = new ScaledResolution(mc);
        int width = 100, left = sr.getScaledWidth() / 2 - width / 2, top = sr.getScaledHeight() / 2 + 40;
        Gui.drawRect(left - 1, top - 1, left + width + 1, top + 5, new Color(0, 0, 0, 120).getRGB());
        Gui.drawRect(left, top, left + Math.round(width * value), top + 4, ColorProcess.getColor().getRGB());
    };

    private static boolean hasInput(EntityPlayerSP p) {
        return p.movementInput.moveForward != 0.0F || p.movementInput.moveStrafe != 0.0F;
    }

    private static double defaultSpeed() {
        double base = 0.27999999999999997;
        if (mc.thePlayer.isPotionActive(Potion.moveSpeed)) {
            int amplifier = mc.thePlayer.getActivePotionEffect(Potion.moveSpeed).getAmplifier();
            base *= 1.0D + 0.2D * (amplifier + 1);
        }
        return base;
    }
}
