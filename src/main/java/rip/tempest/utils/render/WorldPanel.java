package rip.tempest.utils.render;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;

import static rip.tempest.utils.Util.mc;

public final class WorldPanel {
    public enum Side {
        Above, Right, Left
    }

    private static final float CHEST = 0.65f;

    private Framebuffer canvas, screen;

    public static boolean supported() {
        return OpenGlHelper.isFramebufferEnabled();
    }

    public void begin() {
        if (canvas == null) {
            canvas = new Framebuffer(mc.displayWidth, mc.displayHeight, true);
            canvas.setFramebufferColor(0, 0, 0, 0);
            canvas.setFramebufferFilter(GL11.GL_LINEAR);
        } else if (canvas.framebufferWidth != mc.displayWidth || canvas.framebufferHeight != mc.displayHeight) {
            canvas.createBindFramebuffer(mc.displayWidth, mc.displayHeight);
            canvas.setFramebufferFilter(GL11.GL_LINEAR);
        }
        screen = mc.getFramebuffer();
        mc.setFramebuffer(canvas);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.depthMask(true);
        GlStateManager.clearColor(0, 0, 0, 1);
        canvas.framebufferClear();
        canvas.bindFramebuffer(true);
        GlStateManager.setCanvasBlend(true);
    }

    public void end() {
        GlStateManager.setCanvasBlend(false);
        mc.setFramebuffer(screen);
        screen.bindFramebuffer(true);
    }

    public static void place(Entity entity, Side side, double above, double gap, double lift, double tilt) {
        float partialTicks = mc.timer.renderPartialTicks;
        double x = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partialTicks - mc.getRenderManager().renderPosX;
        double y = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partialTicks - mc.getRenderManager().renderPosY;
        double z = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partialTicks - mc.getRenderManager().renderPosZ;

        GlStateManager.translate(x, y + lift + (side == Side.Above ? entity.height + above : entity.height * CHEST), z);
        GlStateManager.rotate(-mc.getRenderManager().playerViewY, 0, 1, 0);
        GlStateManager.rotate(mc.getRenderManager().playerViewX, 1, 0, 0);
        if (side == Side.Above) return;

        float out = side == Side.Right ? -1 : 1;
        GlStateManager.translate(out * (entity.width / 2 + gap), 0, 0);
        GlStateManager.rotate((float) (-out * tilt), 0, 1, 0);
    }

    public static void shiftBeside(Side side, float halfWidth, float centerY) {
        if (side == Side.Above) return;
        GlStateManager.translate(side == Side.Right ? halfWidth : -halfWidth, -centerY, 0);
    }

    public void draw(Entity entity, float x, float y, float width, float height, float margin, int scaleFactor,
                     Side side, double gap, double lift, double tilt, float size, boolean throughWalls) {
        if (canvas == null || width <= 0 || height <= 0) return;

        float left = side == Side.Right ? 0 : side == Side.Left ? -width : -width / 2;
        float top = side == Side.Above ? -height : -height / 2;
        float u0 = (x - margin) * scaleFactor / canvas.framebufferWidth;
        float u1 = (x + width + margin) * scaleFactor / canvas.framebufferWidth;
        float v0 = 1 - (y - margin) * scaleFactor / canvas.framebufferHeight;
        float v1 = 1 - (y + height + margin) * scaleFactor / canvas.framebufferHeight;

        GlStateManager.pushMatrix();
        place(entity, side, gap, gap, lift, tilt);
        GlStateManager.scale(-size, -size, size);
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.disableAlpha();
        GlStateManager.depthMask(false);
        if (throughWalls) GlStateManager.disableDepth();
        else GlStateManager.enableDepth();
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.color(1, 1, 1, 1);
        canvas.bindFramebufferTexture();

        WorldRenderer renderer = Tessellator.getInstance().getWorldRenderer();
        renderer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        renderer.pos(left - margin, top + height + margin, 0).tex(u0, v1).endVertex();
        renderer.pos(left + width + margin, top + height + margin, 0).tex(u1, v1).endVertex();
        renderer.pos(left + width + margin, top - margin, 0).tex(u1, v0).endVertex();
        renderer.pos(left - margin, top - margin, 0).tex(u0, v0).endVertex();
        Tessellator.getInstance().draw();

        canvas.unbindFramebufferTexture();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.enableAlpha();
        GlStateManager.enableCull();
        GlStateManager.popMatrix();
    }
}
