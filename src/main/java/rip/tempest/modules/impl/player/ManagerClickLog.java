package rip.tempest.modules.impl.player;

import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C0DPacketCloseWindow;
import net.minecraft.network.play.client.C0EPacketClickWindow;
import net.minecraft.network.play.client.C16PacketClientStatus;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S2EPacketCloseWindow;
import net.minecraft.network.play.server.S2FPacketSetSlot;
import net.minecraft.network.play.server.S30PacketWindowItems;
import net.minecraft.network.play.server.S32PacketConfirmTransaction;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import static rip.tempest.utils.Util.mc;

final class ManagerClickLog {

    private static final long QUICK_RETURN = 1500L;
    private static final long WATCH_TIME = 6000L;
    private static final long CLOSE_AFTER = 4000L;
    private static final int MAX_LINES = 5000;

    private static final class Throw {
        private final int slot;
        private final String item;
        private final long time;
        private final boolean moving;

        private Throw(int slot, String item, long time, boolean moving) {
            this.slot = slot;
            this.item = item;
            this.time = time;
            this.moving = moving;
        }
    }

    private final List<String> lines = new ArrayList<>();
    private final List<Throw> watched = new ArrayList<>();
    private final int[] thrown = new int[2], quick = new int[2], late = new int[2], rejected = new int[2], gaps = new int[2];
    private final long[] gapTime = new long[2];
    private long start, lastThrow, lastOpen, lastTick;
    private boolean lastThrowMoving, active;
    private int longestTick;
    private Packet<?> lastSent;

    synchronized void tick(boolean inInventory, String blocked) {
        long now = System.currentTimeMillis();
        if (active && lastTick != 0) longestTick = (int) Math.max(longestTick, now - lastTick);
        lastTick = now;
        if (inInventory) lastOpen = now;
        if (!active) return;
        if (inInventory && blocked != null) add(now, "BLOCKED " + blocked);
        if (now - lastOpen > CLOSE_AFTER) save();
    }

    synchronized void thrown(int slot, ItemStack stack) {
        long now = System.currentTimeMillis();
        if (!active) {
            reset();
            active = true;
            start = now;
            lastOpen = now;
        }
        double x = mc.thePlayer.posX - mc.thePlayer.lastTickPosX, z = mc.thePlayer.posZ - mc.thePlayer.lastTickPosZ;
        double speed = Math.sqrt(x * x + z * z) * 20.0;
        boolean moving = speed > 0.4;
        int side = moving ? 1 : 0;
        String item = name(stack);
        long gap = lastThrow == 0 ? -1 : now - lastThrow;
        if (gap >= 0 && lastThrowMoving == moving) {
            gaps[side]++;
            gapTime[side] += gap;
        }
        boolean again = false;
        for (Throw other : watched) again |= other.slot == slot && other.item.equals(item);
        lastThrow = now;
        lastThrowMoving = moving;
        thrown[side]++;
        watched.add(new Throw(slot, item, now, moving));
        add(now, String.format(Locale.ROOT, "THROW slot=%d item=%s %s speed=%.2f ground=%b sprint=%b gap=%dms longestTick=%dms again=%b", slot, item,
                moving ? "MOVING" : "STILL", speed, mc.thePlayer.onGround, mc.thePlayer.isSprinting(), gap, longestTick, again));
        longestTick = 0;
    }

    synchronized void sent(Packet<?> packet) {
        if (!active || packet == lastSent) return;
        long now = System.currentTimeMillis();
        if (packet instanceof C0DPacketCloseWindow) add(now, "SENT close window");
        else if (packet instanceof C16PacketClientStatus status) add(now, "SENT " + status.getStatus());
        else if (packet instanceof C0EPacketClickWindow click) add(now, "SENT click slot=" + click.getSlotId() + " mode=" + click.getMode() + " id=" + click.getActionNumber());
        else return;
        lastSent = packet;
    }

    synchronized void received(Packet<?> packet) {
        if (!active) return;
        long now = System.currentTimeMillis();
        watched.removeIf(entry -> now - entry.time > WATCH_TIME);
        if (packet instanceof S2FPacketSetSlot set) {
            if (set.id() != 0 && set.id() != -1) return;
            add(now, "GOT slot window=" + set.id() + " slot=" + set.slot() + " item=" + name(set.item()));
            if (set.id() == 0) returned(now, set.slot(), set.item());
        } else if (packet instanceof S30PacketWindowItems items) {
            if (items.func_148911_c() != 0) return;
            add(now, "GOT full inventory");
            ItemStack[] stacks = items.getItemStacks();
            for (int slot = 0; slot < stacks.length; slot++) {
                for (Throw entry : new ArrayList<>(watched)) {
                    if (entry.slot != slot || !entry.item.equals(name(stacks[slot]))) continue;
                    returned(now, slot, stacks[slot]);
                    break;
                }
            }
        } else if (packet instanceof S32PacketConfirmTransaction confirm) {
            if (confirm.getWindowId() != 0 || confirm.getActionNumber() <= 0) return;
            add(now, "GOT click id=" + confirm.getActionNumber() + (confirm.func_148888_e() ? " accepted" : " REFUSED"));
            if (!confirm.func_148888_e()) rejected[lastThrowMoving ? 1 : 0]++;
        } else if (packet instanceof S2EPacketCloseWindow) {
            add(now, "GOT close window");
        } else if (packet instanceof S08PacketPlayerPosLook) {
            add(now, "GOT setback");
        }
    }

    private void returned(long now, int slot, ItemStack stack) {
        if (stack == null) return;
        String item = name(stack);
        Throw match = null;
        for (Throw entry : watched) {
            if (!entry.item.equals(item)) continue;
            if (match == null || entry.slot == slot && match.slot != slot) match = entry;
        }
        if (match == null) return;
        watched.remove(match);
        long after = now - match.time;
        boolean fast = match.slot == slot && after <= QUICK_RETURN;
        (fast ? quick : late)[match.moving ? 1 : 0]++;
        add(now, (fast ? "PUT BACK" : "CAME BACK LATER") + " item=" + item + " from=" + match.slot + " to=" + slot + " after=" + after + "ms thrown="
                + (match.moving ? "MOVING" : "STILL"));
    }

    private void add(long now, String line) {
        if (lines.size() < MAX_LINES) lines.add((now - start) + "ms " + line);
    }

    synchronized void save() {
        if (!active) return;
        active = false;
        File dir = new File(mc.mcDataDir, "Tempest/managerlogs");
        dir.mkdirs();
        File file = new File(dir, "manager-" + new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date()) + ".txt");
        try (FileWriter writer = new FileWriter(file)) {
            for (int side = 0; side < 2; side++) {
                writer.write(String.format(Locale.ROOT, "%s thrown=%d putBack=%d cameBackLater=%d refused=%d averageGap=%dms%n", side == 1 ? "MOVING" : "STILL",
                        thrown[side], quick[side], late[side], rejected[side], gaps[side] == 0 ? -1 : gapTime[side] / gaps[side]));
            }
            for (String line : lines) writer.write(line + System.lineSeparator());
        } catch (IOException ignored) {
        }
        reset();
    }

    private void reset() {
        lines.clear();
        watched.clear();
        for (int side = 0; side < 2; side++) {
            thrown[side] = quick[side] = late[side] = rejected[side] = gaps[side] = 0;
            gapTime[side] = 0;
        }
        lastThrow = 0;
        longestTick = 0;
        lastSent = null;
    }

    private static String name(ItemStack stack) {
        return stack == null ? "empty" : stack.getItem().getUnlocalizedName() + ":" + stack.getMetadata() + "x" + stack.stackSize;
    }
}
