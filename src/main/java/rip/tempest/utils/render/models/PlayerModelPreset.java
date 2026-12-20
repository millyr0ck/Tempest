package rip.tempest.utils.render.models;

public enum PlayerModelPreset {
    SUPERHERO_FEMALE("superhero_female/model.gltf"),
    TUNG("tung/model.gltf");

    private final String path;

    PlayerModelPreset(String path) {
        this.path = path;
    }

    public String getPath() {
        return path;
    }
}
