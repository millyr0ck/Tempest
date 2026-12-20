package rip.tempest.modules.impl.combat;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.packet.PacketSendEvent;
import rip.tempest.api.events.impl.world.TickEvent;
import rip.tempest.api.events.impl.world.PostTickEvent;
import rip.tempest.api.events.impl.game.PreUpdateEvent;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.modules.impl.player.FastUseModule;
import rip.tempest.utils.client.Logger;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Combat Log", category = ModuleCategory.COMBAT, description = "Records a fight to Tempest/combatlogs for checking hits, crits and blocking")
public final class CombatLogModule extends Module {
    public static final java.util.concurrent.atomic.AtomicInteger movePackets = new java.util.concurrent.atomic.AtomicInteger();

    private static CombatLogModule active;
    private final List<String> lines = new ArrayList<>();
    private int moveStart, moveLastTaken;
    private long start;
    private int lastTarget = -1;

    private int hitsSent, critPacketHits;
    private int myHitsLanded, myCritsLanded;
    private int theirHitsLanded, theirCritsLanded;
    private int hitWhileBlocking;
    private float damageTaken;
    private float lastHealth = -1;
    private int enemyHealthId = -1;
    private float enemyHealth, damageDealt;
    private boolean wasEating;
    private volatile int serverUsing = -1;
    private int blockPackets, releasePackets, slotPackets;
    private String enemyState = "";
    private long lastMyLanded, lastTheirLanded;
    private long sumMyGap, sumTheirGap;
    private int myGaps, theirGaps;
    private int ticks, ticksPotting, ticksEating, ticksTarget, ticksBlocking;

    @Override
    public void onEnable() {
        lines.clear();
        start = System.currentTimeMillis();
        moveStart = moveLastTaken = movePackets.get();
        hitsSent = critPacketHits = myHitsLanded = myCritsLanded = theirHitsLanded = theirCritsLanded = hitWhileBlocking = 0;
        damageTaken = 0;
        lastHealth = mc.thePlayer != null ? mc.thePlayer.getHealth() : -1;
        lastMyLanded = lastTheirLanded = 0;
        sumMyGap = sumTheirGap = 0;
        myGaps = theirGaps = 0;
        ticks = ticksPotting = ticksEating = ticksTarget = ticksBlocking = 0;
        active = this;
        enemyHealthId = -1;
        damageDealt = 0;
        wasEating = false;
        serverUsing = -1;
        blockPackets = releasePackets = slotPackets = 0;
        enemyState = "";
        lastTarget = -1;
        log("start health=" + lastHealth);
        super.onEnable();
    }

    @Override
    public void onDisable() {
        if (start == 0L) return;
        log("stop");
        String summary = summary();
        lines.add(summary);
        File file = write();
        for (String line : summary.split("\n")) Logger.chatPrint(line);
        if (file != null) Logger.chatPrint("Combat log saved: " + file.getName());
        start = 0L;
        active = null;
        super.onDisable();
    }

    private long now() {
        return System.currentTimeMillis() - start;
    }

    public static void note(String event) {
        CombatLogModule module = active;
        if (module != null) module.log(event);
    }

    private void log(String event) {
        lines.add(now() + "ms " + event);
    }

    @EventLink
    public final Listener<TickEvent> onTick = event -> {
        if (mc.thePlayer == null) return;
        ticks++;
        if (AutoPotModule.isPotting()) ticksPotting++;
        if (FastUseModule.isEating()) ticksEating++;
        if (AuraModule.target() != null) ticksTarget++;
        if (AuraModule.isServerBlocking()) ticksBlocking++;
    };

    @EventLink(value = io.github.nevalackin.homoBus.Priorities.VERY_HIGH)
    public final Listener<PreUpdateEvent> onPreUpdate = event -> AuraModule.skipReason = "notRun";

    @EventLink
    public final Listener<PostTickEvent> onPostTick = event -> {
        EntityLivingBase target = AuraModule.target();
        trackEnemyHealth();
        boolean eatingNow = FastUseModule.isEating();
        if (eatingNow != wasEating) {
            wasEating = eatingNow;
            log(eatingNow ? "EAT start" : "EAT end");
        }
        if (mc.thePlayer == null || target == null || target.getEntityId() != lastTarget && lastTarget != -1) return;
        int window = AuraModule.hitWindow();
        if (target.hurtResistantTime <= window && !"hit".equals(AuraModule.skipReason)) {
            log(String.format("SKIP targetImmune=%d dist=%.2f reason=%s", target.hurtResistantTime,
                    mc.thePlayer.getDistanceToEntity(target), AuraModule.skipReason));
        }
    };

    @EventLink
    public final Listener<PacketSendEvent> onSend = event -> {
        if (event.isCancelled() || mc.thePlayer == null) return;
        if (event.getPacket() instanceof net.minecraft.network.play.client.C08PacketPlayerBlockPlacement) blockPackets++;
        else if (event.getPacket() instanceof net.minecraft.network.play.client.C09PacketHeldItemChange) slotPackets++;
        else if (event.getPacket() instanceof net.minecraft.network.play.client.C07PacketPlayerDigging digging
                && digging.getStatus() == net.minecraft.network.play.client.C07PacketPlayerDigging.Action.RELEASE_USE_ITEM) releasePackets++;
        if (event.getPacket() instanceof C02PacketUseEntity use && use.getAction() == C02PacketUseEntity.Action.ATTACK) {
            Entity target = use.getEntityFromWorld(mc.theWorld);
            if (!(target instanceof EntityLivingBase living)) return;
            hitsSent++;
            if (target.getEntityId() != lastTarget) log("GEAR me=" + gear(mc.thePlayer) + " them=" + gear(living));
            lastTarget = target.getEntityId();
            boolean crit = System.currentTimeMillis() - CriticalsModule.lastCritMs < 5L || AuraModule.inCritState();
            if (crit) critPacketHits++;
            log(String.format("SEND hit target=%s dist=%.2f targetImmune=%d crit=%s ground=%s sprint=%s blockingBefore=%s",
                    target.getName(), mc.thePlayer.getDistanceToEntity(target), living.hurtResistantTime, crit,
                    mc.thePlayer.onGround, mc.thePlayer.isSprinting(), AuraModule.isServerBlocking()) + AuraModule.reachInfo(living));
        }
    };

    @EventLink
    public final Listener<PacketReceiveEvent> onReceive = event -> {
        if (mc.thePlayer == null || mc.theWorld == null) return;
        if (event.getPacket() instanceof net.minecraft.network.play.server.S08PacketPlayerPosLook) log("SETBACK");
        if (event.getPacket() instanceof net.minecraft.network.play.server.S1CPacketEntityMetadata metadata
                && metadata.getEntityId() == mc.thePlayer.getEntityId() && metadata.func_149376_c() != null) {
            for (net.minecraft.entity.DataWatcher.WatchableObject watched : metadata.func_149376_c()) {
                if (watched.getDataValueId() != 0 || !(watched.getObject() instanceof Byte flags)) continue;
                int using = (flags & 16) != 0 ? 1 : 0;
                if (using != serverUsing) log("SERVER blocking=" + (using == 1));
                serverUsing = using;
            }
        }
        if (event.getPacket() instanceof S19PacketEntityStatus status && status.getOpCode() == 2) {
            Entity entity = status.getEntity(mc.theWorld);
            if (entity == null) return;
            long t = now();
            if (entity == mc.thePlayer) {
                theirHitsLanded++;
                if (lastTheirLanded > 0) {
                    sumTheirGap += t - lastTheirLanded;
                    theirGaps++;
                }
                lastTheirLanded = t;
                boolean blocking = AuraModule.isServerBlocking() || mc.thePlayer.isBlocking();
                if (blocking) hitWhileBlocking++;
                int moves = movePackets.get();
                log("TAKEN hit blocking=" + blocking + " movePacketsSinceLast=" + (moves - moveLastTaken)
                        + " serverBlocking=" + (serverUsing == -1 ? "unknown" : serverUsing == 1)
                        + " aura=" + AuraModule.isOn() + " target=" + (AuraModule.target() != null) + " blocks=" + blockPackets
                        + " releases=" + releasePackets + " slots=" + slotPackets + " ground=" + mc.thePlayer.onGround);
                blockPackets = releasePackets = slotPackets = 0;
                moveLastTaken = moves;
            } else if (entity instanceof EntityPlayer && entity.getEntityId() == lastTarget) {
                myHitsLanded++;
                if (lastMyLanded > 0) {
                    sumMyGap += t - lastMyLanded;
                    myGaps++;
                }
                lastMyLanded = t;
                log("LANDED hit on " + entity.getName());
            }
        } else if (event.getPacket() instanceof S0BPacketAnimation animation
                && (animation.getAnimationType() == 4 || animation.getAnimationType() == 5)) {
            int id = animation.getEntityID();
            if (id == mc.thePlayer.getEntityId()) {
                if (animation.getAnimationType() == 4) theirCritsLanded++;
                log(animation.getAnimationType() == 5 ? "TAKEN sharp" : "TAKEN crit");
            } else if (id == lastTarget) {
                if (animation.getAnimationType() == 4) myCritsLanded++;
                log(animation.getAnimationType() == 5 ? "LANDED sharp" : "LANDED crit");
            }
        } else if (event.getPacket() instanceof S06PacketUpdateHealth health) {
            float h = health.getHealth();
            if (lastHealth >= 0 && h < lastHealth) {
                damageTaken += lastHealth - h;
                log(String.format("HEALTH %.1f -> %.1f (-%.1f)", lastHealth, h, lastHealth - h));
            } else if (lastHealth >= 0 && h > lastHealth) {
                log(String.format("HEALTH %.1f -> %.1f (+%.1f)", lastHealth, h, h - lastHealth));
            }
            lastHealth = h;
        }
    };

    private void trackEnemyHealth() {
        if (mc.theWorld == null || lastTarget == -1) return;
        if (!(mc.theWorld.getEntityByID(lastTarget) instanceof EntityLivingBase enemy)) return;
        float health = enemy.getHealth();
        if (enemyHealthId == lastTarget && health != enemyHealth) {
            log(String.format("ENEMY HEALTH %.1f -> %.1f", enemyHealth, health));
            if (health < enemyHealth) damageDealt += enemyHealth - health;
        }
        String state = "item=" + (enemy.getHeldItem() == null ? "none" : enemy.getHeldItem().getItem().getUnlocalizedName().replace("item.", ""))
                + " using=" + enemy.isEating() + " absorption=" + (enemy instanceof EntityPlayer player ? player.getAbsorptionAmount() : 0.0F)
                + " effectColor=" + Integer.toHexString(enemy.getDataWatcher().getWatchableObjectInt(7));
        if (!state.equals(enemyState)) log("ENEMY " + state);
        enemyState = state;
        enemyHealthId = lastTarget;
        enemyHealth = health;
    }

    private static String gear(EntityLivingBase entity) {
        StringBuilder out = new StringBuilder();
        for (int slot = 0; slot < 5; slot++) {
            net.minecraft.item.ItemStack stack = entity.getEquipmentInSlot(slot);
            if (stack == null) continue;
            if (out.length() > 0) out.append(',');
            out.append(stack.getItem().getUnlocalizedName().replace("item.", ""));
            int sharp = net.minecraft.enchantment.EnchantmentHelper.getEnchantmentLevel(net.minecraft.enchantment.Enchantment.sharpness.effectId, stack);
            int prot = net.minecraft.enchantment.EnchantmentHelper.getEnchantmentLevel(net.minecraft.enchantment.Enchantment.protection.effectId, stack);
            if (sharp > 0) out.append("+sharp").append(sharp);
            if (prot > 0) out.append("+prot").append(prot);
        }
        return "[" + out + "]";
    }

    private String summary() {
        return String.format(
                "Combat Log %.1fs | my hits sent %d, landed %d, crits landed %d (crit on %d sends)%n"
                        + "their hits landed %d, crits %d | damage taken %.1f (enemy health lost, if shown: %.1f) | hit while blocking %d/%d%n"
                        + "avg gap between my landed hits %dms, theirs %dms | potting %d%% eating %d%% blocking %d%% of %d ticks with a target %d | move packets %d",
                now() / 1000.0, hitsSent, myHitsLanded, myCritsLanded, critPacketHits,
                theirHitsLanded, theirCritsLanded, damageTaken, damageDealt, hitWhileBlocking, theirHitsLanded,
                myGaps == 0 ? 0 : sumMyGap / myGaps, theirGaps == 0 ? 0 : sumTheirGap / theirGaps,
                pct(ticksPotting), pct(ticksEating), pct(ticksBlocking), ticks, ticksTarget, movePackets.get() - moveStart);
    }

    private int pct(int part) {
        return ticks == 0 ? 0 : Math.round(part * 100f / ticks);
    }

    private File write() {
        File dir = new File(mc.mcDataDir, "Tempest/combatlogs");
        if (!dir.exists() && !dir.mkdirs()) return null;
        File file = new File(dir, "combat-" + new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date()) + ".txt");
        try (FileWriter writer = new FileWriter(file)) {
            for (String line : lines) writer.write(line + System.lineSeparator());
            return file;
        } catch (IOException e) {
            return null;
        }
    }
}
