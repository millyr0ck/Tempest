package rip.tempest.utils.mc;

import net.minecraft.item.Item;
import net.minecraft.item.ItemAppleGold;
import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import rip.tempest.api.events.impl.packet.PacketSendEvent;

import static rip.tempest.utils.Util.mc;

public final class SilentEater {
    private static final int EAT_TICKS = 32;
    private static final long GIVE_UP_MS = 4000;

    private static boolean eating;
    private static int slot, startCount, serverTicks, extraPackets;
    private static long start, minEatMs;
    private static Item startItem;
    private static Object owner;

    private SilentEater() {
    }

    public static boolean isEating() {
        if (eating && System.currentTimeMillis() - start > GIVE_UP_MS) stop();
        return eating;
    }

    public static boolean start(Object who, int hotbarSlot, int extra, long minMs) {
        if (eating || mc.thePlayer == null || hotbarSlot < 0 || hotbarSlot > 8) return false;
        ItemStack stack = mc.thePlayer.inventory.getStackInSlot(hotbarSlot);
        if (stack == null) return false;
        slot = hotbarSlot;
        startCount = stack.stackSize;
        startItem = stack.getItem();
        extraPackets = extra;
        minEatMs = Math.max(1, minMs);
        if (slot != mc.thePlayer.inventory.currentItem) PacketUtils.sendPacketNoEvent(new C09PacketHeldItemChange(slot));
        PacketUtils.sendPacketNoEvent(new C08PacketPlayerBlockPlacement(stack));
        serverTicks = 0;
        start = System.currentTimeMillis();
        owner = who;
        eating = true;
        return true;
    }

    public static boolean barelyStarted() {
        return isEating() && serverTicks < EAT_TICKS / 2;
    }

    public static boolean owns(Object who) {
        return eating && owner == who;
    }

    public static void tick(Object who) {
        if (!eating || owner != who) return;
        if (mc.thePlayer == null) {
            eating = false;
            return;
        }
        ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
        boolean eaten = stack == null || stack.getItem() != startItem || stack.stackSize < startCount;
        long elapsed = System.currentTimeMillis() - start;
        if (eaten || elapsed > GIVE_UP_MS) {
            stop();
            return;
        }
        serverTicks++;
        int allowed = (int) Math.min(EAT_TICKS, EAT_TICKS * elapsed / minEatMs) - serverTicks;
        int extra = rip.tempest.modules.impl.combat.AuraModule.fighting() ? 0 : Math.max(0, Math.min(extraPackets, allowed));
        if (extra > 0) {
            PacketUtils.sendPacketNoEventTimes(new C03PacketPlayer(mc.thePlayer.onGround), extra);
            serverTicks += extra;
        }
    }

    public static void stop() {
        if (!eating) return;
        eating = false;
        owner = null;
        if (mc.thePlayer != null && slot != mc.thePlayer.inventory.currentItem) {
            PacketUtils.sendPacketNoEvent(new C09PacketHeldItemChange(mc.thePlayer.inventory.currentItem));
        }
    }

    public static void guard(PacketSendEvent event) {
        if (!isEating()) return;
        Packet<?> packet = event.getPacket();
        if (packet instanceof C08PacketPlayerBlockPlacement || packet instanceof C09PacketHeldItemChange
                || packet instanceof C07PacketPlayerDigging digging && digging.getStatus() == C07PacketPlayerDigging.Action.RELEASE_USE_ITEM) {
            event.setCancelled(true);
        }
    }

    public static boolean regenerating() {
        PotionEffect regen = mc.thePlayer.getActivePotionEffect(Potion.regeneration);
        return regen != null && regen.getDuration() > 0;
    }

    public static int hotbarGapple() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.thePlayer.inventory.mainInventory[i];
            if (stack != null && stack.getItem() instanceof ItemAppleGold) return i;
        }
        return -1;
    }

    public static int inventoryGapple() {
        for (int i = 9; i < 36; i++) {
            ItemStack stack = mc.thePlayer.inventory.mainInventory[i];
            if (stack != null && stack.getItem() instanceof ItemAppleGold) return i;
        }
        return -1;
    }
}
