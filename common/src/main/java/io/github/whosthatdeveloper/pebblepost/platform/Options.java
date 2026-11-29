package io.github.whosthatdeveloper.pebblepost.platform;

/**
 * The few config values a backend needs while converting. The core sets them from the server config before each
 * import or export, so a backend never reads the config itself.
 */
public final class Options {

    /**
     * Pixelmon only: give a Pokémon that came from Cobblemon PixelPebbles' {@code cobblemon} (or, if shiny,
     * {@code cobblemon_shiny}) palette when its species has one, so it keeps its Cobblemon look.
     */
    public static volatile boolean pixelPebblesPalettes = true;

    /** Restore from the native data when a parcel comes from the same mod. Off means always map field by field. */
    public static volatile boolean useNativeData = true;

    private Options() {
    }
}
