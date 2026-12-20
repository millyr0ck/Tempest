package rip.tempest.modules.impl.client.hackerdetector;

public enum Check {
    AURA("Aura"),
    AUTO_BLOCK("Auto Block"),
    SPEED("Speed"),
    VELOCITY("Velocity"),
    FLY("Fly"),
    NO_SLOW("No Slow"),
    SCAFFOLD("Scaffold"),
    ROTATIONS("Impossible Rotations"),
    STRENGTH("Strength");

    public final String label;

    Check(String label) {
        this.label = label;
    }

    public enum Rule {
        AIM(AURA, 2), CIRCLING(AURA, 1), SNAP(AURA, 3),
        REBLOCK(AUTO_BLOCK, 3), SPRINT_BLOCK(AUTO_BLOCK, 4), BLOCK_SWING(AUTO_BLOCK, 6), LONG_BLOCK(AUTO_BLOCK, 1),
        SPRINT(SPEED, 5), STRAFE(SPEED, 5), LIMIT(SPEED, 5), TURN(SPEED, 1),
        KNOCKBACK(VELOCITY, 4),
        FLOAT(FLY, 1),
        SPRINT_USE(NO_SLOW, 1), FAST_USE(NO_SLOW, 1),
        ROTATE_PLACE(SCAFFOLD, 3), BRIDGE(SCAFFOLD, 1), BACKWARDS(SCAFFOLD, 3), SNEAK_PLACE(SCAFFOLD, 1),
        PITCH(ROTATIONS, 1);

        public final Check check;
        public final int limit;

        Rule(Check check, int limit) {
            this.check = check;
            this.limit = limit;
        }
    }
}
