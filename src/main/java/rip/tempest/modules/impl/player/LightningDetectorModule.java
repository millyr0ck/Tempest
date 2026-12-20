package rip.tempest.modules.impl.player;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.network.play.server.S2CPacketSpawnGlobalEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentText;
import org.lwjgl.opengl.GL11;
import rip.tempest.api.events.impl.game.PreUpdateEvent;
import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.render.Render3DEvent;
import rip.tempest.api.notifications.NotificationManager;
import rip.tempest.api.notifications.NotificationType;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.modules.ModuleManager;
import rip.tempest.modules.impl.movement.LongJumpModule;
import rip.tempest.processes.ColorProcess;
import rip.tempest.utils.mc.PacketTeleport;
import rip.tempest.utils.render.RenderUtils;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Lightning Detector", category = ModuleCategory.PLAYER, description = "Shows where lightning strikes and can pearl long jump to it")
public final class LightningDetectorModule extends Module {
    private final ModeProperty<Mode> mode = new ModeProperty<>("Mode", Mode.Alert);
    private final Property<Boolean> chat = new Property<>("Chat Message", true);
    private final Property<Boolean> notify = new Property<>("Notification", true);
    private final Property<Boolean> marker = new Property<>("Show Marker", true);
    private final NumberProperty markerTime = new NumberProperty("Marker Time", 15, marker::getValue, 3, 60, 1);
    private final NumberProperty ignoreWithin = new NumberProperty("Ignore Within", 4, 0, 20, 1);
    private final NumberProperty maxDistance = new NumberProperty("Max Teleport Distance", 150, () -> mode.getValue() == Mode.Teleport, 10, 600, 10);
    private final NumberProperty delay = new NumberProperty("Teleport Delay", 0, () -> mode.getValue() == Mode.Teleport, 0, 3000, 50);
    private final NumberProperty packetStep = new NumberProperty("Packet Step", 8.5, () -> mode.getValue() == Mode.Teleport, 1, 9.9, 0.1);
    private final Property<Boolean> ground = new Property<>("Land On Ground", true, () -> mode.getValue() == Mode.Teleport);

    public enum Mode { Alert, Teleport }

    private final ConcurrentLinkedQueue<double[]> incoming = new ConcurrentLinkedQueue<>();
    private final List<Strike> strikes = new ArrayList<>();
    private Strike pendingTeleport;

    @EventLink
    public final Listener<PacketReceiveEvent> onPacket = event -> {
        if (event.getPacket() instanceof S2CPacketSpawnGlobalEntity packet && packet.func_149053_g() == 1) {
            incoming.add(new double[]{packet.func_149051_d() / 32.0, packet.func_149050_e() / 32.0, packet.func_149049_f() / 32.0});
        }
    };

    @EventLink
    public final Listener<PreUpdateEvent> onPreUpdate = event -> {
        setSuffix(mode.getValue().name());
        if (mc.thePlayer == null || mc.theWorld == null) return;

        double[] at;
        while ((at = incoming.poll()) != null) handle(new Strike(at[0], at[1], at[2]));

        long now = System.currentTimeMillis();
        strikes.removeIf(s -> now - s.time > markerTime.getValue() * 1000);

        if (pendingTeleport != null && now - pendingTeleport.time >= delay.getValue()) {
            Strike target = pendingTeleport;
            pendingTeleport = null;
            teleport(target);
        }
    };

    private void handle(Strike strike) {
        double distance = mc.thePlayer.getDistance(strike.x, strike.y, strike.z);
        if (distance < ignoreWithin.getValue()) return;
        strikes.add(strike);

        String where = (int) strike.x + ", " + (int) strike.y + ", " + (int) strike.z;
        String direction = compass(strike.x - mc.thePlayer.posX, strike.z - mc.thePlayer.posZ);
        if (chat.getValue()) {
            mc.thePlayer.addChatMessage(new ChatComponentText("§8[§eLightning§8] §7" + where
                    + " §8- §6" + (int) distance + "m " + direction));
        }
        if (notify.getValue()) {
            NotificationManager.post(NotificationType.INFO, "Lightning", where + " (" + (int) distance + "m " + direction + ")");
        }
        if (mode.getValue() == Mode.Teleport) {
            if (distance <= maxDistance.getValue()) pendingTeleport = strike;
            else NotificationManager.post(NotificationType.WARNING, "Lightning", "Too far to teleport (" + (int) distance + "m)");
        }
    }

    private void teleport(Strike strike) {
        if (!LongJumpModule.hasPearl()) {
            NotificationManager.post(NotificationType.WARNING, "Lightning", "No pearls detected");
            return;
        }
        double y = ground.getValue() ? PacketTeleport.groundAt(strike.x, strike.y, strike.z) : strike.y;
        if (!ModuleManager.getInstance(LongJumpModule.class).pearlTo(strike.x, y, strike.z, packetStep.getValue())) {
            NotificationManager.post(NotificationType.WARNING, "Lightning", "Long Jump is already running");
        }
    }

    @EventLink
    public final Listener<Render3DEvent> onRender3D = event -> {
        if (!marker.getValue() || strikes.isEmpty()) return;
        RenderManager rm = mc.getRenderManager();
        Color c = ColorProcess.getColor();
        long now = System.currentTimeMillis();

        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.disableCull();
        GlStateManager.depthMask(false);
        GL11.glLineWidth(1.5F);
        for (Strike s : strikes) {
            float life = 1 - (now - s.time) / (float) (markerTime.getValue() * 1000);
            double x = s.x - rm.getRenderPosX(), y = s.y - rm.getRenderPosY(), z = s.z - rm.getRenderPosZ();
            AxisAlignedBB beam = new AxisAlignedBB(x - 0.12, y, z - 0.12, x + 0.12, y + 60, z + 0.12);
            AxisAlignedBB base = new AxisAlignedBB(x - 0.5, y, z - 0.5, x + 0.5, y + 0.05, z + 0.5);
            GlStateManager.color(c.getRed() / 255F, c.getGreen() / 255F, c.getBlue() / 255F, 0.35F * life);
            RenderUtils.drawBoundingBox(beam);
            RenderUtils.drawBoundingBox(base);
            GlStateManager.color(c.getRed() / 255F, c.getGreen() / 255F, c.getBlue() / 255F, 0.9F * life);
            RenderUtils.drawOutlinedBoundingBox(base);
        }
        GL11.glLineWidth(1F);
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableDepth();
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.popMatrix();
    };

    @Override
    public void onDisable() {
        strikes.clear();
        incoming.clear();
        pendingTeleport = null;
        super.onDisable();
    }

    private static String compass(double dx, double dz) {
        if (dx == 0 && dz == 0) return "";
        double angle = (Math.toDegrees(Math.atan2(dz, dx)) + 360) % 360;
        String[] names = {"E", "SE", "S", "SW", "W", "NW", "N", "NE"};
        return names[(int) Math.round(angle / 45) % 8];
    }

    private static final class Strike {
        final double x, y, z;
        final long time = System.currentTimeMillis();

        Strike(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }
}
