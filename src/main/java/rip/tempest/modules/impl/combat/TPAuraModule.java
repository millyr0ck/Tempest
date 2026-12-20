package rip.tempest.modules.impl.combat;

import com.google.gson.JsonObject;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;
import org.lwjgl.opengl.GL11;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.events.impl.render.Render3DEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.modules.impl.client.AntiBotModule;
import rip.tempest.modules.impl.client.MCFModule;
import rip.tempest.utils.client.Timer;
import rip.tempest.utils.misc.PathFinder;
import rip.tempest.utils.render.RenderUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "TP Aura", category = ModuleCategory.COMBAT,
        description = "Teleports to targets with packets, hits them and comes back")
public final class TPAuraModule extends Module {
    private static final int MAX_PATHS = 50;
    private static final double DASH_DISTANCE = 5.0;

    private final Property<String> mode = new Property<>("Mode", "Vanilla");
    private final Property<Boolean> esp = new Property<>("ESP", true);
    private final Property<Boolean> path = new Property<>("Path", true);
    private final Property<Boolean> teams = new Property<>("Teams", true);
    private final Property<Boolean> players = new Property<>("Players", true);
    private final Property<Boolean> animals = new Property<>("Animals", false);
    private final Property<Boolean> invisible = new Property<>("Invisible", true);
    private final NumberProperty maxTargets = new NumberProperty("Max Target", 5, 1, 50, 1);
    private final NumberProperty reach = new NumberProperty("Reach", 30, 8, 100, 2);
    private final NumberProperty cps = new NumberProperty("CPS", 8, 1, 20, 1);

    private final Timer attackTimer = new Timer();
    private ArrayList<Vec3> lastPath = new ArrayList<>();
    @SuppressWarnings("unchecked") private List<Vec3>[] targetPaths = new ArrayList[MAX_PATHS];
    private List<EntityLivingBase> targets = new CopyOnWriteArrayList<>();

    @Override public JsonObject savedEntry(final JsonObject modules) {
        if (modules.has("TP Aura 2")) return modules.getAsJsonObject("TP Aura 2");
        final JsonObject saved = super.savedEntry(modules);
        if (saved == null || !saved.has("Properties") || !saved.getAsJsonObject("Properties").has("Render Trail")) return saved;
        final JsonObject withoutSettings = new JsonObject();
        for (final String key : new String[]{"toggled", "key", "hidden"}) if (saved.has(key)) withoutSettings.add(key, saved.get(key));
        return withoutSettings;
    }

    @Override public void onEnable() {
        targets.clear(); lastPath.clear(); targetPaths = new ArrayList[MAX_PATHS]; attackTimer.reset(); setSuffix("Vanilla");
    }

    @EventLink public final Listener<MotionEvent> onMotion = event -> {
        if (!event.isPre() || mc.thePlayer == null || mc.theWorld == null) return;
        setSuffix("Vanilla");
        final int attackDelayMs = 20 / cps.getValue().intValue() * 50;
        targets = findTargets();
        if (!attackTimer.hasTimeElapsed(attackDelayMs) || targets.isEmpty()) return;
        targetPaths = new ArrayList[MAX_PATHS];
        final int limit = Math.min(targets.size(), maxTargets.getValue().intValue());
        for (int index = 0; index < limit; index++) {
            final EntityLivingBase target = targets.get(index);
            lastPath = computePath(new Vec3(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ), new Vec3(target.posX, target.posY, target.posZ));
            targetPaths[index] = lastPath;
            for (final Vec3 point : lastPath) mc.thePlayer.sendQueue.addToSendQueue(new C03PacketPlayer.C04PacketPlayerPosition(point.xCoord, point.yCoord, point.zCoord, true));
            mc.thePlayer.swingItem();
            mc.playerController.attackEntity(mc.thePlayer, target);
            Collections.reverse(lastPath);
            for (final Vec3 point : lastPath) mc.thePlayer.sendQueue.addToSendQueue(new C03PacketPlayer.C04PacketPlayerPosition(point.xCoord, point.yCoord, point.zCoord, true));
        }
        attackTimer.reset();
    };

    private List<EntityLivingBase> findTargets() {
        final List<EntityLivingBase> found = new ArrayList<>();
        for (final Object object : mc.theWorld.getLoadedEntityList()) if (object instanceof EntityLivingBase && isValidTarget((EntityLivingBase) object)) found.add((EntityLivingBase) object);
        found.sort((first, second) -> (int) ((first.getDistanceToEntity(mc.thePlayer) - second.getDistanceToEntity(mc.thePlayer)) * 1000.0F));
        return found;
    }

    private boolean isValidTarget(final EntityLivingBase entity) {
        if (!mc.thePlayer.isEntityAlive() || entity instanceof EntityPlayerSP || mc.thePlayer.getDistanceToEntity(entity) > reach.getValue()) return false;
        if (AntiBotModule.botList.contains(entity) || MCFModule.isExcluded(entity)) return false;
        if (entity instanceof EntityPlayer) {
            final EntityPlayer player = (EntityPlayer) entity;
            if (!players.getValue() || player.isPlayerSleeping() || (!player.isEntityAlive() && player.getHealth() == 0.0F)) return false;
            if (teams.getValue() && player.isOnSameTeam(mc.thePlayer)) return false;
            return invisible.getValue() || !player.isInvisible();
        }
        if (!entity.isEntityAlive()) return false;
        if (entity instanceof EntityMob) return animals.getValue();
        return (entity instanceof EntityAnimal || entity instanceof EntityVillager) && animals.getValue() && !"Villager".equals(entity.getName());
    }

    private ArrayList<Vec3> computePath(Vec3 from, final Vec3 to) {
        if (!canPassThrough(new BlockPos(from))) from = from.addVector(0, 1, 0);
        final PathFinder finder = new PathFinder(from, to); finder.compute();
        final ArrayList<Vec3> fullPath = finder.getPath(), result = new ArrayList<>();
        Vec3 previous = null, lastKept = null;
        for (int index = 0; index < fullPath.size(); index++) {
            final Vec3 point = fullPath.get(index);
            if (index == 0 || index == fullPath.size() - 1) {
                if (previous != null) result.add(previous.addVector(.5, 0, .5));
                result.add(point.addVector(.5, 0, .5)); lastKept = point;
            } else if (!canDash(lastKept, point)) { result.add(previous.addVector(.5, 0, .5)); lastKept = previous; }
            previous = point;
        }
        return result;
    }

    private static boolean canDash(final Vec3 start, final Vec3 end) {
        if (end.squareDistanceTo(start) > DASH_DISTANCE * DASH_DISTANCE) return false;
        final int minX = (int) Math.min(start.xCoord, end.xCoord), maxX = (int) Math.max(start.xCoord, end.xCoord);
        final int minY = (int) Math.min(start.yCoord, end.yCoord), maxY = (int) Math.max(start.yCoord, end.yCoord);
        final int minZ = (int) Math.min(start.zCoord, end.zCoord), maxZ = (int) Math.max(start.zCoord, end.zCoord);
        for (int x = minX; x <= maxX; x++) for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) if (!PathFinder.checkPositionValidity(x, y, z, false)) return false;
        return true;
    }

    private static boolean canPassThrough(final BlockPos pos) {
        final Block block = mc.theWorld.getBlockState(pos).getBlock(); final Material material = block.getMaterial();
        return material == Material.air || material == Material.plants || material == Material.vine || block == Blocks.ladder || block == Blocks.water || block == Blocks.flowing_water || block == Blocks.wall_sign || block == Blocks.standing_sign;
    }

    @EventLink public final Listener<Render3DEvent> onRender3D = event -> {
        final int limit = Math.min(targets.size(), maxTargets.getValue().intValue());
        if (esp.getValue()) for (int index = 0; index < limit; index++) drawTargetBox(targets.get(index));
        if (!path.getValue() || lastPath.isEmpty()) return;
        for (int index = 0; index < limit; index++) {
            final List<Vec3> points = targetPaths[index]; if (points == null || points.isEmpty()) continue;
            drawPath(points); for (final Vec3 point : points) drawPathPoint(point);
        }
        if (attackTimer.hasTimeElapsed(1000)) { targetPaths = new ArrayList[MAX_PATHS]; lastPath.clear(); }
    };

    private static void drawTargetBox(final EntityLivingBase entity) {
        final float partial = mc.timer.renderPartialTicks;
        final double x = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partial, y = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partial, z = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partial;
        final double width = entity.getEntityBoundingBox().maxX - entity.getEntityBoundingBox().minX, height = entity.getEntityBoundingBox().maxY - entity.getEntityBoundingBox().minY;
        final RenderManager manager = mc.getRenderManager();
        final AxisAlignedBB box = new AxisAlignedBB(x - width / 2 - manager.getRenderPosX(), y - manager.getRenderPosY(), z - width / 2 - manager.getRenderPosZ(), x + width / 2 - manager.getRenderPosX(), y + height - manager.getRenderPosY(), z + width / 2 - manager.getRenderPosZ());
        final boolean hurt = entity.hurtResistantTime > 15;
        GlStateManager.pushMatrix(); GlStateManager.enableBlend(); GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0); GlStateManager.disableTexture2D(); GlStateManager.disableDepth(); GlStateManager.depthMask(false);
        GlStateManager.color(hurt ? 1F : 0F, .275F, hurt ? .275F : 1F, .39F); RenderUtils.drawBoundingBox(box);
        GlStateManager.depthMask(true); GlStateManager.enableDepth(); GlStateManager.enableTexture2D(); GlStateManager.disableBlend(); GlStateManager.popMatrix();
    }

    private static void drawPath(final List<Vec3> points) {
        final RenderManager manager = mc.getRenderManager(); final Tessellator tessellator = Tessellator.getInstance(); final WorldRenderer buffer = tessellator.getWorldRenderer();
        GlStateManager.disableTexture2D(); GlStateManager.disableDepth(); GlStateManager.enableBlend(); GL11.glLineWidth(1F); buffer.begin(GL11.GL_LINE_STRIP, DefaultVertexFormats.POSITION_COLOR);
        for (final Vec3 point : points) buffer.pos(point.xCoord - manager.getRenderPosX(), point.yCoord - manager.getRenderPosY(), point.zCoord - manager.getRenderPosZ()).color(255, 255, 255, 255).endVertex();
        tessellator.draw(); GlStateManager.disableBlend(); GlStateManager.enableDepth(); GlStateManager.enableTexture2D();
    }

    private static void drawPathPoint(final Vec3 point) {
        final RenderManager manager = mc.getRenderManager(); final double x = point.xCoord - manager.getRenderPosX(), y = point.yCoord - manager.getRenderPosY(), z = point.zCoord - manager.getRenderPosZ();
        final AxisAlignedBB box = new AxisAlignedBB(x - .3, y, z - .3, x + .3, y + mc.thePlayer.getEyeHeight(), z + .3);
        GlStateManager.disableTexture2D(); GlStateManager.disableDepth(); GlStateManager.enableBlend(); GL11.glLineWidth(3F); GlStateManager.color(0, 0, 0, 1); RenderUtils.drawOutlinedBoundingBox(box);
        GL11.glLineWidth(1F); GlStateManager.color(0, 1, 1, 1); RenderUtils.drawOutlinedBoundingBox(box); GlStateManager.disableBlend(); GlStateManager.enableDepth(); GlStateManager.enableTexture2D();
    }
}
