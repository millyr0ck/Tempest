package rip.tempest.utils.render.comet;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.apache.commons.io.IOUtils;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.awt.Color;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;

import static rip.tempest.utils.Util.mc;

public final class CometGlow {
    private static final String FOLDER = "/assets/minecraft/tempest/shaders/comet/";

    public static final class Look {
        public Color first = Color.WHITE, second = Color.WHITE, hurt = Color.RED;
        public float speed = 0.35F, streaks = 2F, trail = 1F, lineWidth = 1.5F, glow = 5F, outline = 0.35F;
    }

    private final Layer mask = new Layer(true), rows = new Layer(false);
    private final FloatBuffer view = BufferUtils.createFloatBuffer(16), projection = BufferUtils.createFloatBuffer(16);
    private int maskProgram, reachProgram, cometProgram;
    private boolean failed;
    private final float[] area = new float[4];
    private double turn;
    private long lastFrame;

    public void render(List<Entity> entities, ToDoubleFunction<Entity> hurtAmount, Consumer<Entity> drawModel, Look look, float partialTicks) {
        long now = System.nanoTime();
        if (lastFrame != 0L) turn = (turn + Math.min(0.1, (now - lastFrame) / 1.0E9) * look.speed) % 1000.0;
        lastFrame = now;
        int width = mc.displayWidth, height = mc.displayHeight;
        if (failed || entities.isEmpty() || width <= 0 || height <= 0 || !ready()) return;

        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean alpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST), cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean lighting = GL11.glIsEnabled(GL11.GL_LIGHTING), texture = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        boolean depthWrites = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int sourceColor = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), targetColor = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sourceAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), targetAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int reach = Math.max(4, Math.min(32, Math.round(Math.max(look.lineWidth + 2F, look.glow * 3F))));

        GlStateManager.pushMatrix();
        try {
            drawMask(entities, hurtAmount, drawModel, width, height, partialTicks);

            set(false, GlStateManager::enableDepth, GlStateManager::disableDepth);
            set(false, GlStateManager::enableBlend, GlStateManager::disableBlend);
            set(false, GlStateManager::enableAlpha, GlStateManager::disableAlpha);
            set(false, GlStateManager::enableCull, GlStateManager::disableCull);
            set(false, GlStateManager::enableLighting, GlStateManager::disableLighting);
            GlStateManager.depthMask(true);
            GlStateManager.depthMask(false);

            rows.prepare(width, height);
            rows.clear();
            limit(width, height, reach);
            GL20.glUseProgram(reachProgram);
            number(reachProgram, "mask", 0);
            number(reachProgram, "reach", reach);
            GL20.glUniform2f(at(reachProgram, "size"), width, height);
            cover(mask.texture);

            mc.getFramebuffer().bindFramebuffer(true);
            GlStateManager.viewport(0, 0, width, height);
            set(true, GlStateManager::enableBlend, GlStateManager::disableBlend);
            GlStateManager.tryBlendFuncSeparate(GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ZERO);
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL20.glUseProgram(cometProgram);
            number(cometProgram, "rows", 0);
            number(cometProgram, "reach", reach);
            GL20.glUniform2f(at(cometProgram, "size"), width, height);
            color(cometProgram, "first", look.first);
            color(cometProgram, "second", look.second);
            color(cometProgram, "hurt", look.hurt);
            GL20.glUniform1f(at(cometProgram, "time"), (float) turn);
            GL20.glUniform1f(at(cometProgram, "streaks"), look.streaks);
            GL20.glUniform1f(at(cometProgram, "trail"), look.trail);
            GL20.glUniform1f(at(cometProgram, "lineWidth"), look.lineWidth);
            GL20.glUniform1f(at(cometProgram, "glow"), look.glow);
            GL20.glUniform1f(at(cometProgram, "outline"), look.outline);
            cover(rows.texture);
        } catch (IllegalStateException e) {
            failed = true;
            System.err.println("[Tempest] Comet could not draw: " + e.getMessage());
        } finally {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL20.glUseProgram(0);
            GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
            GlStateManager.bindTexture(0);
            mc.getFramebuffer().bindFramebuffer(true);
            mc.entityRenderer.disableLightmap();

            set(blend, GlStateManager::enableBlend, GlStateManager::disableBlend);
            set(depth, GlStateManager::enableDepth, GlStateManager::disableDepth);
            set(alpha, GlStateManager::enableAlpha, GlStateManager::disableAlpha);
            set(cull, GlStateManager::enableCull, GlStateManager::disableCull);
            set(lighting, GlStateManager::enableLighting, GlStateManager::disableLighting);
            set(texture, GlStateManager::enableTexture2D, GlStateManager::disableTexture2D);
            GlStateManager.depthMask(!depthWrites);
            GlStateManager.depthMask(depthWrites);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
            GlStateManager.tryBlendFuncSeparate(GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ZERO);
            GlStateManager.tryBlendFuncSeparate(sourceColor, targetColor, sourceAlpha, targetAlpha);
            GlStateManager.color(1F, 1F, 1F, 1F);
            mc.entityRenderer.setupOverlayRendering();
            GlStateManager.popMatrix();
        }
    }

    private void drawMask(List<Entity> entities, ToDoubleFunction<Entity> hurtAmount, Consumer<Entity> drawModel,
                          int width, int height, float partialTicks) {
        mask.prepare(width, height);
        GlStateManager.depthMask(false);
        GlStateManager.depthMask(true);
        mask.clear();

        boolean shadows = mc.gameSettings.entityShadows;
        mc.gameSettings.entityShadows = false;
        try {
            mc.entityRenderer.setupCameraTransform(partialTicks, 0);
            read(GL11.GL_MODELVIEW_MATRIX, view);
            read(GL11.GL_PROJECTION_MATRIX, projection);

            set(true, GlStateManager::enableDepth, GlStateManager::disableDepth);
            set(false, GlStateManager::enableBlend, GlStateManager::disableBlend);
            set(true, GlStateManager::enableTexture2D, GlStateManager::disableTexture2D);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.color(1F, 1F, 1F, 1F);
            GL14.glBlendEquation(GL14.GL_MAX);

            area[0] = area[1] = 1F;
            area[2] = area[3] = -1F;
            for (Entity entity : entities) {
                float[] centre = centre(entity, partialTicks);
                GL20.glUseProgram(maskProgram);
                number(maskProgram, "skin", 0);
                GL20.glUniform3f(at(maskProgram, "info"), centre[0], centre[1], (float) hurtAmount.applyAsDouble(entity));
                drawModel.accept(entity);
            }
        } finally {
            GL20.glUseProgram(0);
            GL14.glBlendEquation(GL14.GL_FUNC_ADD);
            mc.gameSettings.entityShadows = shadows;
        }
    }

    private float[] centre(Entity entity, float partialTicks) {
        RenderManager manager = mc.getRenderManager();
        float x = (float) (entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partialTicks - manager.renderPosX);
        float y = (float) (entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partialTicks - manager.renderPosY + entity.height / 2F);
        float z = (float) (entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partialTicks - manager.renderPosZ);
        float[] seen = multiply(view, new float[]{x, y, z, 1F});
        float[] clip = multiply(projection, seen);
        if (clip[3] <= 3F) {
            area[0] = area[1] = -1F;
            area[2] = area[3] = 1F;
            if (clip[3] <= 0.05F) return new float[]{0.5F, 0.5F};
        } else {
            float size = entity.height * 1.4F / clip[3], wide = size * Math.abs(projection.get(0)), high = size * Math.abs(projection.get(5));
            area[0] = Math.min(area[0], clip[0] / clip[3] - wide);
            area[1] = Math.min(area[1], clip[1] / clip[3] - high);
            area[2] = Math.max(area[2], clip[0] / clip[3] + wide);
            area[3] = Math.max(area[3], clip[1] / clip[3] + high);
        }
        return new float[]{encode(clip[0] / clip[3]), encode(clip[1] / clip[3])};
    }

    private void limit(int width, int height, int reach) {
        int left = Math.max(0, (int) ((area[0] * 0.5F + 0.5F) * width) - reach), bottom = Math.max(0, (int) ((area[1] * 0.5F + 0.5F) * height) - reach);
        int right = Math.min(width, (int) ((area[2] * 0.5F + 0.5F) * width) + reach + 1), top = Math.min(height, (int) ((area[3] * 0.5F + 0.5F) * height) + reach + 1);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(left, bottom, Math.max(0, right - left), Math.max(0, top - bottom));
    }

    private static float encode(float value) {
        return Math.max(0F, Math.min(1F, value * 0.25F + 0.5F));
    }

    private static float[] multiply(FloatBuffer matrix, float[] vector) {
        float[] out = new float[4];
        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < 4; column++) out[row] += matrix.get(column * 4 + row) * vector[column];
        }
        return out;
    }

    private static void read(int which, FloatBuffer into) {
        into.clear();
        GL11.glGetFloatv(which, into);
    }

    private static void set(boolean on, Runnable enable, Runnable disable) {
        (on ? disable : enable).run();
        (on ? enable : disable).run();
    }

    private static void cover(int texture) {
        GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
        GlStateManager.bindTexture(texture);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(0F, 0F);
        GL11.glVertex2f(1F, 0F);
        GL11.glVertex2f(1F, 1F);
        GL11.glVertex2f(0F, 1F);
        GL11.glEnd();
    }

    private static int at(int program, String name) {
        return GL20.glGetUniformLocation(program, name);
    }

    private static void number(int program, String name, int value) {
        GL20.glUniform1i(at(program, name), value);
    }

    private static void color(int program, String name, Color color) {
        GL20.glUniform3f(at(program, name), color.getRed() / 255F, color.getGreen() / 255F, color.getBlue() / 255F);
    }

    private boolean ready() {
        if (cometProgram != 0) return true;
        try {
            maskProgram = program("mask.vert", "mask.frag");
            reachProgram = program("screen.vert", "reach.frag");
            cometProgram = program("screen.vert", "comet.frag");
            return true;
        } catch (Exception e) {
            failed = true;
            System.err.println("[Tempest] Comet shaders failed to load: " + e.getMessage());
            return false;
        }
    }

    private static int program(String vertex, String fragment) throws Exception {
        int program = GL20.glCreateProgram();
        GL20.glAttachShader(program, shader(GL20.GL_VERTEX_SHADER, vertex));
        GL20.glAttachShader(program, shader(GL20.GL_FRAGMENT_SHADER, fragment));
        GL20.glLinkProgram(program);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) throw new IllegalStateException(GL20.glGetProgramInfoLog(program, 4096));
        return program;
    }

    private static int shader(int type, String name) throws Exception {
        int shader = GL20.glCreateShader(type);
        try (InputStream in = CometGlow.class.getResourceAsStream(FOLDER + name)) {
            GL20.glShaderSource(shader, IOUtils.toString(Objects.requireNonNull(in, name), StandardCharsets.UTF_8));
        }
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) throw new IllegalStateException(name + ": " + GL20.glGetShaderInfoLog(shader, 4096));
        return shader;
    }

    private static final class Layer {
        private final boolean deep;
        private int buffer, texture, depth, width, height;

        private Layer(boolean deep) {
            this.deep = deep;
        }

        private void prepare(int wide, int high) {
            if (buffer == 0 || wide != width || high != height) create(wide, high);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, buffer);
            GlStateManager.viewport(0, 0, width, height);
        }

        private void clear() {
            GlStateManager.clearColor(0F, 0F, 0F, 0F);
            GlStateManager.clearDepth(1.0);
            GlStateManager.clear(deep ? GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT : GL11.GL_COLOR_BUFFER_BIT);
        }

        private void create(int wide, int high) {
            if (buffer != 0) GL30.glDeleteFramebuffers(buffer);
            if (texture != 0) GlStateManager.deleteTexture(texture);
            if (depth != 0) GL30.glDeleteRenderbuffers(depth);
            width = wide;
            height = high;

            texture = GlStateManager.generateTexture();
            GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
            GlStateManager.bindTexture(texture);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA16, wide, high, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_SHORT, (ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager.bindTexture(0);

            buffer = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, buffer);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
            if (deep) {
                depth = GL30.glGenRenderbuffers();
                GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depth);
                GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL14.GL_DEPTH_COMPONENT24, wide, high);
                GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);
                GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, depth);
            }
            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("layer 0x" + Integer.toHexString(status));
        }
    }
}
