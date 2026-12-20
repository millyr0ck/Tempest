package rip.tempest.modules.impl.client;

import io.github.nevalackin.homoBus.Listener;
import io.github.nevalackin.homoBus.annotations.EventLink;
import net.minecraft.block.Block;
import net.minecraft.block.BlockIce;
import net.minecraft.block.BlockLadder;
import net.minecraft.block.BlockPackedIce;
import net.minecraft.block.BlockSlime;
import net.minecraft.block.BlockVine;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S04PacketEntityEquipment;
import net.minecraft.network.play.server.S1DPacketEntityEffect;
import net.minecraft.network.play.server.S1EPacketRemoveEntityEffect;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.network.play.server.S14PacketEntity;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.network.play.server.S19PacketEntityHeadLook;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.network.play.server.S1CPacketEntityMetadata;
import net.minecraft.network.play.server.S23PacketBlockChange;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import rip.tempest.api.events.impl.packet.PacketReceiveEvent;
import rip.tempest.api.events.impl.packet.PacketSendEvent;
import rip.tempest.api.events.impl.render.Render2DEvent;
import rip.tempest.api.events.impl.render.Render3DEvent;
import rip.tempest.api.events.impl.world.PostTickEvent;
import rip.tempest.api.events.impl.world.WorldLoadEvent;
import rip.tempest.api.properties.Property;
import rip.tempest.api.properties.impl.ModeProperty;
import rip.tempest.api.properties.impl.NumberProperty;
import rip.tempest.api.properties.impl.Representation;
import rip.tempest.modules.Module;
import rip.tempest.modules.ModuleCategory;
import rip.tempest.modules.ModuleInfo;
import rip.tempest.modules.impl.client.hackerdetector.AlertPopups;
import rip.tempest.modules.impl.client.hackerdetector.AlertSound;
import rip.tempest.modules.impl.client.hackerdetector.Check;
import rip.tempest.modules.impl.client.hackerdetector.PlayerTrack;
import rip.tempest.modules.impl.client.hackerdetector.StrengthWatch;
import rip.tempest.modules.impl.client.hackerdetector.Surroundings;
import rip.tempest.modules.impl.combat.AuraModule;
import rip.tempest.replay.ReplayViewer;
import rip.tempest.utils.client.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import static rip.tempest.utils.Util.mc;

@ModuleInfo(label = "Hacker Detector", category = ModuleCategory.CLIENT, description = "Tells you when someone near you looks like they are cheating")
public final class HackerDetectorModule extends Module implements Surroundings, PlayerTrack.Reporter {
    private static final UUID SPRINT_BOOST = UUID.fromString("662A6B8D-DA3E-4C1C-8813-96EA6097278D");

    private final Property<Boolean> aura = new Property<>("Aura", true);
    private final Property<Boolean> autoBlock = new Property<>("Auto Block", true);
    private final Property<Boolean> speed = new Property<>("Speed", true);
    private final Property<Boolean> velocity = new Property<>("Velocity", true);
    private final Property<Boolean> fly = new Property<>("Fly", true);
    private final Property<Boolean> noSlow = new Property<>("No Slow", true);
    private final Property<Boolean> scaffold = new Property<>("Scaffold", true);
    private final Property<Boolean> rotations = new Property<>("Impossible Rotations", true);
    private final Property<Boolean> strength = new Property<>("Strength Check", true);
    private final NumberProperty strengthTime = new NumberProperty("Strength Time", 5, strength::getValue, 1, 30, 0.5);
    private final Property<Boolean> ignoreTeammates = new Property<>("Ignore Teammates", false);
    private final Property<Boolean> ignoreFriends = new Property<>("Ignore Friends", false);
    private final Property<Boolean> popups = new Property<>("Popups", true);
    private final NumberProperty popupTime = new NumberProperty("Popup Time", 6, popups::getValue, 2, 15, 0.5);
    private final Property<Boolean> chat = new Property<>("Chat Alerts", false);
    private final Property<Boolean> early = new Property<>("Show Every Flag", false);
    private final Property<Boolean> sound = new Property<>("Sound", true);
    private final ModeProperty<AlertSound> alertSound = new ModeProperty<>("Alert Sound", AlertSound.Rise, sound::getValue);
    private final NumberProperty volume = new NumberProperty("Sound Volume", 60, sound::getValue, 5, 100, 5, Representation.INT);
    private final NumberProperty repeat = new NumberProperty("Repeat Alert After", 30000, 5000, 120000, 5000, Representation.MILLISECONDS);

    private final AlertPopups alertPopups = new AlertPopups();
    private final StrengthWatch strengthWatch = new StrengthWatch();
    private final Map<Integer, PlayerTrack> tracks = new HashMap<>();
    private final Map<Integer, Integer> adrift = new HashMap<>();
    private final Map<String, Map<Check, Long>> alerted = new HashMap<>();
    private final Map<Integer, Long> myHits = new HashMap<>();
    private final Set<Packet<?>> seen = Collections.newSetFromMap(new WeakHashMap<>());

    @EventLink
    public final Listener<PacketReceiveEvent> onPacketReceive = event -> {
        Packet<?> packet = event.getPacket();
        if (!interesting(packet)) return;
        synchronized (seen) {
            if (!seen.add(packet)) return;
        }
        long now = System.currentTimeMillis();
        mc.addScheduledTask(() -> {
            if (isEnabled() && watching()) handle(packet, now);
        });
    };

    @EventLink
    public final Listener<PacketSendEvent> onPacketSend = event -> {
        if (!(event.getPacket() instanceof C02PacketUseEntity use) || use.getAction() != C02PacketUseEntity.Action.ATTACK || mc.theWorld == null) return;
        Entity target = use.getEntityFromWorld(mc.theWorld);
        if (target == null) return;
        long now = System.currentTimeMillis();
        mc.addScheduledTask(() -> {
            myHits.put(target.getEntityId(), now);
        });
    };

    @EventLink
    public final Listener<WorldLoadEvent> onWorldLoad = event -> reset();

    @EventLink
    public final Listener<PostTickEvent> onPostTick = event -> {
        if (!watching()) return;
        if (strength.getValue()) strengthWatch.tick(strengthPlayers(), this::strengthGained);
        List<PlayerTrack.Spot> spots = spots();
        Set<Integer> present = new HashSet<>();
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (player == mc.thePlayer || skips(player)) continue;
            int id = player.getEntityId();
            present.add(id);
            PlayerTrack track = tracks.get(id);
            if (track == null || lost(track, player)) {
                track = new PlayerTrack(id, player.getName(), this, this);
                track.start(player.serverPosX / 32.0, player.serverPosY / 32.0, player.serverPosZ / 32.0, player.rotationYaw, player.rotationPitch,
                        player.isSneaking(), player.isSprinting(), player.isUsingItem());
                tracks.put(id, track);
            }
            holding(track, player);
            track.tick(look(player, spots));
        }
        tracks.keySet().retainAll(present);
        adrift.keySet().retainAll(present);
    };

    @EventLink
    public final Listener<Render2DEvent> onRender = event -> {
        if (popups.getValue()) alertPopups.draw();
        else alertPopups.clear();
    };

    @EventLink
    public final Listener<Render3DEvent> onRender3D = event -> {
        if (strength.getValue() && watching()) strengthWatch.draw(strengthPlayers());
    };

    private List<EntityPlayer> strengthPlayers() {
        List<EntityPlayer> players = new ArrayList<>();
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (player == mc.thePlayer || AntiBotModule.isHologram(player) || AntiBotModule.botList.contains(player)) continue;
            if (ignoreFriends.getValue() && MCFModule.isExcluded(player)) continue;
            if (ignoreTeammates.getValue() && AuraModule.isTeammate(player)) continue;
            players.add(player);
        }
        return players;
    }

    private void strengthGained(String name, String how) {
        if (popups.getValue()) alertPopups.show(name, Check.STRENGTH, (long) (popupTime.getValue() * 1000.0));
        if (chat.getValue()) Logger.chatPrint(name + " has Strength" + (how.isEmpty() ? "" : " (" + how + ")"));
        if (sound.getValue()) playSound(alertSound.getValue());
    }

    public static boolean hasStrength(EntityPlayer player) {
        HackerDetectorModule module = rip.tempest.Tempest.INSTANCE.getModuleManager().getModule(HackerDetectorModule.class);
        return module != null && module.isEnabled() && module.strength.getValue() && module.strengthWatch.has(player.getName());
    }

    private void strengthPacket(Packet<?> packet) {
        if (packet instanceof S1DPacketEntityEffect effect) {
            if (effect.getEffectId() == 5 && mc.theWorld.getEntityByID(effect.getEntityId()) instanceof EntityPlayer player) {
                strengthWatch.effect(player, effect.getDuration());
            }
        } else if (packet instanceof S1EPacketRemoveEntityEffect removed) {
            if (removed.getEffectId() == 5 && mc.theWorld.getEntityByID(removed.getEntityId()) instanceof EntityPlayer player) {
                strengthWatch.removed(player);
            }
        } else if (packet instanceof S02PacketChat message && message.getType() != 2 && message.getChatComponent() != null) {
            String killer = strengthWatch.chatKiller(message.getChatComponent().getUnformattedText());
            if (killer != null && !killer.equals(mc.thePlayer.getName())) strengthWatch.killed(killer, (long) (strengthTime.getValue() * 1000.0));
        } else if (packet instanceof S19PacketEntityStatus status && status.getEntity(mc.theWorld) instanceof EntityPlayer victim) {
            if (status.getOpCode() == 2) {
                Integer attacker = hitter(victim, System.currentTimeMillis());
                if (attacker != null) strengthWatch.hit(victim.getEntityId(), attacker);
            } else if (status.getOpCode() == 3) {
                String killer = strengthWatch.died(victim.getEntityId());
                if (killer != null && !killer.equals(mc.thePlayer.getName())) strengthWatch.killed(killer, (long) (strengthTime.getValue() * 1000.0));
            }
        }
    }

    private Integer hitter(EntityPlayer victim, long now) {
        PlayerTrack own = tracks.get(victim.getEntityId());
        double vx = own != null ? own.x : victim.serverPosX / 32.0, vy = own != null ? own.y : victim.serverPosY / 32.0, vz = own != null ? own.z : victim.serverPosZ / 32.0;
        if (victim == mc.thePlayer) {
            vx = mc.thePlayer.posX;
            vy = mc.thePlayer.posY;
            vz = mc.thePlayer.posZ;
        }
        Long mine = myHits.get(victim.getEntityId());
        if (mine != null && now - mine < 500L) return mc.thePlayer.getEntityId();
        Integer best = null;
        double closest = 33.64;
        for (PlayerTrack other : tracks.values()) {
            if (other.id == victim.getEntityId() || !other.swungSince(now - 300L)) continue;
            double x = vx - other.x, y = vy - other.y, z = vz - other.z, distance = x * x + y * y + z * z;
            if (distance > closest) continue;
            float offset = Math.abs(MathHelper.wrapAngleTo180_float(other.yaw - (float) Math.toDegrees(Math.atan2(-x, z))));
            if (offset < (other.turned > 50.0F ? 88.0F : 64.0F)) {
                closest = distance;
                best = other.id;
            }
        }
        return best;
    }

    @Override
    public void onDisable() {
        alertPopups.clear();
        super.onDisable();
    }

    public HackerDetectorModule() {
        alertSound.addValueChangeListener((before, now) -> {
            if (mc != null && mc.currentScreen != null && mc.theWorld != null) playSound(now);
        });
    }

    private void playSound(AlertSound chosen) {
        chosen.play(volume.getValue().floatValue() / 100.0F);
    }

    @Override
    public void onEnable() {
        reset();
        super.onEnable();
    }

    private void reset() {
        tracks.clear();
        adrift.clear();
        alerted.clear();
        myHits.clear();
        strengthWatch.clear();
    }

    private static boolean interesting(Packet<?> packet) {
        return packet instanceof S14PacketEntity || packet instanceof S18PacketEntityTeleport || packet instanceof S19PacketEntityHeadLook
                || packet instanceof S0BPacketAnimation || packet instanceof S19PacketEntityStatus || packet instanceof S1CPacketEntityMetadata
                || packet instanceof S04PacketEntityEquipment || packet instanceof S23PacketBlockChange
                || packet instanceof S1DPacketEntityEffect || packet instanceof S1EPacketRemoveEntityEffect || packet instanceof S02PacketChat;
    }

    private static boolean watching() {
        if (mc.thePlayer == null || mc.theWorld == null || ReplayViewer.active()) return false;
        return !mc.isSingleplayer() || mc.getIntegratedServer() != null && mc.getIntegratedServer().getPublic();
    }

    private boolean lost(PlayerTrack track, EntityPlayer player) {
        double x = track.x - player.serverPosX / 32.0, y = track.y - player.serverPosY / 32.0, z = track.z - player.serverPosZ / 32.0;
        int ticks = x * x + y * y + z * z < 0.01 ? 0 : adrift.getOrDefault(track.id, 0) + 1;
        adrift.put(track.id, ticks > 40 ? 0 : ticks);
        return ticks > 40;
    }

    private void handle(Packet<?> packet, long now) {
        if (strength.getValue()) strengthPacket(packet);
        if (packet instanceof S14PacketEntity move) {
            PlayerTrack track = tracks.get(move.entityId);
            if (track == null) return;
            Float yaw = null, pitch = null;
            if (move.func_149060_h()) {
                yaw = move.func_149066_f() * 360.0F / 256.0F;
                pitch = move.func_149063_g() * 360.0F / 256.0F;
            }
            boolean positioned = packet instanceof S14PacketEntity.S15PacketEntityRelMove || packet instanceof S14PacketEntity.S17PacketEntityLookMove;
            track.move(track.x + move.func_149062_c() / 32.0, track.y + move.func_149061_d() / 32.0, track.z + move.func_149064_e() / 32.0,
                    yaw, pitch, positioned, false, now);
        } else if (packet instanceof S18PacketEntityTeleport teleport) {
            PlayerTrack track = tracks.get(teleport.getEntityId());
            if (track != null) track.move(teleport.getX() / 32.0, teleport.getY() / 32.0, teleport.getZ() / 32.0,
                    teleport.getYaw() * 360.0F / 256.0F, teleport.getPitch() * 360.0F / 256.0F, true, true, now);
        } else if (packet instanceof S19PacketEntityHeadLook look) {
            Entity entity = look.getEntity(mc.theWorld);
            PlayerTrack track = entity == null ? null : tracks.get(entity.getEntityId());
            if (track != null) track.head(look.getYaw() * 360.0F / 256.0F);
        } else if (packet instanceof S0BPacketAnimation animation) {
            PlayerTrack track = tracks.get(animation.getEntityID());
            if (track != null && animation.getAnimationType() == 0) track.swing(now);
        } else if (packet instanceof S19PacketEntityStatus status) {
            Entity entity = status.getOpCode() != 2 ? null : status.getEntity(mc.theWorld);
            PlayerTrack track = entity == null ? null : tracks.get(entity.getEntityId());
            if (track != null) track.hurt(now, attackers(track, now));
        } else if (packet instanceof S1CPacketEntityMetadata metadata) {
            PlayerTrack track = tracks.get(metadata.getEntityId());
            if (track == null || metadata.func_149376_c() == null) return;
            if (mc.theWorld.getEntityByID(track.id) instanceof EntityPlayer player) holding(track, player);
            for (DataWatcher.WatchableObject watched : metadata.func_149376_c()) {
                if (watched.getDataValueId() != 0 || !(watched.getObject() instanceof Byte flags)) continue;
                track.state((flags & 2) != 0, (flags & 8) != 0, (flags & 16) != 0, now);
            }
            track.metadata();
        } else if (packet instanceof S04PacketEntityEquipment equipment) {
            PlayerTrack track = tracks.get(equipment.getEntityID());
            if (track == null || equipment.getEquipmentSlot() != 0) return;
            ItemStack stack = equipment.getItemStack();
            track.held(stack != null && stack.getItem() instanceof ItemBlock, now);
        } else if (packet instanceof S23PacketBlockChange change && change.getBlockState().getBlock().getMaterial() != Material.air) {
            BlockPos pos = change.getBlockPosition();
            for (PlayerTrack track : tracks.values()) {
                if (track.y >= pos.getY() && track.y - pos.getY() < 2.0 && pos.distanceSq(track.x, track.y, track.z) < 1.5) track.placedNear(now);
            }
        }
    }

    private List<double[]> attackers(PlayerTrack victim, long now) {
        List<double[]> attackers = new ArrayList<>();
        Long mine = myHits.get(victim.id);
        if (mine != null && now - mine < 500L) attackers.add(new double[]{mc.thePlayer.posX, mc.thePlayer.posZ});
        for (PlayerTrack other : tracks.values()) {
            if (other == victim || !other.swungSince(now - 300L)) continue;
            double x = victim.x - other.x, y = victim.y - other.y, z = victim.z - other.z;
            if (x * x + y * y + z * z > 33.64) continue;
            float offset = Math.abs(MathHelper.wrapAngleTo180_float(other.yaw - (float) Math.toDegrees(Math.atan2(-x, z))));
            if (offset < (other.turned > 50.0F ? 88.0F : 64.0F)) attackers.add(new double[]{other.x, other.z});
        }
        return attackers;
    }

    private static void holding(PlayerTrack track, EntityPlayer player) {
        ItemStack stack = player.getHeldItem();
        Item item = stack == null ? null : stack.getItem();
        track.sword = item instanceof ItemSword;
        track.bow = item == Items.bow;
        track.usable = track.sword || track.bow || item instanceof ItemFood || item instanceof ItemPotion && !ItemPotion.isSplash(stack.getMetadata());
        track.holdsBlock = item instanceof ItemBlock;
    }

    private List<PlayerTrack.Spot> spots() {
        List<PlayerTrack.Spot> spots = new ArrayList<>();
        spots.add(new PlayerTrack.Spot(mc.thePlayer.getEntityId(), mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ));
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (player == mc.thePlayer || player.isDead || AntiBotModule.isHologram(player)) continue;
            PlayerTrack track = tracks.get(player.getEntityId());
            if (track != null) spots.add(new PlayerTrack.Spot(track.id, track.x, track.y, track.z));
            else spots.add(new PlayerTrack.Spot(player.getEntityId(), player.serverPosX / 32.0, player.serverPosY / 32.0, player.serverPosZ / 32.0));
        }
        return spots;
    }

    private static PlayerTrack.Look look(EntityPlayer player, List<PlayerTrack.Spot> spots) {
        List<PlayerTrack.Spot> others = new ArrayList<>();
        for (PlayerTrack.Spot spot : spots) {
            if (spot.id() != player.getEntityId() && Math.abs(spot.x() - player.posX) < 12.0 && Math.abs(spot.z() - player.posZ) < 12.0) others.add(spot);
        }
        boolean odd = player.isRiding() || player.isInWater() || player.isInLava() || climbing(player);
        return new PlayerTrack.Look(player.posX, player.posY, player.posZ, player.lastTickPosX, player.lastTickPosY, player.lastTickPosZ,
                player.rotationYaw, player.rotationPitch, player.onGround, player.isSneaking(), player.isSprinting(),
                player.isUsingItem(), player.isBlocking(), player.isSwingInProgress, player.swingProgressInt, player.hurtTime, odd,
                speedBoost(player), others);
    }

    private static boolean climbing(EntityPlayer player) {
        Block block = mc.theWorld.getBlockState(new BlockPos(player.posX, player.posY, player.posZ)).getBlock();
        return block instanceof BlockLadder || block instanceof BlockVine;
    }

    private boolean skips(EntityPlayer player) {
        if (AntiBotModule.isHologram(player) || AntiBotModule.botList.contains(player)) return true;
        if (player.ticksExisted < 20 || player.isDead || player.deathTime > 0 || player.isPlayerSleeping()) return true;
        if (ignoreFriends.getValue() && MCFModule.isExcluded(player)) return true;
        NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(player.getUniqueID());
        if (info != null && info.getGameType() != null && (info.getGameType().isCreative() || info.getGameType().getID() == 3)) return true;
        return ignoreTeammates.getValue() && AuraModule.isTeammate(player);
    }

    private boolean enabled(Check check) {
        return switch (check) {
            case AURA -> aura.getValue();
            case AUTO_BLOCK -> autoBlock.getValue();
            case SPEED -> speed.getValue();
            case VELOCITY -> velocity.getValue();
            case FLY -> fly.getValue();
            case NO_SLOW -> noSlow.getValue();
            case SCAFFOLD -> scaffold.getValue();
            case ROTATIONS -> rotations.getValue();
            case STRENGTH -> strength.getValue();
        };
    }

    @Override
    public void flagged(PlayerTrack track, Check.Rule rule, int level) {
        Check check = rule.check;
        if (!enabled(check)) return;
        if (early.getValue()) Logger.chatPrint(track.name + " flagged " + check.label + " (" + rule.name().toLowerCase().replace('_', ' ') + ") " + level + "/" + rule.limit);
        if (level < rule.limit) return;

        long now = System.currentTimeMillis();
        Map<Check, Long> times = alerted.computeIfAbsent(track.name, name -> new EnumMap<>(Check.class));
        Long last = times.get(check);
        if (last != null && now - last < repeat.getValue().longValue()) return;
        times.put(check, now);
        if (popups.getValue()) alertPopups.show(track.name, check, (long) (popupTime.getValue() * 1000.0));
        if (chat.getValue()) Logger.chatPrint(track.name + " might be using " + check.label);
        if (sound.getValue()) playSound(alertSound.getValue());
    }

    @Override
    public boolean standing(double x, double y, double z) {
        return collides(new AxisAlignedBB(x - 0.45, y - 0.0125, z - 0.45, x + 0.45, y + 1.8125, z + 0.45), y + 0.001);
    }

    @Override
    public boolean obstructed(double x, double y, double z) {
        return collides(new AxisAlignedBB(x - 0.6, y + 0.01, z - 0.6, x + 0.6, y + 1.8, z + 0.6), Double.MAX_VALUE);
    }

    @Override
    public boolean air(double x, double y, double z) {
        return mc.theWorld.getBlockState(new BlockPos(x, y, z)).getBlock().getMaterial() == Material.air;
    }

    @Override
    public boolean fastFloor(double x, double y, double z) {
        for (double side : new double[]{-0.3, 0.3}) {
            if (!air(x + side, y + 2.0, z + side)) return true;
            for (double down = 0.1; down <= 2.1; down += 1.0) {
                Block block = mc.theWorld.getBlockState(new BlockPos(x + side, y - down, z + side)).getBlock();
                if (block instanceof BlockIce || block instanceof BlockPackedIce || block instanceof BlockSlime) return true;
            }
        }
        return false;
    }

    private static boolean collides(AxisAlignedBB box, double highest) {
        List<AxisAlignedBB> found = new ArrayList<>(1);
        for (int x = MathHelper.floor_double(box.minX); x <= MathHelper.floor_double(box.maxX); x++) {
            for (int z = MathHelper.floor_double(box.minZ); z <= MathHelper.floor_double(box.maxZ); z++) {
                for (int y = MathHelper.floor_double(box.minY) - 1; y <= MathHelper.floor_double(box.maxY); y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    IBlockState state = mc.theWorld.getBlockState(pos);
                    if (state.getBlock().getMaterial() == Material.air) continue;
                    state.getBlock().addCollisionBoxesToList(mc.theWorld, pos, state, box, found, null);
                    for (AxisAlignedBB hit : found) if (hit.maxY <= highest) return true;
                    found.clear();
                }
            }
        }
        return false;
    }

    private static double speedBoost(EntityPlayer player) {
        IAttributeInstance movement = player.getEntityAttribute(SharedMonsterAttributes.movementSpeed);
        double value = movement.getAttributeValue();
        AttributeModifier sprint = movement.getModifier(SPRINT_BOOST);
        if (sprint != null) value /= 1.0 + sprint.getAmount();
        double hinted = player.getDataWatcher().getWatchableObjectInt(7) != 0 ? 1.2 : 1.0;
        return Math.max(hinted, value / 0.1);
    }
}
