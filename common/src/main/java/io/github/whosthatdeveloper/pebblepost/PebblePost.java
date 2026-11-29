package io.github.whosthatdeveloper.pebblepost;

import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What both loaders share: the mod id and the log. */
public final class PebblePost {

    public static final String MOD_ID = "pebblepost";
    public static final Logger LOGGER = LoggerFactory.getLogger("Pebble Post");

    private PebblePost() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
