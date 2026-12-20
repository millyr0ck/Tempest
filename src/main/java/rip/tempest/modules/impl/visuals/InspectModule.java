package rip.tempest.modules.impl.visuals;

import rip.tempest.api.events.impl.game.KeyPressEvent;
import rip.tempest.api.events.impl.player.AttackEvent;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.FilteredModeProperty;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.processes.ColorProcess;
import rip.tempest.utils.misc.AssetFolder;
import rip.tempest.utils.render.knife.KnifeAnimator;
import rip.tempest.utils.render.knife.KnifeModel;
import rip.tempest.utils.render.knife.KnifeRenderer;
import rip.tempest.utils.render.knife.KnifeSounds;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Inspect", category = ModuleCategory.VISUALS)
public final class InspectModule extends Module {
    private static final long LIGHT_COOLDOWN_MS = 300L, HEAVY_COOLDOWN_MS = 800L;
    private static final float[] LIGHT_DIRECTION = {0.36f, 0.82f, 0.45f};
    private static final String SOUND_SLASH = "csgo_knife.slash", SOUND_HIT = "csgo_knife.hit", SOUND_HIT_WALL = "csgo_knife.hitwall", SOUND_STAB = "csgo_knife.stab";

    private static InspectModule instance;

    private final ModeProperty<Knife> knife = new ModeProperty<>("Weapon", Knife.KARAMBIT);

    private final FilteredModeProperty<KnifeSkin> skin = new FilteredModeProperty<>("Skin", KnifeSkin.VANILLA, () -> true,
            value -> !value.newerOnly || knife.getValue().hasNewerSkins, () -> knife.getValue().hasNewerSkins);
    private final Property<Boolean> clientColor = new Property<>("Client Color", false);
    private final ModeProperty<InspectKey> inspectKey = new ModeProperty<>("Inspect Key", InspectKey.F);
    private final Property<Boolean> showArm = new Property<>("Show Arm", true);
    private final Property<Boolean> emptyHand = new Property<>("Empty Hand", false);
    private final Property<Boolean> playSounds = new Property<>("Sounds", true);
    private final NumberProperty soundVolume = new NumberProperty("Sound Volume", 100, playSounds::getValue, 0, 100, 5);
    private final NumberProperty fov = new NumberProperty("Viewmodel FOV", 60, 40, 90, 1);
    private final NumberProperty offsetX = new NumberProperty("Offset X", 1, -6, 6, 0.5);
    private final NumberProperty offsetY = new NumberProperty("Offset Y", 1, -6, 6, 0.5);
    private final NumberProperty offsetZ = new NumberProperty("Offset Z", -1, -6, 6, 0.5);

    private final Map<Knife, KnifeModel> models = new HashMap<>();
    private final List<Knife> failed = new ArrayList<>();
    private final KnifeRenderer renderer = new KnifeRenderer();
    private KnifeSounds sounds;

    private Knife activeKnife;
    private KnifeModel model;
    private KnifeAnimator animator;
    private long lastFrame;
    private long nextSwing;
    private long lastAttack;
    private boolean alternate;
    private int inspectIndex;
    private boolean renderFailed;

    private EntityPlayerSP equippedPlayer;
    private int equippedSlot = -1;
    private boolean wasSwinging;
    private int lastSwingProgress;
    private boolean wasUsing;

    public InspectModule() {
        instance = this;
    }

    @Override
    public void onEnable() {
        equippedSlot = -1;
        renderFailed = false;
        failed.clear();
    }

    @Override
    public void onDisable() {
        if (sounds != null) sounds.stop();
    }

    public static boolean renderFirstPerson(final float partialTicks) {
        return instance != null && instance.isEnabled() && instance.render(partialTicks);
    }

    private boolean render(final float partialTicks) {
        final EntityPlayerSP player = mc.thePlayer;
        if (renderFailed || !holdsKnife(player)) {
            equippedSlot = -1;
            return false;
        }
        if (!loadKnife()) return false;

        if (player != equippedPlayer || player.inventory.currentItem != equippedSlot) {
            equippedPlayer = player;
            equippedSlot = player.inventory.currentItem;
            playDraw();
        }

        final long now = System.nanoTime();
        final float seconds = lastFrame == 0L ? 0f : Math.min(0.1f, (now - lastFrame) / 1.0E9f);
        lastFrame = now;
        final float[] pose = animator.update(seconds);

        if (!model.skins.containsKey(skin.getValue().id)) skin.setValue(KnifeSkin.VANILLA);
        final KnifeModel.Skin chosen = model.skins.get(skin.getValue().id);
        setSuffix(knife.getValue() + " " + skin.getValue());

        final float yaw = player.prevRotationYaw + (player.rotationYaw - player.prevRotationYaw) * partialTicks;
        final float pitch = player.prevRotationPitch + (player.rotationPitch - player.prevRotationPitch) * partialTicks;
        final float[] offset = {offsetX.getValue().floatValue(), offsetY.getValue().floatValue(), offsetZ.getValue().floatValue()};

        int armTexture = 0;
        if (showArm.getValue() && !player.isInvisible()) {
            final ResourceLocation location = player.getLocationSkin();
            mc.getTextureManager().bindTexture(location);
            final ITextureObject texture = mc.getTextureManager().getTexture(location);
            if (texture != null) armTexture = texture.getGlTextureId();
        }

        try {
            renderer.render(model, chosen, pose, mc.displayWidth / (float) mc.displayHeight, fov.getValue().floatValue(), offset,
                    brightness(player), toView(LIGHT_DIRECTION, yaw, pitch), toView(new float[]{0f, 1f, 0f}, yaw, pitch),
                    armTexture, "slim".equals(player.getSkinType()), clientColor.getValue() ? bladeColors() : null, 0f, 0f);
        } catch (final IOException | RuntimeException exception) {
            System.err.println("Inspect: could not draw the knife: " + exception);
            setSuffix("Failed");
            renderFailed = true;
            return false;
        }
        return true;
    }

    private boolean loadKnife() {
        final Knife wanted = knife.getValue();
        if (wanted == activeKnife && animator != null) return true;
        if (failed.contains(wanted)) return false;
        KnifeModel loaded = models.get(wanted);
        if (loaded == null) {
            try {
                loaded = KnifeModel.load(AssetFolder.find("knives"), wanted.file);
            } catch (final IOException exception) {
                System.err.println("Inspect: could not load " + wanted + ": " + exception);
                failed.add(wanted);
                setSuffix("Missing Files");
                return false;
            }
            models.put(wanted, loaded);
        }
        activeKnife = wanted;
        model = loaded;
        animator = new KnifeAnimator(loaded, this::animationEvent);
        inspectIndex = 0;
        equippedSlot = -1;
        return true;
    }

    private boolean holdsKnife(final EntityPlayerSP player) {
        if (player == null) return false;
        final ItemStack held = player.getHeldItem();
        return held == null ? emptyHand.getValue() : held.getItem() instanceof ItemSword;
    }

    private static float[] bladeColors() {
        final Color now = ColorProcess.getColor();
        final Color first = ColorProcess.colors.getFirst(), second = ColorProcess.colors.getSecond();
        return new float[]{
                now.getRed() / 255f, now.getGreen() / 255f, now.getBlue() / 255f,
                opposite(first.getRed(), second.getRed(), now.getRed()),
                opposite(first.getGreen(), second.getGreen(), now.getGreen()),
                opposite(first.getBlue(), second.getBlue(), now.getBlue())};
    }

    private static float opposite(final int first, final int second, final int now) {
        return Math.max(0, Math.min(255, first + second - now)) / 255f;
    }

    private void animationEvent(final String name) {
        if (!name.startsWith("@")) playSound(name);
    }

    private void playSound(final String name) {
        if (!playSounds.getValue() || mc.gameSettings.thirdPersonView != 0) return;
        if (sounds == null) sounds = new KnifeSounds(new File(AssetFolder.find("knives"), "sounds"));
        sounds.play(name, soundVolume.getValue().floatValue() / 100f * mc.gameSettings.getSoundLevel(SoundCategory.MASTER));
    }

    private static boolean lookingAt(final MovingObjectPosition.MovingObjectType type) {
        return mc.objectMouseOver != null && mc.objectMouseOver.typeOfHit == type;
    }

    private void playDraw() {
        animator.play(animator.has("draw2") && Math.random() < 0.5 ? "draw2" : "draw");
        nextSwing = 0L;
    }

    private void swing(final boolean hit) {
        if (animator == null || System.currentTimeMillis() < nextSwing) return;
        nextSwing = System.currentTimeMillis() + LIGHT_COOLDOWN_MS;
        alternate = !alternate;
        animator.play((hit ? "light_hit" : "light_miss") + (alternate ? "1" : "2"));
        playSound(hit ? SOUND_HIT : lookingAt(MovingObjectPosition.MovingObjectType.BLOCK) ? SOUND_HIT_WALL : SOUND_SLASH);
    }

    @EventLink
    public final Listener<AttackEvent> onAttack = event -> {
        if (!holdsKnife(mc.thePlayer)) return;
        lastAttack = System.currentTimeMillis();
        swing(true);
    };

    @EventLink
    public final Listener<MotionEvent> onMotion = event -> {
        if (!event.isPre() || animator == null) return;
        final EntityPlayerSP player = mc.thePlayer;
        if (!holdsKnife(player)) {
            wasSwinging = false;
            wasUsing = false;
            return;
        }

        final boolean swinging = player.isSwingInProgress;
        if (swinging && (!wasSwinging || player.swingProgressInt < lastSwingProgress)) {
            swing(System.currentTimeMillis() - lastAttack < 150L);
        }
        wasSwinging = swinging;
        lastSwingProgress = player.swingProgressInt;

        final boolean using = mc.currentScreen == null && mc.gameSettings.keyBindUseItem.isKeyDown();
        if (using && !wasUsing && System.currentTimeMillis() >= nextSwing) {
            nextSwing = System.currentTimeMillis() + HEAVY_COOLDOWN_MS;
            animator.play("heavy_miss1");
            playSound(lookingAt(MovingObjectPosition.MovingObjectType.ENTITY) ? SOUND_STAB : lookingAt(MovingObjectPosition.MovingObjectType.BLOCK) ? SOUND_HIT_WALL : SOUND_SLASH);
        }
        wasUsing = using;
    };

    @EventLink
    public final Listener<KeyPressEvent> onKey = event -> {
        if (animator == null || !holdsKnife(mc.thePlayer)) return;
        if (event.getKey() != inspectKey.getValue().code) return;
        inspectIndex++;
        final String next = "lookat0" + inspectIndex;
        if (animator.has(next)) {
            animator.play(next);
        } else {
            inspectIndex = 1;
            animator.play("lookat01");
        }
    };

    private static float brightness(final EntityPlayerSP player) {
        final float raw = mc.theWorld.getLightBrightness(new BlockPos(player.posX, player.posY + player.getEyeHeight(), player.posZ));
        return Math.min(1f, 0.28f + 0.72f * (float) Math.sqrt(raw));
    }

    private static float[] toView(final float[] world, final float yaw, final float pitch) {
        final double y = Math.toRadians(yaw + 180f), p = Math.toRadians(pitch);
        final double x1 = world[0] * Math.cos(y) + world[2] * Math.sin(y);
        final double z1 = -world[0] * Math.sin(y) + world[2] * Math.cos(y);
        final double y2 = world[1] * Math.cos(p) - z1 * Math.sin(p);
        final double z2 = world[1] * Math.sin(p) + z1 * Math.cos(p);
        final double length = Math.sqrt(x1 * x1 + y2 * y2 + z2 * z2);
        return new float[]{(float) (x1 / length), (float) (y2 / length), (float) (z2 / length)};
    }

    private enum Knife {
        KARAMBIT("Karambit", "karambit", true),
        BUTTERFLY("Butterfly", "butterfly"),
        BAYONET("Bayonet", "bayonet", true),
        M9("M9 Bayonet", "m9", true),
        FLIP("Flip Knife", "flip", true),
        GUT("Gut Knife", "gut", true),
        HUNTSMAN("Huntsman", "huntsman"),
        FALCHION("Falchion", "falchion"),
        BOWIE("Bowie", "bowie"),
        DAGGERS("Shadow Daggers", "daggers");

        private final String label, file;
        private final boolean hasNewerSkins;

        Knife(final String label, final String file) {
            this(label, file, false);
        }

        Knife(final String label, final String file, final boolean hasNewerSkins) {
            this.label = label;
            this.file = file;
            this.hasNewerSkins = hasNewerSkins;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private enum KnifeSkin {
        VANILLA("Vanilla", "vanilla"),
        AUTOTRONIC("Autotronic", "autotronic", true),
        BLACK_LAMINATE("Black Laminate", "black_laminate", true),
        CRIMSON_WEB("Crimson Web", "crimsonweb"),
        DAMASCUS("Damascus Steel", "dam"),
        FADE("Fade", "fade"),
        FREEHAND("Freehand", "freehand"),
        GAMMA_DOPPLER("Gamma Doppler", "gamma_doppler"),
        LORE("Lore", "lore", true),
        MARBLE_FADE("Marble Fade", "marblefade"),
        SLAUGHTER("Slaughter", "slaughter"),
        TIGER_TOOTH("Tiger Tooth", "tiger");

        private final String label, id;
        private final boolean newerOnly;

        KnifeSkin(final String label, final String id) {
            this(label, id, false);
        }

        KnifeSkin(final String label, final String id, final boolean newerOnly) {
            this.label = label;
            this.id = id;
            this.newerOnly = newerOnly;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private enum InspectKey {
        R("R", Keyboard.KEY_R),
        F("F", Keyboard.KEY_F),
        G("G", Keyboard.KEY_G),
        H("H", Keyboard.KEY_H),
        V("V", Keyboard.KEY_V),
        X("X", Keyboard.KEY_X),
        Z("Z", Keyboard.KEY_Z);

        private final String label;
        private final int code;

        InspectKey(final String label, final int code) {
            this.label = label;
            this.code = code;
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
