package rip.tempest.modules.impl.client.hackerdetector;

import rip.tempest.modules.impl.client.hackerdetector.Check.Rule;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class PlayerTrack {
    public interface Reporter {
        void flagged(PlayerTrack track, Rule rule, int level);
    }

    public record Spot(int id, double x, double y, double z) {
    }

    public record Look(double x, double y, double z, double lastX, double lastY, double lastZ, float yaw, float pitch,
                       boolean onGround, boolean sneaking, boolean sprinting, boolean using, boolean blocking, boolean swinging,
                       int swingTicks, int hurtTime, boolean riding, double boost, List<Spot> others) {
    }

    private static final int LAGS = 9, AIM_SWINGS = 80;
    private static final double SPEED_LIMIT = 0.36, HURT_SPEED_LIMIT = 0.6;

    public final int id;
    public final String name;
    private final Surroundings world;
    private final Reporter reporter;
    private final float[] levels = new float[Rule.values().length];

    public double x, y, z, motionX, motionY, motionZ, speed, lastMotionY, lastSpeed;
    public float yaw, pitch, turned, deltaYaw, deltaPitch;
    public boolean sneaking, sprinting, using, sword, bow, usable, holdsBlock;
    private boolean below, wasBelow;
    private int useUpdates;
    private long useStart, swingTime = -10000L, hurtTime = -10000L;
    private double boost = 1.0;

    private float reblock, sprintBuffer, blockSwing;
    private int sprintMoves;
    private final List<Long> swingsWhileUsing = new ArrayList<>();

    private double strafeX, strafeY, strafeZ, sampleSpeed;
    private float strafeYaw, strafeDirection, sampleDirection, sampleYaw;
    private boolean strafeStarted, sampling;
    private int sampleTicks;

    private double travelled, allowed, gapCredit, limitBuffer;
    private long limitTime = -1L, launchTime = -10000L;
    private float limitYaw;

    private float turnDelta, placeBuffer;
    private long turnTime = -10000L, checkTurnTime = -10000L, swapTime = -10000L;
    private boolean heldKnown, heldBlock;

    private Knock knock;
    private final List<Direction> recentKnocks = new ArrayList<>();

    private final List<List<Spot>> history = new ArrayList<>();
    private final int[] misses = new int[LAGS];
    private int aimed, aimTarget = -1, bearingTick;
    private double bearing, bearingMoved, bearingTicks;

    private final List<Long> blockStarts = new ArrayList<>(), swings = new ArrayList<>();
    private long lastMove = -1L;
    private int settled, floatTicks;

    private int tick, blockSwingTicks, sprintUseTicks, horizontalTicks, placeTicks, sneakPlaces;
    private int lastSneakTick = -1000, lastRiseTick = -1000, lastStopTick = -1000;
    private boolean wasSneaking, wasUsing;

    private int jumpTick = -1000, turnFlagTick = -1000;
    private double lastRise, turnFlags, floatFlags, circleFlags, useFlags;
    private float airYaw;

    private final List<double[]> path = new ArrayList<>();
    private int backwardsStreak, backwardsTick = -1000;

    private float snapOffset;
    private boolean snapKnown, snapAway, snapBack;
    private int snapStart, snapEnd;

    private static final class Knock {
        private final List<Float> directions = new ArrayList<>();
        private double lastX, lastZ, lastY, spread, movement;
        private float first;
        private int response, waiting;
        private boolean launched, uncertain, placed;
    }

    private record Direction(float angle, long time) {
    }

    public PlayerTrack(int id, String name, Surroundings world, Reporter reporter) {
        this.id = id;
        this.name = name;
        this.world = world;
        this.reporter = reporter;
    }

    public void start(double x, double y, double z, float yaw, float pitch, boolean sneaking, boolean sprinting, boolean using) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.sneaking = sneaking;
        this.sprinting = sprinting;
        this.using = using;
        below = wasBelow = world.standing(x, y, z);
    }

    public void move(double x, double y, double z, Float yaw, Float pitch, boolean positioned, boolean teleport, long now) {
        if (lastMove >= 0L && now - lastMove > 300L) settled = tick + 15;
        lastMove = now;
        place(x, y, z);
        rotate(yaw, pitch);
        if (Math.abs(this.pitch) > 90.0F) flag(Rule.PITCH);
        scaffoldTurn(now);
        velocityMove(now);
        strafe();
        blockedSwings(now);
        if (teleport) {
            limitTime = -1L;
            return;
        }
        lower(Rule.REBLOCK, 0.985F);
        sprint();
        if (positioned) limit(now);
    }

    public void head(float yaw) {
        rotate(yaw, null);
        if (Math.abs(pitch) > 90.0F) flag(Rule.PITCH);
    }

    public void state(boolean sneak, boolean sprint, boolean use, long now) {
        if (use) {
            if (!using) {
                useStart = now;
                using = true;
                if (sword) startedBlocking(now);
            }
            if (sneaking == sneak && sprinting == sprint) useUpdates++;
        } else {
            using = false;
            useUpdates = 0;
            swingsWhileUsing.clear();
        }
        sneaking = sneak;
        sprinting = sprint;
    }

    public void metadata() {
        int grace = bow ? 4 : usable ? 1 : -1;
        if (grace >= 0 && useUpdates > grace) {
            if (reblock++ > 2.0F) flag(Rule.REBLOCK);
        } else reblock = Math.max(0.0F, reblock - 0.1F);
        if (useUpdates >= 2 && using && sprinting && sword) flag(Rule.SPRINT_BLOCK);
    }

    private void startedBlocking(long now) {
        blockStarts.add(now);
        blockStarts.removeIf(time -> now - time > 1000L);
        swings.removeIf(time -> now - time > 1000L);
        if (blockStarts.size() < 9 || swings.size() < 5) return;
        blockStarts.clear();
        flag(Rule.REBLOCK);
    }

    public void held(boolean block, long now) {
        if (heldKnown && !heldBlock && block) swapTime = now;
        heldKnown = true;
        heldBlock = block;
    }

    public void swing(long now) {
        swingTime = now;
        swings.add(now);
        if (swings.size() > 40) swings.remove(0);
        if (using && usable) swingsWhileUsing.add(now);
        else blockSwing = Math.max(0.0F, blockSwing - 0.5F);
        aim();
        if (snapBack && tick - snapEnd <= 7 && sword) {
            snapBack = false;
            flag(Rule.SNAP);
        }
    }

    public boolean swungSince(long time) {
        return swingTime >= time;
    }

    public void hurt(long now, List<double[]> attackers) {
        hurtTime = now;
        knock = null;
        if (attackers.isEmpty()) return;
        Knock next = new Knock();
        for (double[] attacker : attackers) {
            for (double dx = -0.3; dx < 0.3; dx += 0.12) {
                for (double dz = -0.3; dz < 0.3; dz += 0.12) {
                    next.directions.add(direction(x + dx - attacker[0], z + dz - attacker[1]));
                }
            }
        }
        List<Float> fresh = new ArrayList<>(next.directions);
        recentKnocks.removeIf(old -> now - old.time > 1800L);
        for (Direction old : recentKnocks) next.directions.add(old.angle);
        for (float angle : fresh) recentKnocks.add(new Direction(angle, now));
        knock = next;
    }

    public void placedNear(long now) {
        if (speed < 0.115 && motionY == 0.0 && lastMotionY == 0.0) return;
        long swapAge = now - swapTime, turnAge = now - turnTime;
        long difference = Math.abs(swapAge - turnAge);
        boolean quick = difference < 132L && swapTime > 0L;
        if (turnDelta <= (quick ? 124.5F : 167.5F)) return;
        long time = (long) (Math.min(180.0F, turnDelta) * 1.3F);
        time += pitch > 80.0F ? 360L : 260L;
        if (quick) time += difference < 75L ? 275L : 135L;
        if (lastMotionY != 0.0) time += 100L;
        if (now - checkTurnTime > time) {
            lower(Rule.ROTATE_PLACE, 0.991F);
            placeBuffer = Math.max(0.0F, 0.9625F * placeBuffer - 0.01125F);
            return;
        }
        double multiplier = 0.2;
        if (below) {
            float distance = Math.abs(wrap(yaw - direction(motionX, motionZ)));
            if (distance < 120.0F) {
                placeBuffer = Math.max(0.0F, 0.9725F * placeBuffer - 0.00825F);
                return;
            }
            multiplier = distance <= 160.0F ? 1.0 : distance / 180.0 * 0.5 + 1.0;
        }
        multiplier *= y == (int) y ? 1.2 : 0.75;
        if (quick) multiplier *= 2.0;
        checkTurnTime = now;
        float scaled = (float) (multiplier * 15.0);
        placeBuffer = (scaled * 0.065F + 1.0F) * placeBuffer + scaled * 0.03F;
        if (placeBuffer > 3.35F) flag(Rule.ROTATE_PLACE);
    }

    public void tick(Look look) {
        tick++;
        boost = look.boost;
        history.add(0, look.others);
        while (history.size() > LAGS) history.remove(history.size() - 1);

        double moveX = look.x - look.lastX, moveY = look.y - look.lastY, moveZ = look.z - look.lastZ;
        double flat = Math.hypot(moveX, moveZ), most = Math.max(Math.abs(moveX), Math.abs(moveZ));
        if (look.sneaking) lastSneakTick = tick;
        if (Math.abs(moveY) >= 0.1) lastRiseTick = tick;
        horizontalTicks = most >= 0.07 ? horizontalTicks + 1 : 0;

        blockSwingTicks = look.swinging && look.blocking ? blockSwingTicks + 1 : 0;
        if (blockSwingTicks == 15) flag(Rule.LONG_BLOCK);

        if (wasUsing && !look.using) lastStopTick = tick;
        sprintUseTicks = look.sprinting && look.using && !look.riding ? sprintUseTicks + 1 : 0;
        if (sprintUseTicks == 11 && most >= 0.08 && tick - lastStopTick >= 35) flag(Rule.SPRINT_USE);

        if (look.riding || tick < settled) {
            placeTicks = floatTicks = 0;
            path.clear();
            remember(look);
            return;
        }
        fastUse(look, flat);
        bridge(look, flat, moveY);
        backwards(look, moveX, moveZ);
        floating(look, flat, moveY);
        turning(look, moveX, moveY, moveZ, flat);
        circling(look, moveX, moveY, moveZ, flat);
        snap(look);
        remember(look);
    }

    private void remember(Look look) {
        wasSneaking = look.sneaking;
        wasUsing = look.using;
    }

    private void sprint() {
        if (!sprinting) sprintMoves = 0;
        else if (sprintMoves++ >= 4 && motionY == 0.0 && lastMotionY == 0.0 && speed < 0.75 && lastSpeed < 0.75 && speed > 0.1) {
            double difference = Math.abs(wrap(yaw - direction(motionX, motionZ)));
            if (difference > 46.0) {
                sprintBuffer += (float) (difference / 180.0 * (0.3 * speed + 1.0));
                if (sprintBuffer > 3.95F) {
                    sprintBuffer /= 1.2F;
                    flag(Rule.SPRINT);
                }
                return;
            }
            sprintBuffer *= 0.2F;
        }
        sprintBuffer = Math.max(0.0F, sprintBuffer - 1.0F);
        lower(Rule.SPRINT, 0.98F);
    }

    private void strafe() {
        float lastYaw = strafeYaw;
        strafeYaw = yaw;
        if (!strafeStarted) {
            strafeStarted = true;
            strafeX = x;
            strafeY = y;
            strafeZ = z;
            return;
        }
        double dx = x - strafeX, dy = y - strafeY, dz = z - strafeZ;
        if (dx * dx + dy * dy + dz * dz <= 0.001) return;
        strafeX = x;
        strafeY = y;
        strafeZ = z;
        lower(Rule.STRAFE, 0.99F);
        double moved = Math.hypot(dx, dz);
        float direction = direction(dx, dz);
        if (sampling) {
            if (moved >= 0.43 * sampleSpeed && moved >= 0.1 && moved <= 1.39
                    && (sampleTicks < 5 || Math.abs(wrap(yaw - sampleYaw)) <= 10.0F)
                    && Math.abs(wrap(direction - sampleDirection)) <= 18.5F) {
                if (++sampleTicks >= 4) flag(Rule.STRAFE);
            } else sampling = false;
            return;
        }
        if (Math.abs(wrap(yaw - lastYaw)) > 105.0F && !holdsBlock && moved < 1.0 && Math.abs(wrap(direction - strafeDirection)) < 17.35F) {
            sampling = true;
            sampleTicks = 0;
            sampleDirection = direction;
            sampleSpeed = moved;
            sampleYaw = yaw;
        }
        strafeDirection = direction;
    }

    private void limit(long now) {
        if (limitTime < 0L) {
            limitTime = now;
            limitYaw = yaw;
            allowed = travelled + 2.0;
            return;
        }
        double elapsed = (now - limitTime) / 50.0;
        limitTime = now;
        double turn = Math.abs(wrap(yaw - limitYaw)) * 256.0 / 360.0;
        limitYaw = yaw;
        if (motionY > 1.0) launchTime = now;
        boolean hurt = now - hurtTime < 1500L;
        if (now - launchTime < 3000L || world.fastFloor(x, y, z)) {
            allowed = travelled + 2.0;
            return;
        }
        double rate = (hurt ? HURT_SPEED_LIMIT : SPEED_LIMIT) * boost;
        float offset = Math.abs(wrap(yaw - direction(motionX, motionZ)));
        if (!hurt && !holdsBlock && speed > 0.05 && offset > 70.0F) rate *= 0.7;
        if (!hurt && !holdsBlock && turn > 20.0 && turn < 180.0 && !below) rate *= 1.0 - turn / 300.0;
        if (using && sword) rate *= 0.7;

        lower(Rule.LIMIT, 0.99F);
        travelled += speed;
        if (elapsed > 5.0) gapCredit = elapsed * rate;
        else gapCredit *= 0.97;
        allowed = Math.min(allowed + elapsed * rate, travelled + Math.max(2.0, gapCredit));
        if (travelled > allowed) {
            if (limitBuffer > 6.0) flag(Rule.LIMIT);
            limitBuffer = Math.min(20.0, limitBuffer + 1.0);
            allowed = travelled;
        } else limitBuffer = Math.max(0.0, limitBuffer - 0.2);
    }

    private void blockedSwings(long now) {
        while (!swingsWhileUsing.isEmpty() && now - swingsWhileUsing.get(0) >= 140L) {
            long swung = swingsWhileUsing.remove(0);
            if (useStart >= swung) return;
            if (blockSwing++ > 1.0F) flag(Rule.BLOCK_SWING);
        }
    }

    private void velocityMove(long now) {
        if (knock == null) return;
        double dx = x - knock.lastX, dy = y - knock.lastY, dz = z - knock.lastZ;
        if (knock.placed && dx * dx + dy * dy + dz * dz <= 0.001) return;
        knock.placed = true;
        knock.lastX = x;
        knock.lastY = y;
        knock.lastZ = z;
        if (!knock.launched) {
            if (knock.waiting >= 5) {
                knock = null;
                return;
            }
            if ((below || knock.waiting >= 1) && motionY > 0.21 && motionY > lastMotionY) {
                if (knock.uncertain) knock.directions.add(direction(motionX, motionZ));
                knock.response = 0;
                knock.launched = true;
                knock.uncertain = !wasBelow || !below;
            }
            knock.waiting++;
        }
        if (!knock.launched) return;
        knock.movement += speed;
        int ticks = knock.response;
        boolean excused = world.obstructed(x, y, z) || speed > 1.7 || Math.abs(motionY) > 1.0 || below && ticks < 2;
        if (!excused && knock.movement == 0.0) {
            finishKnock();
            return;
        }
        if (!excused && (ticks != 0 || !followsKnock()) && (ticks < 1 || !changedCourse())) {
            int needed = knock.uncertain && knock.movement < 1.0 ? 4 : 3;
            if (ticks < needed && !below) {
                knock.response = ticks + 1;
                return;
            }
            finishKnock();
            return;
        }
        knock = null;
    }

    private boolean followsKnock() {
        float angle = direction(motionX, motionZ), nearest = Float.MAX_VALUE;
        for (float direction : knock.directions) nearest = Math.min(nearest, Math.abs(wrap(direction - angle)));
        knock.first = angle;
        knock.spread = nearest;
        return nearest <= 75.5F;
    }

    private boolean changedCourse() {
        float angle = direction(motionX, motionZ);
        if (Math.abs(wrap(knock.first - angle)) > (knock.spread < 75.0 ? 26.0F : 40.0F)) return true;
        for (float direction : knock.directions) if (Math.abs(wrap(direction - angle)) < 75.5F) return true;
        return false;
    }

    private void finishKnock() {
        Knock done = knock;
        knock = null;
        int needed = done.uncertain && done.movement < 1.0 ? 4 : 3;
        if (done.movement != 0.0 && needed > done.response) {
            lower(Rule.KNOCKBACK, 0.974F);
            return;
        }
        flag(Rule.KNOCKBACK);
    }

    private void scaffoldTurn(long now) {
        float delta = Math.abs(wrap(deltaYaw)) + Math.abs(deltaPitch);
        if (delta > 100.0F) {
            turnDelta = delta;
            turnTime = checkTurnTime = now;
        }
        placeBuffer = Math.max(0.0F, placeBuffer * 0.99825F - 0.000525F);
    }

    private void fastUse(Look look, double flat) {
        useFlags = Math.max(0.0, useFlags - 0.1);
        boolean nearFloor = !world.air(look.x, look.y - 0.5, look.z) || !world.air(look.x, look.y - 1.0, look.z) || !world.air(look.x, look.y - 1.5, look.z);
        if (!nearFloor || !look.using || !look.blocking && !look.sprinting || flat <= 0.4 * look.boost || flat >= 1.5 || look.hurtTime > 0) return;
        useFlags += flat > 0.45 ? Math.min(flat, 0.6) / 0.4 * 3.0 : 1.0;
        if (useFlags > 25.0) {
            useFlags = 0.0;
            flag(look.blocking ? Rule.LONG_BLOCK : Rule.FAST_USE);
        }
    }

    private void bridge(Look look, double flat, double moveY) {
        boolean placing = look.swinging && look.pitch >= 65.0F && holdsBlock;
        placeTicks = placing && horizontalTicks >= 15 && flat > 0.225 * look.boost ? placeTicks + 1 : 0;
        if (!placing) sneakPlaces = 0;
        else if (look.swingTicks == 1) sneakPlaces = !wasSneaking && look.sneaking ? sneakPlaces + 1 : 0;
        if (sneakPlaces == 3) flag(Rule.SNEAK_PLACE);
        if (placeTicks < 10 || tick - lastSneakTick < 25 || tick - lastRiseTick < 20 && placeTicks <= 25) return;
        for (int down = 2; down < 6; down++) if (!world.air(look.x, look.y - down, look.z)) return;
        placeTicks = 0;
        flag(Rule.BRIDGE);
    }

    private void backwards(Look look, double moveX, double moveZ) {
        path.add(new double[]{look.x, look.y, look.z});
        while (path.size() > 4) path.remove(0);
        if (path.size() < 4 || !look.swinging || !holdsBlock || look.hurtTime > 0) return;
        double squared = (moveX * moveX + moveZ * moveZ) * 400.0;
        double rise = (path.get(3)[1] - path.get(2)[1]) * 20.0;
        double bend = 50.0 * (path.get(0)[1] - path.get(1)[1] - path.get(2)[1] + path.get(3)[1]);
        if (look.pitch <= 50.0F || squared <= 9.0 || squared >= 100.0 || Math.abs(bend) < 0.001
                || Math.abs(wrap(look.yaw - direction(moveX, moveZ))) <= 165.0F) return;
        boolean tower = rise >= 4.0 && rise <= 15.0 && bend > -25.0;
        boolean level = rise >= -1.0 && rise <= 4.0 && Math.abs(rise) > 0.005 && squared > 25.0;
        if (!tower && !level) return;
        if (tick - backwardsTick < 8) return;
        backwardsStreak = tick - backwardsTick < 40 ? backwardsStreak + 1 : 0;
        backwardsTick = tick;
        if (backwardsStreak >= 1) flag(Rule.BACKWARDS);
    }

    private void floating(Look look, double flat, double moveY) {
        floatFlags = Math.max(0.0, floatFlags - 0.05);
        if (look.hurtTime > 0 || look.sneaking) return;
        boolean drifting = Math.abs(moveY) < 0.1 && Math.max(flat, Math.abs(moveY)) > 0.02;
        boolean aboveNothing = world.air(look.x, look.y - 0.45, look.z) && world.air(look.x, look.y - 1.35, look.z);
        floatTicks = drifting && aboveNothing && !look.onGround ? floatTicks + 1 : 0;
        if (floatTicks == 25) flag(Rule.FLOAT);
        if (flat > 0.23 && Math.abs(moveY) <= 0.005 && aboveNothing) {
            floatFlags += look.onGround ? 4.0 : 1.0;
            if (flat > 0.28 * look.boost) floatFlags += flat * flat;
            if (floatFlags >= 35.0) {
                floatFlags = 0.0;
                flag(holdsBlock ? Rule.BRIDGE : Rule.FLOAT);
            }
        } else if (floatFlags < 10.0 && moveY < 0.0 && look.onGround && !world.air(look.x, look.y - 0.5, look.z)) floatFlags = 0.0;
    }

    private void turning(Look look, double moveX, double moveY, double moveZ, double flat) {
        float direction = flat < 0.001 ? look.yaw : direction(moveX, moveZ);
        int inAir = look.onGround ? 0 : tick - jumpTick;
        double flags = 0.0;
        if (moveY > 0.1 && moveY < 0.5 && lastRise < 0.1) {
            jumpTick = tick;
            airYaw = direction;
            float offset = Math.abs(wrap(look.yaw - direction));
            if (flat >= 0.35 && offset > 44.5F && look.hurtTime == 0) flags += offset > 120.0F ? 15.0 : offset > 90.0F ? 7.0 : 3.0;
            inAir = 0;
        }
        if (inAir > 0 && inAir < 10) {
            float offset = Math.abs(wrap(airYaw - direction));
            if (look.hurtTime > 0) airYaw = direction;
            else if (offset > 60.0F && flat >= 0.35 && flat < 2.0) {
                flags += offset > 100.0F ? 7.0 : 5.0;
                turnFlagTick = tick;
                airYaw = direction;
            }
        }
        turnFlags += look.blocking ? flags * 1.5 : flags;
        lastRise = moveY;
        if (look.onGround && tick - jumpTick > 20) turnFlags = Math.max(0.0, turnFlags - 5.0);
        turnFlags = Math.max(0.0, turnFlags - 0.02);
        if (turnFlags >= 25.0 && tick - turnFlagTick < 5) {
            turnFlags = 0.0;
            flag(Rule.TURN);
        }
    }

    private void circling(Look look, double moveX, double moveY, double moveZ, double flat) {
        circleFlags = Math.max(0.0, circleFlags - 0.05);
        if (moveY > 0.0 || flat <= 0.42 * look.boost || flat > 2.0 || look.hurtTime > 0 && pushed(look, moveX, moveZ)) return;
        if (Math.abs(wrap(look.yaw - direction(moveX, moveZ))) <= 85.0F) return;
        circleFlags += 1.0;
        if (circleFlags >= 30.0) {
            circleFlags = 0.0;
            flag(Rule.CIRCLING);
        }
    }

    private static boolean pushed(Look look, double moveX, double moveZ) {
        if (look.others.isEmpty()) return true;
        float direction = direction(moveX, moveZ);
        for (Spot other : look.others) if (Math.abs(wrap(direction(look.x - other.x, look.z - other.z) - direction)) < 70.0F) return true;
        return false;
    }

    private void snap(Look look) {
        Spot nearest = null;
        double range = 4.2;
        for (Spot other : look.others) {
            double distance = Math.hypot(other.x - look.x, other.z - look.z);
            if (distance > range || distance < 0.8) continue;
            range = distance;
            nearest = other;
        }
        if (nearest == null) {
            snapKnown = snapAway = snapBack = false;
            return;
        }
        float offset = Math.abs(wrap(yaw - direction(nearest.x - x, nearest.z - z)));
        if (snapKnown && offset >= 70.0F && snapOffset <= 35.0F) {
            snapStart = tick;
            snapAway = true;
            snapBack = false;
        } else if (snapAway && offset <= 35.0F && tick - snapStart <= 5) {
            snapEnd = tick;
            snapAway = false;
            snapBack = true;
        }
        if (snapAway && tick - snapStart > 5) snapAway = false;
        if (snapBack && tick - snapEnd > 7) snapBack = false;
        snapOffset = offset;
        snapKnown = true;
        lower(Rule.SNAP, 0.999F);
    }

    private void aim() {
        if (history.size() < LAGS) return;
        Spot target = null;
        double nearest = 4.5;
        for (Spot other : history.get(0)) {
            double distance = Math.hypot(other.x - x, other.z - z);
            if (distance > nearest || distance < 0.8 || Math.abs(other.y - y) > 3.0) continue;
            if (Math.abs(wrap(direction(other.x - x, other.z - z) - yaw)) > 60.0F) continue;
            nearest = distance;
            target = other;
        }
        if (target == null) return;
        double now = direction(target.x - x, target.z - z);
        if (target.id != aimTarget) {
            forgetAim();
            aimTarget = target.id;
        } else if (tick - bearingTick <= 10) {
            bearingMoved += Math.abs(wrap((float) (now - bearing)));
            bearingTicks += tick - bearingTick;
        }
        bearing = now;
        bearingTick = tick;
        aimed++;
        for (int lag = 0; lag < LAGS; lag++) {
            Spot then = target;
            for (Spot spot : history.get(lag)) if (spot.id == target.id) then = spot;
            double distance = Math.max(0.8, Math.hypot(then.x - x, then.z - z));
            if (Math.abs(wrap(direction(then.x - x, then.z - z) - yaw)) > Math.toDegrees(Math.atan(0.5 / distance)) + 1.5) misses[lag]++;
        }
        if (aimed < AIM_SWINGS) return;
        boolean perfect = Arrays.stream(misses).min().orElse(AIM_SWINGS) <= 1 && bearingTicks > 0.0 && bearingMoved / bearingTicks >= 3.0;
        forgetAim();
        if (perfect) flag(Rule.AIM);
        else lower(Rule.AIM, 0.3F);
    }

    private void forgetAim() {
        Arrays.fill(misses, 0);
        aimed = 0;
        bearingMoved = bearingTicks = 0.0;
    }

    private void place(double x, double y, double z) {
        lastMotionY = motionY;
        lastSpeed = speed;
        motionX = x - this.x;
        motionY = y - this.y;
        motionZ = z - this.z;
        this.x = x;
        this.y = y;
        this.z = z;
        speed = Math.hypot(motionX, motionZ);
        wasBelow = below;
        below = world.standing(x, y, z);
    }

    private void rotate(Float yaw, Float pitch) {
        deltaYaw = deltaPitch = 0.0F;
        if (yaw != null) {
            deltaYaw = yaw - this.yaw;
            this.yaw = yaw;
        }
        if (pitch != null) {
            deltaPitch = pitch - this.pitch;
            this.pitch = pitch;
        }
        float wrapped = wrap(deltaYaw);
        turned = (float) Math.sqrt(wrapped * wrapped + deltaPitch * deltaPitch);
    }

    private void flag(Rule rule) {
        int index = rule.ordinal();
        levels[index] += 1.0F;
        reporter.flagged(this, rule, (int) Math.ceil(levels[index] - 0.5F));
    }

    private void lower(Rule rule, float by) {
        levels[rule.ordinal()] *= by;
    }

    static float direction(double x, double z) {
        return (float) Math.toDegrees(Math.atan2(-x, z));
    }

    static float wrap(float angle) {
        angle %= 360.0F;
        if (angle >= 180.0F) angle -= 360.0F;
        if (angle < -180.0F) angle += 360.0F;
        return angle;
    }
}
