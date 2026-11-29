package io.github.whosthatdeveloper.pebblepost.platform;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * One Pokémon, as the core sees it: either one in a player's storage, or a new one a backend has just built from a
 * parcel and not yet stored. Pixelmon and Cobblemon each wrap their own Pokémon class in this.
 * <p>
 * Every method is called on the server thread.
 */
public interface Mon {

    UUID uuid();

    @Nullable
    UUID owner();

    /** National dex number. */
    int dex();

    /** Lower-case species name without a namespace, {@code pikachu}. */
    String species();

    /** Its nickname if it has one, else its species name. */
    Component name();

    /** An item that shows it: a sprite or photo item. */
    ItemStack icon();

    boolean isEgg();

    boolean isShiny();

    int level();

    /** {@code legendary}, {@code mythical}, {@code ultra_beast}, {@code paradox}, or a mod's own tag or label. */
    boolean hasLabel(String label);

    /** Matches the platform's own spec syntax: a Pixelmon spec or Cobblemon properties. */
    boolean matchesSpec(String spec);

    /** Sent out in a battle right now. */
    boolean isInBattle();

    /** In a ranch, pasture or day care rather than free in the party or PC. */
    boolean isInRanch();

    /** False if the mod marks it untradeable. Pebble Post won't send those. */
    boolean isTradeable();
}
