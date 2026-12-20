package rip.tempest.modules.impl.combat;

import rip.tempest.Tempest;
import rip.tempest.api.events.impl.game.PreUpdateEvent;
import rip.tempest.api.events.impl.packet.PacketSendEvent;
import rip.tempest.api.events.impl.player.ItemSlowdownEvent;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.events.impl.player.SprintEvent;
import rip.tempest.api.events.impl.render.Render3DEvent;
import rip.tempest.api.events.impl.world.PostTickEvent;
import rip.tempest.api.events.impl.world.TickEvent;
import rip.tempest.api.events.impl.world.WorldLoadEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.api.properties.impl.Representation;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.modules.impl.client.AntiBotModule;
import rip.tempest.modules.impl.client.MCFModule;
import rip.tempest.modules.impl.combat.aura.Aim;
import rip.tempest.modules.impl.combat.aura.BlockStyle;
import rip.tempest.modules.impl.combat.aura.HitTimer;
import rip.tempest.modules.impl.combat.aura.TargetFinder;
import rip.tempest.modules.impl.player.ClutchModule;
import rip.tempest.modules.impl.player.ScaffoldModule;
import rip.tempest.processes.ColorProcess;
import rip.tempest.processes.RotationProcess;
import rip.tempest.utils.misc.MovementFix;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.Priorities;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.monster.EntityIronGolem;
import net.minecraft.entity.monster.EntityMob;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.passive.EntitySquid;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemSword;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Aura", category = ModuleCategory.COMBAT)
public final class AuraModule extends Module {
    public enum Mode {
        Single, Switch, Rewound, Multi
    }

    public enum Priority {
        FOV, Health, Distance
    }

    public enum AttackMethod {
        Basic, Modern
    }

    public enum Rotations {
        Rewound, LockOn;

        @Override
        public String toString() {
            return this == LockOn ? "Lock On" : name();
        }
    }

    public enum BlockMode {
        NCP(BlockStyle.NCP::new), Rewound(BlockStyle.Rewound::new), Post(BlockStyle.Post::new),
        Watchdog(BlockStyle.Watchdog::new), Spoof(BlockStyle.Spoof::new), Fake(BlockStyle.Fake::new);

        private final Function<AuraModule, BlockStyle> style;

        BlockMode(Function<AuraModule, BlockStyle> style) {
            this.style = style;
        }
    }

    public enum ShowTarget {
        None, Default, HUD, Box, Ring
    }

    private static AuraModule instance;

    public static String skipReason = "none";

    public final ModeProperty<Mode> mode = new ModeProperty<>("Mode", Mode.Single);
    public final NumberProperty switchDelay = new NumberProperty("Switch Delay", 50, () -> mode.getValue() == Mode.Switch, 0, 1000, 10);
    public final NumberProperty maxTargets = new NumberProperty("Max Targets", 3, () -> mode.getValue() == Mode.Multi, 2, 8, 1);
    public final ModeProperty<Priority> priority = new ModeProperty<>("Priority", Priority.FOV, () -> mode.getValue() != Mode.Switch);
    public final NumberProperty aimRange = new NumberProperty("Target Range", 4.5, 3, 7, 0.1);
    public final NumberProperty hitRange = new NumberProperty("Attack Range", 4, 3, 6, 0.1);
    public final ModeProperty<AttackMethod> attackMethod = new ModeProperty<>("Attack Method", AttackMethod.Basic);
    public final NumberProperty aps = new NumberProperty("APS", 10, () -> attackMethod.getValue() == AttackMethod.Basic, 1, 20, 1);
    private final Property<Boolean> rotate = new Property<>("Rotate", true);
    private final ModeProperty<Rotations> rotations = new ModeProperty<>("Rotations", Rotations.Rewound);
    public final NumberProperty turnSpeed = new NumberProperty("Rotation Speed", 90, 1, 180, 1);
    public final Property<Boolean> holdInside = new Property<>("Safe Rotation", true);
    public final Property<Boolean> minimalRotations = new Property<>("Minimal Rotations", false);
    public final Property<Boolean> preventBackSnap = new Property<>("No Snap", false);
    private final Property<Boolean> fixMovement = new Property<>("Move Fix", true);
    private final Property<Boolean> silentFix = new Property<>("Silent Fix", true, () -> fixMovement.getValue());
    public final Property<Boolean> autoBlock = new Property<>("Auto Block", false);
    public final ModeProperty<BlockMode> blockMode = new ModeProperty<>("Auto Block Mode", BlockMode.NCP, () -> autoBlock.getValue());
    public final Property<Boolean> releaseToHit = new Property<>("Reset Before Swing", true,
            () -> blockModeIs(BlockMode.Post));
    private final Property<Boolean> autoBlockNoSlow = new Property<>("Auto Block No Slow", false, () -> blockModeIs(BlockMode.Rewound));
    public final Property<Boolean> alternatePacket = new Property<>("1.8 Block", false, () -> blockModeIs(BlockMode.Watchdog));
    public final Property<Boolean> throughWalls = new Property<>("Through Walls", true);
    private final Property<Boolean> players = new Property<>("Players", true);
    private final Property<Boolean> animals = new Property<>("Animals", false);
    private final Property<Boolean> mobs = new Property<>("Mobs", false);
    private final Property<Boolean> invisibles = new Property<>("Invisibles", false);
    private final Property<Boolean> botCheck = new Property<>("Bot Check", true);
    private final Property<Boolean> teams = new Property<>("Teams", true);
    private final ModeProperty<ShowTarget> showTarget = new ModeProperty<>("Show Target", ShowTarget.None);

    private final TargetFinder targets = new TargetFinder(this);
    private final Aim aim = new Aim(this);
    private final HitTimer hits = new HitTimer(this);
    private final Map<BlockMode, BlockStyle> styles = new EnumMap<>(BlockMode.class);

    private BlockStyle activeStyle;
    private boolean serverBlocking;

    public AuraModule() {
        instance = this;
        for (BlockMode option : BlockMode.values()) styles.put(option, option.style.apply(this));
    }

    private boolean blockModeIs(BlockMode option) {
        return autoBlock.getValue() && blockMode.getValue() == option;
    }

    public boolean serverBlocking() {
        return serverBlocking;
    }

    public TargetFinder targets() {
        return targets;
    }

    public BlockStyle blockStyle() {
        return styles.get(blockMode.getValue());
    }

    private static boolean on() {
        return instance != null && instance.isEnabled() && mc.thePlayer != null;
    }

    public static boolean isOn() {
        return instance != null && instance.isEnabled();
    }

    public static boolean rendersBlock() {
        return on() && instance.autoBlock.getValue() && BlockStyle.holdingSword() && target() != null;
    }

    public static boolean autoBlocks() {
        return on() && instance.autoBlock.getValue();
    }

    public static boolean holdsBlock() {
        return on() && instance.activeStyle != null && instance.activeStyle.keepsBlock();
    }

    public static boolean noSlows() {
        return holdsBlock() && instance.autoBlockNoSlow.getValue();
    }

    public static double attackRange() {
        return instance != null ? instance.hitRange.getValue() : 3.0D;
    }

    public static double swingRange() {
        return instance != null ? instance.aimRange.getValue() : 4.0D;
    }

    public static MovementFix movementFix() {
        if (instance == null) return MovementFix.NORMAL;
        if (!instance.fixMovement.getValue()) return MovementFix.OFF;
        return instance.silentFix.getValue() ? MovementFix.NORMAL : MovementFix.TRADITIONAL;
    }

    public static boolean fighting() {
        EntityLivingBase target = target();
        return target != null && mc.thePlayer.getDistanceToEntity(target) < 6.0F;
    }

    public static boolean isServerBlocking() {
        return isOn() && instance.serverBlocking;
    }

    public static EntityLivingBase target() {
        if (!on() || mc.theWorld == null || scaffolding()) return null;
        EntityLivingBase entity = instance.targets.target();
        return entity != null && mc.theWorld.getEntityByID(entity.getEntityId()) == entity ? entity : null;
    }

    public static List<EntityLivingBase> multiTargets() {
        if (target() == null || instance.mode.getValue() != Mode.Multi) return Collections.emptyList();
        return instance.targets.extras();
    }

    public static int hitWindow() {
        return 13;
    }

    public static boolean inCritState() {
        return mc.thePlayer != null && !mc.thePlayer.onGround && mc.thePlayer.fallDistance > 0.0F && !mc.thePlayer.isOnLadder()
                && !mc.thePlayer.isInWater() && !mc.thePlayer.isPotionActive(net.minecraft.potion.Potion.blindness)
                && mc.thePlayer.ridingEntity == null;
    }

    public static String reachInfo(EntityLivingBase living) {
        if (instance == null || mc.thePlayer == null) return "";
        double latest = mc.thePlayer.getDistanceToEntity(living);
        if (living instanceof EntityOtherPlayerMP other && other.hasServerPosition()) {
            latest = new Vec3(other.getServerX(), other.getServerY(), other.getServerZ()).distanceTo(mc.thePlayer.getPositionVector());
        }
        return String.format(" reachLatest=%.2f reachShown=%.2f aimYaw=%.1f aimPitch=%.1f", latest, mc.thePlayer.getDistanceToEntity(living),
                mc.thePlayer.getLastReportedYaw(), mc.thePlayer.getLastReportedPitch());
    }

    public static double nearestArmedPlayer() {
        if (!on() || mc.theWorld == null) return Double.MAX_VALUE;
        double nearest = Double.MAX_VALUE;
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (!(player instanceof EntityOtherPlayerMP) || !instance.canTarget(player)) continue;
            if (player.getHeldItem() == null || !(player.getHeldItem().getItem() instanceof ItemSword)) continue;
            nearest = Math.min(nearest, mc.thePlayer.getDistanceToEntity(player));
        }
        return nearest;
    }

    private static boolean scaffolding() {
        return Tempest.INSTANCE.getModuleManager().getModule(ScaffoldModule.class).isEnabled();
    }

    private boolean paused() {
        return mc.thePlayer == null || mc.theWorld == null || scaffolding() || AutoPotModule.isPotting()
                || ClutchModule.isClutching();
    }

    public boolean canTarget(EntityLivingBase living) {
        Entity view = mc.getRenderViewEntity();
        if (living == mc.thePlayer || living == mc.thePlayer.ridingEntity || living == view) return false;
        if (living.deathTime > 0 || !living.isEntityAlive() || MCFModule.isExcluded(living)) return false;
        if (!invisibles.getValue() && living.isInvisible()) return false;
        if (living instanceof EntityPlayer player) {
            if (!players.getValue() || AntiBotModule.isHologram(player)) return false;
            if (Tempest.INSTANCE.getModuleManager().getModule(AntiBotModule.class).isEnabled() && AntiBotModule.botList.contains(player)) return false;
            if (teams.getValue() && isTeammate(player)) return false;
            return !botCheck.getValue() || !isBot(player);
        }
        if (living instanceof EntityAnimal || living instanceof EntitySquid || living instanceof EntityVillager) return animals.getValue();
        if (living instanceof EntityIronGolem) return mobs.getValue() && (!teams.getValue() || !hasTeamArmorStand(living));
        return living instanceof EntityMob && mobs.getValue();
    }

    private BlockStyle activeStyle() {
        BlockStyle wanted = autoBlock.getValue() ? blockStyle() : null;
        if (wanted == activeStyle) return wanted;
        if (activeStyle != null) activeStyle.stop();
        activeStyle = wanted;
        if (wanted != null) wanted.start();
        return wanted;
    }

    @EventLink
    public final Listener<TickEvent> onTick = event -> {
        if (mc.thePlayer == null || mc.theWorld == null) return;
        setSuffix(mode.getValue().name());
        if (aimRange.getValue() < hitRange.getValue()) aimRange.setValue(hitRange.getValue());
        aim.finishCamera();
        targets.update();
        if (!paused()) {
            aim.update(targets.target());
            return;
        }
        aim.reset();
        if (activeStyle != null) activeStyle.pause();
    };

    @EventLink(value = Priorities.LOW)
    public final Listener<PreUpdateEvent> onPreUpdate = event -> {
        if (paused()) {
            skipReason = "paused";
            return;
        }
        BlockStyle style = activeStyle();
        if (style != null) style.beforeUpdate();
        if (!targets.hasTarget()) {
            if (rotate.getValue() && aim.returning()) RotationProcess.setExactRotations(aim.rotation(), movementFix());
            return;
        }
        if (!rotate.getValue()) return;
        RotationProcess.setExactRotations(aim.rotation(), movementFix());
        if (rotations.getValue() == Rotations.LockOn) aim.turnCamera();
    };

    @EventLink(value = Priorities.VERY_LOW)
    public final Listener<SprintEvent> onSprint = event -> {
        if (paused()) return;
        BlockStyle style = activeStyle();
        if (style != null) style.beforeMove();
        if (!targets.hasTarget()) return;
        boolean sprinting = mc.thePlayer.isSprinting();
        hits.tick();
        if (sprinting && !mc.thePlayer.isSprinting()) event.setSprinting(false);
    };

    @EventLink
    public final Listener<MotionEvent> onMotion = event -> {
        if (event.isPre() || paused()) return;
        BlockStyle style = activeStyle();
        if (style != null) style.afterMove();
    };

    @EventLink
    public final Listener<PostTickEvent> onPostTick = event -> {
        if (activeStyle != null && mc.thePlayer != null) activeStyle.tickEnd();
    };

    @EventLink(value = Priorities.VERY_HIGH)
    public final Listener<ItemSlowdownEvent> onItemSlowdown = event -> {
        if (noSlows()) event.setCancelled();
    };

    @EventLink(value = Priorities.VERY_LOW)
    public final Listener<PacketSendEvent> onPacketSend = event -> {
        if (event.isCancelled() || mc.thePlayer == null) return;
        Packet<?> packet = event.getPacket();
        if (activeStyle != null) activeStyle.sent(packet);
        if (packet instanceof C07PacketPlayerDigging digging) {
            if (digging.getStatus() == C07PacketPlayerDigging.Action.RELEASE_USE_ITEM) serverBlocking = false;
        } else if (packet instanceof C08PacketPlayerBlockPlacement placement && placement.getPlacedBlockDirection() == 255) {
            if (BlockStyle.holdingSword()) serverBlocking = true;
        } else if (packet instanceof C09PacketHeldItemChange) {
            serverBlocking = false;
        }
    };

    @EventLink
    public final Listener<WorldLoadEvent> onWorldLoad = event -> {
        targets.clear();
        aim.reset();
    };

    @EventLink
    public final Listener<Render3DEvent> onRenderWorld = event -> {
        if (mc.thePlayer != null) aim.moveCamera(mc.timer.renderPartialTicks);
        if (showTarget.getValue() == ShowTarget.None) return;
        EntityLivingBase target = target();
        if (target != null) showTarget(target);
    };

    @Override
    public void onEnable() {
        targets.clear();
        aim.reset();
        serverBlocking = false;
        activeStyle = null;
        super.onEnable();
    }

    @Override
    public void onDisable() {
        if (activeStyle != null && mc.thePlayer != null) activeStyle.stop();
        activeStyle = null;
        serverBlocking = false;
        targets.clear();
        aim.reset();
        super.onDisable();
    }

    private void showTarget(EntityLivingBase entity) {
        if (showTarget.getValue() == ShowTarget.Box || showTarget.getValue() == ShowTarget.Ring) {
            Color client = ColorProcess.getColor();
            float red = client.getRed() / 255.0F, green = client.getGreen() / 255.0F, blue = client.getBlue() / 255.0F;
            if (showTarget.getValue() == ShowTarget.Box) {
                rip.tempest.utils.render.TargetMarks.renderTargetBox(entity, red, green, blue, 1.0F);
            } else {
                rip.tempest.utils.render.TargetMarks.renderTargetRing(entity, red, green, blue);
            }
            return;
        }

        Color color = Color.WHITE;
        if (showTarget.getValue() == ShowTarget.Default) {
            color = entity.hurtTime > 0 ? new Color(16733525) : new Color(5635925);
        } else if (showTarget.getValue() == ShowTarget.HUD) {
            color = ColorProcess.getColor();
        }

        GlStateManager.enableBlend();
        GlStateManager.blendFunc(770, 771);
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
        GlStateManager.disableAlpha();
        GlStateManager.disableDepth();
        fillEntityBounds(entity, color.getRed(), color.getGreen(), color.getBlue(), 63, 0.1);
        GlStateManager.enableDepth();
        GlStateManager.enableAlpha();
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
    }

    private static void fillEntityBounds(Entity entity, int red, int green, int blue, int alpha, double expansion) {
        float partialTicks = mc.timer.renderPartialTicks;
        double x = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partialTicks;
        double y = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partialTicks;
        double z = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partialTicks;
        AxisAlignedBB b = entity.getEntityBoundingBox()
                .expand(expansion, expansion, expansion)
                .offset(x - entity.posX, y - entity.posY, z - entity.posZ)
                .offset(-mc.getRenderManager().viewerPosX, -mc.getRenderManager().viewerPosY, -mc.getRenderManager().viewerPosZ);

        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer r = tessellator.getWorldRenderer();
        r.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        double[][] faces = {
                {b.minX, b.minY, b.minZ}, {b.minX, b.minY, b.maxZ}, {b.maxX, b.minY, b.maxZ}, {b.maxX, b.minY, b.minZ},
                {b.minX, b.maxY, b.minZ}, {b.minX, b.maxY, b.maxZ}, {b.maxX, b.maxY, b.maxZ}, {b.maxX, b.maxY, b.minZ},
                {b.minX, b.minY, b.minZ}, {b.minX, b.maxY, b.minZ}, {b.maxX, b.maxY, b.minZ}, {b.maxX, b.minY, b.minZ},
                {b.minX, b.minY, b.maxZ}, {b.minX, b.maxY, b.maxZ}, {b.maxX, b.maxY, b.maxZ}, {b.maxX, b.minY, b.maxZ},
                {b.minX, b.minY, b.minZ}, {b.minX, b.maxY, b.minZ}, {b.minX, b.maxY, b.maxZ}, {b.minX, b.minY, b.maxZ},
                {b.maxX, b.minY, b.minZ}, {b.maxX, b.maxY, b.minZ}, {b.maxX, b.maxY, b.maxZ}, {b.maxX, b.minY, b.maxZ}
        };
        for (double[] v : faces) r.pos(v[0], v[1], v[2]).color(red, green, blue, alpha).endVertex();
        tessellator.draw();
    }

    static boolean isBot(EntityPlayer player) {
        if (player == mc.thePlayer) return false;
        NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(player.getName());
        if (info == null) return true;
        if (!isHypixelScoreboard()) return false;
        if (player.getName().startsWith("§k")) return player.isInvisible();
        if (info.getResponseTime() < 1) return true;

        ScorePlayerTeam team = info.getPlayerTeam();
        if (team != null) {
            if (team.getColorSuffix().isEmpty() && team.getColorPrefix().equals("§c")) return true;
            if (!team.getColorPrefix().isEmpty()) return false;
        }
        return info.getGameProfile().getId().version() == 2;
    }

    public static boolean isTeammate(EntityPlayer player) {
        if (player == mc.thePlayer) return true;
        NetworkPlayerInfo local = mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
        if (local == null || local.getPlayerTeam() == null) return false;
        NetworkPlayerInfo other = mc.getNetHandler().getPlayerInfo(player.getUniqueID());
        return other != null && other.getPlayerTeam() != null
                && local.getPlayerTeam().getColorPrefix().equals(other.getPlayerTeam().getColorPrefix());
    }

    private static boolean hasTeamArmorStand(EntityLivingBase entity) {
        if (entity == mc.thePlayer) return true;
        NetworkPlayerInfo local = mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
        if (local == null) return false;
        ScorePlayerTeam team = local.getPlayerTeam();
        if (team == null || team.getColorPrefix().length() < 2) return false;
        Entity stand = mc.theWorld.findNearestEntityWithinAABB(EntityArmorStand.class, entity.getEntityBoundingBox(), entity);
        return stand != null && stand.getName().contains(team.getColorPrefix().substring(0, 2));
    }

    private static boolean isHypixelScoreboard() {
        if (mc.theWorld == null) return false;
        Scoreboard scoreboard = mc.theWorld.getScoreboard();
        ScoreObjective objective = scoreboard.getObjectiveInDisplaySlot(1);
        if (objective == null) return false;
        Collection<Score> scores = scoreboard.getSortedScores(objective);
        Iterator<Score> it = scores.iterator();
        if (!it.hasNext()) return false;
        Score first = it.next();
        String line = ScorePlayerTeam.formatPlayerName(scoreboard.getPlayersTeam(first.getPlayerName()), first.getPlayerName());
        return line.equals("§ewww.hypixel.ne🎂§et") || line.equals("§ewww.hypixel.ne§g§et");
    }
}
