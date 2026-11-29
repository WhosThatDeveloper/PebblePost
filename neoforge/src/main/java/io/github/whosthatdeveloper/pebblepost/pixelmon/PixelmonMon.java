package io.github.whosthatdeveloper.pebblepost.pixelmon;

import com.pixelmonmod.api.parsing.ParseAttempt;
import com.pixelmonmod.api.pokemon.PokemonSpecification;
import com.pixelmonmod.api.pokemon.PokemonSpecificationProxy;
import com.pixelmonmod.pixelmon.api.pokemon.Pokemon;
import com.pixelmonmod.pixelmon.api.storage.PCBox;
import com.pixelmonmod.pixelmon.api.storage.PlayerPartyStorage;
import com.pixelmonmod.pixelmon.api.util.helpers.SpriteItemHelper;
import com.pixelmonmod.pixelmon.battles.BattleRegistry;
import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** A Pixelmon {@link Pokemon} as a {@link Mon}. */
final class PixelmonMon implements Mon {

    /** Parsed specs by their text; an empty value for one that doesn't parse. */
    private static final Map<String, Optional<PokemonSpecification>> SPECS = new ConcurrentHashMap<>();

    private final Pokemon pokemon;

    PixelmonMon(Pokemon pokemon) {
        this.pokemon = pokemon;
    }

    @Nullable
    static PixelmonMon wrap(@Nullable Pokemon pokemon) {
        return pokemon == null ? null : new PixelmonMon(pokemon);
    }

    Pokemon pokemon() {
        return pokemon;
    }

    @Override
    public UUID uuid() {
        return pokemon.getUUID();
    }

    @Override
    @Nullable
    public UUID owner() {
        return pokemon.getOwnerPlayerUUID();
    }

    @Override
    public int dex() {
        return pokemon.getSpecies().getDex();
    }

    @Override
    public String species() {
        return ShowdownNames.species(pokemon.getSpecies());
    }

    @Override
    public Component name() {
        return pokemon.getDisplayName();
    }

    @Override
    public ItemStack icon() {
        return SpriteItemHelper.getPhoto(pokemon);
    }

    @Override
    public boolean isEgg() {
        return pokemon.isEgg();
    }

    @Override
    public boolean isShiny() {
        return pokemon.isShiny();
    }

    @Override
    public int level() {
        return pokemon.getPokemonLevel();
    }

    @Override
    public boolean hasLabel(String label) {
        return switch (label) {
            case "legendary" -> pokemon.isLegendary(true);
            case "mythical" -> pokemon.isMythical();
            case "ultra_beast", "ultrabeast" -> pokemon.isUltraBeast();
            case "paradox" -> pokemon.isParadox();
            default -> pokemon.getForm().getTags().hasTag(label);
        };
    }

    @Override
    public boolean matchesSpec(String spec) {
        Optional<PokemonSpecification> parsed = SPECS.computeIfAbsent(spec, text -> {
            ParseAttempt<PokemonSpecification> attempt = PokemonSpecificationProxy.create(text);
            return attempt.wasSuccess() ? Optional.ofNullable(attempt.get()) : Optional.empty();
        });
        return parsed.isPresent() && parsed.get().matches(pokemon);
    }

    @Override
    public boolean isInBattle() {
        if (pokemon.getPixelmonWrapper().isPresent()) {
            return true;
        }
        // A party Pokémon whose owner is battling may be sent out at any moment.
        ServerPlayer owner = pokemon.getOwnerPlayer();
        return pokemon.getStorage() instanceof PlayerPartyStorage && owner != null && BattleRegistry.getBattle(owner) != null;
    }

    @Override
    public boolean isInRanch() {
        // Pixelmon takes a Pokémon out of the party and PC when it goes into a ranch or day care, so one stored
        // anywhere else is in one.
        return pokemon.getStorage() != null && !(pokemon.getStorage() instanceof PlayerPartyStorage)
                && !(pokemon.getStorage() instanceof PCBox);
    }

    @Override
    public boolean isTradeable() {
        return !pokemon.isUntradeable();
    }
}
