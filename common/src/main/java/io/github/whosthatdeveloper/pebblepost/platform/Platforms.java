package io.github.whosthatdeveloper.pebblepost.platform;

import io.github.whosthatdeveloper.pebblepost.PebblePost;
import org.jetbrains.annotations.Nullable;

/**
 * The Pokémon mod in use. Each loader picks it at start-up from the mods that are installed, and only then loads that
 * platform's classes, so the other mod's classes are never touched.
 */
public final class Platforms {

    @Nullable
    private static Platform active;

    private Platforms() {
    }

    public static void set(@Nullable Platform platform) {
        active = platform;
        if (platform == null) {
            PebblePost.LOGGER.warn("Neither Pixelmon nor Cobblemon is installed; Pebble Post will do nothing");
        } else {
            PebblePost.LOGGER.info("Pebble Post is using {} {}", platform.name(), platform.version());
        }
    }

    @Nullable
    public static Platform get() {
        return active;
    }
}
