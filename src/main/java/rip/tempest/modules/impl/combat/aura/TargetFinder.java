package rip.tempest.modules.impl.combat.aura;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;
import rip.tempest.modules.impl.combat.AuraModule;
import rip.tempest.modules.impl.visuals.PitModule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import static rip.tempest.utils.Util.mc;

public final class TargetFinder {
    private static final double[] BODY_HEIGHTS = {0.85, 0.5, 0.15};
    private static final double HALF_WIDTH = 0.4;

    private final AuraModule aura;
    private EntityLivingBase target;
    private List<EntityLivingBase> extras = Collections.emptyList();
    private final rip.tempest.utils.client.Timer switchTimer = new rip.tempest.utils.client.Timer();
    private int switchIndex;

    public TargetFinder(AuraModule aura) {
        this.aura = aura;
    }

    public void clear() {
        target = null;
        extras = Collections.emptyList();
    }

    public EntityLivingBase target() {
        return target;
    }

    public boolean hasTarget() {
        return target != null;
    }

    public List<EntityLivingBase> extras() {
        return extras;
    }

    public void update() {
        List<EntityLivingBase> inRange = new ArrayList<>();
        for (Entity entity : mc.theWorld.loadedEntityList) {
            if (entity instanceof EntityLivingBase living && valid(living)) inRange.add(living);
        }
        target = switch (aura.mode.getValue()) {
            case Rewound -> rewound(inRange);
            case Switch -> switched(inRange);
            default -> best(inRange);
        };
        extras = aura.mode.getValue() == AuraModule.Mode.Multi && target != null ? group(inRange) : Collections.emptyList();
    }

    private boolean valid(EntityLivingBase living) {
        return living.getDistanceToEntity(mc.thePlayer) <= aura.aimRange.getValue() && aura.canTarget(living)
                && !PitModule.belowHuntedBounty(living) && (aura.throughWalls.getValue() || aimPoint(living) != null);
    }

    private Comparator<EntityLivingBase> order() {
        Comparator<EntityLivingBase> order = switch (aura.priority.getValue()) {
            case FOV -> Comparator.comparingDouble(TargetFinder::angleTo);
            case Health -> Comparator.comparingDouble(EntityLivingBase::getHealth);
            case Distance -> Comparator.comparingDouble(entity -> mc.thePlayer.getDistanceToEntity(entity));
        };
        if (PitModule.huntsBounties()) {
            order = Comparator.<EntityLivingBase>comparingInt(entity -> -PitModule.bountyOf(entity)).thenComparing(order);
        }
        return order;
    }

    private EntityLivingBase best(List<EntityLivingBase> inRange) {
        return inRange.stream().min(order()).orElse(null);
    }

    private EntityLivingBase switched(List<EntityLivingBase> inRange) {
        if (inRange.isEmpty()) return null;
        if (switchTimer.hasTimeElapsed(aura.switchDelay.getValue(), true)) {
            switchIndex++;
            if (switchIndex > inRange.size() - 1) switchIndex = 0;
        }
        return inRange.get(Math.min(switchIndex, inRange.size() - 1));
    }

    private List<EntityLivingBase> group(List<EntityLivingBase> inRange) {
        int room = aura.maxTargets.getValue().intValue() - 1;
        List<EntityLivingBase> group = new ArrayList<>();
        inRange.stream().filter(entity -> entity != target).sorted(order()).limit(Math.max(0, room)).forEach(group::add);
        return group;
    }

    private EntityLivingBase rewound(List<EntityLivingBase> inRange) {
        EntityLivingBase current = inRange.contains(target) ? target : null;
        if (current != null && !justHit(current)) return current;
        return inRange.stream().filter(entity -> !justHit(entity)).min(order()).orElse(current);
    }

    private static boolean justHit(EntityLivingBase entity) {
        return entity.hurtResistantTime > 16;
    }

    public Vec3 aimPoint(EntityLivingBase entity) {
        Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        Vec3 nearest = new Vec3(MathHelper.clamp_double(eyes.xCoord, entity.posX - HALF_WIDTH, entity.posX + HALF_WIDTH),
                MathHelper.clamp_double(eyes.yCoord, entity.posY, entity.posY + entity.height),
                MathHelper.clamp_double(eyes.zCoord, entity.posZ - HALF_WIDTH, entity.posZ + HALF_WIDTH));
        if (aura.throughWalls.getValue() || visible(eyes, nearest)) return nearest;
        for (double height : BODY_HEIGHTS) {
            Vec3 point = new Vec3(entity.posX, entity.posY + entity.height * height, entity.posZ);
            if (visible(eyes, point)) return point;
        }
        return null;
    }

    private static boolean visible(Vec3 eyes, Vec3 point) {
        return mc.theWorld.rayTraceBlocks(eyes, point, false, true, false) == null;
    }

    private static double angleTo(EntityLivingBase entity) {
        double yaw = Math.toDegrees(Math.atan2(entity.posZ - mc.thePlayer.posZ, entity.posX - mc.thePlayer.posX)) - 90.0;
        return Math.abs(MathHelper.wrapAngleTo180_double(yaw - mc.thePlayer.rotationYaw));
    }
}
