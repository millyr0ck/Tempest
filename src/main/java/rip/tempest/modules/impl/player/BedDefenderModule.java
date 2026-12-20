package rip.tempest.modules.impl.player;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.block.*;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.network.play.client.C0BPacketEntityAction;
import net.minecraft.util.*;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Vector2f;
import rip.tempest.api.events.impl.game.PreUpdateEvent;
import rip.tempest.api.events.impl.render.Render3DEvent;
import rip.tempest.api.notifications.NotificationManager;
import rip.tempest.api.notifications.NotificationType;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.processes.ColorProcess;
import rip.tempest.processes.RotationProcess;
import rip.tempest.processes.SlotProcess;
import rip.tempest.utils.client.Timer;
import rip.tempest.utils.mc.PacketUtils;
import rip.tempest.utils.mc.RayCastUtils;
import rip.tempest.utils.mc.RotationUtils;
import rip.tempest.utils.misc.MovementFix;
import rip.tempest.utils.render.RenderUtils;

import java.awt.Color;
import java.util.*;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Bed Defender", category = ModuleCategory.PLAYER)
public final class BedDefenderModule extends Module {

    private final ModeProperty<Layout> layout = new ModeProperty<>("Layout", Layout.Auto);
    private final NumberProperty maxLayers = new NumberProperty("Max Layers", 3, () -> layout.getValue() == Layout.Auto, 1, 3, 1);
    private final ModeProperty<Pick> single = new ModeProperty<>("Material", Pick.Best, () -> layout.getValue() == Layout.Single);
    private final Property<Boolean> fallback = new Property<>("Fill Gaps With Anything", true);
    private final NumberProperty bedRange = new NumberProperty("Bed Range", 6, 3, 12, 0.5);
    private final NumberProperty reach = new NumberProperty("Reach", 4.5, 3, 6, 0.1);
    private final NumberProperty delay = new NumberProperty("Place Delay", 60, 0, 500, 10);
    private final NumberProperty rotationSpeed = new NumberProperty("Rotation Speed", 10, 1, 10, 0.5);
    private final Property<Boolean> raycast = new Property<>("Raycast Check", true);
    private final Property<Boolean> movementFix = new Property<>("Movement Fix", true);
    private final Property<Boolean> silentSwap = new Property<>("Silent Swap", true);
    private final ModeProperty<Finish> finish = new ModeProperty<>("When Done", Finish.Disable);
    private final Property<Boolean> render = new Property<>("Render Plan", true);

    private BlockPos bed, bedOther;
    private World bedWorld;
    private final List<Spot> plan = new ArrayList<>();
    private Spot aiming;
    private final Timer placeTimer = new Timer();
    private int placed;
    private boolean warned;

    @Override
    public void onEnable() {
        bed = bedOther = null;
        bedWorld = null;
        plan.clear();
        aiming = null;
        placed = 0;
        warned = false;
        super.onEnable();
    }

    @Override
    public void onDisable() {
        aiming = null;
        plan.clear();
        SlotProcess.swapBack();
        super.onDisable();
    }

    @EventLink
    public final Listener<PreUpdateEvent> onPreUpdate = event -> {
        setSuffix(layout.getValue().toString());
        if (mc.thePlayer == null || mc.theWorld == null || mc.currentScreen instanceof GuiContainer) return;

        if (!locateBed()) {
            idle();
            if (!warned) {
                warned = true;
                NotificationManager.post(NotificationType.WARNING, "Bed Defender", "No bed within range.");
                if (finish.getValue() == Finish.Disable) toggle();
            }
            return;
        }

        buildPlan();

        if (aiming != null && aiming.open()) {
            tryPlace(aiming);
        }

        aiming = nextSpot();
        if (aiming == null) {
            idle();
            if (plan.stream().noneMatch(Spot::open)) {
                if (placed > 0 || finish.getValue() == Finish.Disable) {
                    NotificationManager.post(NotificationType.SUCCESS, "Bed Defender",
                            placed > 0 ? "Bed covered, " + placed + " blocks placed." : "Bed is already covered.");
                    placed = 0;
                }
                if (finish.getValue() == Finish.Disable) toggle();
            }
            return;
        }

        Vector2f look = RotationUtils.calculate(aiming.hit);
        RotationProcess.setRotations(look, rotationSpeed.getValue(), movementFix.getValue() ? MovementFix.NORMAL : MovementFix.OFF);
    };

    @EventLink
    public final Listener<Render3DEvent> onRender3D = event -> {
        if (!render.getValue() || plan.isEmpty() || mc.theWorld == null) return;
        RenderManager rm = mc.getRenderManager();

        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.disableCull();
        GlStateManager.depthMask(false);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(1.5f);

        Color accent = ColorProcess.getColor();
        for (Spot spot : plan) {
            if (!spot.open()) continue;
            boolean current = spot == aiming;
            Color c = current ? accent : spot.tier.tint;
            double x = spot.pos.getX() - rm.getRenderPosX(), y = spot.pos.getY() - rm.getRenderPosY(), z = spot.pos.getZ() - rm.getRenderPosZ();
            double in = current ? 0.0 : 0.08;
            AxisAlignedBB box = new AxisAlignedBB(x + in, y + in, z + in, x + 1 - in, y + 1 - in, z + 1 - in);
            GlStateManager.color(c.getRed() / 255f, c.getGreen() / 255f, c.getBlue() / 255f, current ? 0.30f : 0.12f);
            RenderUtils.drawBoundingBox(box);
            GlStateManager.color(c.getRed() / 255f, c.getGreen() / 255f, c.getBlue() / 255f, current ? 0.95f : 0.55f);
            RenderUtils.drawOutlinedBoundingBox(box);
        }

        GL11.glLineWidth(1f);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableDepth();
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.popMatrix();
    };

    private boolean locateBed() {
        if (bedWorld != mc.theWorld) {
            bed = bedOther = null;
            bedWorld = mc.theWorld;
        }
        if (bed != null) {
            boolean intact = mc.theWorld.getBlockState(bed).getBlock() instanceof BlockBed;
            boolean near = mc.thePlayer.getDistanceSq(bed) < 24 * 24;
            if (intact && near) return true;
            bed = bedOther = null;
        }

        BlockPos feet = new BlockPos(mc.thePlayer);
        int r = (int) Math.ceil(bedRange.getValue());
        double best = bedRange.getValue() * bedRange.getValue();
        for (BlockPos p : BlockPos.getAllInBox(feet.add(-r, -3, -r), feet.add(r, 3, r))) {
            IBlockState state = mc.theWorld.getBlockState(p);
            if (!(state.getBlock() instanceof BlockBed)) continue;
            double d = mc.thePlayer.getDistanceSq(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
            if (d > best) continue;
            best = d;
            EnumFacing facing = state.getValue(BlockBed.FACING);
            boolean head = state.getValue(BlockBed.PART) == BlockBed.EnumPartType.HEAD;
            bed = new BlockPos(p);
            bedOther = bed.offset(head ? facing.getOpposite() : facing);
        }
        if (bed != null) warned = false;
        return bed != null;
    }

    private void buildPlan() {
        Tier[] layers = layerTiers();
        Map<BlockPos, Spot> keep = new HashMap<>();
        for (Spot s : plan) keep.put(s.pos, s);
        plan.clear();

        int n = layers.length;
        BlockPos min = new BlockPos(Math.min(bed.getX(), bedOther.getX()) - n, bed.getY(), Math.min(bed.getZ(), bedOther.getZ()) - n);
        BlockPos max = new BlockPos(Math.max(bed.getX(), bedOther.getX()) + n, bed.getY() + n, Math.max(bed.getZ(), bedOther.getZ()) + n);

        for (BlockPos raw : BlockPos.getAllInBox(min, max)) {
            BlockPos p = new BlockPos(raw);
            int shell = Math.min(steps(p, bed), steps(p, bedOther));
            if (shell < 1 || shell > n) continue;
            Spot s = keep.getOrDefault(p, new Spot(p));
            s.shell = shell;
            s.tier = layers[shell - 1];
            plan.add(s);
        }
        plan.sort(Comparator.<Spot>comparingInt(s -> s.shell).thenComparingInt(s -> s.pos.getY()));
    }

    private static int steps(BlockPos p, BlockPos foot) {
        int up = p.getY() - foot.getY();
        if (up < 0) return Integer.MAX_VALUE;
        return Math.abs(p.getX() - foot.getX()) + Math.abs(p.getZ() - foot.getZ()) + up;
    }

    private Tier[] layerTiers() {
        EnumMap<Tier, Integer> stock = stock();
        List<Tier> have = new ArrayList<>();
        for (Tier t : Tier.STRONGEST_FIRST) if (stock.getOrDefault(t, 0) > 0) have.add(t);
        Tier strongest = have.isEmpty() ? Tier.WOOL : have.get(0);

        switch (layout.getValue()) {
            case Single: {
                Tier t = single.getValue().tier;
                return new Tier[]{t == null ? strongest : t};
            }
            case WoodWool:
                return new Tier[]{Tier.WOOD, Tier.WOOL};
            case HardWool:
                return new Tier[]{stock.getOrDefault(Tier.END_STONE, 0) > 0 ? Tier.END_STONE : Tier.WOOD, Tier.WOOL};
            case Fortress:
                return new Tier[]{Tier.OBSIDIAN, stock.getOrDefault(Tier.END_STONE, 0) > 0 ? Tier.END_STONE : Tier.WOOD, Tier.WOOL};
            default: {
                int count = Math.max(1, Math.min(maxLayers.getValue().intValue(), have.size()));
                Tier[] out = new Tier[count];
                for (int i = 0; i < count; i++) out[i] = have.isEmpty() ? Tier.WOOL : have.get(i);
                return out;
            }
        }
    }

    private EnumMap<Tier, Integer> stock() {
        EnumMap<Tier, Integer> map = new EnumMap<>(Tier.class);
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.thePlayer.inventory.getStackInSlot(i);
            Tier t = Tier.of(s);
            if (t != null) map.merge(t, s.stackSize, Integer::sum);
        }
        return map;
    }

    private int slotFor(Tier want) {
        int slot = largestStack(want);
        if (slot != -1 || !fallback.getValue()) return slot;
        for (Tier t : Tier.STRONGEST_FIRST) if (t.strength < want.strength && (slot = largestStack(t)) != -1) return slot;
        for (Tier t : Tier.STRONGEST_FIRST) if (t.strength > want.strength && (slot = largestStack(t)) != -1) return slot;
        return -1;
    }

    private int largestStack(Tier tier) {
        int best = -1, size = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.thePlayer.inventory.getStackInSlot(i);
            if (Tier.of(s) == tier && s.stackSize > size) {
                size = s.stackSize;
                best = i;
            }
        }
        return best;
    }

    private Spot nextSpot() {
        Vec3 eye = mc.thePlayer.getPositionEyes(1f);
        double reachSq = reach.getValue() * reach.getValue();
        int shell = -1;
        Spot best = null;
        double bestDist = Double.MAX_VALUE;

        for (Spot s : plan) {
            if (!s.open()) continue;
            if (shell != -1 && s.shell > shell) break;
            if (slotFor(s.tier) == -1) continue;
            if (!mc.theWorld.checkNoEntityCollision(new AxisAlignedBB(s.pos, s.pos.add(1, 1, 1)))) continue;
            if (!findSupport(s, eye, reachSq)) continue;
            double d = eye.squareDistanceTo(s.hit) + s.pos.getY() * 0.01;
            if (shell == -1) shell = s.shell;
            if (d < bestDist) {
                bestDist = d;
                best = s;
            }
        }
        return best;
    }

    private boolean findSupport(Spot s, Vec3 eye, double reachSq) {
        double bestDist = Double.MAX_VALUE;
        s.against = null;
        for (EnumFacing dir : EnumFacing.values()) {
            BlockPos n = s.pos.offset(dir);
            if (!solid(n)) continue;
            EnumFacing side = dir.getOpposite();
            Vec3i v = side.getDirectionVec();
            Vec3 hit = new Vec3(n.getX() + 0.5 + v.getX() * 0.5, n.getY() + 0.5 + v.getY() * 0.5, n.getZ() + 0.5 + v.getZ() * 0.5);
            double facing = (eye.xCoord - hit.xCoord) * v.getX() + (eye.yCoord - hit.yCoord) * v.getY() + (eye.zCoord - hit.zCoord) * v.getZ();
            if (facing <= 0) continue;
            double d = eye.squareDistanceTo(hit);
            if (d > reachSq || d >= bestDist) continue;
            bestDist = d;
            s.against = n;
            s.side = side;
            s.hit = hit;
        }
        return s.against != null;
    }

    private void tryPlace(Spot s) {
        if (s.against == null || !placeTimer.hasTimeElapsed(delay.getValue())) return;

        Vec3 hit = s.hit;
        if (raycast.getValue()) {
            Vector2f rot = RotationProcess.rotations != null ? RotationProcess.rotations
                    : new Vector2f(mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch);
            MovingObjectPosition mop = RayCastUtils.rayCast(rot, reach.getValue());
            if (mop == null || mop.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
                    || !s.against.equals(mop.getBlockPos()) || mop.sideHit != s.side) return;
            hit = mop.hitVec;
        }

        int slot = slotFor(s.tier);
        if (slot == -1) return;
        SlotProcess.swap(slot, silentSwap.getValue());
        ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);

        boolean sneak = usable(s.against) && !mc.thePlayer.isSneaking();
        boolean held = mc.thePlayer.movementInput.sneak;
        if (sneak) {
            PacketUtils.sendPacket(new C0BPacketEntityAction(mc.thePlayer, C0BPacketEntityAction.Action.START_SNEAKING));
            mc.thePlayer.movementInput.sneak = true;
        }
        boolean ok = mc.playerController.onPlayerRightClick(mc.thePlayer, mc.theWorld, stack, s.against, s.side, hit);
        if (sneak) {
            mc.thePlayer.movementInput.sneak = held;
            PacketUtils.sendPacket(new C0BPacketEntityAction(mc.thePlayer, C0BPacketEntityAction.Action.STOP_SNEAKING));
        }

        if (ok) {
            PacketUtils.sendPacket(new C0APacketAnimation());
            if (stack.stackSize <= 0) mc.thePlayer.inventory.mainInventory[slot] = null;
            placed++;
            placeTimer.reset();
        }
    }

    private void idle() {
        aiming = null;
        if (SlotProcess.isActive()) SlotProcess.swapBack();
    }

    private static boolean solid(BlockPos p) {
        Block b = mc.theWorld.getBlockState(p).getBlock();
        return b.getMaterial() != Material.air && !b.getMaterial().isLiquid() && !b.isReplaceable(mc.theWorld, p);
    }

    private static boolean usable(BlockPos p) {
        Block b = mc.theWorld.getBlockState(p).getBlock();
        return b instanceof BlockBed || b instanceof BlockContainer || b instanceof BlockWorkbench || b instanceof BlockDoor
                || b instanceof BlockTrapDoor || b instanceof BlockFenceGate || b instanceof BlockButton || b instanceof BlockLever
                || b instanceof BlockAnvil || b instanceof BlockNote || b instanceof BlockRedstoneDiode;
    }

    private static final class Spot {
        final BlockPos pos;
        int shell;
        Tier tier;
        BlockPos against;
        EnumFacing side;
        Vec3 hit;

        Spot(BlockPos pos) {
            this.pos = pos;
        }

        boolean open() {
            return !solid(pos) && !(mc.theWorld.getBlockState(pos).getBlock() instanceof BlockBed);
        }
    }

    private enum Tier {
        OBSIDIAN(5, new Color(120, 70, 200)),
        END_STONE(4, new Color(230, 225, 160)),
        WOOD(3, new Color(190, 140, 80)),
        CLAY(2, new Color(200, 110, 80)),
        WOOL(1, new Color(240, 240, 240));

        static final Tier[] STRONGEST_FIRST = values();
        final int strength;
        final Color tint;

        Tier(int strength, Color tint) {
            this.strength = strength;
            this.tint = tint;
        }

        static Tier of(ItemStack s) {
            if (s == null || s.stackSize <= 0 || !(s.getItem() instanceof ItemBlock)) return null;
            Block b = ((ItemBlock) s.getItem()).getBlock();
            if (b == Blocks.obsidian) return OBSIDIAN;
            if (b == Blocks.end_stone) return END_STONE;
            if (b == Blocks.planks || b == Blocks.log || b == Blocks.log2) return WOOD;
            if (b == Blocks.hardened_clay || b == Blocks.stained_hardened_clay) return CLAY;
            if (b == Blocks.wool) return WOOL;
            return null;
        }
    }

    public enum Layout {
        Auto("Auto"),
        Single("Single Layer"),
        WoodWool("Wood + Wool"),
        HardWool("End Stone + Wool"),
        Fortress("Obsidian + End Stone + Wool");

        private final String name;

        Layout(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public enum Pick {
        Best("Best Available", null),
        Wool("Wool", Tier.WOOL),
        Clay("Clay", Tier.CLAY),
        Wood("Wood", Tier.WOOD),
        EndStone("End Stone", Tier.END_STONE),
        Obsidian("Obsidian", Tier.OBSIDIAN);

        private final String name;
        private final Tier tier;

        Pick(String name, Tier tier) {
            this.name = name;
            this.tier = tier;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public enum Finish {
        Disable("Disable"),
        Watch("Keep Patching");

        private final String name;

        Finish(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }
}
