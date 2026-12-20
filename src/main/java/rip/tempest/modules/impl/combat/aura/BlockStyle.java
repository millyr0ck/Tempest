package rip.tempest.modules.impl.combat.aura;

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import net.minecraft.item.ItemSword;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import rip.tempest.modules.impl.combat.AuraModule;
import rip.tempest.utils.client.Logger;
import rip.tempest.utils.mc.PacketUtils;
import rip.tempest.utils.mc.ViaPackets;

import static rip.tempest.utils.Util.mc;

public abstract class BlockStyle {
    private static final BlockPos OUTSIDE = new BlockPos(-1, -1, -1);

    protected final AuraModule aura;
    protected boolean blocking;

    protected BlockStyle(AuraModule aura) {
        this.aura = aura;
    }

    public void start() {
        blocking = false;
    }

    public void stop() {
    }

    public void pause() {
    }

    public void beforeUpdate() {
    }

    public void beforeMove() {
    }

    public void afterMove() {
    }

    public void tickEnd() {
    }

    public void beforeHit() {
    }

    public void afterHit() {
    }

    public void sent(Packet<?> packet) {
    }

    public boolean keepsBlock() {
        return false;
    }

    public static boolean holdingSword() {
        return mc.thePlayer != null && mc.thePlayer.getCurrentEquippedItem() != null
                && mc.thePlayer.getCurrentEquippedItem().getItem() instanceof ItemSword;
    }

    protected final boolean fighting() {
        return aura.targets().hasTarget() && holdingSword();
    }

    protected static void sendRelease(BlockPos pos) {
        PacketUtils.sendPacket(new C07PacketPlayerDigging(C07PacketPlayerDigging.Action.RELEASE_USE_ITEM, pos, EnumFacing.DOWN));
    }

    protected static void flickSlot() {
        int slot = mc.thePlayer.inventory.currentItem;
        PacketUtils.sendPacket(new C09PacketHeldItemChange(slot % 8 + 1));
        PacketUtils.sendPacket(new C09PacketHeldItemChange(slot));
    }

    private abstract static class UseItem extends BlockStyle {
        private UseItem(AuraModule aura) {
            super(aura);
        }

        protected final void raise() {
            mc.playerController.sendUseItem(mc.thePlayer, mc.theWorld, mc.thePlayer.getCurrentEquippedItem());
            blocking = true;
        }

        @Override
        public void beforeHit() {
            if (!blocking || !aura.releaseToHit.getValue()) return;
            mc.playerController.syncCurrentPlayItem();
            sendRelease(OUTSIDE);
            blocking = false;
        }

        @Override
        public void afterHit() {
            if (!blocking && aura.releaseToHit.getValue() && holdingSword()) raise();
        }

        @Override
        public void stop() {
            if (blocking) sendRelease(OUTSIDE);
        }
    }

    public static final class Post extends UseItem {
        public Post(AuraModule aura) {
            super(aura);
        }

        @Override
        public void afterMove() {
            if (fighting()) raise();
        }
    }

    public static final class NCP extends UseItem {
        public NCP(AuraModule aura) {
            super(aura);
        }

        @Override
        public void beforeMove() {
            if (blocking || fighting()) lower();
        }

        @Override
        public void afterMove() {
            if (fighting()) raise();
        }

        @Override
        public void beforeHit() {
            lower();
        }

        @Override
        public void afterHit() {
        }

        @Override
        public void pause() {
            lower();
        }

        @Override
        public void stop() {
            lower();
        }

        private void lower() {
            blocking = false;
            if (!aura.serverBlocking()) return;
            mc.playerController.syncCurrentPlayItem();
            sendRelease(BlockPos.ORIGIN);
        }
    }

    public static final class Rewound extends BlockStyle {
        private boolean hitSent;

        public Rewound(AuraModule aura) {
            super(aura);
        }

        @Override
        public void sent(Packet<?> packet) {
            if (packet instanceof C02PacketUseEntity use && use.getAction() == C02PacketUseEntity.Action.ATTACK) hitSent = true;
            else if (blocking && packet instanceof C09PacketHeldItemChange) mc.thePlayer.stopUsingItem();
        }

        @Override
        public void beforeMove() {
            if (fighting()) blocking = true;
            else lower();
        }

        @Override
        public void beforeHit() {
            hitSent = false;
        }

        @Override
        public void afterHit() {
            if (hitSent && holdingSword()) PacketUtils.sendPacket(new C08PacketPlayerBlockPlacement(mc.thePlayer.getHeldItem()));
        }

        @Override
        public void tickEnd() {
            if (!blocking || !aura.serverBlocking() || !holdingSword() || mc.thePlayer.isBlocking()) return;
            mc.thePlayer.setItemInUse(mc.thePlayer.getHeldItem(), mc.thePlayer.getHeldItem().getMaxItemUseDuration());
        }

        @Override
        public boolean keepsBlock() {
            return blocking;
        }

        @Override
        public void pause() {
            lower();
        }

        @Override
        public void stop() {
            lower();
        }

        private void lower() {
            if (!blocking) return;
            blocking = false;
            if (!holdingSword() || !aura.serverBlocking() && !mc.thePlayer.isUsingItem()) return;
            sendRelease(BlockPos.ORIGIN);
            mc.thePlayer.stopUsingItem();
        }
    }

    public static final class Spoof extends BlockStyle {
        public Spoof(AuraModule aura) {
            super(aura);
        }

        @Override
        public void beforeMove() {
            beforeHit();
            if (!fighting()) return;
            PacketUtils.sendPacket(new C08PacketPlayerBlockPlacement(mc.thePlayer.getCurrentEquippedItem()));
            blocking = true;
        }

        @Override
        public void beforeHit() {
            if (blocking) flickSlot();
            blocking = false;
        }
    }

    public static final class Watchdog extends BlockStyle {
        private int cooldown;

        public Watchdog(AuraModule aura) {
            super(aura);
        }

        @Override
        public void sent(Packet<?> packet) {
            if (packet instanceof C07PacketPlayerDigging || packet instanceof C09PacketHeldItemChange) blocking = false;
        }

        @Override
        public void beforeUpdate() {
            if (!fighting()) {
                if (blocking) cooldown = 0;
                stop();
            } else if (aura.alternatePacket.getValue()) {
                PacketUtils.sendPacket(new C08PacketPlayerBlockPlacement(null));
                blocking = true;
            } else if (!ProtocolVersion.v1_12_2.equals(ViaPackets.target())) {
                if (mc.thePlayer.ticksExisted % 40 == 0) Logger.chatPrint("This block mode needs version 1.12.2");
            } else if (!blocking) {
                if (--cooldown <= 0) raise(0);
            } else if (mc.thePlayer.ticksExisted % 3 == 0) {
                raise(1);
            }
        }

        private void raise(int hand) {
            ViaPackets.useItem(hand);
            blocking = true;
            cooldown = 3;
        }

        @Override
        public void stop() {
            if (!blocking) return;
            sendRelease(BlockPos.ORIGIN);
            blocking = false;
        }
    }

    public static final class Fake extends BlockStyle {
        public Fake(AuraModule aura) {
            super(aura);
        }
    }
}
