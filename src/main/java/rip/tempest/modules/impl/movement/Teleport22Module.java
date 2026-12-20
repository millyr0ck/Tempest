package rip.tempest.modules.impl.movement;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.world.World;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;
import rip.tempest.Tempest;
import rip.tempest.api.events.impl.game.PreUpdateEvent;
import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.packet.PacketSendEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.modules.impl.client.AntiBotModule;
import rip.tempest.modules.impl.client.MCFModule;
import rip.tempest.modules.impl.client.disabler.HoverDisabler;
import rip.tempest.utils.client.Logger;
import rip.tempest.utils.client.Timer;
import rip.tempest.utils.mc.MovementUtils;
import rip.tempest.utils.mc.PacketTeleport;
import rip.tempest.utils.mc.PacketUtils;
import rip.tempest.utils.mc.RotationUtils;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Teleport22", category = ModuleCategory.MOVEMENT, description = "Keeps teleporting you to the nearest player")
public final class Teleport22Module extends Module {
    private static final long HOLD_TIMEOUT_MS = 6000L;
    private static final long MIN_HOLD_MS = 3500L;
    private static final long REST_MS = 500L;
    private static final long SETTLE_MS = 100L;
    private static final int CLOSED_AFTER_REJECTED = 3;
    private static final long EXTEND_MS = 1000L, LONGEST_WINDOW_MS = 30000L;

    private final NumberProperty interval = new NumberProperty("Interval", 100, 50, 2000, 50);
    private final NumberProperty range = new NumberProperty("Range", 50, 5, 100, 5);
    private final NumberProperty distance = new NumberProperty("Distance", 2, 0, 5, 0.1);
    private final NumberProperty height = new NumberProperty("Height", 1.5, 0, 5, 0.1);
    private final ModeProperty<Side> side = new ModeProperty<>("Side", Side.Yours);
    private final ModeProperty<Look> look = new ModeProperty<>("Look", Look.AtTarget);
    private final Property<Boolean> onGround = new Property<>("On Ground", true);
    private final Property<Boolean> teams = new Property<>("Teams", true);
    private final Property<Boolean> invisible = new Property<>("Invisible", false);
    private final NumberProperty packetStep = new NumberProperty("Packet Step", 8.5, 1, 9.9, 0.1);
    private final Property<Boolean> hoverFirst = new Property<>("Hover First", true);
    private final NumberProperty window = new NumberProperty("Window", 5, () -> hoverFirst.getValue(), 1, 30, 0.5);
    private final Property<Boolean> extend = new Property<>("Extend While Working", true, () -> hoverFirst.getValue());
    private final Property<Boolean> stopWhenRejected = new Property<>("Stop When Rejected", true, () -> hoverFirst.getValue());
    private final Property<Boolean> repeat = new Property<>("Repeat", true, () -> hoverFirst.getValue());
    private final Property<Boolean> debug = new Property<>("Debug", false);

    private final Timer timer = new Timer();
    private final HoverDisabler hover = new HoverDisabler(() -> this.windowOver = true, () -> (long) (window.getValue() * 1000) + extraMs(), MIN_HOLD_MS, false);
    private boolean windowOver;
    private World hoverWorld;
    private volatile long pulledBackAt;
    private long restingSince;
    private long extraMs;
    private long openedAt, jumpedAt;
    private boolean jumpPending;
    private int pullbacksAtJump, rejectedInRow;

    private boolean windowReported;
    private long lastLandedAt;
    private String jumpDetails;
    private int jumps, rejected, noTarget, noRoute, hitsLanded, lastHurtTime;
    private volatile int hitsSent;
    private volatile Entity lastHit;
    private Entity watched;

    private enum Side { Yours, Behind }

    private enum Look {
        AtTarget("At Target"), CopyTarget("Copy Target"), Off("Off");

        private final String label;

        Look(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    @Override
    public void onEnable() {
        timer.reset();
        windowOver = false;
        restingSince = 0;
        pulledBackAt = 0;
        super.onEnable();
    }

    @Override
    public void onDisable() {
        if (windowReported && hover.openFor(0)) reportWindow("turned off");
        hover.end();
        setSuffix(null);
        super.onDisable();
    }

    @EventLink
    public final Listener<PreUpdateEvent> onPreUpdate = event -> {
        if (mc.thePlayer == null || mc.theWorld == null || !mc.thePlayer.isEntityAlive()) return;
        if (!windowOpen()) return;
        countLandedHits();
        extendWindow();
        if (!timer.hasTimeElapsed(interval.getValue().longValue())) return;
        settleJump();

        List<EntityPlayer> targets = targets();
        if (targets.isEmpty()) {
            setSuffix(null);
            noTarget++;
            return;
        }
        timer.reset();
        for (EntityPlayer target : targets) {
            if (!jumpTo(target)) continue;
            setSuffix(target.getName());
            jumps++;
            return;
        }
        setSuffix("Blocked");
        noRoute++;
    };

    private boolean jumpTo(EntityPlayer target) {
        Vec3 spot = spotNextTo(target);
        if (spot == null) return false;
        double length = mc.thePlayer.getPositionVector().distanceTo(spot);
        int maxPackets = (int) Math.ceil((range.getValue() + 100) / packetStep.getValue()) + 8;
        if (!PacketTeleport.to(spot.xCoord, spot.yCoord, spot.zCoord, packetStep.getValue(), maxPackets, onGround.getValue())) return false;
        turn(target);
        jumpPending = true;
        jumpedAt = System.currentTimeMillis();
        pullbacksAtJump = hover.getPullbacks();
        jumpDetails = String.format(Locale.ROOT, "%s, %.1f blocks, %d packets", target.getName(), length, PacketTeleport.getLastPackets());
        return true;
    }

    @EventLink
    public final Listener<PacketReceiveEvent> onReceive = event -> {
        if (event.getPacket() instanceof S08PacketPlayerPosLook) pulledBackAt = System.currentTimeMillis();
    };

    @EventLink
    public final Listener<PacketSendEvent> onSend = event -> {
        if (event.getPacket() instanceof C02PacketUseEntity use && use.getAction() == C02PacketUseEntity.Action.ATTACK && mc.theWorld != null) {
            hitsSent++;
            lastHit = use.getEntityFromWorld(mc.theWorld);
        }
    };

    private boolean windowOpen() {
        if (!hoverFirst.getValue()) {
            hover.end();
            return true;
        }
        long now = System.currentTimeMillis();
        if (hover.isRunning()) {
            boolean shut = stopWhenRejected.getValue() && hover.openFor(0) && rejectedInRow >= CLOSED_AFTER_REJECTED;
            if (windowOver || shut) {
                reportWindow(shut ? "jumps rejected" : "time is up");
                stopHover(now);
                if (!repeat.getValue()) setEnabled(false);
                return false;
            }
            if (hover.isSpoiled()) {
                log("Early pullback after " + seconds(hover.getHeldMs()) + ", starting the hover again");
                stopHover(now);
            } else if (hover.heldFor(HOLD_TIMEOUT_MS)) {
                log("No pullback after " + seconds(HOLD_TIMEOUT_MS) + ", starting the hover again");
                stopHover(now);
            } else if (hoverWorld != mc.theWorld) {
                log("World changed, starting the hover again");
                stopHover(now);
            }
        }
        if (!hover.isRunning()) {
            if (!MovementUtils.isOnGround()) restingSince = now;
            if (now - Math.max(restingSince, pulledBackAt) < REST_MS) {
                setSuffix("Landing");
                return false;
            }
            hoverWorld = mc.theWorld;
            windowReported = false;
            extraMs = 0;
            rejectedInRow = 0;
            jumpPending = false;
            hover.begin();
        }
        if (hover.openFor(SETTLE_MS)) {
            if (!windowReported) windowOpened(now);
            return true;
        }
        setSuffix("Hover");
        return false;
    }

    private void stopHover(long now) {
        hover.end();
        windowOver = false;
        restingSince = now;
    }

    private void windowOpened(long now) {
        windowReported = true;
        openedAt = now;
        lastLandedAt = 0;
        jumps = rejected = noTarget = noRoute = hitsLanded = hitsSent = 0;
        log("Pulled back after " + seconds(hover.getHeldMs()) + ", window open");
    }

    private long extraMs() {
        return extraMs;
    }

    private boolean pulledBackSinceJump() {
        return hover.getPullbacks() > pullbacksAtJump;
    }

    private void settleJump() {
        if (!jumpPending || !hover.isRunning()) return;
        jumpPending = false;
        boolean bad = pulledBackSinceJump();
        rejectedInRow = bad ? rejectedInRow + 1 : 0;
        if (bad) rejected++;
        logToFile("    " + (bad ? "rejected: " : "accepted: ") + jumpDetails + ", at " + seconds(jumpedAt - openedAt));
    }

    private void extendWindow() {
        if (!extend.getValue() || !hover.isRunning() || jumps == 0 || rejectedInRow > 0) return;
        long now = System.currentTimeMillis();
        if (now - jumpedAt > EXTEND_MS || (jumpPending && pulledBackSinceJump())) return;
        long open = Math.min(now - openedAt + EXTEND_MS, LONGEST_WINDOW_MS);
        extraMs = Math.max(extraMs, open - (long) (window.getValue() * 1000));
    }

    private void reportWindow(String why) {
        settleJump();
        log("Window closed after " + seconds(System.currentTimeMillis() - openedAt) + " (" + why + "): " + jumps + " jumps, "
                + rejected + " rejected, " + hitsSent + " hits sent, " + hitsLanded + " landed"
                + (lastLandedAt == 0 ? "" : ", last one at " + seconds(lastLandedAt - openedAt))
                + (noRoute == 0 ? "" : ", " + noRoute + " times blocked") + (noTarget == 0 ? "" : ", " + noTarget + " ticks without a target"));
    }

    private void countLandedHits() {
        Entity hit = lastHit;
        int hurtTime = hit instanceof EntityLivingBase living ? living.hurtTime : 0;
        if (hit == watched && hurtTime > lastHurtTime) {
            hitsLanded++;
            lastLandedAt = System.currentTimeMillis();
        }
        watched = hit;
        lastHurtTime = hurtTime;
    }

    private void log(String message) {
        if (!debug.getValue()) return;
        Logger.chatPrint("Teleport22: " + message);
        logToFile(message);
    }

    private void logToFile(String message) {
        if (!debug.getValue()) return;
        File file = new File(mc.mcDataDir, Tempest.NAME + "/teleport22-log.txt");
        try (FileWriter writer = new FileWriter(file, true)) {
            writer.write(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()) + "  " + message + System.lineSeparator());
        } catch (IOException ignored) {
        }
    }

    private static String seconds(long ms) {
        return String.format(Locale.ROOT, "%.1fs", ms / 1000.0);
    }

    private void turn(EntityPlayer target) {
        float yaw, pitch;
        switch (look.getValue()) {
            case AtTarget -> {
                float[] angles = RotationUtils.getRotationsTo(mc.thePlayer.getPositionEyes(1F), target.getPositionEyes(1F));
                yaw = angles[0];
                pitch = angles[1];
            }
            case CopyTarget -> {
                yaw = target.rotationYaw;
                pitch = target.rotationPitch;
            }
            default -> {
                return;
            }
        }
        mc.thePlayer.rotationYaw = yaw;
        mc.thePlayer.rotationPitch = pitch;
        PacketUtils.sendPacketNoEvent(new C03PacketPlayer.C05PacketPlayerLook(yaw, pitch, onGround.getValue()));
    }

    private List<EntityPlayer> targets() {
        List<EntityPlayer> found = new ArrayList<>();
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (mc.thePlayer.getDistanceToEntity(player) <= range.getValue() && isValid(player)) found.add(player);
        }
        found.sort(Comparator.comparingDouble(player -> mc.thePlayer.getDistanceToEntity(player)));
        return found;
    }

    private boolean isValid(EntityPlayer player) {
        if (player == mc.thePlayer || !player.isEntityAlive()) return false;
        if (AntiBotModule.botList.contains(player) || MCFModule.isExcluded(player)) return false;
        if (teams.getValue() && player.isOnSameTeam(mc.thePlayer)) return false;
        return invisible.getValue() || !player.isInvisible();
    }

    private Vec3 spotNextTo(EntityPlayer target) {
        double awayX = mc.thePlayer.posX - target.posX, awayZ = mc.thePlayer.posZ - target.posZ;
        boolean yours = side.getValue() == Side.Yours && awayX * awayX + awayZ * awayZ > 0.01;
        double start = yours ? Math.atan2(-awayX, awayZ) : Math.toRadians(target.rotationYaw + 180);
        for (int turn : new int[]{0, 45, -45, 90, -90, 135, -135, 180}) {
            double angle = start + Math.toRadians(turn);
            double x = target.posX - Math.sin(angle) * distance.getValue();
            double z = target.posZ + Math.cos(angle) * distance.getValue();
            if (fits(x, target.posY + height.getValue(), z)) return new Vec3(x, target.posY + height.getValue(), z);
            if (fits(x, target.posY, z)) return new Vec3(x, target.posY, z);
        }
        return null;
    }

    private static boolean fits(double x, double y, double z) {
        return mc.theWorld.getCollidingBoundingBoxes(mc.thePlayer, new AxisAlignedBB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3)).isEmpty();
    }
}
