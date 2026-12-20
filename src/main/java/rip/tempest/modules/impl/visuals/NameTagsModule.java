package rip.tempest.modules.impl.visuals;

import rip.tempest.api.events.impl.render.Render2DEvent;
import rip.tempest.api.events.impl.render.Render3DEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.modules.impl.client.AntiBotModule;
import rip.tempest.utils.render.RenderUtils;
import rip.tempest.utils.render.WorldPanel;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Name Tags", category = ModuleCategory.VISUALS)
public final class NameTagsModule extends Module {
    public enum Style {
        Normal,

        Virtue2D {
            @Override
            public String toString() {
                return "Virtue 2D";
            }
        },
        Virtue3D {
            @Override
            public String toString() {
                return "Virtue 3D";
            }
        },
        VirtueTags {
            @Override
            public String toString() {
                return "Virtue Tags";
            }
        },
        Sigma
    }

    private final ModeProperty<Style> style = new ModeProperty<>("Style", Style.Normal);
    private final Property<Boolean> showArmor = new Property<>("Show Armor", true, () -> style.getValue() == Style.Normal);
    private final Property<Boolean> showHealth = new Property<>("Show Health", true, () -> style.getValue() == Style.Normal);
    private final Property<Boolean> background = new Property<>("Background", true, () -> style.getValue() == Style.Normal);
    private final Property<Boolean> throughWalls = new Property<>("Through Walls", true, () -> style.getValue() == Style.Normal);
    private final NumberProperty scale = new NumberProperty("Scale", 1.0, () -> style.getValue() == Style.Normal, 0.5, 2.0, 0.1);
    private final Property<Boolean> distance = new Property<>("Show Distance", false, () -> style.getValue() == Style.Normal);
    private final Property<Boolean> rawName = new Property<>("Raw Name", false, () -> style.getValue() == Style.Normal);

    private final NumberProperty virtue2DScale = new NumberProperty("2D Scale", 1.0, () -> style.getValue() == Style.Virtue2D, 0.0, 2.0, 0.1);
    private final NumberProperty virtue3DScale = new NumberProperty("3D Scale", 0.1, () -> style.getValue() == Style.Virtue3D, 0.01, 0.2, 0.01);
    private final NumberProperty tagsScale = new NumberProperty("Tags Scale", 0.1, () -> style.getValue() == Style.VirtueTags, 0.0, 2.0, 0.1);
    private final NumberProperty tagsDistance = new NumberProperty("Tags Distance", 8, () -> style.getValue() == Style.VirtueTags, 1, 20, 1);
    private final Property<Boolean> virtueArmor = new Property<>("Armor", true, () -> style.getValue() != Style.Normal && style.getValue() != Style.Sigma);
    private final Property<Boolean> hideInvisibles = new Property<>("Hide Invisibles", false, () -> style.getValue() == Style.Virtue2D);
    private final Property<Boolean> magnify = new Property<>("Magnify", true, () -> style.getValue() == Style.Sigma);

    private final ModeProperty<WorldPanel.Side> placement = new ModeProperty<>("Placement", WorldPanel.Side.Above, () -> style.getValue() != Style.Virtue2D);
    private final NumberProperty sideGap = new NumberProperty("Side Gap", 0.2, this::beside, 0.0, 2.0, 0.05);
    private final NumberProperty sideTilt = new NumberProperty("Side Tilt", 20, this::beside, 0, 60, 1);

    private boolean beside() {
        return style.getValue() != Style.Virtue2D && placement.getValue() != WorldPanel.Side.Above;
    }

    private final SigmaNameTags sigma = new SigmaNameTags();

    private final VirtueNameTags virtue = new VirtueNameTags();

    @EventLink
    public final Listener<Render3DEvent> render3DEventListener = e -> {
        WorldPanel.Side side = placement.getValue();
        double gap = sideGap.getValue(), tilt = sideTilt.getValue();
        List<EntityPlayer> players = new ArrayList<>();
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (AntiBotModule.botList.contains(player)) continue;
            if (player == mc.thePlayer || player.isDead) continue;
            players.add(player);
        }
        switch (style.getValue()) {
            case Normal -> {
                for (EntityPlayer player : players) {
                    if (!player.isInvisible()) renderNameTag(player);
                }
            }
            case Virtue2D -> {
                if (hideInvisibles.getValue()) players.removeIf(EntityPlayer::isInvisible);
                virtue.update2D(players);
            }
            case Virtue3D -> players.forEach(p -> virtue.draw3D(p, virtue3DScale.getValue(), virtueArmor.getValue(), side, gap, tilt));
            case VirtueTags -> players.forEach(p -> virtue.drawTags(p, tagsScale.getValue(), tagsDistance.getValue(), virtueArmor.getValue(), side, gap, tilt));
            case Sigma -> {
                for (EntityPlayer player : players) {
                    if (!player.isInvisible()) sigma.draw(player, magnify.getValue(), side, gap, tilt);
                }
            }
        }
    };

    @EventLink
    public final Listener<Render2DEvent> render2DEventListener = e -> {
        if (style.getValue() == Style.Virtue2D) virtue.draw2D(virtue2DScale.getValue(), virtueArmor.getValue());
    };

    private void renderNameTag(EntityPlayer player) {
        GlStateManager.pushMatrix();
        WorldPanel.place(player, placement.getValue(), 0.5, sideGap.getValue(), 0, sideTilt.getValue());

        float scaleFactor = (float) (0.02666667f * scale.getValue());
        GlStateManager.scale(-scaleFactor, -scaleFactor, scaleFactor);

        if (throughWalls.getValue()) {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
        }

        String name = player.getName();
        if (rawName.getValue()) name = player.getDisplayName().getFormattedText();
        float health = player.getHealth();
        int armorValue = player.getTotalArmorValue();
        double distanceToPlayer = mc.thePlayer.getDistanceToEntity(player);

        StringBuilder displayText = new StringBuilder();

        displayText.append("§7").append(stripColorCodes(name));

        if (distance.getValue()) {
            displayText.append(" §8[§7").append(String.format("%.1f", distanceToPlayer)).append("§8]");
        }

        if (showHealth.getValue()) {
            displayText.append(" §8| §a").append(String.format("%.1f", health));
        }

        String finalText = displayText.toString();

        FontRenderer fontRenderer = mc.fontRendererObj;
        int textWidth = fontRenderer.getStringWidth(stripColorCodes(finalText));
        int textHeight = 8;

        int padding = 2;
        int bgWidth = textWidth + padding * 2;
        int bgHeight = textHeight + padding * 2;

        int armorHeight = 0;
        if (showArmor.getValue() && armorValue > 0) {
            armorHeight = 10;
            bgHeight += armorHeight;
        }

        WorldPanel.shiftBeside(placement.getValue(), bgWidth / 2f, -bgHeight / 2f);

        if (background.getValue()) {
            RenderUtils.drawRoundedRect(-bgWidth / 2, -bgHeight, bgWidth, bgHeight, 2, new Color(0, 0, 0, 150));
        }

        fontRenderer.drawString(finalText, -textWidth / 2, -bgHeight + padding, -1, true);

        if (showArmor.getValue() && armorValue > 0) {
            drawArmor(player, -bgWidth / 2 + padding, -bgHeight + textHeight + padding * 2, bgWidth - padding * 2);
        }

        if (throughWalls.getValue()) {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
        }

        GlStateManager.popMatrix();
    }

    private void drawArmor(EntityPlayer player, float x, float y, float width) {
        ItemStack[] armorInventory = player.inventory.armorInventory;
        int armorCount = 0;

        for (ItemStack stack : armorInventory) {
            if (stack != null) {
                armorCount++;
            }
        }

        if (armorCount == 0) return;

        float itemWidth = 8;
        float totalWidth = armorCount * itemWidth;
        float startX = x + (width - totalWidth) / 2;

        int index = 0;
        for (int i = 0; i < armorInventory.length; i++) {
            ItemStack stack = armorInventory[i];
            if (stack != null) {
                drawArmorItem(stack, startX + index * itemWidth, y, itemWidth);
                index++;
            }
        }
    }

    private void drawArmorItem(ItemStack stack, float x, float y, float size) {
        GlStateManager.pushMatrix();

        RenderUtils.drawRect(x, y, size, size, new Color(30, 30, 30, 200));

        if (stack.isItemDamaged()) {
            float durability = 1.0f - (float) stack.getItemDamage() / stack.getMaxDamage();
            Color durabilityColor = getDurabilityColor(durability);

            RenderUtils.drawRect(x, y + size - 2, size, 2, Color.BLACK);
            RenderUtils.drawRect(x, y + size - 2, size * durability, 2, durabilityColor);
        }

        Color armorColor = getArmorColor(stack);
        RenderUtils.drawRect(x + 1, y + 1, size - 2, size - 4, armorColor);

        if (stack.stackSize > 1) {
            GlStateManager.pushMatrix();
            GlStateManager.scale(0.5f, 0.5f, 0.5f);
            String count = String.valueOf(stack.stackSize);
            mc.fontRendererObj.drawStringWithShadow(count,
                    (x + size - 2) * 2 - mc.fontRendererObj.getStringWidth(count),
                    (y + size - 6) * 2, -1);
            GlStateManager.popMatrix();
        }

        GlStateManager.popMatrix();
    }

    private Color getArmorColor(ItemStack stack) {
        if (stack.getItem() instanceof ItemArmor) {
            ItemArmor armor = (ItemArmor) stack.getItem();
            switch (armor.getArmorMaterial()) {
                case LEATHER: return new Color(160, 101, 64);
                case CHAIN: return new Color(195, 195, 195);
                case IRON: return new Color(215, 215, 215);
                case GOLD: return new Color(249, 225, 58);
                case DIAMOND: return new Color(81, 196, 196);
                default: return Color.WHITE;
            }
        }
        return Color.GRAY;
    }

    private Color getDurabilityColor(float durability) {
        if (durability > 0.7) return Color.GREEN;
        if (durability > 0.3) return Color.YELLOW;
        return Color.RED;
    }

    private String stripColorCodes(String text) {
        return text.replaceAll("§.", "");
    }
}
