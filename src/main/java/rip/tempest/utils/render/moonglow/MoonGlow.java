package rip.tempest.utils.render.moonglow;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import org.apache.commons.io.IOUtils;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

import static rip.tempest.utils.Util.mc;

public final class MoonGlow {
    private static final float[] CURVE = sampleCurve(1.0F, 0.3F, 0.25F, 1.0F, 0.6F, 1.0F);
    private static final int[] KAWASE_DIVISORS = {1, 2, 4, 8, 16, 32};
    private static final int RG16 = GL30.GL_RG16, RGBA16F = GL30.GL_RGBA16F;

    public static final MoonGlow INSTANCE = new MoonGlow();

    public static final class Settings {
        public int radius = 16;
        public boolean bloom;
        public int kawaseIterations = 2;
        public float kawaseOffset = 3.0F;
        public float kawaseExposure = 1.0F;
        public int bloomLevels = 5;
        public float bloomSpread = 2.0F;
        public float bloomIntensity = 1.0F;
        public float bloomOpacity = 0.3F;
        public boolean cutEntity;
        public boolean distanceScale;
        public float fullRadiusDistance = 8.0F;
        public int minRadius = 2;
    }

    private Program silhouette, floodBase, flood, outline, glowDown, glowUp, bloomDown, bloomUp, bloomComposite, blit;
    private boolean broken;

    private final Fbo scene = new Fbo(GL11.GL_RGBA8, GL11.GL_NEAREST, GL12.GL_CLAMP_TO_EDGE, true);
    private Fbo floodA = new Fbo(RG16, GL11.GL_NEAREST, GL12.GL_CLAMP_TO_EDGE, false);
    private Fbo floodB = new Fbo(RG16, GL11.GL_NEAREST, GL12.GL_CLAMP_TO_EDGE, false);
    private final Fbo band = new Fbo(GL11.GL_RGBA8, GL11.GL_NEAREST, GL12.GL_CLAMP_TO_EDGE, false);

    private final Fbo kawaseOut = new Fbo(GL11.GL_RGBA8, GL11.GL_LINEAR, GL12.GL_CLAMP_TO_EDGE, false);
    private final Fbo kawaseHalf = new Fbo(GL11.GL_RGBA8, GL11.GL_LINEAR, GL12.GL_CLAMP_TO_EDGE, false);
    private final Fbo[] kawaseLevels = new Fbo[KAWASE_DIVISORS.length];

    private final Fbo bloomOut = new Fbo(GL11.GL_RGBA8, GL11.GL_LINEAR, GL12.GL_CLAMP_TO_EDGE, false);
    private final Fbo[] bloomDownLevels = new Fbo[9];
    private final Fbo[] bloomUpLevels = new Fbo[9];

    private final FloatBuffer projection = BufferUtils.createFloatBuffer(16);

    private MoonGlow() {
        for (int i = 0; i < kawaseLevels.length; i++) {
            kawaseLevels[i] = new Fbo(GL11.GL_RGBA8, GL11.GL_LINEAR, GL14.GL_MIRRORED_REPEAT, false);
        }
        for (int i = 0; i < bloomDownLevels.length; i++) {
            bloomDownLevels[i] = new Fbo(RGBA16F, GL11.GL_LINEAR, GL12.GL_CLAMP_TO_EDGE, false);
            bloomUpLevels[i] = new Fbo(RGBA16F, GL11.GL_LINEAR, GL12.GL_CLAMP_TO_EDGE, false);
        }
    }

    public void render(List<Entity> entities, ToIntFunction<Entity> colorOf, Consumer<Entity> drawModel,
                       Settings s, float partialTicks) {
        if (broken || entities.isEmpty() || s.radius <= 0) return;
        if (silhouette == null && !load()) return;

        int w = mc.displayWidth, h = mc.displayHeight;
        if (w <= 0 || h <= 0) return;

        boolean blendWas = GL11.glIsEnabled(GL11.GL_BLEND), depthWas = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean alphaWas = GL11.glIsEnabled(GL11.GL_ALPHA_TEST), cullWas = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean lightingWas = GL11.glIsEnabled(GL11.GL_LIGHTING), textureWas = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        boolean depthMaskWas = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);

        GlStateManager.pushMatrix();
        try {
            drawSilhouettes(entities, colorOf, drawModel, w, h, partialTicks);

            force(false, GlStateManager::enableDepth, GlStateManager::disableDepth);
            force(false, GlStateManager::enableBlend, GlStateManager::disableBlend);
            force(false, GlStateManager::enableAlpha, GlStateManager::disableAlpha);
            force(false, GlStateManager::enableCull, GlStateManager::disableCull);
            force(false, GlStateManager::enableLighting, GlStateManager::disableLighting);
            GlStateManager.depthMask(false);

            jumpFlood(s, w, h);
            Fbo glow = s.bloom ? bloom(s, w, h) : kawase(s, w, h);
            composite(glow, s.bloom, w, h);
        } finally {
            GL20.glUseProgram(0);
            unbind(4);
            unbind(3);
            GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
            GlStateManager.bindTexture(0);
            mc.getFramebuffer().bindFramebuffer(true);
            mc.entityRenderer.disableLightmap();

            force(blendWas, GlStateManager::enableBlend, GlStateManager::disableBlend);
            force(depthWas, GlStateManager::enableDepth, GlStateManager::disableDepth);
            force(alphaWas, GlStateManager::enableAlpha, GlStateManager::disableAlpha);
            force(cullWas, GlStateManager::enableCull, GlStateManager::disableCull);
            force(lightingWas, GlStateManager::enableLighting, GlStateManager::disableLighting);
            force(textureWas, GlStateManager::enableTexture2D, GlStateManager::disableTexture2D);
            GlStateManager.depthMask(!depthMaskWas);
            GlStateManager.depthMask(depthMaskWas);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
            GlStateManager.tryBlendFuncSeparate(GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ZERO);
            GlStateManager.tryBlendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
            GlStateManager.color(1, 1, 1, 1);

            mc.entityRenderer.setupOverlayRendering();
            GlStateManager.popMatrix();
        }
    }

    private static void force(boolean on, Runnable enable, Runnable disable) {
        if (on) {
            disable.run();
            enable.run();
        } else {
            enable.run();
            disable.run();
        }
    }

    private void drawSilhouettes(List<Entity> entities, ToIntFunction<Entity> colorOf, Consumer<Entity> drawModel,
                                 int w, int h, float partialTicks) {
        scene.ensure(w, h);
        scene.bind();
        GlStateManager.depthMask(false);
        GlStateManager.depthMask(true);
        GlStateManager.clearColor(0, 0, 0, 0);
        GlStateManager.clearDepth(1.0D);
        GlStateManager.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);

        boolean shadows = mc.gameSettings.entityShadows;
        mc.gameSettings.entityShadows = false;
        try {
            mc.entityRenderer.setupCameraTransform(partialTicks, 0);
            projection.clear();
            GL11.glGetFloatv(GL11.GL_PROJECTION_MATRIX, projection);

            force(true, GlStateManager::enableDepth, GlStateManager::disableDepth);
            force(false, GlStateManager::enableBlend, GlStateManager::disableBlend);
            force(true, GlStateManager::enableTexture2D, GlStateManager::disableTexture2D);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.depthMask(false);
            GlStateManager.depthMask(true);
            GlStateManager.color(1, 1, 1, 1);

            for (Entity entity : entities) {
                int rgb = colorOf.applyAsInt(entity);
                silhouette.use();
                silhouette.set1i("tex", 0);
                silhouette.set3f("color", (rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F);
                drawModel.accept(entity);
            }
        } finally {
            GL20.glUseProgram(0);
            mc.gameSettings.entityShadows = shadows;
        }
    }

    private void jumpFlood(Settings s, int w, int h) {
        floodA.ensure(w, h);
        floodB.ensure(w, h);
        band.ensure(w, h);

        bindTex(0, scene.texture);
        floodBase.use();
        floodBase.set1i("tex", 0);
        draw(floodA);

        for (int jump = Integer.highestOneBit(s.radius); jump > 0; jump >>= 1) {
            bindTex(0, floodA.texture);
            flood.use();
            flood.set1i("tex", 0);
            flood.set2f("size", w, h);
            flood.set1f("jumpDist", jump);
            draw(floodB);
            Fbo swap = floodA;
            floodA = floodB;
            floodB = swap;
        }

        bindTex(0, scene.texture);
        bindTex(3, floodA.texture);
        bindTex(4, scene.depthTexture);
        outline.use();
        outline.set1i("tex", 0);
        outline.set1i("stencilTex", 3);
        outline.set1i("depthTex", 4);
        outline.set1fv("bezierSamples", CURVE);
        outline.set1f("radius", s.radius);
        outline.set2f("texelSize", 1F / w, 1F / h);
        outline.set1i("scaleEnabled", s.distanceScale ? 1 : 0);
        outline.set1f("scaleReference", s.fullRadiusDistance);
        outline.set1f("scaleMinRadius", s.minRadius);
        outline.set4f("projection", projection.get(0), projection.get(5), projection.get(10), projection.get(14));
        draw(band);
        unbind(4);
        unbind(3);
    }

    private Fbo kawase(Settings s, int w, int h) {
        int iterations = Math.max(1, Math.min(5, s.kawaseIterations));
        kawaseOut.ensure(w, h);
        kawaseHalf.ensure(w / 2, h / 2);
        for (int i = 0; i < kawaseLevels.length; i++) {
            kawaseLevels[i].ensure(w / KAWASE_DIVISORS[i], h / KAWASE_DIVISORS[i]);
        }

        bindTex(0, band.texture);
        glowDown.use();
        glowDown.set1i("tex", 0);
        glowDown.set2f("texelSize", 1F / kawaseHalf.width, 1F / kawaseHalf.height);
        glowDown.set1f("offset", s.kawaseOffset);
        draw(kawaseHalf);

        for (int i = iterations; i > 0; i--) {
            Fbo source = i == iterations ? kawaseHalf : kawaseLevels[i];
            Fbo target = i == 1 ? kawaseOut : kawaseLevels[i - 1];
            boolean last = target == kawaseOut;
            bindTex(0, source.texture);
            bindTex(3, scene.texture);
            glowUp.use();
            glowUp.set1i("tex", 0);
            glowUp.set1i("stencil", 3);
            glowUp.set2f("texelSize", 1F / target.width, 1F / target.height);
            glowUp.set1f("offset", s.kawaseOffset);
            glowUp.set1f("alpha", last ? s.kawaseExposure : 1F);
            glowUp.set1i("doStencil", last && s.cutEntity ? 1 : 0);
            draw(target);
        }
        unbind(3);
        return kawaseOut;
    }

    private Fbo bloom(Settings s, int w, int h) {
        int levels = Math.max(1, Math.min(8, s.bloomLevels));
        while (levels > 1 && Math.min(w, h) >> levels < 2) levels--;

        float weight = 0;
        for (int i = 0; i < levels; i++) weight += (float) Math.pow(s.bloomSpread, i);
        float intensity = s.bloomIntensity * 60F / weight;

        bloomOut.ensure(w, h);
        for (int i = 1; i <= levels; i++) {
            bloomDownLevels[i].ensure(Math.max(2, w >> i), Math.max(2, h >> i));
            if (i < levels) bloomUpLevels[i].ensure(Math.max(2, w >> i), Math.max(2, h >> i));
        }

        for (int i = 1; i <= levels; i++) {
            boolean first = i == 1;
            int srcTex = first ? band.texture : bloomDownLevels[i - 1].texture;
            int srcW = first ? w : bloomDownLevels[i - 1].width, srcH = first ? h : bloomDownLevels[i - 1].height;
            bindTex(0, srcTex);
            bloomDown.use();
            bloomDown.set1i("tex", 0);
            bloomDown.set2f("texelSize", 1F / srcW, 1F / srcH);
            bloomDown.set1i("premultiply", first ? 1 : 0);
            draw(bloomDownLevels[i]);
        }

        for (int i = levels - 1; i >= 1; i--) {
            Fbo source = i == levels - 1 ? bloomDownLevels[levels] : bloomUpLevels[i + 1];
            bindTex(0, source.texture);
            bindTex(3, bloomDownLevels[i].texture);
            bloomUp.use();
            bloomUp.set1i("tex", 0);
            bloomUp.set1i("base", 3);
            bloomUp.set2f("texelSize", 1F / source.width, 1F / source.height);
            bloomUp.set1f("radius", 1F);
            bloomUp.set1f("spread", s.bloomSpread);
            draw(bloomUpLevels[i]);
        }

        Fbo top = levels == 1 ? bloomDownLevels[1] : bloomUpLevels[1];
        bindTex(0, top.texture);
        bindTex(3, band.texture);
        bindTex(4, scene.texture);
        bloomComposite.use();
        bloomComposite.set1i("tex", 0);
        bloomComposite.set1i("base", 3);
        bloomComposite.set1i("stencil", 4);
        bloomComposite.set1i("doStencil", s.cutEntity ? 1 : 0);
        bloomComposite.set2f("texelSize", 1F / top.width, 1F / top.height);
        bloomComposite.set1f("radius", 1F);
        bloomComposite.set1f("intensity", intensity);
        bloomComposite.set1f("opacity", s.bloomOpacity);
        draw(bloomOut);
        unbind(4);
        unbind(3);
        return bloomOut;
    }

    private void composite(Fbo glow, boolean bloom, int w, int h) {
        mc.getFramebuffer().bindFramebuffer(true);
        GlStateManager.viewport(0, 0, w, h);
        GlStateManager.enableBlend();
        if (bloom) {
            GlStateManager.tryBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        } else {
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        }
        bindTex(0, glow.texture);
        blit.use();
        blit.set1i("tex", 0);
        quad();
    }

    private static void draw(Fbo target) {
        target.bind();
        GlStateManager.clearColor(0, 0, 0, 0);
        GlStateManager.clear(GL11.GL_COLOR_BUFFER_BIT);
        quad();
    }

    private static void quad() {
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(0, 0);
        GL11.glVertex2f(1, 0);
        GL11.glVertex2f(1, 1);
        GL11.glVertex2f(0, 1);
        GL11.glEnd();
    }

    private static void bindTex(int unit, int texture) {
        GlStateManager.setActiveTexture(GL13.GL_TEXTURE0 + unit);
        GlStateManager.bindTexture(texture);
        GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
    }

    private static void unbind(int unit) {
        bindTex(unit, 0);
    }

    private boolean load() {
        try {
            String quadVert = read("quad.vert");
            silhouette = new Program(read("silhouette.vert"), read("silhouette.frag"));
            floodBase = new Program(quadVert, read("flood_base.frag"));
            flood = new Program(quadVert, read("flood.frag"));
            outline = new Program(quadVert, read("outline.frag"));
            glowDown = new Program(quadVert, read("glow_down.frag"));
            glowUp = new Program(quadVert, read("glow_up.frag"));
            bloomDown = new Program(quadVert, read("bloom_down.frag"));
            bloomUp = new Program(quadVert, read("bloom_up.frag"));
            bloomComposite = new Program(quadVert, read("bloom_composite.frag"));
            blit = new Program(quadVert, read("blit.frag"));
            return true;
        } catch (Exception e) {
            broken = true;
            silhouette = null;
            System.err.println("[Tempest] Moon glow shaders failed to load: " + e.getMessage());
            return false;
        }
    }

    private static String read(String name) throws Exception {
        try (InputStream in = MoonGlow.class.getResourceAsStream("/assets/minecraft/tempest/shaders/moonglow/" + name)) {
            return IOUtils.toString(Objects.requireNonNull(in, name), StandardCharsets.UTF_8);
        }
    }

    private static float[] sampleCurve(float begin, float end, float x1, float y1, float x2, float y2) {
        int[] counts = new int[101];
        float[] values = new float[101];
        int steps = 200_000;
        for (int n = 0; n < steps; n++) {
            float t = (float) n / steps, u = 1F - t;
            float x = 3F * u * u * t * x1 + 3F * u * t * t * x2 + t * t * t;
            float y = u * u * u * begin + 3F * u * u * t * y1 + 3F * u * t * t * y2 + t * t * t * end;
            if (x > 1F || x < 0F) continue;
            int bucket = (int) (x * 100F);
            counts[bucket]++;
            values[bucket] += (y - values[bucket]) / counts[bucket];
        }
        float[] samples = new float[100];
        System.arraycopy(values, 0, samples, 0, 100);
        return samples;
    }

    private static final class Fbo {
        final int format, filter, wrap;
        final boolean depth;
        int id, texture, depthTexture, width = -1, height = -1;

        Fbo(int format, int filter, int wrap, boolean depth) {
            this.format = format;
            this.filter = filter;
            this.wrap = wrap;
            this.depth = depth;
        }

        void ensure(int w, int h) {
            w = Math.max(1, w);
            h = Math.max(1, h);
            if (id != 0 && w == width && h == height) return;
            delete();
            width = w;
            height = h;

            texture = makeTexture(format, w, h, filter, wrap);
            if (depth) depthTexture = makeTexture(GL14.GL_DEPTH_COMPONENT24, w, h, GL11.GL_NEAREST, GL12.GL_CLAMP_TO_EDGE);

            id = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, id);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
            if (depth) {
                GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, depthTexture, 0);
            }
            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Moon glow framebuffer incomplete: 0x" + Integer.toHexString(status));
            }
        }

        void bind() {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, id);
            GlStateManager.viewport(0, 0, width, height);
        }

        void delete() {
            if (id != 0) GL30.glDeleteFramebuffers(id);
            if (texture != 0) GlStateManager.deleteTexture(texture);
            if (depthTexture != 0) GlStateManager.deleteTexture(depthTexture);
            id = texture = depthTexture = 0;
        }

        private static int makeTexture(int internal, int w, int h, int filter, int wrap) {
            int tex = GlStateManager.generateTexture();
            GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
            GlStateManager.bindTexture(tex);
            int format, type;
            if (internal == GL14.GL_DEPTH_COMPONENT24) {
                format = GL11.GL_DEPTH_COMPONENT;
                type = GL11.GL_UNSIGNED_INT;
            } else if (internal == RG16) {
                format = GL30.GL_RG;
                type = GL11.GL_UNSIGNED_SHORT;
            } else if (internal == RGBA16F) {
                format = GL11.GL_RGBA;
                type = GL11.GL_FLOAT;
            } else {
                format = GL11.GL_RGBA;
                type = GL11.GL_UNSIGNED_BYTE;
            }
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internal, w, h, 0, format, type, (java.nio.ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, wrap);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, wrap);
            GlStateManager.bindTexture(0);
            return tex;
        }
    }

    private static final class Program {
        final int id;
        final Map<String, Integer> uniforms = new HashMap<>();

        Program(String vertex, String fragment) {
            int vs = compile(GL20.GL_VERTEX_SHADER, vertex);
            int fs = compile(GL20.GL_FRAGMENT_SHADER, fragment);
            id = GL20.glCreateProgram();
            GL20.glAttachShader(id, vs);
            GL20.glAttachShader(id, fs);
            GL20.glLinkProgram(id);
            if (GL20.glGetProgrami(id, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                throw new IllegalStateException("link: " + GL20.glGetProgramInfoLog(id, 4096));
            }
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
        }

        private static int compile(int type, String source) {
            int shader = GL20.glCreateShader(type);
            GL20.glShaderSource(shader, source);
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
                throw new IllegalStateException("compile: " + GL20.glGetShaderInfoLog(shader, 4096));
            }
            return shader;
        }

        void use() {
            GL20.glUseProgram(id);
        }

        private int loc(String name) {
            return uniforms.computeIfAbsent(name, n -> GL20.glGetUniformLocation(id, n));
        }

        void set1i(String name, int v) { GL20.glUniform1i(loc(name), v); }
        void set1f(String name, float v) { GL20.glUniform1f(loc(name), v); }
        void set2f(String name, float a, float b) { GL20.glUniform2f(loc(name), a, b); }
        void set3f(String name, float a, float b, float c) { GL20.glUniform3f(loc(name), a, b, c); }
        void set4f(String name, float a, float b, float c, float d) { GL20.glUniform4f(loc(name), a, b, c, d); }

        void set1fv(String name, float[] values) {
            FloatBuffer buffer = BufferUtils.createFloatBuffer(values.length);
            buffer.put(values).flip();
            GL20.glUniform1fv(loc(name), buffer);
        }
    }
}
