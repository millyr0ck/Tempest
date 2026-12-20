package rip.tempest.modules.impl.combat.aura;

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.Item;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemHoe;
import net.minecraft.item.ItemPickaxe;
import net.minecraft.item.ItemSpade;
import net.minecraft.item.ItemSword;
import rip.tempest.modules.impl.combat.AuraModule;
import rip.tempest.utils.mc.ViaPackets;

import static rip.tempest.utils.Util.mc;

public final class HitTimer {
    private final AuraModule aura;
    private int waited;
    private double wait;

    public HitTimer(AuraModule aura) {
        this.aura = aura;
    }

    public void tick() {
        boolean due = waited >= wait;
        BlockStyle style = due && aura.autoBlock.getValue() ? aura.blockStyle() : null;
        if (style != null) style.beforeHit();

        if (due) {
            hit();
            wait = nextWait();
            waited = 0;
        } else {
            AuraModule.skipReason = "waiting";
        }

        if (style != null) style.afterHit();
        waited++;
    }

    private void hit() {
        EntityLivingBase target = aura.targets().target();
        if (target == null) return;
        boolean reaches = target.getDistanceToEntity(mc.thePlayer) <= aura.hitRange.getValue();
        boolean swingsLast = reaches && ViaPackets.atLeast(ProtocolVersion.v1_9);
        if (!swingsLast) mc.thePlayer.swingItem();
        if (reaches) mc.playerController.attackEntity(mc.thePlayer, target);
        if (reaches && aura.mode.getValue() == AuraModule.Mode.Multi) {
            for (EntityLivingBase other : aura.targets().extras()) {
                if (other.getDistanceToEntity(mc.thePlayer) <= aura.hitRange.getValue()) mc.playerController.attackEntity(mc.thePlayer, other);
            }
        }
        if (swingsLast) mc.thePlayer.swingItem();
        AuraModule.skipReason = reaches ? "hit" : "outOfRange";
    }

    private double nextWait() {
        if (aura.attackMethod.getValue() == AuraModule.AttackMethod.Modern) return Math.max(1.0, 20.0 / weaponSpeed());
        return Math.max(1L, Math.round(20.0 / aura.aps.getValue().intValue()));
    }

    private static double weaponSpeed() {
        Item item = mc.thePlayer.getCurrentEquippedItem() == null ? null : mc.thePlayer.getCurrentEquippedItem().getItem();
        if (item instanceof ItemSword) return 1.6;
        if (item instanceof ItemSpade) return 1.0;
        if (item instanceof ItemPickaxe) return 1.2;
        if (item instanceof ItemAxe axe) {
            return switch (axe.getToolMaterial()) {
                case WOOD, STONE -> 0.8;
                case IRON -> 0.9;
                default -> 1.0;
            };
        }
        if (item instanceof ItemHoe hoe) {
            return switch (hoe.getMaterialName()) {
                case "WOOD", "GOLD" -> 1.0;
                case "STONE" -> 2.0;
                case "IRON" -> 3.0;
                default -> 4.0;
            };
        }
        return 4.0;
    }
}
