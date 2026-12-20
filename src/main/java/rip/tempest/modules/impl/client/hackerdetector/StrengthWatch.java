package rip.tempest.modules.impl.client.hackerdetector;

import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.util.StringUtils;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static rip.tempest.utils.Util.mc;

public final class StrengthWatch {
    public interface Alert {
        void gained(String name, String how);
    }

    private static final int[] COMMON = {1, 2, 3, 8, 10, 11, 12, 13, 14, 18, 19, 21, 22, 23};
    private static final Map<Integer, Boolean> COLOURS = new HashMap<>();
    private static final long HIT_MEMORY = 3000L;

    private final Map<String, Long> timed = new HashMap<>();
    private final Map<String, Boolean> particles = new HashMap<>();
    private final Map<String, Boolean> shown = new HashMap<>();
    private final Map<Integer, Integer> lastHitter = new HashMap<>();
    private final Map<Integer, Long> lastHitAt = new HashMap<>();

    public void clear() {
        timed.clear();
        particles.clear();
        shown.clear();
        lastHitter.clear();
        lastHitAt.clear();
    }

    public boolean has(String name) {
        Long until = timed.get(name);
        return until != null && until > System.currentTimeMillis() || particles.getOrDefault(name, false);
    }

    public long left(String name) {
        Long until = timed.get(name);
        return until == null ? 0 : Math.max(0, until - System.currentTimeMillis());
    }

    public void effect(EntityPlayer player, int ticks) {
        timed.put(player.getName(), System.currentTimeMillis() + ticks * 50L);
    }

    public void removed(EntityPlayer player) {
        timed.remove(player.getName());
    }

    public void killed(String killer, long millis) {
        long until = System.currentTimeMillis() + millis;
        timed.merge(killer, until, Math::max);
    }

    public void hit(int victim, int attacker) {
        lastHitter.put(victim, attacker);
        lastHitAt.put(victim, System.currentTimeMillis());
    }

    public String died(int victim) {
        Integer attacker = lastHitter.remove(victim);
        Long at = lastHitAt.remove(victim);
        if (attacker == null || at == null || System.currentTimeMillis() - at > HIT_MEMORY) return null;
        return mc.theWorld.getEntityByID(attacker) instanceof EntityPlayer killer ? killer.getName() : null;
    }

    public String chatKiller(String message) {
        String text = StringUtils.stripControlCodes(message);
        List<String> names = new ArrayList<>();
        for (NetworkPlayerInfo info : mc.getNetHandler().getPlayerInfoMap()) {
            String name = info.getGameProfile().getName();
            if (name != null && name.length() > 1 && word(text, name) >= 0) names.add(name);
        }
        if (names.size() < 2) return null;

        int by = text.lastIndexOf(" by ");
        if (by >= 0) {
            String after = text.substring(by + 4).trim();
            for (String name : names) {
                if (after.startsWith(name) && (after.length() == name.length() || !Character.isLetterOrDigit(after.charAt(name.length())) && after.charAt(name.length()) != '_')) {
                    return name;
                }
            }
            return null;
        }
        int killed = text.indexOf(" killed ");
        if (killed < 0) return null;
        String before = text.substring(0, killed).trim();
        for (String name : names) if (before.endsWith(name)) return name;
        return null;
    }

    private static int word(String text, String name) {
        int from = 0;
        while (true) {
            int at = text.indexOf(name, from);
            if (at < 0) return -1;
            int end = at + name.length();
            boolean start = at == 0 || !part(text.charAt(at - 1));
            boolean stop = end == text.length() || !part(text.charAt(end));
            if (start && stop) return at;
            from = at + 1;
        }
    }

    private static boolean part(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    public void tick(List<EntityPlayer> players, Alert alert) {
        long now = System.currentTimeMillis();
        timed.values().removeIf(until -> until < now - 1000L);
        lastHitAt.values().removeIf(at -> now - at > HIT_MEMORY);
        lastHitter.keySet().retainAll(lastHitAt.keySet());
        particles.clear();
        for (EntityPlayer player : players) {
            String name = player.getName();
            boolean colour = strengthColour(player.getDataWatcher().getWatchableObjectInt(7));
            if (colour) particles.put(name, true);
            boolean has = has(name);
            boolean before = shown.getOrDefault(name, false);
            if (has && !before) alert.gained(name, colour ? "particles" : left(name) > 0 ? "after a kill" : "");
            shown.put(name, has);
        }
        shown.keySet().removeIf(name -> !has(name));
    }

    public static boolean strengthColour(int colour) {
        if (colour == 0) return false;
        return COLOURS.computeIfAbsent(colour & 0xFFFFFF, StrengthWatch::decompose);
    }

    private static boolean decompose(int colour) {
        for (int s = 1; s <= 3; s++) {
            if (blend(new int[]{5}, new int[]{s}) == colour) return true;
            for (int i = 0; i < COMMON.length; i++) {
                for (int wa = 1; wa <= 2; wa++) {
                    if (blend(new int[]{COMMON[i], 5}, new int[]{wa, s}) == colour) return true;
                    for (int j = i + 1; j < COMMON.length; j++) {
                        for (int wb = 1; wb <= 2; wb++) {
                            if (blend(new int[]{COMMON[i], COMMON[j], 5}, new int[]{wa, wb, s}) == colour) return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static int blend(int[] ids, int[] weights) {
        int count = ids.length;
        int[] order = new int[count];
        for (int i = 0; i < count; i++) order[i] = i;
        for (int i = 1; i < count; i++) {
            for (int k = i; k > 0 && ids[order[k]] < ids[order[k - 1]]; k--) {
                int swap = order[k];
                order[k] = order[k - 1];
                order[k - 1] = swap;
            }
        }
        float r = 0, g = 0, b = 0, n = 0;
        for (int index : order) {
            int c = Potion.potionTypes[ids[index]].getLiquidColor();
            for (int k = 0; k < weights[index]; k++) {
                r += (c >> 16 & 255) / 255.0F;
                g += (c >> 8 & 255) / 255.0F;
                b += (c & 255) / 255.0F;
                n++;
            }
        }
        return (int) (r / n * 255.0F) << 16 | (int) (g / n * 255.0F) << 8 | (int) (b / n * 255.0F);
    }

    public void draw(List<EntityPlayer> players) {
        float partial = mc.timer.renderPartialTicks;
        for (EntityPlayer player : players) {
            if (player == mc.thePlayer || !has(player.getName())) continue;
            long left = left(player.getName());
            String text = left > 0 ? "Strength " + String.format("%.1f", left / 1000.0) + "s" : "Strength";
            double x = player.lastTickPosX + (player.posX - player.lastTickPosX) * partial - mc.getRenderManager().renderPosX;
            double y = player.lastTickPosY + (player.posY - player.lastTickPosY) * partial - mc.getRenderManager().renderPosY + player.height + 0.85;
            double z = player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * partial - mc.getRenderManager().renderPosZ;
            double distance = Math.sqrt(x * x + y * y + z * z);
            float size = (float) (0.026 * Math.max(1.0, distance / 6.0));

            GlStateManager.pushMatrix();
            GlStateManager.translate((float) x, (float) y, (float) z);
            GlStateManager.rotate(-mc.getRenderManager().playerViewY, 0.0F, 1.0F, 0.0F);
            GlStateManager.rotate(mc.getRenderManager().playerViewX, mc.gameSettings.thirdPersonView == 2 ? -1.0F : 1.0F, 0.0F, 0.0F);
            GlStateManager.scale(-size, -size, size);
            GlStateManager.disableLighting();
            GlStateManager.disableDepth();
            GL11.glDepthMask(false);
            GlStateManager.enableBlend();
            GlStateManager.enableTexture2D();
            mc.fontRendererObj.drawStringWithShadow(text, -mc.fontRendererObj.getStringWidth(text) / 2f, 0, 0xFFFF5555);
            GL11.glDepthMask(true);
            GlStateManager.enableDepth();
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.popMatrix();
        }
    }
}
