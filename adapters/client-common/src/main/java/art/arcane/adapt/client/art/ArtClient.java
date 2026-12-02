package art.arcane.adapt.client.art;

/** The config/adapt-art override folder, hot reload and the preview command. */
public final class ArtClient {
    private ArtClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
        ArtFolder.rescan();
    }
}
