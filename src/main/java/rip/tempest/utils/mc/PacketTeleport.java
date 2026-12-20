package rip.tempest.utils.mc;

import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;

import java.util.ArrayList;
import java.util.List;

import static rip.tempest.utils.Util.mc;

public final class PacketTeleport {
    private static int lastPackets;

    private PacketTeleport() {
    }

    public static boolean to(double x, double y, double z, double step, int maxSteps) {
        return to(x, y, z, step, maxSteps, false);
    }

    public static boolean to(double x, double y, double z, double step, int maxSteps, boolean onGround) {
        if (mc.thePlayer == null || mc.theWorld == null) return false;
        Vec3 start = mc.thePlayer.getPositionVector();
        Vec3 end = new Vec3(x, y, z);

        List<Vec3> corners = route(start, end);
        List<Vec3> points = new ArrayList<>();
        Vec3 from = start;
        for (Vec3 corner : corners) {
            double length = from.distanceTo(corner);
            int pieces = Math.max(1, (int) Math.ceil(length / step));
            for (int i = 1; i <= pieces; i++) {
                double t = i / (double) pieces;
                points.add(new Vec3(from.xCoord + (corner.xCoord - from.xCoord) * t,
                        from.yCoord + (corner.yCoord - from.yCoord) * t,
                        from.zCoord + (corner.zCoord - from.zCoord) * t));
            }
            from = corner;
        }
        if (points.size() > maxSteps) return false;
        lastPackets = points.size();

        for (Vec3 p : points) {
            PacketUtils.sendPacketNoEvent(new C03PacketPlayer.C04PacketPlayerPosition(p.xCoord, p.yCoord, p.zCoord, onGround));
        }
        mc.thePlayer.setPosition(x, y, z);
        mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0;
        mc.thePlayer.fallDistance = 0;
        return true;
    }

    public static int getLastPackets() {
        return lastPackets;
    }

    private static List<Vec3> route(Vec3 start, Vec3 end) {
        List<Vec3> corners = new ArrayList<>();
        if (clear(start, end)) {
            corners.add(end);
            return corners;
        }
        double cruise = Math.max(start.yCoord, end.yCoord) + 2;
        double ceiling = Math.min(255, cruise + 40);
        while (cruise < ceiling && !(clear(new Vec3(start.xCoord, cruise, start.zCoord), new Vec3(end.xCoord, cruise, end.zCoord))
                && clear(start, new Vec3(start.xCoord, cruise, start.zCoord)))) {
            cruise += 2;
        }
        corners.add(new Vec3(start.xCoord, cruise, start.zCoord));
        corners.add(new Vec3(end.xCoord, cruise, end.zCoord));
        corners.add(end);
        return corners;
    }

    private static boolean clear(Vec3 a, Vec3 b) {
        double width = 0.3, height = 1.8;
        for (double oy : new double[]{0.05, height / 2, height - 0.05}) {
            for (double[] o : new double[][]{{-width, -width}, {width, width}, {-width, width}, {width, -width}}) {
                Vec3 from = a.addVector(o[0], oy, o[1]), to = b.addVector(o[0], oy, o[1]);
                if (mc.theWorld.rayTraceBlocks(from, to, false, true, false) != null) return false;
            }
        }
        return true;
    }

    public static double groundAt(double x, double fromY, double z) {
        BlockPos pos = new BlockPos(x, Math.min(255, fromY + 3), z);
        for (int i = 0; i < 64 && pos.getY() > 0; i++, pos = pos.down()) {
            if (!mc.theWorld.isAirBlock(pos)) {
                AxisAlignedBB box = mc.theWorld.getBlockState(pos).getBlock().getCollisionBoundingBox(mc.theWorld, pos, mc.theWorld.getBlockState(pos));
                if (box != null) return box.maxY;
            }
        }
        return fromY;
    }
}
