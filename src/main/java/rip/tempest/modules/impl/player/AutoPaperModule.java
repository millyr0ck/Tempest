package rip.tempest.modules.impl.player;

import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.utils.mc.PacketUtils;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.init.Items;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.client.C0DPacketCloseWindow;
import net.minecraft.network.play.client.C0EPacketClickWindow;
import net.minecraft.network.play.server.S2DPacketOpenWindow;
import net.minecraft.network.play.server.S2EPacketCloseWindow;
import net.minecraft.network.play.server.S30PacketWindowItems;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.util.StringUtils;
import net.minecraft.world.World;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Auto Paper", category = ModuleCategory.PLAYER, description = "Picks the Paper challenge in Skywars before the game starts")
public final class AutoPaperModule extends Module {
    private static final int CHALLENGE_SLOT = 7;
    private static final long PREGAME_WINDOW_MS = 90_000L, CLICK_DELAY_MS = 200L, CLOSE_DELAY_MS = 600L, MENU_WAIT_MS = 2000L;

    private final Property<Boolean> silent = new Property<>("Silent", true);

    private World lastWorld;
    private long worldJoinTime, windowOpenTime;
    private volatile long lastUse;
    private boolean done, clicked;

    private volatile int hiddenWindow = -1;
    private volatile long hiddenAt;
    private volatile ItemStack[] hiddenItems;

    private static boolean skywars() {
        if (mc.theWorld == null) return false;
        ScoreObjective sidebar = mc.theWorld.getScoreboard().getObjectiveInDisplaySlot(1);
        return sidebar != null && StringUtils.stripControlCodes(sidebar.getDisplayName()).toUpperCase().contains("SKYWARS");
    }

    private boolean waitingForMenu() {
        return silent.getValue() && !done && lastUse != 0 && System.currentTimeMillis() - lastUse < MENU_WAIT_MS;
    }

    @EventLink
    public final Listener<PacketReceiveEvent> onReceive = event -> {
        if (event.getPacket() instanceof S2DPacketOpenWindow open) {
            if (hiddenWindow == -1 && open.hasSlots() && waitingForMenu()) {
                hiddenItems = null;
                hiddenAt = System.currentTimeMillis();
                hiddenWindow = open.getWindowId();
                event.setCancelled();
            }
        } else if (event.getPacket() instanceof S30PacketWindowItems items) {
            if (hiddenWindow != -1 && items.func_148911_c() == hiddenWindow) {
                hiddenItems = items.getItemStacks();
                event.setCancelled();
            }
        } else if (event.getPacket() instanceof S2EPacketCloseWindow) {
            hiddenWindow = -1;
        }
    };

    @EventLink
    public final Listener<MotionEvent> onMotion = event -> {
        if (!event.isPre()) return;
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || mc.theWorld == null) return;

        if (mc.theWorld != lastWorld) {
            lastWorld = mc.theWorld;
            worldJoinTime = System.currentTimeMillis();
            done = false;
            windowOpenTime = 0;
            clicked = false;
            lastUse = 0;
            hiddenWindow = -1;
        }

        if (hiddenWindow != -1) {
            hiddenMenu();
            return;
        }

        if (done || !skywars()) return;
        if (System.currentTimeMillis() - worldJoinTime > PREGAME_WINDOW_MS) return;

        Container open = p.openContainer;
        if (open instanceof ContainerChest chest && open != p.inventoryContainer) {
            long now = System.currentTimeMillis();
            if (windowOpenTime == 0) windowOpenTime = now;
            long since = now - windowOpenTime;

            ItemStack stack = chest.getLowerChestInventory().getStackInSlot(CHALLENGE_SLOT);
            if (!clicked && since > CLICK_DELAY_MS && stack != null && stack.getItem() == Items.paper) {
                mc.playerController.windowClick(open.windowId, CHALLENGE_SLOT, 0, 0, p);
                clicked = true;
                lastUse = now;
            }
            if (clicked && since > CLOSE_DELAY_MS) {
                done = true;
                p.closeScreen();
            }
            return;
        }

        windowOpenTime = 0;
        clicked = false;

        if (System.currentTimeMillis() - lastUse < 2000L) return;
        ItemStack hotbar = p.inventoryContainer.getSlot(36 + CHALLENGE_SLOT).getStack();
        if (hotbar == null || hotbar.getItem() != Items.blaze_powder) return;

        p.sendQueue.addToSendQueue(new C09PacketHeldItemChange(CHALLENGE_SLOT));
        p.sendQueue.addToSendQueue(new C08PacketPlayerBlockPlacement(hotbar));
        p.sendQueue.addToSendQueue(new C09PacketHeldItemChange(p.inventory.currentItem));
        lastUse = System.currentTimeMillis();
    };

    private void hiddenMenu() {
        long since = System.currentTimeMillis() - hiddenAt;
        ItemStack[] items = hiddenItems;
        int window = hiddenWindow;

        if (items == null) {
            if (since > MENU_WAIT_MS) closeHidden(window);
            return;
        }
        if (!clicked && since > CLICK_DELAY_MS) {
            ItemStack stack = CHALLENGE_SLOT < items.length ? items[CHALLENGE_SLOT] : null;
            if (stack == null || stack.getItem() != Items.paper) {
                closeHidden(window);
                return;
            }
            PacketUtils.sendPacketNoEvent(new C0EPacketClickWindow(window, CHALLENGE_SLOT, 0, 0, stack.copy(), (short) 1));
            clicked = true;
        }
        if (clicked && since > CLOSE_DELAY_MS) closeHidden(window);
    }

    private void closeHidden(int window) {
        PacketUtils.sendPacketNoEvent(new C0DPacketCloseWindow(window));
        hiddenWindow = -1;
        hiddenItems = null;
        clicked = false;
        done = true;
    }

    @Override
    public void onEnable() {
        lastWorld = null;
        hiddenWindow = -1;
        super.onEnable();
    }
}
