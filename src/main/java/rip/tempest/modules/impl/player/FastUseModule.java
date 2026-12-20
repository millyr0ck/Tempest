package rip.tempest.modules.impl.player;

import rip.tempest.api.events.impl.packet.PacketSendEvent;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.notifications.NotificationManager;
import rip.tempest.api.notifications.NotificationType;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.utils.client.Timer;
import rip.tempest.utils.mc.PacketUtils;
import rip.tempest.utils.mc.SilentEater;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.Priorities;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.item.ItemAppleGold;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Fast Use", category = ModuleCategory.PLAYER)
public final class FastUseModule extends Module {
    private final ModeProperty<Mode> mode = new ModeProperty<>("Mode", Mode.Packet);
    public final NumberProperty speed = new NumberProperty("Speed", 15, () -> mode.getValue() == Mode.Packet, 1, 100, 1);

    private final NumberProperty eatBelow = new NumberProperty("Eat Below", 14, () -> mode.getValue() == Mode.Gapple, 1, 19, 1);
    private final NumberProperty eatDelay = new NumberProperty("Eat Delay", 250, () -> mode.getValue() == Mode.Gapple, 0, 2000, 50);
    private final NumberProperty extraPackets = new NumberProperty("Extra Packets", 1, () -> mode.getValue() == Mode.Gapple, 0, 4, 1);
    private final NumberProperty minEatTime = new NumberProperty("Min Eat Time", 750, () -> mode.getValue() == Mode.Gapple, 0, 1600, 50);
    private final Property<Boolean> drinkPotions = new Property<>("Drink Potions", true, () -> mode.getValue() == Mode.Gapple);
    private final Property<Boolean> regenBoost = new Property<>("Regen Boost", true);
    private final NumberProperty boostPackets = new NumberProperty("Boost Packets", 2, regenBoost::getValue, 1, 20, 1);
    private final NumberProperty combatEatBelow = new NumberProperty("Combat Eat Below", 8, () -> mode.getValue() == Mode.Gapple, 1, 20, 1);
    private final Property<Boolean> eatInReach = new Property<>("Eat In Enemy Reach", false, () -> mode.getValue() == Mode.Gapple);
    private final Property<Boolean> eatBeforeFights = new Property<>("Eat Before Fights", true, () -> mode.getValue() == Mode.Gapple);
    private final NumberProperty beforeRange = new NumberProperty("Before Fight Range", 16, () -> mode.getValue() == Mode.Gapple && eatBeforeFights.getValue(), 8, 30, 1);
    private final Property<Boolean> onlyWithoutRegen = new Property<>("Only Without Regen", true, () -> mode.getValue() == Mode.Gapple);
    private final Property<Boolean> eatNotify = new Property<>("Eating Notification", true, () -> mode.getValue() == Mode.Gapple);

    private enum Mode { Packet, Timer, Gapple }

    public static boolean isEating() {
        return SilentEater.isEating();
    }

    private final Timer eatTimer = new Timer();
    private final Timer warnTimer = new Timer();
    private final Timer pullTimer = new Timer();
    private final Timer beforeTimer = new Timer();
    private static FastUseModule instance;

    public FastUseModule() {
        instance = this;
    }

    @EventLink(value = Priorities.VERY_HIGH)
    public final Listener<PacketSendEvent> eatGuard = SilentEater::guard;

    @EventLink
    public final Listener<MotionEvent> motionEventListener = event -> {
        if (!event.isPre()) return;
        setSuffix(mode.getValue().name());
        boostRegen();

        if (mode.getValue() == Mode.Gapple) {
            gapple();
            return;
        }
        if (!mc.thePlayer.isUsingItem()) {
            if (mode.getValue() == Mode.Timer) mc.timer.timerSpeed = 1.0f;
            return;
        }

        if (mode.getValue() == Mode.Packet) {
            if (mc.thePlayer.getItemInUseCount() == 31) {
                for (int i = 0; i <= speed.getValue().intValue(); i++) {
                    PacketUtils.sendPacket(new C03PacketPlayer.C06PacketPlayerPosLook(
                            mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ,
                            mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch, mc.thePlayer.onGround));
                }
            }
        } else if (mode.getValue() == Mode.Timer) {
            int duration = 32 - mc.thePlayer.getItemInUseCount();
            mc.timer.timerSpeed = duration > 13 ? 1.3f : 1.0f;
        }
    };

    private void gapple() {
        if (SilentEater.isEating()) {
            if (SilentEater.owns(this) && SilentEater.barelyStarted() && enemyTooClose()) SilentEater.stop();
            SilentEater.tick(this);
            if (!SilentEater.isEating()) eatTimer.reset();
            return;
        }
        if (mc.thePlayer.capabilities.isCreativeMode || mc.thePlayer.isDead || mc.currentScreen != null) return;
        float health = mc.thePlayer.getHealth(), max = mc.thePlayer.getMaxHealth();
        if (eatBeforeFight()) return;
        if (health >= max) return;

        boolean regenerating = SilentEater.regenerating();

        if (health >= eatBelow.getValue().floatValue()) return;
        if (inFight() && health > combatEatBelow.getValue().floatValue()) return;
        if (enemyTooClose()) return;
        if (regenerating && onlyWithoutRegen.getValue()) return;
        if (mc.thePlayer.isUsingItem() || !eatTimer.hasTimeElapsed(eatDelay.getValue().longValue())) return;

        int slot = findHeal();
        if (slot == -1) {
            if (pullHealToHotbar()) return;
            if (warnTimer.hasTimeElapsed(5000)) {
                NotificationManager.post(NotificationType.WARNING, "Fast Use", drinkPotions.getValue()
                        ? "No golden apples or healing potions" : "No golden apples to eat");
                warnTimer.reset();
            }
            return;
        }

        startEating(slot, false);
    }

    private boolean startEating(int slot, boolean beforeFight) {
        if (!SilentEater.start(this, slot, extraPackets.getValue().intValue(), minEatTime.getValue().longValue())) return false;
        if (eatNotify.getValue()) {
            ItemStack stack = mc.thePlayer.inventory.mainInventory[slot];
            boolean apple = stack != null && stack.getItem() instanceof ItemAppleGold;
            String what = apple ? "Eating a golden apple" : "Drinking a potion";
            float seconds = Math.max(1.6F, minEatTime.getValue().floatValue() / 1000F) + 0.3F;
            NotificationManager.post(NotificationType.INFO, "Fast Use", what + (beforeFight ? " before the fight" : "") + ", hold on...", seconds);
        }
        return true;
    }

    private void boostRegen() {
        if (!regenBoost.getValue() || mc.thePlayer.capabilities.isCreativeMode || mc.thePlayer.isDead) return;
        if (mc.thePlayer.getHealth() >= mc.thePlayer.getMaxHealth() || !SilentEater.regenerating()) return;
        if (rip.tempest.modules.impl.combat.AuraModule.fighting()) return;
        PacketUtils.sendPacketNoEventTimes(new C03PacketPlayer(mc.thePlayer.onGround), boostPackets.getValue().intValue());
    }

    static boolean inFight() {
        net.minecraft.entity.EntityLivingBase target = rip.tempest.modules.impl.combat.AuraModule.target();
        return target != null && mc.thePlayer.getDistanceToEntity(target) < 6.0F;
    }

    public static boolean enemyTooClose() {
        return (instance == null || !instance.eatInReach.getValue()) && enemyInReach();
    }

    private boolean eatBeforeFight() {
        if (!eatBeforeFights.getValue() || mc.thePlayer.isUsingItem() || mc.thePlayer.getAbsorptionAmount() > 0.0F
                || SilentEater.regenerating() || !beforeTimer.hasTimeElapsed(8000)) return false;
        double nearest = rip.tempest.modules.impl.combat.AuraModule.nearestArmedPlayer();
        if (nearest < 7.0 || nearest > beforeRange.getValue()) return false;
        int slot = SilentEater.hotbarGapple();
        if (slot == -1) return false;
        if (!startEating(slot, true)) return false;
        beforeTimer.reset();
        return true;
    }

    private static boolean enemyInReach() {
        net.minecraft.entity.EntityLivingBase target = rip.tempest.modules.impl.combat.AuraModule.target();
        return target != null && mc.thePlayer.getDistanceToEntity(target) < 4.5F;
    }

    private boolean isHeal(ItemStack stack) {
        if (stack == null) return false;
        if (stack.getItem() instanceof ItemAppleGold) return true;
        if (!drinkPotions.getValue() || !(stack.getItem() instanceof ItemPotion)) return false;
        if (ItemPotion.isSplash(stack.getMetadata())) return false;
        java.util.List<PotionEffect> effects = ((ItemPotion) stack.getItem()).getEffects(stack);
        if (effects == null || effects.isEmpty()) return false;
        boolean heals = false;
        for (PotionEffect effect : effects) {
            Potion potion = Potion.potionTypes[effect.getPotionID()];
            if (potion == null || potion.isBadEffect()) return false;
            if (effect.getPotionID() == Potion.regeneration.id || effect.getPotionID() == Potion.heal.id) heals = true;
        }
        return heals;
    }

    private boolean pullHealToHotbar() {
        int from = -1;
        for (int pass = 0; pass < 2 && from == -1; pass++) {
            for (int i = 9; i < 36; i++) {
                ItemStack stack = mc.thePlayer.inventory.mainInventory[i];
                if (isHeal(stack) && (stack.getItem() instanceof ItemAppleGold) == (pass == 0)) {
                    from = i;
                    break;
                }
            }
        }
        if (from == -1) return false;
        if (!pullTimer.hasTimeElapsed(500)) return true;
        int to = 8;
        for (int i = 0; i < 9; i++) {
            if (mc.thePlayer.inventory.mainInventory[i] == null) {
                to = i;
                break;
            }
        }
        if (to == mc.thePlayer.inventory.currentItem && mc.thePlayer.inventory.mainInventory[to] != null) {
            to = to == 8 ? 7 : 8;
        }
        mc.playerController.windowClick(mc.thePlayer.inventoryContainer.windowId, from, to, 2, mc.thePlayer);
        pullTimer.reset();
        return true;
    }

    private int findHeal() {
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < 9; i++) {
                ItemStack stack = mc.thePlayer.inventory.mainInventory[i];
                if (isHeal(stack) && (stack.getItem() instanceof ItemAppleGold) == (pass == 0)) return i;
            }
        }
        return -1;
    }

    @Override
    public void onDisable() {
        if (SilentEater.owns(this)) SilentEater.stop();
        mc.timer.timerSpeed = 1.0f;
        super.onDisable();
    }
}
