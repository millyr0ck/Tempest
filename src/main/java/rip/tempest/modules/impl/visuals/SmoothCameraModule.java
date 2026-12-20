package rip.tempest.modules.impl.visuals;

import net.minecraft.entity.Entity;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import rip.tempest.Tempest;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.modules.impl.combat.AuraModule;
import rip.tempest.processes.RotationProcess;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Smooth Camera", category = ModuleCategory.VISUALS, description = "Smooth floating camera in F5")
public final class SmoothCameraModule extends Module {
    private final NumberProperty distance = new NumberProperty("Distance", 4, 1, 12, 0.5);
    private final NumberProperty height = new NumberProperty("Height", 1.5, 0, 6, 0.25);
    private final NumberProperty followSpeed = new NumberProperty("Follow Speed", 6, 1, 20, 0.5);
    private final NumberProperty turnSpeed = new NumberProperty("Turn Speed", 4, 1, 20, 0.5);
    private final NumberProperty fov = new NumberProperty("FOV", 110, 30, 150, 1);
    private final Property<Boolean> throughWalls = new Property<>("Through Walls", true);
    private final Property<Boolean> lockView = new Property<>("Lock View", true);

    private static SmoothCameraModule instance;
    private static boolean live;
    private static double pivotX, pivotY, pivotZ, cameraX, cameraY, cameraZ;
    private static float orbit, yaw, pitch;
    private static long lastUpdate;

    public SmoothCameraModule() {
        instance = this;
    }

    public static boolean active() {
        boolean on = instance != null && instance.isEnabled() && mc.theWorld != null && mc.getRenderViewEntity() != null
                && mc.gameSettings.thirdPersonView == 1 && !mc.gameSettings.debugCamEnable
                && !Tempest.INSTANCE.getModuleManager().getModule(FreecamModule.class).isEnabled();
        if (!on) live = false;
        return on;
    }

    public static boolean lockHead() {
        if (!active() || !instance.lockView.getValue()) return false;
        return !RotationProcess.isActive() && AuraModule.target() == null;
    }

    public static float fov(float normal) {
        return active() ? instance.fov.getValue().floatValue() : normal;
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }

    public static double cameraX() {
        return cameraX;
    }

    public static double cameraY() {
        return cameraY;
    }

    public static double cameraZ() {
        return cameraZ;
    }

    public static void place(Entity entity, double eyeX, double eyeY, double eyeZ, float partialTicks) {
        float viewYaw = entity.prevRotationYaw + (entity.rotationYaw - entity.prevRotationYaw) * partialTicks;
        long now = System.nanoTime();
        if (!live) {
            pivotX = eyeX;
            pivotY = eyeY;
            pivotZ = eyeZ;
            orbit = viewYaw;
            lastUpdate = now;
            live = true;
        }

        double seconds = (now - lastUpdate) / 1.0E9;
        if (seconds > 0.002) {
            seconds = Math.min(seconds, 0.1);
            lastUpdate = now;
            double follow = 1.0 - Math.exp(-seconds * instance.followSpeed.getValue());
            pivotX += (eyeX - pivotX) * follow;
            pivotY += (eyeY - pivotY) * follow;
            pivotZ += (eyeZ - pivotZ) * follow;
            double turn = 1.0 - Math.exp(-seconds * instance.turnSpeed.getValue());
            orbit += (float) (MathHelper.wrapAngleTo180_float(viewYaw - orbit) * turn);
        }

        double back = instance.distance.getValue(), up = instance.height.getValue();
        double radians = Math.toRadians(orbit);
        double offsetX = Math.sin(radians) * back, offsetY = up, offsetZ = -Math.cos(radians) * back;

        if (!instance.throughWalls.getValue()) {
            double length = Math.sqrt(offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ);
            double room = clearance(offsetX, offsetY, offsetZ, length);
            if (room < length) {
                double scale = room / length;
                offsetX *= scale;
                offsetY *= scale;
                offsetZ *= scale;
            }
        }

        cameraX = pivotX + offsetX;
        cameraY = pivotY + offsetY;
        cameraZ = pivotZ + offsetZ;
        double flat = Math.sqrt(offsetX * offsetX + offsetZ * offsetZ);
        yaw = (float) Math.toDegrees(Math.atan2(offsetX, -offsetZ));
        pitch = (float) Math.toDegrees(Math.atan2(offsetY, flat));
    }

    private static double clearance(double dx, double dy, double dz, double length) {
        double room = length;
        for (int corner = 0; corner < 8; corner++) {
            double cx = ((corner & 1) * 2 - 1) * 0.1, cy = ((corner >> 1 & 1) * 2 - 1) * 0.1, cz = ((corner >> 2 & 1) * 2 - 1) * 0.1;
            Vec3 from = new Vec3(pivotX + cx, pivotY + cy, pivotZ + cz);
            MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(from, from.addVector(dx, dy, dz));
            if (hit != null && hit.hitVec != null) room = Math.min(room, hit.hitVec.distanceTo(from) - 0.05);
        }
        return Math.max(0.0, room);
    }

    @Override
    public void onDisable() {
        live = false;
        super.onDisable();
    }
}
