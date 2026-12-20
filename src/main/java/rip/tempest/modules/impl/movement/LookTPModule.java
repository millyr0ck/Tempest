package rip.tempest.modules.impl.movement;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import org.lwjgl.input.Mouse;
import rip.tempest.api.events.impl.game.PreUpdateEvent;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;

import java.util.List;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Look TP", category = ModuleCategory.MOVEMENT,
        description = "Middle-click a player to mark them for .tp LookTP")
public final class LookTPModule extends Module {
    private final NumberProperty reach = new NumberProperty("Reach", 200, 50, 500, 10);

    private static EntityPlayer target;
    private boolean wasMiddleDown;

    public static EntityPlayer getTarget() {
        return target;
    }

    @EventLink
    public final Listener<PreUpdateEvent> onPreUpdate = event -> {
        if (mc.thePlayer == null || mc.theWorld == null) return;

        final boolean middleDown = mc.currentScreen == null && Mouse.isButtonDown(2);
        final boolean clicked = middleDown && !wasMiddleDown;
        wasMiddleDown = middleDown;
        if (!clicked) return;

        final EntityPlayer lookedAt = playerInSight(reach.getValue());
        if (lookedAt == null) return;

        target = lookedAt;
        final int x = (int) lookedAt.posX;
        final int y = (int) lookedAt.posY;
        final int z = (int) lookedAt.posZ;
        final int distance = (int) mc.thePlayer.getDistanceToEntity(lookedAt);

        final ChatComponentText message = new ChatComponentText(
                "\u00a78[\u00a7cLookTP\u00a78]\u00a7r Target \u00a7f" + lookedAt.getName()
                        + " \u00a77(" + distance + "m) \u00a7b" + x + ", " + y + ", " + z + " ");
        final ChatComponentText action = new ChatComponentText("\u00a79[\u00a7e\u00a7lClick to TP\u00a7r\u00a79]");
        action.setChatStyle(new ChatStyle()
                .setChatClickEvent(new net.minecraft.event.ClickEvent(net.minecraft.event.ClickEvent.Action.RUN_COMMAND, ".tp LookTP"))
                .setChatHoverEvent(new net.minecraft.event.HoverEvent(net.minecraft.event.HoverEvent.Action.SHOW_TEXT,
                        new ChatComponentText("\u00a7aTeleport to this player's latest position"))));
        message.appendSibling(action);
        mc.thePlayer.addChatMessage(message);
    };

    private static EntityPlayer playerInSight(final double range) {
        final Entity viewer = mc.getRenderViewEntity();
        if (viewer == null) return null;

        final Vec3 eyes = viewer.getPositionEyes(1.0F);
        final Vec3 look = viewer.getLook(1.0F);
        final Vec3 end = eyes.addVector(look.xCoord * range, look.yCoord * range, look.zCoord * range);
        final List<Entity> nearby = mc.theWorld.getEntitiesWithinAABBExcludingEntity(viewer,
                viewer.getEntityBoundingBox().addCoord(look.xCoord * range, look.yCoord * range, look.zCoord * range).expand(1, 1, 1));

        EntityPlayer closest = null;
        double closestDistance = range;
        for (final Entity entity : nearby) {
            if (!(entity instanceof EntityPlayer) || !entity.canBeCollidedWith()) continue;
            final AxisAlignedBB box = entity.getEntityBoundingBox().expand(0.5, 0.5, 0.5);
            final MovingObjectPosition intercept = box.calculateIntercept(eyes, end);
            if (intercept == null) continue;
            final double distance = eyes.distanceTo(intercept.hitVec);
            if (distance < closestDistance) {
                closest = (EntityPlayer) entity;
                closestDistance = distance;
            }
        }
        return closest;
    }

    @Override
    public void onDisable() {
        wasMiddleDown = false;
        super.onDisable();
    }
}
