package rip.tempest.modules.impl.movement;

import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.events.impl.player.StrafeEvent;
import rip.tempest.api.events.impl.player.TeleportEvent;
import rip.tempest.api.notifications.NotificationManager;
import rip.tempest.api.notifications.NotificationType;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.modules.SubModes;
import rip.tempest.modules.impl.movement.longjump.EmuLongJump;
import rip.tempest.modules.impl.movement.longjump.RewoundLongJump;
import rip.tempest.processes.TargetSelectionProcess;
import rip.tempest.utils.client.Timer;
import rip.tempest.utils.mc.MovementUtils;
import rip.tempest.utils.mc.PacketUtils;
import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.block.BlockAir;
import net.minecraft.item.ItemEnderPearl;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.client.C0BPacketEntityAction;
import net.minecraft.util.BlockPos;

import rip.tempest.utils.mc.PacketTeleport;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Long Jump", category = ModuleCategory.MOVEMENT)
public final class LongJumpModule extends Module {
    private final ModeProperty<Mode> mode = new ModeProperty<>("Mode", Mode.Vanilla);
    private final NumberProperty height = new NumberProperty("Height", 0.5, () -> mode.getValue() == Mode.Vanilla, 0.1, 1, 0.01);
    private final NumberProperty speed = new NumberProperty("Speed", 1, () -> mode.getValue() == Mode.Vanilla, 0.1, 9.5, 0.1);
    private final NumberProperty groundSpeed = new NumberProperty("Ground Speed", 0.4, () -> mode.getValue() == Mode.NCP, 0.1, 3, 0.1);
    private final NumberProperty jumpSpeed = new NumberProperty("Jump Speed", 1.4, () -> mode.getValue() == Mode.NCP, 0, 3, 0.1);
    private final NumberProperty glide = new NumberProperty("Glide", 0, () -> mode.getValue() == Mode.NCP, 0, 3, 0.5);
    private final NumberProperty timer = new NumberProperty("Timer", 1, () -> mode.getValue() == Mode.NCP, 0.1, 10, 0.1);

    private final Property<Boolean> pearlToPlayer = new Property<>("To Closest Player", false, () -> pearlSettings());
    private final NumberProperty pearlSpeed = new NumberProperty("Pearl Speed", 3.0, () -> pearlSettings() && !pearlToPlayer.getValue(), 0.5, 9.5, 0.1);

    private final NumberProperty pearlHeight = new NumberProperty("Pearl Height", 10, () -> pearlSettings() && !pearlToPlayer.getValue(), 1, 30, 0.5);

    private final Property<Boolean> instant = new Property<>("Instant Teleport", false, () -> pearlSettings() && pearlToPlayer.getValue());
    private final NumberProperty packetStep = new NumberProperty("Packet Step", 8.5, () -> pearlSettings() && pearlToPlayer.getValue() && (instant.getValue() || hovering()), 1, 9.9, 0.1);
    private final Property<Boolean> hover = new Property<>("Hover Above Head", false, () -> pearlSettings() && pearlToPlayer.getValue());
    private final NumberProperty hoverHeight = new NumberProperty("Hover Height", 3, () -> hovering(), 0.5, 6, 0.5);
    private final NumberProperty hoverTime = new NumberProperty("Hover Time", 3, () -> hovering(), 0.5, 10, 0.25);
    private final NumberProperty dropEarly = new NumberProperty("Drop Early", 5, () -> hovering(), 1, 20, 1);
    private final Property<Boolean> landBehind = new Property<>("Land Behind Target", true, () -> pearlSettings() && pearlToPlayer.getValue() && instant.getValue() && !hover.getValue());
    private final NumberProperty chaseSpeed = new NumberProperty("Chase Speed", 9.5, () -> pearlSettings() && pearlToPlayer.getValue() && !instant.getValue(), 1, 100, 0.5);

    private final NumberProperty rewoundBoost = new NumberProperty("Boost", 4.5, this::rewound, 2.5, 6.0, 0.01);
    private final Property<Boolean> fastFly = new Property<>("Fast Fly", true, this::rewound);
    private final Property<Boolean> toggleOnLand = new Property<>("Toggle On Land", true, () -> rewound() && !fastFly.getValue());
    private final Property<Boolean> bowDamage = new Property<>("Bow Damage", false, () -> rewound() && fastFly.getValue());
    private final NumberProperty bowSpeed = new NumberProperty("Bow Speed", 100, () -> rewound() && bowDamage.getValue(), 10, 200, 1);
    private final Property<Boolean> c13Packet = new Property<>("C13 Packet", true, this::rewound);
    private final Property<Boolean> choke = new Property<>("Choke", false, () -> rewound() && fastFly.getValue());
    private final NumberProperty chokeTicks = new NumberProperty("Choke Ticks", 50, () -> rewound() && fastFly.getValue() && choke.getValue(), 2, 70, 1);
    private final NumberProperty velocityBoost = new NumberProperty("Velocity Boost", 0.5, () -> rewound() && fastFly.getValue(), 0.0, 1.0, 0.01);
    private final NumberProperty startTimer = new NumberProperty("Start Timer", 0.0, () -> rewound() && fastFly.getValue(), 0.0, 2.0, 0.01);
    private final Property<Boolean> progressBar = new Property<>("Progress Bar", false, () -> rewound() && fastFly.getValue());

    private final NumberProperty emuAirSpeed = new NumberProperty("Emu Air Speed", 1.60, this::emu, 0.5, 3.5, 0.05);
    private final NumberProperty emuGlide = new NumberProperty("Emu Glide", 0.032, this::emu, 0.0, 0.06, 0.002);
    private final NumberProperty emuTimer = new NumberProperty("Emu Timer", 1.25, this::emu, 0.8, 3.0, 0.05);
    private final Property<Boolean> emuSelfDamage = new Property<>("Emu Self Damage", true, this::emu);
    private final Property<Boolean> emuAutoDisable = new Property<>("Emu Auto Disable", true, this::emu);
    private final Property<Boolean> emuWaitForDamage = new Property<>("Waits Indefinitely Damage", false, this::emu);
    private final Property<Boolean> emuPearl = new Property<>("Pearl LongJump", true, this::emu);

    private final SubModes<Mode> subModes = new SubModes<>(this, mode, Mode.class)
            .add(Mode.Emu, new EmuLongJump(this, emuAirSpeed, emuGlide, emuTimer, emuSelfDamage, emuAutoDisable, emuWaitForDamage))
            .add(Mode.RewoundPaper, new RewoundLongJump(this, toggleOnLand, rewoundBoost, fastFly, progressBar, bowDamage, bowSpeed,
                    c13Packet, choke, velocityBoost, chokeTicks, startTimer));

    private boolean emuPearlActive;

    private boolean emu() {
        return mode.getValue() == Mode.Emu;
    }

    private boolean pearlSettings() {
        return mode.getValue() == Mode.Pearl || (emu() && emuPearl.getValue());
    }

    private boolean hovering() {
        return pearlSettings() && pearlToPlayer.getValue() && hover.getValue();
    }

    private Mode activeMode() {
        if (destination != null || (emuPearlActive && emu())) return Mode.Pearl;
        return mode.getValue();
    }

    public static boolean hasPearl() {
        return mc.thePlayer != null && findPearl() != -1;
    }

    public boolean pearlTo(double x, double y, double z, double packetStep) {
        if (isEnabled()) return false;
        destination = new double[]{x, y, z};
        destinationStep = packetStep;
        toggle();
        if (!isEnabled()) destination = null;
        return isEnabled();
    }

    private boolean rewound() {
        return mode.getValue() == Mode.RewoundPaper;
    }

    private enum Mode {
        Vanilla("Vanilla"),
        OldIntaveBoat("Vanilla Intave Boat"),
        NCP("NCP"),
        DoubleJump("Double Jump"),

        Bow("Bow"),

        Pearl("Pearl"),

        RewoundPaper("Rewound Paper"),

        Emu("Emu");
        public final String name;

        Mode(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private boolean reset;
    private double nSpeed;

    private boolean bowBoosted;
    private int bowBoostTicks;
    private int bowLastHurtTime;

    private enum PearlStage { SELECT, THROW, WAIT, LAUNCH, FLY, HOVER }

    private static final C08PacketPlayerBlockPlacement PEARL_THROW =
            new C08PacketPlayerBlockPlacement(new BlockPos(-1, -1, -1), 255, null, 0.0F, 0.0F, 0.0F);

    private final Timer pearlTimer = new Timer();
    private PearlStage pearlStage = PearlStage.SELECT;
    private int pearlSlot = -1;
    private int pearlFlyTicks;
    private EntityPlayer pearlTarget;
    private double[] safeSpot;
    private double[] destination;
    private double destinationStep;

    private int targetVoidTicks;

    @EventLink
    public final Listener<StrafeEvent> onStrafe = event -> {
        if (activeMode() == Mode.Vanilla) {
            if (mc.thePlayer.onGround) {
                mc.thePlayer.motionY = height.getValue().floatValue();
            }
            event.setSpeed(speed.getValue().floatValue());
        }
        if (activeMode() == Mode.NCP) {
            final double base = MovementUtils.getAllowedHorizontalDistance();

            if (MovementUtils.isMoving()) {
                switch (mc.thePlayer.offGroundTicks) {
                    case 0:
                        mc.thePlayer.motionY = 0.42f;
                        nSpeed = groundSpeed.getValue().doubleValue();
                        break;

                    case 1:
                        nSpeed = jumpSpeed.getValue().doubleValue();
                        break;

                    default:
                        nSpeed -= nSpeed / MovementUtils.BUNNY_FRICTION;
                        break;
                }

                mc.timer.timerSpeed = timer.getValue().floatValue();
                reset = false;
            } else if (!reset) {
                nSpeed = MovementUtils.getAllowedHorizontalDistance();
                mc.timer.timerSpeed = 1;
                reset = true;
            }

            if (mc.thePlayer.fallDistance > 0) {
                mc.thePlayer.motionY += glide.getValue().floatValue() / 100;
            }

            if (mc.thePlayer.isCollidedHorizontally) {
                nSpeed = MovementUtils.getAllowedHorizontalDistance();
            }

            event.setSpeed(Math.max(nSpeed, base), Math.random() / 2000);
        }
        if (activeMode() == Mode.Pearl) {
            switch (pearlStage) {
                case SELECT, THROW, WAIT -> {
                    event.setCancelled();
                    mc.thePlayer.motionX = 0;
                    mc.thePlayer.motionZ = 0;
                }
                case LAUNCH -> {
                    pearlFlyTicks = 0;
                    if (destination != null) {
                        if (instant.getValue()) {
                            event.setCancelled();
                            if (!PacketTeleport.to(destination[0], destination[1], destination[2], destinationStep, 200)) {
                                NotificationManager.post(NotificationType.WARNING, "Long Jump", "That spot is too far to teleport to");
                            }
                            toggle();
                            return;
                        }
                        pearlStage = PearlStage.FLY;
                        flyTo(event, destination[0], destination[1], destination[2]);
                        return;
                    }
                    if (pearlToPlayer.getValue()) {
                        pearlTarget = closestPlayer();
                        targetVoidTicks = 0;
                        if (pearlTarget == null) {
                            event.setCancelled();
                            NotificationManager.post(NotificationType.WARNING, "Long Jump", "No player to fly to");
                            toggle();
                            return;
                        }
                        if (hover.getValue()) safeSpot = new double[]{mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ};
                        if (instant.getValue()) {
                            event.setCancelled();
                            if (hover.getValue()) {
                                if (PacketTeleport.to(pearlTarget.posX, pearlTarget.posY + pearlTarget.height + hoverHeight.getValue(),
                                        pearlTarget.posZ, packetStep.getValue(), 200)) {
                                    pearlStage = PearlStage.HOVER;
                                    pearlFlyTicks = 0;
                                    return;
                                }
                                NotificationManager.post(NotificationType.WARNING, "Long Jump", "Target is too far to teleport to");
                                toggle();
                                return;
                            }
                            teleportTo(pearlTarget);
                            toggle();
                            return;
                        }
                        pearlStage = PearlStage.FLY;
                        chase(event);
                        return;
                    }
                    nSpeed = pearlSpeed.getValue().doubleValue();
                    mc.thePlayer.motionY = launchMotion(pearlHeight.getValue().doubleValue());
                    pearlFlyTicks = 0;
                    pearlStage = PearlStage.FLY;
                    pearlStrafe(event);
                }
                case HOVER -> hoverOver(event);
                case FLY -> {
                    if (destination != null) {
                        flyTo(event, destination[0], destination[1], destination[2]);
                        return;
                    }
                    if (pearlTarget != null) {
                        chase(event);
                        return;
                    }
                    nSpeed -= nSpeed / MovementUtils.BUNNY_FRICTION;
                    if (mc.thePlayer.isCollidedHorizontally) {
                        nSpeed = MovementUtils.getAllowedHorizontalDistance();
                    }
                    pearlStrafe(event);
                }
            }
        }
        if (activeMode() == Mode.DoubleJump) {
            if (mc.thePlayer.onGround) {
                mc.thePlayer.jump();
                mc.thePlayer.jump();
                this.toggle();
            }
        }
    };

    @EventLink
    public final Listener<MotionEvent> motionEventListener = e -> {
        setSuffix(emuPearlActive && emu() ? "Emu Pearl" : activeMode().toString());
        if (!e.isPre()) return;
        if (activeMode() == Mode.Pearl) {
            pearlMotion(e);
            return;
        }
        if (activeMode() == Mode.Bow) {
            int ht = mc.thePlayer.hurtTime;
            if (!bowBoosted && ht > bowLastHurtTime && ht >= 8) {
                bowBoosted = true;
                bowBoostTicks = 0;
                mc.thePlayer.motionY = 0.42F;
                mc.timer.timerSpeed = 1.3F;
            }
            bowLastHurtTime = ht;
            if (bowBoosted) {
                MovementUtils.setSpeed(e, 2.5);
                bowBoostTicks++;
                if (bowBoostTicks > 20) {
                    bowBoosted = false;
                    mc.timer.timerSpeed = 1.0F;
                }
            }
        }
        if (activeMode() == Mode.OldIntaveBoat) {
            if (mc.thePlayer.isRiding()) {
                PacketUtils.sendSilentPacket(new C0BPacketEntityAction(mc.thePlayer, C0BPacketEntityAction.Action.START_SNEAKING));
                PacketUtils.sendSilentPacket(new C03PacketPlayer.C04PacketPlayerPosition(mc.thePlayer.posX - Math.sin(Math.toRadians((double) mc.thePlayer.rotationYaw)) * 3.0D, mc.thePlayer.posY + 2.0D, mc.thePlayer.posZ + Math.cos(Math.toRadians((double) mc.thePlayer.rotationYaw)) * 3.0D, false));
                this.toggle();
            }
        }
    };

    @EventLink
    public final Listener<TeleportEvent> onTeleport = event -> {
        nSpeed = 0;
        if (activeMode() != Mode.Pearl) return;
        if (pearlStage == PearlStage.WAIT) {
            pearlStage = PearlStage.LAUNCH;
        } else if (pearlStage == PearlStage.FLY || pearlStage == PearlStage.HOVER) {
            toggle();
        }
    };

    private void pearlMotion(MotionEvent e) {
        switch (pearlStage) {
            case SELECT -> {
                int slot = findPearl();
                if (slot == -1) {
                    if (emuPearlActive && emu()) {
                        emuPearlActive = false;
                        subModes.enable();
                        return;
                    }
                    NotificationManager.post(NotificationType.WARNING, "Long Jump", "You need an ender pearl on your hotbar");
                    toggle();
                    return;
                }
                pearlSlot = slot;
                if (mc.thePlayer.inventory.currentItem != slot) {
                    PacketUtils.sendPacketNoEvent(new C09PacketHeldItemChange(slot));
                }

                e.setPitch(90.0F);
                pearlStage = PearlStage.THROW;
            }
            case THROW -> {
                PacketUtils.sendPacketNoEvent(PEARL_THROW);
                restorePearlSlot();
                pearlTimer.reset();
                pearlStage = PearlStage.WAIT;
            }
            case WAIT -> {
                if (pearlTimer.hasTimeElapsed(3000)) {
                    NotificationManager.post(NotificationType.WARNING, "Long Jump", "The pearl never landed");
                    toggle();
                }
            }
            case HOVER -> pearlFlyTicks++;
            case FLY -> {
                pearlFlyTicks++;
                boolean landed = pearlTarget == null && destination == null && mc.thePlayer.onGround && pearlFlyTicks > 2;
                if (landed || pearlFlyTicks > 200) {
                    toggle();
                }
            }
            default -> {
            }
        }
    }

    private void chase(StrafeEvent event) {
        event.setCancelled();
        if (pearlTarget.isDead || !mc.theWorld.playerEntities.contains(pearlTarget)) {
            NotificationManager.post(NotificationType.WARNING, "Long Jump", "Lost the target");
            MovementUtils.stop();
            toggle();
            return;
        }

        boolean dropping = !pearlTarget.onGround && pearlTarget.posY < pearlTarget.lastTickPosY && overVoid(pearlTarget);
        targetVoidTicks = dropping ? targetVoidTicks + 1 : 0;
        if (targetVoidTicks >= 8) {
            NotificationManager.post(NotificationType.WARNING, "Long Jump", "Target is falling into the void");
            MovementUtils.stop();
            mc.thePlayer.motionY = 0;
            toggle();
            return;
        }

        double above = hover.getValue() ? pearlTarget.height + hoverHeight.getValue() : 0;
        flyTo(event, pearlTarget.posX, pearlTarget.posY + above, pearlTarget.posZ);
    }

    private void flyTo(StrafeEvent event, double x, double y, double z) {
        event.setCancelled();
        double dx = x - mc.thePlayer.posX;
        double dy = y - mc.thePlayer.posY;
        double dz = z - mc.thePlayer.posZ;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (distance <= 1.0) {
            MovementUtils.stop();
            mc.thePlayer.motionY = 0;
            if (pearlTarget != null && hover.getValue()) {
                pearlStage = PearlStage.HOVER;
                pearlFlyTicks = 0;
                return;
            }
            toggle();
            return;
        }

        double step = chaseSpeed.getValue().doubleValue();

        double scale = distance <= step ? 1.0 : step / distance;
        mc.thePlayer.motionX = dx * scale;
        mc.thePlayer.motionY = dy * scale;
        mc.thePlayer.motionZ = dz * scale;
        if (mc.thePlayer.isCollidedHorizontally) {
            mc.thePlayer.motionY = Math.max(mc.thePlayer.motionY, Math.min(step, 2.0));
        }
        mc.thePlayer.fallDistance = 0;
    }

    private void hoverOver(StrafeEvent event) {
        event.setCancelled();
        int endTick = Math.round(hoverTime.getValue().floatValue() * 20);
        boolean lost = pearlTarget == null || pearlTarget.isDead || pearlTarget.getHealth() <= 0
                || !mc.theWorld.playerEntities.contains(pearlTarget);
        boolean targetFalling = !lost && !pearlTarget.onGround && overVoid(pearlTarget);
        boolean overNothing = overVoidAt(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
        if (!overNothing) {
            safeSpot = new double[]{mc.thePlayer.posX,
                    PacketTeleport.groundAt(mc.thePlayer.posX, mc.thePlayer.posY - 3, mc.thePlayer.posZ), mc.thePlayer.posZ};
        }
        if (lost || targetFalling || mc.thePlayer.posY < 0 || pearlFlyTicks >= endTick - dropEarly.getValue().intValue()) {
            dropToFloor();
            return;
        }
        double dx = pearlTarget.posX - mc.thePlayer.posX;
        double dy = pearlTarget.posY + pearlTarget.height + hoverHeight.getValue() - mc.thePlayer.posY;
        double dz = pearlTarget.posZ - mc.thePlayer.posZ;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double step = packetStep.getValue();
        double scale = distance <= step ? 1.0 : step / distance;
        mc.thePlayer.motionX = dx * scale;
        mc.thePlayer.motionY = dy * scale;
        mc.thePlayer.motionZ = dz * scale;
        mc.thePlayer.fallDistance = 0;
    }

    private void dropToFloor() {
        if (overVoidAt(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ)) {
            if (safeSpot != null) {
                PacketTeleport.to(safeSpot[0], safeSpot[1], safeSpot[2], packetStep.getValue(), 200);
                NotificationManager.post(NotificationType.INFO, "Long Jump", "Pulled back from the void");
            }
        } else {
            double floor = PacketTeleport.groundAt(mc.thePlayer.posX, mc.thePlayer.posY - 3, mc.thePlayer.posZ);
            if (floor < mc.thePlayer.posY) {
                PacketTeleport.to(mc.thePlayer.posX, floor, mc.thePlayer.posZ, packetStep.getValue(), 60);
            }
        }
        MovementUtils.stop();
        mc.thePlayer.motionY = 0;
        toggle();
    }

    private void teleportTo(EntityPlayer target) {
        double x = target.posX, y = target.posY, z = target.posZ;
        if (landBehind.getValue()) {
            double yaw = Math.toRadians(target.rotationYaw);
            double bx = x + Math.sin(yaw) * 1.2, bz = z - Math.cos(yaw) * 1.2;
            BlockPos feet = new BlockPos(bx, y, bz);
            boolean free = mc.theWorld.isAirBlock(feet) && mc.theWorld.isAirBlock(feet.up());
            boolean floor = !mc.theWorld.isAirBlock(feet.down());
            if (free && floor) {
                x = bx;
                z = bz;
            }
        }
        if (!PacketTeleport.to(x, y, z, packetStep.getValue(), 200)) {
            NotificationManager.post(NotificationType.WARNING, "Long Jump", "Target is too far to teleport to");
        }
    }

    private static EntityPlayer closestPlayer() {
        EntityPlayer closest = null;
        double best = Double.MAX_VALUE;
        for (Entity entity : TargetSelectionProcess.targetsWithin(Float.MAX_VALUE)) {
            if (!(entity instanceof EntityPlayer)) continue;

            if (!entity.onGround && overVoid(entity)) continue;
            double distance = mc.thePlayer.getDistanceSqToEntity(entity);
            if (distance < best) {
                best = distance;
                closest = (EntityPlayer) entity;
            }
        }
        return closest;
    }

    private static boolean overVoidAt(double x, double y, double z) {
        for (int by = (int) Math.floor(y) - 1; by >= 0; by--) {
            if (!(mc.theWorld.getBlockState(new BlockPos(x, by, z)).getBlock() instanceof BlockAir)) return false;
        }
        return true;
    }

    private static boolean overVoid(Entity entity) {
        for (int y = (int) Math.floor(entity.posY) - 1; y >= 0; y--) {
            if (!(mc.theWorld.getBlockState(new BlockPos(entity.posX, y, entity.posZ)).getBlock() instanceof BlockAir)) return false;
        }
        return true;
    }

    private void pearlStrafe(StrafeEvent event) {
        event.setCancelled();
        MovementUtils.setSpeed(nSpeed, mc.thePlayer.rotationYaw, 0, 1);
    }

    private void restorePearlSlot() {
        if (pearlSlot != -1 && pearlSlot != mc.thePlayer.inventory.currentItem) {
            PacketUtils.sendPacketNoEvent(new C09PacketHeldItemChange(mc.thePlayer.inventory.currentItem));
        }
        pearlSlot = -1;
    }

    private static int findPearl() {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.thePlayer.inventory.mainInventory[i];
            if (stack != null && stack.getItem() instanceof ItemEnderPearl) return i;
        }
        return -1;
    }

    private static double launchMotion(double height) {
        double lo = 0, hi = 5;
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            if (apex(mid) < height) lo = mid;
            else hi = mid;
        }
        return hi;
    }

    private static double apex(double motionY) {
        double y = 0;
        while (motionY > 0) {
            y += motionY;
            motionY = (motionY - 0.08) * 0.98;
        }
        return y;
    }

    @Override
    public void onEnable() {
        bowBoosted = false;
        bowBoostTicks = 0;
        bowLastHurtTime = 0;
        pearlStage = PearlStage.SELECT;
        pearlSlot = -1;
        pearlFlyTicks = 0;
        pearlTarget = null;
        safeSpot = null;
        emuPearlActive = destination == null && emu() && emuPearl.getValue() && hasPearl();
        if (destination == null && !emuPearlActive) subModes.enable();
        super.onEnable();
    }

    @Override
    public void onDisable() {
        subModes.disable();
        if (activeMode() == Mode.Vanilla || activeMode() == Mode.NCP) {
            MovementUtils.stop();
            mc.timer.timerSpeed = 1f;
        }
        if (activeMode() == Mode.Bow) {
            mc.timer.timerSpeed = 1f;
        }
        if (activeMode() == Mode.Pearl && mc.thePlayer != null) {
            if (pearlStage == PearlStage.THROW) restorePearlSlot();
            if (pearlStage == PearlStage.FLY) MovementUtils.stop();
        }
        pearlTarget = null;
        destination = null;
        bowBoosted = false;
        nSpeed = 0;
        emuPearlActive = false;
        super.onDisable();
    }
}
