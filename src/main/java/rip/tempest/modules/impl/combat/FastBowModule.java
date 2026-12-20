package rip.tempest.modules.impl.combat;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityFlying;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.EntityWither;
import net.minecraft.entity.monster.EntityBlaze;
import net.minecraft.entity.monster.EntityGolem;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.passive.EntityAmbientCreature;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntitySquid;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import org.lwjgl.opengl.GL11;
import rip.tempest.Tempest;
import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.player.ItemSlowdownEvent;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.events.impl.render.Render3DEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.modules.impl.client.AntiBotModule;
import rip.tempest.modules.impl.client.MCFModule;
import rip.tempest.processes.ColorProcess;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Fast Bow", category = ModuleCategory.COMBAT, description = "Rapid bow with aimbot and prediction for NCP 3.15.2")
public final class FastBowModule extends Module {
    private static final double ARROW_SPEED = 3.0;
    private static final int MAX_FLIGHT = 120;
    private static final float[] AIM_HEIGHTS = {0.5f, 0.78f, 0.25f, 0.92f};
    private static final int MAX_CANDIDATES = 6;
    private static final Map<Integer, Double> PEAKS = new HashMap<>();

    private final ModeProperty<Mode> mode = new ModeProperty<>("Mode", Mode.NCP);

    private final NumberProperty minMs    = new NumberProperty("Min MS", 690, () -> mode.getValue() == Mode.NCP, 670, 900, 10);
    private final NumberProperty minTicks = new NumberProperty("Min Ticks", 14, () -> mode.getValue() == Mode.NCP, 14, 20, 1);

    private final NumberProperty fov     = new NumberProperty("FOV", 90, this::aims, 10, 360, 5);
    private final NumberProperty range   = new NumberProperty("Range", 80, () -> mode.getValue() == Mode.NCP, 10, 120, 5);
    private final NumberProperty smooth  = new NumberProperty("Smooth", 3, () -> mode.getValue() == Mode.NCP, 0, 10, 1);
    private final Property<Boolean> predict = new Property<>("Predict", true, this::aims);

    private final Property<Boolean> showLine = new Property<>("Prediction Line", true, () -> mode.getValue() == Mode.NCP);
    private final Property<Boolean> showESP  = new Property<>("Target ESP", true, () -> mode.getValue() == Mode.NCP);

    private final NumberProperty delay = new NumberProperty("Delay", 1, () -> mode.getValue() == Mode.Alien, 1, 15, 1);
    private final Property<Boolean> guardian = new Property<>("Guardian", true, () -> mode.getValue() == Mode.Alien);

    private final Property<Boolean> aim = new Property<>("Aim At Entities", false, () -> mode.getValue() == Mode.Alien);
    private final Property<Boolean> players = new Property<>("Players", true, this::alienAims);
    private final Property<Boolean> mobs = new Property<>("Mobs", false, this::alienAims);
    private final Property<Boolean> animals = new Property<>("Animals", false, this::alienAims);
    private final NumberProperty aimRange = new NumberProperty("Aim Range", 50, this::alienAims, 5, 100, 5);
    private final Property<Boolean> autoFire = new Property<>("Auto Fire", false, this::alienAims);

    private enum Mode { NCP, Alien }

    private boolean alienAims() {
        return mode.getValue() == Mode.Alien && aim.getValue();
    }

    private boolean aims() {
        return mode.getValue() == Mode.NCP || aim.getValue();
    }

    private long pullStart;
    private float aimYaw, aimPitch;
    private boolean aimInit, aimReady = true;
    private EntityLivingBase lockedTarget;
    private final Map<Integer, Track> tracks = new HashMap<>();
    private int tick;

    @EventLink
    public final Listener<ItemSlowdownEvent> slowdownListener = e -> {
        if (mode.getValue() == Mode.NCP && mc.thePlayer.isUsingItem() && mc.thePlayer.getHeldItem() != null
                && mc.thePlayer.getHeldItem().getItem() == Items.bow) {
            e.setCancelled();
        }
    };

    @EventLink
    public final Listener<MotionEvent> motionListener = e -> {
        if (e.isPre()) {
            setSuffix(mode.getValue().toString());
            updateTracks();
        }
        if (mode.getValue() == Mode.Alien) {
            alienShot();
            return;
        }
        if (!bowReady()) {
            reset();
            return;
        }
        if (e.isPre()) {
            mc.timer.timerSpeed = 1.0F;
            Shot shot = findShot(true);
            if (shot != null) {
                lockedTarget = shot.target;
                if (!aimInit) {
                    aimYaw   = mc.thePlayer.rotationYaw;
                    aimPitch = mc.thePlayer.rotationPitch;
                    aimInit  = true;
                }
                float pitch = MathHelper.clamp_float(shot.pitch, -90f, 90f);
                int s = smooth.getValue().intValue();
                if (s == 0) {
                    aimYaw   = aimYaw + wrapDiff(shot.yaw - aimYaw);
                    aimPitch = pitch;
                } else {
                    double rate = 1.0 / (1.0 + s);
                    aimYaw   += (float) (wrapDiff(shot.yaw - aimYaw) * rate);
                    aimPitch += (float) ((pitch - aimPitch) * rate);
                }
                mc.thePlayer.rotationYaw   = aimYaw;
                mc.thePlayer.rotationPitch = aimPitch;
                e.setYaw(aimYaw);
                e.setPitch(aimPitch);
                aimReady = Math.abs(wrapDiff(shot.yaw - aimYaw)) <= shot.tolerance && Math.abs(pitch - aimPitch) <= shot.tolerance;
            } else {
                lockedTarget = null;
                aimInit = false;
                aimReady = true;
            }
            return;
        }

        if (!mc.thePlayer.isUsingItem()) {
            pullStart = 0L;
            return;
        }
        if (pullStart == 0L) pullStart = System.currentTimeMillis();

        int  used    = mc.thePlayer.getItemInUseDuration();
        long elapsed = System.currentTimeMillis() - pullStart;

        if (elapsed < minMs.getValue().longValue() || used < minTicks.getValue().intValue() || !aimReady) return;

        int need = Math.max(0, 20 - used);
        for (int i = 0; i < need; i++) {
            mc.getNetHandler().addToSendQueue(new C03PacketPlayer(mc.thePlayer.onGround));
        }
        mc.getNetHandler().addToSendQueue(
                new C07PacketPlayerDigging(C07PacketPlayerDigging.Action.RELEASE_USE_ITEM,
                        new BlockPos(-1, -1, -1), EnumFacing.DOWN));
        mc.playerController.onStoppedUsingItem(mc.thePlayer);
        pullStart = 0L;
    };

    private static boolean bowReady() {
        ItemStack held = mc.thePlayer.getHeldItem();
        return held != null && held.getItem() == Items.bow
                && (mc.thePlayer.inventory.hasItem(Items.arrow) || mc.thePlayer.capabilities.isCreativeMode)
                && mc.gameSettings.keyBindUseItem.isKeyDown();
    }

    @EventLink
    public final Listener<PacketReceiveEvent> receiveListener = e -> {
        if (e.getPacket() instanceof S08PacketPlayerPosLook) reset();
    };

    @EventLink
    public final Listener<Render3DEvent> renderListener = e -> {
        if (mc.thePlayer == null || mc.theWorld == null || mc.gameSettings.hideGUI) return;
        if (!mc.thePlayer.isUsingItem() || !aimInit) return;
        ItemStack held = mc.thePlayer.getHeldItem();
        if (held == null || held.getItem() != Items.bow) return;

        float partial = mc.timer.renderPartialTicks;
        RenderManager rm = mc.getRenderManager();
        double viewX = rm.getRenderPosX(), viewY = rm.getRenderPosY(), viewZ = rm.getRenderPosZ();

        double arrowSpd = ARROW_SPEED;

        java.awt.Color col = ColorProcess.getColor();
        float r = col.getRed() / 255f, g = col.getGreen() / 255f, b = col.getBlue() / 255f;

        GlStateManager.pushMatrix();
        boolean hadLighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        GlStateManager.disableLighting();
        GlStateManager.disableTexture2D();
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);

        Tessellator tess   = Tessellator.getInstance();
        WorldRenderer buf  = tess.getWorldRenderer();

        if (showLine.getValue()) {
            double pitchRad = Math.toRadians(aimPitch);
            double yawRad   = Math.toRadians(aimYaw);
            double mX = -Math.sin(yawRad) * Math.cos(pitchRad) * arrowSpd;
            double mY = -Math.sin(pitchRad) * arrowSpd;
            double mZ =  Math.cos(yawRad) * Math.cos(pitchRad) * arrowSpd;

            double px = mc.thePlayer.lastTickPosX + (mc.thePlayer.posX - mc.thePlayer.lastTickPosX) * partial - Math.cos(yawRad) * 0.16;
            double py = mc.thePlayer.lastTickPosY + (mc.thePlayer.posY - mc.thePlayer.lastTickPosY) * partial
                      + mc.thePlayer.getEyeHeight() - 0.1;
            double pz = mc.thePlayer.lastTickPosZ + (mc.thePlayer.posZ - mc.thePlayer.lastTickPosZ) * partial - Math.sin(yawRad) * 0.16;

            GL11.glLineWidth(1.5f);
            buf.begin(GL11.GL_LINE_STRIP, DefaultVertexFormats.POSITION_COLOR);
            buf.pos(px - viewX, py - viewY, pz - viewZ).color(r, g, b, 0.9f).endVertex();

            for (int t = 0; t < MAX_FLIGHT; t++) {
                Vec3 from = new Vec3(px, py, pz), to = new Vec3(px + mX, py + mY, pz + mZ);
                MovingObjectPosition hit = mc.theWorld.rayTraceBlocks(from, to, false, true, false);
                float alpha = Math.max(0.1f, 0.9f - t * 0.009f);
                if (hit != null && hit.hitVec != null) {
                    buf.pos(hit.hitVec.xCoord - viewX, hit.hitVec.yCoord - viewY, hit.hitVec.zCoord - viewZ).color(r, g, b, alpha).endVertex();
                    break;
                }
                px += mX; py += mY; pz += mZ;
                mX *= 0.99; mY *= 0.99; mZ *= 0.99;
                mY -= 0.05;

                buf.pos(px - viewX, py - viewY, pz - viewZ).color(r, g, b, alpha).endVertex();
                if (py < 0) break;
            }
            tess.draw();
        }

        if (showESP.getValue() && lockedTarget != null && !lockedTarget.isDead) {
            EntityLivingBase t = lockedTarget;
            double tx = t.lastTickPosX + (t.posX - t.lastTickPosX) * partial - viewX;
            double ty = t.lastTickPosY + (t.posY - t.lastTickPosY) * partial - viewY;
            double tz = t.lastTickPosZ + (t.posZ - t.lastTickPosZ) * partial - viewZ;

            double x0 = tx - 0.3, x1 = tx + 0.3;
            double y0 = ty,        y1 = ty + t.height;
            double z0 = tz - 0.3, z1 = tz + 0.3;

            GL11.glLineWidth(1.5f);
            buf.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);

            boxEdge(buf, x0,y0,z0, x1,y0,z0, r,g,b,0.9f);
            boxEdge(buf, x1,y0,z0, x1,y0,z1, r,g,b,0.9f);
            boxEdge(buf, x1,y0,z1, x0,y0,z1, r,g,b,0.9f);
            boxEdge(buf, x0,y0,z1, x0,y0,z0, r,g,b,0.9f);

            boxEdge(buf, x0,y1,z0, x1,y1,z0, r,g,b,0.9f);
            boxEdge(buf, x1,y1,z0, x1,y1,z1, r,g,b,0.9f);
            boxEdge(buf, x1,y1,z1, x0,y1,z1, r,g,b,0.9f);
            boxEdge(buf, x0,y1,z1, x0,y1,z0, r,g,b,0.9f);

            boxEdge(buf, x0,y0,z0, x0,y1,z0, r,g,b,0.9f);
            boxEdge(buf, x1,y0,z0, x1,y1,z0, r,g,b,0.9f);
            boxEdge(buf, x1,y0,z1, x1,y1,z1, r,g,b,0.9f);
            boxEdge(buf, x0,y0,z1, x0,y1,z1, r,g,b,0.9f);
            tess.draw();
        }

        GL11.glLineWidth(1.0f);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.enableTexture2D();
        if (hadLighting) GlStateManager.enableLighting();
        GlStateManager.resetColor();
        GlStateManager.popMatrix();
    };

    @Override
    public void onDisable() {
        reset();
        tracks.clear();
        super.onDisable();
    }

    private void alienShot() {
        aimInit = false;
        lockedTarget = null;
        ItemStack held = mc.thePlayer.getHeldItem();
        if (!mc.thePlayer.onGround || held == null || held.getItem() != Items.bow) return;
        boolean pulling = mc.gameSettings.keyBindUseItem.isKeyDown();
        if (!pulling && (!aim.getValue() || !autoFire.getValue() || mc.currentScreen != null)) return;
        if (!mc.thePlayer.inventory.hasItem(Items.arrow) && !mc.thePlayer.capabilities.isCreativeMode) return;

        float yaw = mc.thePlayer.rotationYaw, pitch = mc.thePlayer.rotationPitch;
        float[] angles = null;
        if (aim.getValue()) {
            Shot shot = findShot(false);
            if (shot != null) angles = new float[]{shot.yaw, shot.pitch};
            if (angles == null && !pulling) return;
        }
        if (angles != null) {
            yaw += wrapDiff(angles[0] - yaw);
            pitch = MathHelper.clamp_float(angles[1], -90f, 90f);
        }

        double x = mc.thePlayer.posX, y = mc.thePlayer.posY, z = mc.thePlayer.posZ;
        mc.getNetHandler().addToSendQueue(new C08PacketPlayerBlockPlacement(held));
        if (mc.thePlayer.ticksExisted % delay.getValue().intValue() == 0) {
            boolean drop = guardian.getValue() && mc.thePlayer.ticksExisted % 3 == 0;
            for (int i = 0; i < 20; i++) {
                mc.getNetHandler().addToSendQueue(new C03PacketPlayer.C06PacketPlayerPosLook(x, y + 1.0E-9, z,
                        yaw, pitch, true));
                if (drop) mc.getNetHandler().addToSendQueue(new C03PacketPlayer.C04PacketPlayerPosition(x, y - 2.0, z, false));
            }
        }
        mc.getNetHandler().addToSendQueue(new C07PacketPlayerDigging(C07PacketPlayerDigging.Action.RELEASE_USE_ITEM,
                BlockPos.ORIGIN, EnumFacing.DOWN));
        mc.playerController.onStoppedUsingItem(mc.thePlayer);
        if (angles != null) {
            mc.getNetHandler().addToSendQueue(new C03PacketPlayer.C05PacketPlayerLook(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch, true));
        }
    }

    private boolean shootable(EntityLivingBase living) {
        if (living == mc.thePlayer || living == mc.thePlayer.ridingEntity || living == mc.getRenderViewEntity()) return false;
        if (living.deathTime > 0 || !living.isEntityAlive() || living.isInvisible() || MCFModule.isExcluded(living)) return false;
        if (living instanceof EntityPlayer) {
            EntityPlayer player = (EntityPlayer) living;
            if (!players.getValue() || AntiBotModule.isHologram(player)) return false;
            if (Tempest.INSTANCE.getModuleManager().getModule(AntiBotModule.class).isEnabled() && AntiBotModule.botList.contains(player)) return false;
            return !AuraModule.isTeammate(player) && !AuraModule.isBot(player);
        }
        if (living instanceof EntityAnimal || living instanceof EntitySquid || living instanceof EntityVillager || living instanceof EntityAmbientCreature) return animals.getValue();
        return (living instanceof IMob || living instanceof EntityGolem) && mobs.getValue();
    }

    private static final class Shot {
        final EntityLivingBase target;
        final float yaw, pitch, tolerance;

        Shot(EntityLivingBase target, float yaw, float pitch, float tolerance) {
            this.target = target;
            this.yaw = yaw;
            this.pitch = pitch;
            this.tolerance = tolerance;
        }
    }

    private static final class Track {
        final double[] xs = new double[8], ys = new double[8], zs = new double[8];
        int count, head, seen, lastTakeoff = -1000, prevTakeoff = -1000;
        boolean grounded;

        void add(double x, double y, double z) {
            head = (head + 1) & 7;
            xs[head] = x;
            ys[head] = y;
            zs[head] = z;
            if (count < 8) count++;
        }

        double x(int back) {
            return xs[(head - back) & 7];
        }

        double y(int back) {
            return ys[(head - back) & 7];
        }

        double z(int back) {
            return zs[(head - back) & 7];
        }
    }

    private static final class Path {
        private final List<double[]> points = new ArrayList<>();
        private final boolean gravity, hop;
        private final double jump, half;
        private AxisAlignedBB box;
        private double vx, vy, vz;
        private boolean ground;

        Path(EntityLivingBase entity, Track track, boolean hopping) {
            double[] start = serverPos(entity);
            half = entity.width / 2.0;
            box = new AxisAlignedBB(start[0] - half, start[1], start[2] - half, start[0] + half, start[1] + entity.height, start[2] + half);
            gravity = !(entity.isInWater() || entity.isInLava() || entity instanceof EntityFlying || entity instanceof EntityBlaze
                    || entity instanceof EntityWither || entity instanceof EntityAmbientCreature);
            hop = gravity && hopping;
            PotionEffect boost = entity.getActivePotionEffect(Potion.jump);
            jump = 0.42 + (boost != null ? (boost.getAmplifier() + 1) * 0.1 : 0);
            if (track != null && track.count >= 3) {
                int k = Math.min(track.count - 1, entity instanceof EntityPlayer ? 4 : 6);
                vx = (track.x(0) - track.x(k)) / k;
                vz = (track.z(0) - track.z(k)) / k;
                double d = track.y(0) - track.y(2);
                if (gravity) {
                    double first = (d + 0.0784) / 1.98, second = (first - 0.08) * 0.98;
                    vy = (second - 0.08) * 0.98;
                } else {
                    vy = d / 2;
                }
            } else {
                vx = entity.posX - entity.prevPosX;
                vy = entity.posY - entity.prevPosY;
                vz = entity.posZ - entity.prevPosZ;
            }
            ground = gravity && (entity.onGround || !mc.theWorld.getCollisionBoxes(box.offset(0, -0.05, 0)).isEmpty());
            if (ground && vy > 0) ground = false;
            points.add(new double[]{start[0], start[1], start[2]});
        }

        double[] at(double time) {
            if (time <= 0) return points.get(0);
            int index = (int) time;
            while (points.size() <= index + 1) step();
            double[] a = points.get(index), b = points.get(index + 1);
            double f = time - index;
            return new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
        }

        private void step() {
            if (ground && hop) vy = jump;
            double mx = vx, my = vy, mz = vz;
            List<AxisAlignedBB> boxes = mc.theWorld.getCollisionBoxes(box.addCoord(mx, my, mz));
            for (AxisAlignedBB b : boxes) my = b.calculateYOffset(box, my);
            box = box.offset(0, my, 0);
            for (AxisAlignedBB b : boxes) mx = b.calculateXOffset(box, mx);
            box = box.offset(mx, 0, 0);
            for (AxisAlignedBB b : boxes) mz = b.calculateZOffset(box, mz);
            box = box.offset(0, 0, mz);
            if (mx != vx) vx = 0;
            if (mz != vz) vz = 0;
            boolean hitY = my != vy;
            ground = hitY && vy < 0;
            if (gravity) vy = ((hitY ? 0 : vy) - 0.08) * 0.98;
            else if (hitY) vy = 0;
            points.add(new double[]{box.minX + half, box.minY, box.minZ + half});
        }
    }

    private void updateTracks() {
        tick++;
        double reach = Math.max(range.getValue(), aimRange.getValue()) + 16;
        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (!(entity instanceof EntityLivingBase) || entity == mc.thePlayer) continue;
            if (mc.thePlayer.getDistanceSqToEntity(entity) > reach * reach) continue;
            Track track = tracks.computeIfAbsent(entity.getEntityId(), id -> new Track());
            double[] pos = serverPos(entity);
            if (track.count > 0 && (track.seen != tick - 1
                    || Math.abs(pos[0] - track.x(0)) + Math.abs(pos[1] - track.y(0)) + Math.abs(pos[2] - track.z(0)) > 8)) {
                track.count = 0;
                track.lastTakeoff = track.prevTakeoff = -1000;
            }
            track.add(pos[0], pos[1], pos[2]);
            track.seen = tick;
            boolean grounded = entity.onGround;
            if (track.count > 1 && track.grounded && !grounded) {
                track.prevTakeoff = track.lastTakeoff;
                track.lastTakeoff = tick;
            }
            track.grounded = grounded;
        }
        tracks.values().removeIf(track -> tick - track.seen > 20);
    }

    private static double[] serverPos(Entity entity) {
        double x = entity.serverPosX / 32.0, y = entity.serverPosY / 32.0, z = entity.serverPosZ / 32.0;
        if (Math.abs(x - entity.posX) + Math.abs(y - entity.posY) + Math.abs(z - entity.posZ) > 8) {
            return new double[]{entity.posX, entity.posY, entity.posZ};
        }
        return new double[]{x, y, z};
    }

    private boolean hopping(Track track) {
        return track != null && tick - track.lastTakeoff <= 25 && track.lastTakeoff - track.prevTakeoff <= 30;
    }

    private static double pingTicks() {
        if (mc.isSingleplayer() || mc.getNetHandler() == null) return 0;
        NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
        int ms = info == null ? 0 : info.getResponseTime();
        return Math.max(0, Math.min(ms, 500)) / 50.0;
    }

    private Shot findShot(boolean ncp) {
        double eyeX = mc.thePlayer.posX, eyeY = mc.thePlayer.posY + mc.thePlayer.getEyeHeight(), eyeZ = mc.thePlayer.posZ;
        Vec3 look = mc.thePlayer.getLookVec();
        double maxAngle = fov.getValue() >= 360 ? 181 : fov.getValue() / 2.0;
        double reach = ncp ? range.getValue() : aimRange.getValue();
        List<EntityLivingBase> candidates = new ArrayList<>();
        Map<EntityLivingBase, Double> angles = new HashMap<>();
        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (!(entity instanceof EntityLivingBase)) continue;
            EntityLivingBase living = (EntityLivingBase) entity;
            if (ncp ? !(living instanceof EntityPlayer) || !validPlayer((EntityPlayer) living) : !shootable(living)) continue;
            double dx = living.posX - eyeX, dy = living.posY + living.height * 0.5 - eyeY, dz = living.posZ - eyeZ;
            double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (length < 0.01 || length > reach) continue;
            double angle = Math.toDegrees(Math.acos(MathHelper.clamp_double((look.xCoord * dx + look.yCoord * dy + look.zCoord * dz) / length, -1.0, 1.0)));
            if (angle >= maxAngle) continue;
            candidates.add(living);
            angles.put(living, living == lockedTarget ? -1.0 : angle);
        }
        candidates.sort(Comparator.comparingDouble(angles::get));
        double lead = pingTicks();
        for (int i = 0; i < Math.min(candidates.size(), MAX_CANDIDATES); i++) {
            EntityLivingBase living = candidates.get(i);
            Track track = tracks.get(living.getEntityId());
            Path path = new Path(living, track, hopping(track));
            for (float height : AIM_HEIGHTS) {
                Shot shot = aim(living, path, height, lead, eyeX, eyeY, eyeZ);
                if (shot != null) return shot;
            }
        }
        return null;
    }

    private Shot aim(EntityLivingBase target, Path path, float height, double lead, double eyeX, double eyeY, double eyeZ) {
        boolean ahead = predict.getValue();
        double time = ahead ? lead : 0, sx = eyeX, sy = eyeY - 0.1, sz = eyeZ, horizontal = 0;
        float yaw = mc.thePlayer.rotationYaw;
        double pitch = 0, flight = 0;
        for (int i = 0; i < 8; i++) {
            double[] at = path.at(time);
            double ax = at[0], ay = at[1] + target.height * height, az = at[2];
            double yawRad = Math.toRadians(Math.toDegrees(Math.atan2(-(ax - eyeX), az - eyeZ)));
            sx = eyeX - Math.cos(yawRad) * 0.16;
            sz = eyeZ - Math.sin(yawRad) * 0.16;
            double dx = ax - sx, dz = az - sz;
            horizontal = Math.sqrt(dx * dx + dz * dz);
            if (horizontal < 0.05) return null;
            yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            double[] solution = solvePitch(horizontal, ay - sy);
            if (solution == null) return null;
            pitch = solution[0];
            flight = solution[1];
            double next = lead + flight;
            if (!ahead || Math.abs(next - time) < 0.02) break;
            time = next;
        }
        if (!clearPath(sx, sy, sz, yaw, pitch, flight)) return null;
        double reachable = Math.min(target.width / 2.0 + 0.3, 0.6) * 0.75;
        float tolerance = (float) MathHelper.clamp_double(Math.toDegrees(Math.atan2(reachable, horizontal)), 0.25, 4.0);
        return new Shot(target, yaw, (float) pitch, tolerance);
    }

    private static double[] fly(double distance, double pitch) {
        double rad = Math.toRadians(pitch);
        double vh = Math.cos(rad) * ARROW_SPEED, vy = -Math.sin(rad) * ARROW_SPEED, h = 0, y = 0;
        if (vh < 1.0E-4) return null;
        for (int t = 0; t < MAX_FLIGHT; t++) {
            double nh = h + vh, ny = y + vy;
            if (nh >= distance) {
                double f = (distance - h) / (nh - h);
                return new double[]{y + (ny - y) * f, t + f};
            }
            h = nh;
            y = ny;
            vh *= 0.99;
            vy = vy * 0.99 - 0.05;
        }
        return null;
    }

    private static double[] solvePitch(double distance, double dy) {
        double peak = PEAKS.computeIfAbsent((int) Math.round(distance * 4), key -> {
            double top = 0, best = -Double.MAX_VALUE;
            for (double p = -88; p <= 88; p += 2) {
                double[] r = fly(distance, p);
                if (r != null && r[0] > best) {
                    best = r[0];
                    top = p;
                }
            }
            return top;
        });
        double[] highest = fly(distance, peak);
        if (highest == null || highest[0] < dy) return null;
        double lo = peak, hi = 89.9;
        for (int i = 0; i < 32; i++) {
            double mid = (lo + hi) / 2;
            double[] r = fly(distance, mid);
            if (r != null && r[0] > dy) lo = mid;
            else hi = mid;
        }
        double pitch = (lo + hi) / 2;
        double[] r = fly(distance, pitch);
        return r == null ? null : new double[]{pitch, r[1]};
    }

    private static boolean clearPath(double x, double y, double z, float yaw, double pitch, double flight) {
        double yawRad = Math.toRadians(yaw), pitchRad = Math.toRadians(pitch);
        double mx = -Math.sin(yawRad) * Math.cos(pitchRad) * ARROW_SPEED;
        double my = -Math.sin(pitchRad) * ARROW_SPEED;
        double mz = Math.cos(yawRad) * Math.cos(pitchRad) * ARROW_SPEED;
        for (int t = 0; t < flight; t++) {
            double f = Math.min(1.0, flight - t);
            Vec3 from = new Vec3(x, y, z), to = new Vec3(x + mx * f, y + my * f, z + mz * f);
            if (mc.theWorld.rayTraceBlocks(from, to, false, true, false) != null) return false;
            x += mx;
            y += my;
            z += mz;
            mx *= 0.99;
            my = my * 0.99 - 0.05;
            mz *= 0.99;
        }
        return true;
    }

    private static boolean validPlayer(EntityPlayer player) {
        if (player == mc.thePlayer || player.isDead || player.deathTime > 0 || !player.isEntityAlive() || player.isInvisible()) return false;
        if (MCFModule.isExcluded(player) || AntiBotModule.isHologram(player)) return false;
        if (Tempest.INSTANCE.getModuleManager().getModule(AntiBotModule.class).isEnabled() && AntiBotModule.botList.contains(player)) return false;
        return !AuraModule.isTeammate(player) && !AuraModule.isBot(player);
    }

    private static float wrapDiff(float d) {
        while (d >  180f) d -= 360f;
        while (d < -180f) d += 360f;
        return d;
    }

    private void reset() {
        pullStart    = 0L;
        aimInit      = false;
        aimReady     = true;
        lockedTarget = null;
        mc.timer.timerSpeed = 1.0F;
    }

    private static void boxEdge(WorldRenderer buf,
                                 double x0, double y0, double z0,
                                 double x1, double y1, double z1,
                                 float r, float g, float b, float a) {
        buf.pos(x0, y0, z0).color(r, g, b, a).endVertex();
        buf.pos(x1, y1, z1).color(r, g, b, a).endVertex();
    }
}
