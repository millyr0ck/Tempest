package rip.tempest.modules.impl.player;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.util.BlockPos;
import rip.tempest.api.events.impl.player.MotionEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;

import java.util.ArrayDeque;
import java.util.Deque;

@ModuleInfo(label = "Fast Break", category = ModuleCategory.PLAYER, description = "Breaks blocks faster")
public final class FastBreakModule extends Module {

    private static final float SERVER_PROGRESS = 0.7F;
    private static final double FREE_TIME = 75.0;
    private static final double GRACE_LIMIT = 1500.0;
    private static final long GRACE_WINDOW = 120000L;
    private static final double GRACE_BUCKET = 4000.0;
    private static final double GRACE_FACTOR = 0.99;

    private final ModeProperty<Mode> mode = new ModeProperty<>("Mode", Mode.NCP);
    private final NumberProperty speed = new NumberProperty("Speed", 30, () -> mode.getValue() == Mode.Normal, 0, 100, 1);
    private final Property<Boolean> spendGrace = new Property<>("Spend Grace", true, () -> mode.getValue() == Mode.NCP);
    private final NumberProperty breakDelay = new NumberProperty("Break Delay", 0, 0, 5, 1);

    private enum Mode { NCP, Normal }

    private static FastBreakModule instance;

    private final Deque<double[]> spent = new ArrayDeque<>();
    private BlockPos startPos;
    private long startTime;

    public FastBreakModule() {
        instance = this;
    }

    @EventLink
    public final Listener<MotionEvent> motionEventListener = event -> {
        if (!event.isPre()) return;
        setSuffix(mode.getValue() == Mode.NCP ? "NCP" : speed.getValue().intValue() + "%");
    };

    @Override
    public void onDisable() {
        startPos = null;
        super.onDisable();
    }

    public static void started(BlockPos pos) {
        if (instance == null) return;
        instance.startPos = pos;
        instance.startTime = System.currentTimeMillis();
    }

    public static int delayAfterBreak(int vanilla) {
        if (instance == null || !instance.isEnabled()) return vanilla;
        return Math.min(vanilla, instance.breakDelay.getValue().intValue());
    }

    public static boolean finishesNow(BlockPos pos, float hardness) {
        return instance != null && instance.isEnabled() && pos.equals(instance.startPos) && instance.finishes(hardness, System.currentTimeMillis());
    }

    private boolean finishes(float hardness, long now) {
        if (hardness <= 0.0F) return false;
        double elapsed = now - startTime;
        double progress = Math.round(elapsed / 50.0) * hardness;
        if (mode.getValue() == Mode.Normal) return progress > 0.0 && progress >= 1.0 - speed.getValue().doubleValue() / 100.0 - 1.0E-4;
        if (progress < SERVER_PROGRESS) return false;
        double missing = 50.0 / hardness - elapsed;
        if (missing <= FREE_TIME) return true;
        if (!spendGrace.getValue() || graceSpent(now) + missing > GRACE_LIMIT) return false;
        spent.addLast(new double[]{now, missing});
        return true;
    }

    private double graceSpent(long now) {
        while (!spent.isEmpty() && now - spent.peekFirst()[0] > GRACE_WINDOW) spent.removeFirst();
        double total = 0.0;
        for (double[] entry : spent) total += entry[1] * Math.pow(GRACE_FACTOR, Math.floor((now - entry[0]) / GRACE_BUCKET));
        return total;
    }
}
