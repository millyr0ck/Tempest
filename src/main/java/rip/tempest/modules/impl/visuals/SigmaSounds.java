package rip.tempest.modules.impl.visuals;

import net.minecraft.client.audio.SoundCategory;
import net.minecraft.util.ResourceLocation;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.InputStream;

import static rip.tempest.utils.Util.mc;

public final class SigmaSounds {
    private static final class Clip {
        final AudioFormat format;
        final byte[] data;

        Clip(AudioFormat format, byte[] data) {
            this.format = format;
            this.data = data;
        }
    }

    private static Clip enable, disable;
    private static boolean failed;

    private SigmaSounds() {
    }

    public static void toggled(boolean enabled) {
        if (!rip.tempest.processes.Themes.sigma() || !InfoModule.sigmaSounds.getValue()) return;
        float gain = mc.gameSettings.getSoundLevel(SoundCategory.MASTER);
        if (gain <= 0.005f) return;
        Clip clip = clip(enabled);
        if (clip == null) return;
        Thread thread = new Thread(() -> play(clip, gain), "sigma-toggle-sound");
        thread.setDaemon(true);
        thread.start();
    }

    private static synchronized Clip clip(boolean enabled) {
        if (failed) return null;
        try {
            if (enabled && enable == null) enable = load("enable");
            if (!enabled && disable == null) disable = load("disable");
        } catch (Exception e) {
            failed = true;
            return null;
        }
        return enabled ? enable : disable;
    }

    private static Clip load(String name) throws Exception {
        try (InputStream in = mc.getResourceManager().getResource(new ResourceLocation("tempest/sounds/sigma/" + name + ".wav")).getInputStream();
             AudioInputStream audio = AudioSystem.getAudioInputStream(new BufferedInputStream(in))) {
            AudioFormat format = audio.getFormat();
            if (format.getEncoding() != AudioFormat.Encoding.PCM_SIGNED || format.getSampleSizeInBits() != 16) {
                AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, format.getSampleRate(), 16,
                        format.getChannels(), format.getChannels() * 2, format.getSampleRate(), false);
                try (AudioInputStream converted = AudioSystem.getAudioInputStream(pcm, audio)) {
                    return new Clip(pcm, converted.readAllBytes());
                }
            }
            return new Clip(format, audio.readAllBytes());
        }
    }

    private static void play(Clip clip, float gain) {
        byte[] data = clip.data;
        if (gain < 0.999f) {
            data = data.clone();
            boolean big = clip.format.isBigEndian();
            for (int i = 0; i + 1 < data.length; i += 2) {
                int hi = big ? data[i] : data[i + 1], lo = (big ? data[i + 1] : data[i]) & 0xFF;
                int sample = Math.round(((hi << 8) | lo) * gain);
                byte h = (byte) (sample >> 8), l = (byte) sample;
                if (big) {
                    data[i] = h;
                    data[i + 1] = l;
                } else {
                    data[i] = l;
                    data[i + 1] = h;
                }
            }
        }
        try (SourceDataLine line = AudioSystem.getSourceDataLine(clip.format)) {
            line.open(clip.format);
            line.start();
            line.write(data, 0, data.length);
            line.drain();
        } catch (Exception ignored) {
        }
    }
}
