package rip.tempest.modules.impl.visuals;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.IBlockAccess;
import org.lwjgl.opengl.GL11;
import rip.tempest.api.events.impl.render.Render3DEvent;
import rip.tempest.api.events.impl.world.TickEvent;
import rip.tempest.api.events.impl.world.WorldLoadEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "X-Ray", category = ModuleCategory.VISUALS, description = "Shows ores and other chosen blocks through walls")
public final class XRayModule extends Module {
    public static final int NORMAL = -1, HIDDEN = 0, SHOWN = 256;
    private static final int MAX_BOXES = 2000;

    private static volatile boolean active;
    private static volatile boolean exposedOnlyNow;
    private static volatile int dimAlpha = HIDDEN;
    private static volatile boolean[] shownIds = new boolean[4096];
    private static final Map<BlockPos, Integer> found = new ConcurrentHashMap<>();

    private final NumberProperty opacity = new NumberProperty("Opacity", 20, 0, 100, 1);
    private final Property<Boolean> exposedOnly = new Property<>("Exposed Only", false);

    private final Property<Boolean> diamond = new Property<>("Diamond", true);
    private final Property<Boolean> emerald = new Property<>("Emerald", true);
    private final Property<Boolean> gold = new Property<>("Gold", true);
    private final Property<Boolean> iron = new Property<>("Iron", true);
    private final Property<Boolean> coal = new Property<>("Coal", true);
    private final Property<Boolean> redstone = new Property<>("Redstone", true);
    private final Property<Boolean> lapis = new Property<>("Lapis", true);
    private final Property<Boolean> quartz = new Property<>("Quartz", true);
    private final Property<Boolean> spawners = new Property<>("Spawners", true);
    private final Property<Boolean> lava = new Property<>("Lava", true);
    private final Property<Boolean> water = new Property<>("Water", false);
    private final Property<Boolean> mineralBlocks = new Property<>("Mineral Blocks", true);
    private final Property<Boolean> beds = new Property<>("Beds", true);
    private final Property<Boolean> obsidian = new Property<>("Obsidian", false);
    private final Property<Boolean> tnt = new Property<>("TNT", true);
    private final Property<Boolean> utility = new Property<>("Utility Blocks", true);

    private final Property<Boolean> boxes = new Property<>("Boxes", true);
    private final Property<Boolean> tracers = new Property<>("Tracers", false);
    private final NumberProperty distance = new NumberProperty("Distance", 30, () -> boxes.getValue() || tracers.getValue(), 5, 100, 1);
    private final NumberProperty lineWidth = new NumberProperty("Line Width", 1.5, () -> boxes.getValue() || tracers.getValue(), 0.5, 5, 0.1);

    private final List<BlockPos> near = new ArrayList<>();
    private final List<Integer> nearColors = new ArrayList<>();
    private long reloadAt;
    private int ticks;

    public XRayModule() {
        List<Property<Boolean>> looks = new ArrayList<>(List.of(exposedOnly, diamond, emerald, gold, iron, coal, redstone, lapis, quartz,
                spawners, lava, water, mineralBlocks, beds, obsidian, tnt, utility));
        for (Property<Boolean> property : looks) property.addValueChangeListener((old, value) -> changed());
        opacity.addValueChangeListener((old, value) -> changed());
        update();
    }

    public static boolean active() {
        return active;
    }

    public static boolean shown(Block block, IBlockAccess world, BlockPos pos) {
        return active && shownIds[Block.getIdFromBlock(block) & 4095] && (!exposedOnlyNow || exposed(world, pos));
    }

    public static int look(Block block, IBlockAccess world, BlockPos pos) {
        if (block == Blocks.air) return NORMAL;
        if (!shown(block, world, pos)) return dimAlpha;
        int color = oreColor(block);
        if (color != 0) found.put(new BlockPos(pos.getX(), pos.getY(), pos.getZ()), color);
        return SHOWN;
    }

    private static boolean exposed(IBlockAccess world, BlockPos pos) {
        for (EnumFacing side : EnumFacing.VALUES) {
            BlockPos next = new BlockPos(pos.getX() + side.getFrontOffsetX(), pos.getY() + side.getFrontOffsetY(), pos.getZ() + side.getFrontOffsetZ());
            if (!world.getBlockState(next).getBlock().isOpaqueCube()) return true;
        }
        return false;
    }

    private static int oreColor(Block block) {
        if (block == Blocks.diamond_ore) return 0x62BCDC;
        if (block == Blocks.emerald_ore) return 0x6AFA6A;
        if (block == Blocks.gold_ore) return 0xDBC769;
        if (block == Blocks.iron_ore) return 0xD8AF93;
        if (block == Blocks.coal_ore) return 0x4E4E4E;
        if (block == Blocks.redstone_ore || block == Blocks.lit_redstone_ore) return 0xD94949;
        if (block == Blocks.lapis_ore) return 0x1E70AF;
        if (block == Blocks.quartz_ore) return 0xE8E0D8;
        if (block == Blocks.mob_spawner) return 0xFF55FF;
        return 0;
    }

    private void update() {
        boolean[] ids = new boolean[4096];
        add(ids, diamond, Blocks.diamond_ore);
        add(ids, emerald, Blocks.emerald_ore);
        add(ids, gold, Blocks.gold_ore);
        add(ids, iron, Blocks.iron_ore);
        add(ids, coal, Blocks.coal_ore);
        add(ids, redstone, Blocks.redstone_ore, Blocks.lit_redstone_ore);
        add(ids, lapis, Blocks.lapis_ore);
        add(ids, quartz, Blocks.quartz_ore);
        add(ids, spawners, Blocks.mob_spawner);
        add(ids, lava, Blocks.lava, Blocks.flowing_lava);
        add(ids, water, Blocks.water, Blocks.flowing_water);
        add(ids, mineralBlocks, Blocks.diamond_block, Blocks.emerald_block, Blocks.gold_block, Blocks.iron_block, Blocks.coal_block,
                Blocks.redstone_block, Blocks.lapis_block);
        add(ids, beds, Blocks.bed);
        add(ids, obsidian, Blocks.obsidian);
        add(ids, tnt, Blocks.tnt);
        add(ids, utility, Blocks.crafting_table, Blocks.furnace, Blocks.lit_furnace, Blocks.jukebox, Blocks.enchanting_table, Blocks.brewing_stand,
                Blocks.cauldron, Blocks.anvil, Blocks.hopper, Blocks.end_portal_frame, Blocks.command_block, Blocks.bookshelf);
        shownIds = ids;
        exposedOnlyNow = exposedOnly.getValue();
        int percent = opacity.getValue().intValue();
        dimAlpha = percent <= 0 ? HIDDEN : Math.min(255, 26 + Math.round(percent * 2.29F));
    }

    private static void add(boolean[] ids, Property<Boolean> property, Block... blocks) {
        if (!property.getValue()) return;
        for (Block block : blocks) ids[Block.getIdFromBlock(block) & 4095] = true;
    }

    private void changed() {
        update();
        reloadAt = System.currentTimeMillis() + 250L;
    }

    private static void reload() {
        found.clear();
        if (mc.theWorld != null && mc.renderGlobal != null) mc.renderGlobal.loadRenderers();
    }

    @Override
    public void onEnable() {
        update();
        reloadAt = 0L;
        active = true;
        reload();
        super.onEnable();
    }

    @Override
    public void onDisable() {
        active = false;
        reload();
        near.clear();
        nearColors.clear();
        super.onDisable();
    }

    @EventLink
    public final Listener<WorldLoadEvent> onWorldLoad = event -> {
        found.clear();
        near.clear();
        nearColors.clear();
    };

    @EventLink
    public final Listener<TickEvent> onTick = event -> {
        if (mc.theWorld == null || mc.thePlayer == null) return;
        if (reloadAt != 0L && System.currentTimeMillis() >= reloadAt) {
            reloadAt = 0L;
            reload();
        }
        if (++ticks % 5 == 0) findNear();
    };

    private void findNear() {
        near.clear();
        nearColors.clear();
        if (!boxes.getValue() && !tracers.getValue()) return;
        double limit = distance.getValue() * distance.getValue();
        for (Iterator<Map.Entry<BlockPos, Integer>> it = found.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, Integer> entry = it.next();
            BlockPos pos = entry.getKey();
            if (mc.thePlayer.getDistanceSq(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > limit) continue;
            if (!shown(mc.theWorld.getBlockState(pos).getBlock(), mc.theWorld, pos)) {
                it.remove();
                continue;
            }
            if (near.size() >= MAX_BOXES) return;
            near.add(pos);
            nearColors.add(entry.getValue());
        }
    }

    @EventLink
    public final Listener<Render3DEvent> onRender3D = event -> {
        if (near.isEmpty() || mc.theWorld == null || mc.thePlayer == null) return;
        RenderManager manager = mc.getRenderManager();
        double viewX = manager.getRenderPosX(), viewY = manager.getRenderPosY(), viewZ = manager.getRenderPosZ();

        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        boolean lighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        GlStateManager.disableLighting();
        GlStateManager.disableTexture2D();
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(lineWidth.getValue().floatValue());

        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer buffer = tessellator.getWorldRenderer();

        if (boxes.getValue()) {
            buffer.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
            for (int i = 0; i < near.size(); i++) {
                BlockPos pos = near.get(i);
                box(buffer, pos.getX() - viewX, pos.getY() - viewY, pos.getZ() - viewZ, nearColors.get(i));
            }
            tessellator.draw();
        }

        if (tracers.getValue()) {
            float eye = mc.entityRenderer.applySteadyCamera(mc.timer.renderPartialTicks);
            buffer.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
            for (int i = 0; i < near.size(); i++) {
                BlockPos pos = near.get(i);
                int color = nearColors.get(i);
                point(buffer, 0.0, eye, 0.0, color);
                point(buffer, pos.getX() + 0.5 - viewX, pos.getY() + 0.5 - viewY, pos.getZ() + 0.5 - viewZ, color);
            }
            tessellator.draw();
        }

        GL11.glLineWidth(1.0F);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.enableTexture2D();
        if (lighting) GlStateManager.enableLighting();
        GlStateManager.resetColor();
        GlStateManager.popMatrix();
    };

    private static void box(WorldRenderer buffer, double x, double y, double z, int color) {
        for (int a = 0; a < 2; a++) {
            for (int b = 0; b < 2; b++) {
                point(buffer, x, y + a, z + b, color);
                point(buffer, x + 1.0, y + a, z + b, color);
                point(buffer, x + a, y, z + b, color);
                point(buffer, x + a, y + 1.0, z + b, color);
                point(buffer, x + a, y + b, z, color);
                point(buffer, x + a, y + b, z + 1.0, color);
            }
        }
    }

    private static void point(WorldRenderer buffer, double x, double y, double z, int color) {
        buffer.pos(x, y, z).color((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, 0.9F).endVertex();
    }
}
