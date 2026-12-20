package rip.tempest.modules.impl.movement;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.MovingObjectPosition;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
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
import rip.tempest.utils.mc.PacketTeleport;
import rip.tempest.utils.render.RenderUtils;

import java.awt.Color;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Click TP", category = ModuleCategory.MOVEMENT, description = "Teleport to the block you're looking at")
public final class ClickTPModule extends Module {
    private final ModeProperty<Button> button = new ModeProperty<>("Button", Button.Middle);
    private final Property<Boolean> sneakOnly = new Property<>("Only While Sneaking", false);
    private final NumberProperty range = new NumberProperty("Range", 80, 5, 250, 5);
    private final NumberProperty packetStep = new NumberProperty("Packet Step", 8.5, 1, 9.9, 0.1);
    private final Property<Boolean> showTarget = new Property<>("Show Target", true);

    public enum Button {
        Middle(2), Right(1);

        private final int id;

        Button(int id) {
            this.id = id;
        }
    }

    private boolean wasDown;
    private BlockPos aimed;

    @EventLink
    public final Listener<PreUpdateEvent> onPreUpdate = event -> {
        setSuffix(button.getValue().name());
        if (mc.thePlayer == null || mc.theWorld == null) return;
        aimed = findSpot();

        boolean down = mc.currentScreen == null && Mouse.isButtonDown(button.getValue().id);
        boolean clicked = down && !wasDown;
        wasDown = down;
        if (!clicked || (sneakOnly.getValue() && !mc.thePlayer.isSneaking())) return;

        if (aimed == null) {
            NotificationManager.post(NotificationType.WARNING, "Click TP", "No safe spot there");
            return;
        }
        int maxPackets = (int) Math.ceil(range.getValue() * 2 / packetStep.getValue()) + 8;
        if (!PacketTeleport.to(aimed.getX() + 0.5, aimed.getY(), aimed.getZ() + 0.5, packetStep.getValue(), maxPackets)) {
            NotificationManager.post(NotificationType.WARNING, "Click TP", "Couldn't find a path there");
        }
    };

    private BlockPos findSpot() {
        MovingObjectPosition hit = mc.thePlayer.rayTrace(range.getValue(), 1F);
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return null;
        BlockPos block = hit.getBlockPos();
        BlockPos feet = hit.sideHit == EnumFacing.UP ? block.up() : block.offset(hit.sideHit);
        if (hit.sideHit != EnumFacing.UP) {
            for (int i = 0; i < 8 && feet.getY() > 0 && mc.theWorld.isAirBlock(feet.down()); i++) feet = feet.down();
            if (mc.theWorld.isAirBlock(feet.down())) return null;
        }
        return standable(feet) ? feet : null;
    }

    private static boolean standable(BlockPos feet) {
        return passable(feet) && passable(feet.up());
    }

    private static boolean passable(BlockPos pos) {
        return mc.theWorld.getBlockState(pos).getBlock().getCollisionBoundingBox(mc.theWorld, pos, mc.theWorld.getBlockState(pos)) == null;
    }

    @EventLink
    public final Listener<Render3DEvent> onRender3D = event -> {
        if (!showTarget.getValue() || aimed == null) return;
        if (sneakOnly.getValue() && !mc.thePlayer.isSneaking()) return;
        RenderManager rm = mc.getRenderManager();
        Color c = ColorProcess.getColor();
        double x = aimed.getX() - rm.getRenderPosX(), y = aimed.getY() - rm.getRenderPosY(), z = aimed.getZ() - rm.getRenderPosZ();
        AxisAlignedBB body = new AxisAlignedBB(x + 0.2, y, z + 0.2, x + 0.8, y + 1.8, z + 0.8);
        AxisAlignedBB pad = new AxisAlignedBB(x, y, z, x + 1, y + 0.02, z + 1);

        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.disableCull();
        GlStateManager.depthMask(false);
        GL11.glLineWidth(1.5F);
        GlStateManager.color(c.getRed() / 255F, c.getGreen() / 255F, c.getBlue() / 255F, 0.25F);
        RenderUtils.drawBoundingBox(pad);
        GlStateManager.color(c.getRed() / 255F, c.getGreen() / 255F, c.getBlue() / 255F, 0.8F);
        RenderUtils.drawOutlinedBoundingBox(pad);
        GlStateManager.color(c.getRed() / 255F, c.getGreen() / 255F, c.getBlue() / 255F, 0.45F);
        RenderUtils.drawOutlinedBoundingBox(body);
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
        aimed = null;
        wasDown = false;
        super.onDisable();
    }
}
