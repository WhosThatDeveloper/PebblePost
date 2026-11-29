package io.github.whosthatdeveloper.pebblepost.cobblemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.item.PokemonItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.UUID;

/** A Cobblemon {@link Pokemon} as a {@link Mon}. Cobblemon syncs every setter to the client itself. */
final class CobblemonMon implements Mon {

    private final Pokemon pokemon;
    private final RegistryAccess registries;

    CobblemonMon(Pokemon pokemon, RegistryAccess registries) {
        this.pokemon = pokemon;
        this.registries = registries;
    }

    Pokemon pokemon() {
        return pokemon;
    }

    RegistryAccess registries() {
        return registries;
    }

    @Override
    public UUID uuid() {
        return pokemon.getUuid();
    }

    @Override
    @Nullable
    public UUID owner() {
        return pokemon.getOwnerUUID();
    }

    @Override
    public int dex() {
        return pokemon.getSpecies().getNationalPokedexNumber();
    }

    @Override
    public String species() {
        return pokemon.getSpecies().getResourceIdentifier().getPath().toLowerCase(Locale.ROOT);
    }

    @Override
    public Component name() {
        return pokemon.getDisplayName(false);
    }

    @Override
    public ItemStack icon() {
        ItemStack stack = PokemonItem.from(pokemon);
        stack.set(DataComponents.CUSTOM_NAME, pokemon.getDisplayName(false));
        return stack;
    }

    @Override
    public boolean isEgg() {
        // Cobblemon 1.8 has no eggs.
        return false;
    }

    @Override
    public boolean isShiny() {
        return pokemon.getShiny();
    }

    @Override
    public int level() {
        return pokemon.getLevel();
    }

    @Override
    public boolean hasLabel(String label) {
        String lower = label.toLowerCase(Locale.ROOT);
        return pokemon.hasLabels(lower.equals("ultrabeast") ? "ultra_beast" : lower);
    }

    @Override
    public boolean matchesSpec(String spec) {
        try {
            return PokemonProperties.Companion.parse(spec).matches(pokemon);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean isInBattle() {
        PokemonEntity entity = pokemon.getEntity();
        if (entity != null && entity.isBattling()) {
            return true;
        }
        ServerPlayer owner = pokemon.getOwnerPlayer();
        if (owner == null) {
            return false;
        }
        boolean inParty = Cobblemon.INSTANCE.getStorage().getParty(owner).get(pokemon.getUuid()) != null;
        return inParty && BattleRegistry.getBattleByParticipatingPlayer(owner) != null;
    }

    @Override
    public boolean isInRanch() {
        // A Pokémon in a pasture stays in the PC with a tethering id.
        return pokemon.getTetheringId() != null;
    }

    @Override
    public boolean isTradeable() {
        return pokemon.getTradeable();
    }
}
