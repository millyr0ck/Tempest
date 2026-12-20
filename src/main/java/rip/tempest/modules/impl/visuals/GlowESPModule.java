package rip.tempest.modules.impl.visuals;

import rip.tempest.api.events.impl.render.Render2DEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.processes.ColorProcess;
import rip.tempest.utils.render.RenderUtils;
import rip.tempest.utils.render.comet.CometGlow;
import rip.tempest.utils.render.moonglow.MoonGlow;
import rip.tempest.utils.render.shader3d.FramebufferShader;
import rip.tempest.utils.render.shader3d.impl.GlowShader;
import rip.tempest.utils.render.shader3d.impl.OutlineShader;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.player.EntityPlayer;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Glow ESP", category = ModuleCategory.VISUALS)
public final class GlowESPModule extends Module {
    private static final float COLOR_GLIDE_MS = 1500F;

    private final ModeProperty<Mode> mode = new ModeProperty<>("Mode", Mode.Outline);
    private final NumberProperty outlineWidth = new NumberProperty("Outline Width", 2, () -> mode.getValue() == Mode.Outline, 1, 4, 0.25);
    private final ModeProperty<ColorMode> colorMode = new ModeProperty<>("Color", ColorMode.Animated);

    private final NumberProperty fadeTime = new NumberProperty("Fade Time", 60, () -> colorMode.getValue() == ColorMode.Animated && !comet(), 5, 300, 5);
    private final Property<Boolean> players = new Property<>("Players", true);
    private final Property<Boolean> animals = new Property<>("Animals", true);
    private final Property<Boolean> mobs = new Property<>("Mobs", true);

    private final NumberProperty cometSpeed = new NumberProperty("Comet Speed", 0.35, this::comet, 0.05, 2, 0.05);
    private final NumberProperty cometStreaks = new NumberProperty("Comets", 2, this::comet, 1, 4, 1);
    private final NumberProperty cometTrail = new NumberProperty("Trail Length", 1.4, this::comet, 0.3, 3, 0.1);
    private final NumberProperty cometLine = new NumberProperty("Line Width", 2, this::comet, 1, 4, 0.25);
    private final NumberProperty cometGlow = new NumberProperty("Glow Size", 8, this::comet, 1, 10, 0.5);
    private final NumberProperty cometOutline = new NumberProperty("Outline Opacity", 0.5, this::comet, 0, 1, 0.05);

    private final ModeProperty<BlurType> blurType = new ModeProperty<>("Blur Type", BlurType.Bloom, this::moon);
    private final NumberProperty moonRadius = new NumberProperty("Glow Radius", 16, () -> moon() && blurType.getValue() == BlurType.Kawase, 1, 100, 1);
    private final NumberProperty coreWidth = new NumberProperty("Core Width", 2, () -> moon() && blurType.getValue() == BlurType.Bloom, 1, 20, 1);
    private final NumberProperty blurIterations = new NumberProperty("Blur Iterations", 2, () -> moon() && blurType.getValue() == BlurType.Kawase, 1, 5, 1);
    private final NumberProperty blurOffset = new NumberProperty("Blur Offset", 3, () -> moon() && blurType.getValue() == BlurType.Kawase, 1, 10, 0.1);
    private final NumberProperty blurExposure = new NumberProperty("Blur Exposure", 1, () -> moon() && blurType.getValue() == BlurType.Kawase, 1, 3, 0.1);
    private final NumberProperty bloomLevels = new NumberProperty("Bloom Levels", 5, () -> moon() && blurType.getValue() == BlurType.Bloom, 1, 8, 1);
    private final NumberProperty bloomSpread = new NumberProperty("Bloom Spread", 2, () -> moon() && blurType.getValue() == BlurType.Bloom, 1, 2.5, 0.05);
    private final NumberProperty bloomIntensity = new NumberProperty("Bloom Intensity", 1, () -> moon() && blurType.getValue() == BlurType.Bloom, 0.1, 5, 0.1);
    private final NumberProperty bloomOpacity = new NumberProperty("Bloom Opacity", 0.3, () -> moon() && blurType.getValue() == BlurType.Bloom, 0, 1, 0.05);
    private final Property<Boolean> cutEntity = new Property<>("Cut Entity", false, this::moon);
    private final Property<Boolean> distanceScaling = new Property<>("Distance Scaling", false, this::moon);
    private final NumberProperty fullRadiusDistance = new NumberProperty("Full Radius Distance", 8, () -> moon() && distanceScaling.getValue(), 1, 64, 0.5);
    private final NumberProperty minRadius = new NumberProperty("Min Radius", 2, () -> moon() && distanceScaling.getValue(), 0, 50, 1);
    private final Property<Boolean> hurtColorOn = new Property<>("Hurt Color", true, () -> moon() || comet());
    private final NumberProperty hurtColor = new NumberProperty("Hurt Color Value", 0xFFFD5363,
            () -> (moon() || comet()) && hurtColorOn.getValue(), Integer.MIN_VALUE, Integer.MAX_VALUE, 1);
    private final Property<Boolean> fadeHurtColor = new Property<>("Fade Hurt Color", false, () -> (moon() || comet()) && hurtColorOn.getValue());
    private final MoonGlow.Settings moonSettings = new MoonGlow.Settings();
    private final CometGlow cometRenderer = new CometGlow();
    private final CometGlow.Look cometLook = new CometGlow.Look();

    private Frustum frustum;
    private final List<Entity> entities = new ArrayList<>();
    private final float[] shownColor = new float[3];
    private boolean colorPrimed;
    private long lastColorUpdate;

    @Override
    public void onEnable() {
        super.onEnable();
        colorPrimed = false;
    }

    @EventLink
    public final Listener<Render2DEvent> render2DEventListener = e -> {
        if (mc.theWorld == null || mc.getRenderViewEntity() == null) return;

        if (moon()) {
            renderMoon(e.getPartialTicks());
            return;
        }

        if (comet()) {
            renderComet(e.getPartialTicks());
            return;
        }

        final boolean glow = mode.getValue() == Mode.Glow;
        final FramebufferShader shader = glow ? GlowShader.GLOW_SHADER : OutlineShader.OUTLINE_SHADER;
        float partialTicks = mc.timer.renderPartialTicks;

        collectEntities(partialTicks);
        if (entities.isEmpty()) return;

        shader.startDraw(e.getPartialTicks());
        RendererLivingEntity.hideNameTags = true;
        try {
            for (Entity entity : entities) {
                renderModel(entity, partialTicks);
            }
        } finally {
            RendererLivingEntity.hideNameTags = false;
        }

        if (glow) shader.stopDraw(color(), 5f, 2.4f);
        else shader.stopDraw(color(), outlineWidth.getValue().floatValue(), 1f);
    };

    private boolean moon() {
        return mode.getValue() == Mode.Lennox;
    }

    private boolean comet() {
        return mode.getValue() == Mode.Comet;
    }

    private void renderComet(float partialTicks) {
        collectEntities(partialTicks);
        if (entities.isEmpty()) return;

        CometGlow.Look look = cometLook;
        look.first = ColorProcess.colors.getFirst();
        look.second = colorMode.getValue() == ColorMode.Static ? look.first : ColorProcess.colors.getSecond();
        look.hurt = new Color(hurtColor.getValue().intValue());
        look.speed = cometSpeed.getValue().floatValue();
        look.streaks = cometStreaks.getValue().intValue();
        look.trail = cometTrail.getValue().floatValue();
        look.lineWidth = cometLine.getValue().floatValue();
        look.glow = cometGlow.getValue().floatValue();
        look.outline = cometOutline.getValue().floatValue();

        final float renderTicks = mc.timer.renderPartialTicks;
        RendererLivingEntity.hideNameTags = true;
        try {
            cometRenderer.render(entities, entity -> hurtAmount(entity, renderTicks), entity -> renderModel(entity, renderTicks), look, partialTicks);
        } finally {
            RendererLivingEntity.hideNameTags = false;
        }
    }

    private void renderMoon(float partialTicks) {
        collectEntities(partialTicks);
        if (entities.isEmpty()) return;

        MoonGlow.Settings s = moonSettings;
        s.bloom = blurType.getValue() == BlurType.Bloom;
        s.radius = (s.bloom ? coreWidth : moonRadius).getValue().intValue();
        s.kawaseIterations = blurIterations.getValue().intValue();
        s.kawaseOffset = blurOffset.getValue().floatValue();
        s.kawaseExposure = blurExposure.getValue().floatValue();
        s.bloomLevels = bloomLevels.getValue().intValue();
        s.bloomSpread = bloomSpread.getValue().floatValue();
        s.bloomIntensity = bloomIntensity.getValue().floatValue();
        s.bloomOpacity = bloomOpacity.getValue().floatValue();
        s.cutEntity = cutEntity.getValue();
        s.distanceScale = distanceScaling.getValue();
        s.fullRadiusDistance = fullRadiusDistance.getValue().floatValue();
        s.minRadius = minRadius.getValue().intValue();

        final int base = color().getRGB();
        final float renderTicks = mc.timer.renderPartialTicks;
        RendererLivingEntity.hideNameTags = true;
        try {
            MoonGlow.INSTANCE.render(entities, entity -> entityColor(entity, base, renderTicks),
                    entity -> renderModel(entity, renderTicks), s, partialTicks);
        } finally {
            RendererLivingEntity.hideNameTags = false;
        }
    }

    private int entityColor(Entity entity, int base, float partialTicks) {
        float hurt = hurtAmount(entity, partialTicks);
        return hurt <= 0F ? base : lerp(base, hurtColor.getValue().intValue(), hurt);
    }

    private float hurtAmount(Entity entity, float partialTicks) {
        if (!hurtColorOn.getValue() || !(entity instanceof EntityLivingBase living) || living.hurtTime <= 0) return 0F;
        if (!fadeHurtColor.getValue()) return 1F;

        int max = living.maxHurtTime > 0 ? living.maxHurtTime : 10;
        float progress = (living.hurtTime - partialTicks) / max;
        float t = Math.max(0F, Math.min(1F, progress / 0.5F));
        return t * t * (3F - 2F * t);
    }

    private static int lerp(int a, int b, float t) {
        float u = 1F - t;
        int r = (int) ((a >> 16 & 255) * u + (b >> 16 & 255) * t);
        int g = (int) ((a >> 8 & 255) * u + (b >> 8 & 255) * t);
        int bl = (int) ((a & 255) * u + (b & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    private void collectEntities(float partialTicks) {
        entities.clear();

        Entity view = mc.getRenderViewEntity();
        if (frustum == null) frustum = new Frustum();
        frustum.setPosition(
                view.lastTickPosX + (view.posX - view.lastTickPosX) * partialTicks,
                view.lastTickPosY + (view.posY - view.lastTickPosY) * partialTicks,
                view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * partialTicks);

        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (!(entity instanceof EntityLivingBase) || entity.isDead) continue;
            if (entity == view && mc.gameSettings.thirdPersonView == 0) continue;
            if (!frustum.isBoundingBoxInFrustum(entity.getEntityBoundingBox())) continue;

            boolean wanted = entity instanceof EntityPlayer ? players.getValue()
                    : entity instanceof EntityAnimal ? animals.getValue()
                    : entity instanceof IMob && mobs.getValue();
            if (wanted) entities.add(entity);
        }
    }

    private void renderModel(Entity entity, float partialTicks) {
        RenderManager renderManager = mc.getRenderManager();
        Render<Entity> render = renderManager.getEntityRenderObject(entity);
        if (render == null) return;

        int brightness = entity.isBurning() ? 15728880 : entity.getBrightnessForRender(partialTicks);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, brightness % 65536, brightness / 65536);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

        double x = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partialTicks - renderManager.renderPosX;
        double y = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partialTicks - renderManager.renderPosY;
        double z = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partialTicks - renderManager.renderPosZ;
        float yaw = entity.prevRotationYaw + (entity.rotationYaw - entity.prevRotationYaw) * partialTicks;
        render.doRender(entity, x, y, z, yaw, partialTicks);
    }

    private Color color() {
        Color target = targetColor();
        long now = System.currentTimeMillis();
        if (!colorPrimed) {
            shownColor[0] = target.getRed();
            shownColor[1] = target.getGreen();
            shownColor[2] = target.getBlue();
            colorPrimed = true;
        } else {
            float step = 1F - (float) Math.exp(-Math.min(now - lastColorUpdate, 1000L) / COLOR_GLIDE_MS);
            shownColor[0] += (target.getRed() - shownColor[0]) * step;
            shownColor[1] += (target.getGreen() - shownColor[1]) * step;
            shownColor[2] += (target.getBlue() - shownColor[2]) * step;
        }
        lastColorUpdate = now;
        return new Color(Math.round(shownColor[0]), Math.round(shownColor[1]), Math.round(shownColor[2]));
    }

    private Color targetColor() {
        Color first = ColorProcess.colors.getFirst();
        if (colorMode.getValue() == ColorMode.Static) return first;

        long period = (long) (fadeTime.getValue() * 2000);
        double phase = (System.currentTimeMillis() % period) / (double) period;
        float blend = (float) (0.5 - 0.5 * Math.cos(phase * Math.PI * 2));
        return RenderUtils.interpolateColorC(first, ColorProcess.colors.getSecond(), blend);
    }

    public enum Mode {
        Outline,
        Glow,
        Lennox,
        Comet
    }

    public enum BlurType {
        Kawase,
        Bloom
    }

    public enum ColorMode {
        Static,
        Animated
    }
}
