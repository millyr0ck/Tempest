package rip.tempest.modules.impl.client.hackerdetector;

import net.minecraft.client.audio.SoundCategory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

import static rip.tempest.utils.Util.mc;

public enum AlertSound {
    Rise(Voice.TONE, 1.0, 0.0, 0.0, note(0.0, 784.0, 0.11, 0.45), note(0.07, 987.8, 0.11, 0.45), note(0.14, 1174.7, 0.26, 0.45)),
    Bloom(Voice.SOFT, 0.95, 0.21, 0.35, note(0.0, 392.0, 0.5, 0.3), note(0.07, 493.9, 0.5, 0.3), note(0.14, 587.3, 0.5, 0.3), note(0.21, 740.0, 0.55, 0.32));

    private enum Voice {TONE, SOFT}

    private record Note(double start, double pitch, double length, double loudness) {
    }

    public static final int RATE = 44100;
    private static final int ECHOES = 4;
    private static final double PEAK = 21000.0;

    private final Voice voice;
    private final double level, echoDelay, echoAmount;
    private final Note[] notes;

    AlertSound(Voice voice, double level, double echoDelay, double echoAmount, Note... notes) {
        this.voice = voice;
        this.level = level;
        this.echoDelay = echoDelay;
        this.echoAmount = echoAmount;
        this.notes = notes;
    }

    private static Note note(double start, double pitch, double length, double loudness) {
        return new Note(start, pitch, length, loudness);
    }

    public void play(float volume) {
        float gain = volume * mc.gameSettings.getSoundLevel(SoundCategory.MASTER);
        if (gain <= 0.005f) return;
        Thread thread = new Thread(() -> {
            byte[] sound = samples(gain);
            try (SourceDataLine line = AudioSystem.getSourceDataLine(new AudioFormat(RATE, 16, 1, true, false))) {
                line.open();
                line.start();
                line.write(sound, 0, sound.length);
                line.drain();
            } catch (Exception ignored) {
            }
        }, "hacker-alert-sound");
        thread.setDaemon(true);
        thread.start();
    }

    public byte[] samples(float gain) {
        double length = 0.0;
        for (Note note : notes) length = Math.max(length, note.start + note.length * 3.0);
        int dry = (int) (length * RATE), step = (int) (echoDelay * RATE);
        double[] wave = new double[dry + step * ECHOES];
        for (int i = 0; i < dry; i++) {
            double time = i / (double) RATE, value = 0.0;
            for (Note note : notes) {
                double t = time - note.start;
                if (t >= 0.0) value += note.loudness * sound(t, note);
            }
            wave[i] = Math.tanh(value * 1.8);
        }
        if (step > 0) for (int i = step; i < wave.length; i++) wave[i] += wave[i - step] * echoAmount;

        double highest = 1.0E-6;
        for (double value : wave) highest = Math.max(highest, Math.abs(value));
        byte[] out = new byte[wave.length * 2];
        for (int i = 0; i < wave.length; i++) {
            double fade = Math.min(1.0, (wave.length - i) / (RATE * 0.03));
            int sample = (int) (wave[i] / highest * fade * gain * level * PEAK);
            out[i * 2] = (byte) sample;
            out[i * 2 + 1] = (byte) (sample >> 8);
        }
        return out;
    }

    private double sound(double t, Note note) {
        double turn = Math.PI * 2.0 * note.pitch * t, fade = Math.exp(-t / note.length * 2.6);
        return switch (voice) {
            case TONE -> Math.min(1.0, t / 0.004) * fade * (Math.sin(turn) + 0.06 * Math.sin(turn * 2.0) + 0.03 * Math.exp(-t * 18.0) * Math.sin(turn * 3.0));
            case SOFT -> Math.min(1.0, t / 0.03) * fade * (Math.sin(turn) + 0.5 * Math.sin(turn * 1.004) + 0.5 * Math.sin(turn * 0.996) + 0.2 * Math.sin(turn * 2.0)) * 0.5;
        };
    }
}
