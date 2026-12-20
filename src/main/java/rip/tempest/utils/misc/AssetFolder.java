package rip.tempest.utils.misc;

import net.minecraft.client.Minecraft;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public final class AssetFolder {
    public static final String NAME = "tempest-assets";
    private static final int PARENTS_TO_CHECK = 3;

    private AssetFolder() {
    }

    public static File find(final String name) {
        return find(name, Minecraft.getMinecraft().mcDataDir, codeLocation());
    }

    static File find(final String name, final File gameFolder, final File code) {
        final List<File> places = new ArrayList<>();
        places.add(new File(gameFolder, NAME));
        File parent = code == null ? null : code.getParentFile();
        for (int i = 0; i < PARENTS_TO_CHECK && parent != null; i++, parent = parent.getParentFile()) {
            places.add(new File(parent, NAME));
        }
        places.add(new File(gameFolder, "Tempest"));

        for (final File place : places) {
            final File folder = new File(place, name);
            if (folder.isDirectory()) return folder;
        }
        return new File(places.get(0), name);
    }

    private static File codeLocation() {
        try {
            return new File(AssetFolder.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getAbsoluteFile();
        } catch (final Exception ignored) {
            return null;
        }
    }
}
