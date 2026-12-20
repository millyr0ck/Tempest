package rip.tempest.modules.impl.client.disabler;

import rip.tempest.Tempest;
import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.packet.PacketSendEvent;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.events.impl.player.MovePlayerEvent;
import rip.tempest.api.events.impl.render.Render2DEvent;
import rip.tempest.api.font.CustomFontRenderer;
import rip.tempest.api.notifications.NotificationManager;
import rip.tempest.api.notifications.NotificationType;
import rip.tempest.modules.SubMode;
import rip.tempest.processes.ColorProcess;
import rip.tempest.processes.FontProcess;
import rip.tempest.utils.client.Timer;
import rip.tempest.utils.mc.MovementUtils;
import rip.tempest.utils.mc.PacketUtils;
import rip.tempest.utils.render.RenderUtils;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.stats.StatList;

import java.awt.*;
import java.util.Locale;
import java.util.function.LongSupplier;

import static rip.tempest.utils.Util.mc;

public final class HoverDisabler extends SubMode {
    private static final long FREE_MS = 5000L;

    private static final long HOLD_MS = 5000L;
    private static final long URGENT_MS = 1500L;
    private static final float POP_MS = 200f;
    private static final float BAR_W = 92f, BAR_H = 2f;
    private static final int SEGMENTS = 8;
    private static final String[] WAIT_SPINNER = {"|", "/", "-", "\\"};
    private static final Color URGENT = new Color(235, 70, 70);
    private static final int GREY = new Color(205, 205, 205).getRGB(),
            BAR_BORDER = new Color(0, 0, 0, 170).getRGB(), BAR_TRACK = new Color(0, 0, 0, 110).getRGB();

    public static volatile boolean freePhase = false;

    private Runnable turnOff;
    private LongSupplier freeMs;
    private boolean notify;
    private long minHoldMs;

    private final Timer timer = new Timer();
    private volatile boolean hovering, free;
    private volatile int pullbacks;
    private boolean running;
    private volatile boolean spoiled;
    private volatile long heldMs;
    private long shownAt;
    private boolean lastFreeRender;

    public HoverDisabler(Runnable turnOff) {
        this(turnOff, () -> FREE_MS, 0L, true);
    }

    public HoverDisabler(Runnable turnOff, LongSupplier freeMs, long minHoldMs, boolean notify) {
        this.turnOff = turnOff;
        this.freeMs = freeMs;
        this.minHoldMs = minHoldMs;
        this.notify = notify;
    }

    public void begin() {
        if (running) end();
        running = true;
        onEnable();
        Tempest.INSTANCE.getEventBus().subscribe(this);
    }

    public void end() {
        if (!running) return;
        running = false;
        Tempest.INSTANCE.getEventBus().unsubscribe(this);
        onDisable();
    }

    public boolean isRunning() {
        return running;
    }

    public boolean openFor(long ms) {
        return free && timer.hasTimeElapsed(ms);
    }

    public boolean heldFor(long ms) {
        return hovering && !free && timer.hasTimeElapsed(ms);
    }

    public int getPullbacks() {
        return pullbacks;
    }

    public boolean isSpoiled() {
        return spoiled;
    }

    public long getHeldMs() {
        return heldMs;
    }

    @Override
    protected void onEnable() {
        hovering = false;
        free = false;
        spoiled = false;
        if (inGame() && MovementUtils.isOnGround()) {
            start(false);
        }
    }

    @Override
    protected void onDisable() {
        hovering = false;
        free = false;
        freePhase = false;
    }

    private void start(boolean sendPosition) {
        double x = mc.thePlayer.posX, y = mc.thePlayer.posY, z = mc.thePlayer.posZ;
        if (sendPosition) {
            PacketUtils.sendPacketNoEvent(new C03PacketPlayer.C04PacketPlayerPosition(x, y, z, true));
        }
        PacketUtils.sendPacketNoEvent(new C03PacketPlayer.C04PacketPlayerPosition(x, y + 0.16D, z, true));
        PacketUtils.sendPacketNoEvent(new C03PacketPlayer.C04PacketPlayerPosition(x, y + 0.07D, z, true));
        pullbacks = 0;
        hovering = true;
        timer.reset();
        shownAt = System.currentTimeMillis();
        lastFreeRender = false;
        if (notify) NotificationManager.post(NotificationType.INFO, "Disabler: Hover", "Wait for 5 seconds.", 5);
        mc.thePlayer.isAirBorne = true;
        mc.thePlayer.triggerAchievement(StatList.jumpStat);
    }

    @EventLink
    public final Listener<MovePlayerEvent> onMove = e -> {
        if (hovering && !free) {
            e.setX(0.0D);
            e.setY(0.0D);
            e.setZ(0.0D);
        }
    };

    @EventLink
    public final Listener<MotionEvent> onMotion = e -> {
        if (!e.isPre() || !inGame()) return;

        if (free) {
            if (timer.hasTimeElapsed(freeMs.getAsLong())) turnOff.run();
        } else if (spoiled) {
            return;
        } else if (!hovering) {
            if (MovementUtils.isOnGround()) start(true);
        } else {
            mc.thePlayer.motionX = 0.0D;
            mc.thePlayer.motionY = 0.0D;
            mc.thePlayer.motionZ = 0.0D;
            mc.thePlayer.jumpMovementFactor = 0.0F;
            mc.thePlayer.noClip = true;
            mc.thePlayer.onGround = false;
        }
    };

    @EventLink
    public final Listener<PacketSendEvent> onSend = e -> {
        if (hovering && !free && e.getPacket() instanceof C03PacketPlayer) {
            e.setCancelled();
        }
    };

    @EventLink
    public final Listener<PacketReceiveEvent> onReceive = e -> {
        if (!hovering || !(e.getPacket() instanceof S08PacketPlayerPosLook)) return;
        if (free) {
            pullbacks++;
            return;
        }
        heldMs = timer.getTime();
        if (heldMs < minHoldMs) {
            spoiled = true;
            hovering = false;
        } else {
            timer.reset();
            free = true;
            freePhase = true;
            if (notify) mc.addScheduledTask(() -> NotificationManager.post(NotificationType.INFO, "Disabler: Hover", "Do whatever you want for 5 seconds!", 5));
        }
    };

    @EventLink
    public final Listener<Render2DEvent> onRender2D = e -> {
        if (!hovering || !inGame()) return;

        boolean open = free;
        if (open != lastFreeRender) {
            lastFreeRender = open;
            shownAt = System.currentTimeMillis();
        }

        long now = System.currentTimeMillis();
        long elapsed = timer.getTime();
        long totalFreeMs = Math.max(1L, freeMs.getAsLong());
        long remaining = Math.max(0L, totalFreeMs - elapsed);

        float pop = Math.min(1f, (now - shownAt) / POP_MS);
        float scale = 1f - (1f - pop) * (1f - pop) * (1f - pop);

        CustomFontRenderer font = FontProcess.getFont("bold");
        ScaledResolution sr = new ScaledResolution(mc);
        float cx = sr.getScaledWidth() / 2f;
        float y = sr.getScaledHeight() / 2f - 30f;

        Color accent = ColorProcess.getColor();
        if (open && remaining < URGENT_MS) {
            accent = RenderUtils.interpolateColorC(accent, URGENT, 1f - (float) remaining / URGENT_MS);
        }

        GlStateManager.pushMatrix();
        GlStateManager.translate(cx, y, 0f);
        GlStateManager.scale(scale, scale, 1f);
        GlStateManager.translate(-cx, -y, 0f);

        if (!open) {
            String spinner = WAIT_SPINNER[(int) ((now / 110L) % WAIT_SPINNER.length)];
            String label = "Waiting ";
            String time = String.format(Locale.ROOT, "%.1fs", elapsed / 1000.0);
            String prefix = spinner + " " + label;

            float prefixW = font.getStringWidth(prefix);
            float totalW = prefixW + font.getStringWidth(time);
            float x = cx - totalW / 2f;

            font.drawStringWithShadow(prefix, x, y, GREY);
            font.drawStringWithShadow(time, x + prefixW, y, accent.getRGB());

            float ringY = y + font.getHeight() + 8f;
            float radius = 6f;
            float baseAngle = (now % 1200L) / 1200f * (float) (Math.PI * 2);
            for (int i = 0; i < 6; i++) {
                double angle = baseAngle + i * (Math.PI / 3.0);
                float dx = cx + (float) Math.cos(angle) * radius;
                float dy = ringY + (float) Math.sin(angle) * (radius * 0.55f);
                float alpha = 0.25f + 0.75f * ((i + 1) / 6f);
                int c = new Color(accent.getRed() / 255f, accent.getGreen() / 255f, accent.getBlue() / 255f, alpha).getRGB();
                Gui.drawRect((int) (dx - 1.2f), (int) (dy - 1.2f), (int) (dx + 1.2f), (int) (dy + 1.2f), c);
            }
        } else {
            String title = "Attempting attack";
            String time = String.format(Locale.ROOT, " %.1fs", remaining / 1000.0);
            float titleW = font.getStringWidth(title);
            float x = cx - (titleW + font.getStringWidth(time)) / 2f;

            font.drawStringWithShadow(title, x, y, accent.getRGB());
            font.drawStringWithShadow(time, x + titleW, y, GREY);

            float barX = cx - BAR_W / 2f;
            float barY = y + font.getHeight() + 4f;
            float gap = 2f;
            float segW = (BAR_W - gap * (SEGMENTS - 1)) / SEGMENTS;
            float ratio = Math.max(0f, Math.min(1f, (float) remaining / totalFreeMs));
            int activeSegments = (int) Math.ceil(ratio * SEGMENTS);
            int pulseIndex = (int) ((now / 90L) % SEGMENTS);

            Gui.drawRect((int) (barX - 1), (int) (barY - 1), (int) (barX + BAR_W + 1), (int) (barY + BAR_H + 2), BAR_BORDER);
            for (int i = 0; i < SEGMENTS; i++) {
                float sx = barX + i * (segW + gap);
                Gui.drawRect((int) sx, (int) barY, (int) (sx + segW), (int) (barY + BAR_H), BAR_TRACK);
                if (i < activeSegments) {
                    Color segColor = (i == pulseIndex) ? accent.brighter() : accent;
                    Gui.drawRect((int) sx, (int) barY, (int) (sx + segW), (int) (barY + BAR_H), segColor.getRGB());
                }
            }
        }

        GlStateManager.popMatrix();
    };
}