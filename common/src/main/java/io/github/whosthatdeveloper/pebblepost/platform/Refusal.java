package io.github.whosthatdeveloper.pebblepost.platform;

import net.minecraft.network.chat.Component;

/**
 * Why something can't be done: a Pokémon that can't exist on this mod, a parcel that fails a check. The reason is a
 * lang key under {@code pebblepost.refuse.} with its arguments, so the player reads it in their own language; the
 * log gets {@link #getMessage()}.
 */
public final class Refusal extends Exception {

    private final String key;
    private final Object[] args;

    public Refusal(String key, Object... args) {
        super(key + " " + java.util.Arrays.toString(args));
        this.key = key;
        this.args = args;
    }

    public String key() {
        return key;
    }

    public Component reason() {
        return io.github.whosthatdeveloper.pebblepost.Lang.tr("pebblepost.refuse." + key, args);
    }
}
