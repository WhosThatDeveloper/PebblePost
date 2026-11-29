package io.github.whosthatdeveloper.pebblepost.cobblemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.storage.PokemonStore;
import com.cobblemon.mod.common.api.storage.StoreCoordinates;
import com.cobblemon.mod.common.api.storage.party.PartyPosition;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.api.storage.pc.PCBox;
import com.cobblemon.mod.common.api.storage.pc.PCPosition;
import com.cobblemon.mod.common.api.storage.pc.PCStore;
import com.cobblemon.mod.common.pokemon.OriginalTrainerType;
import com.cobblemon.mod.common.pokemon.Pokemon;
import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import io.github.whosthatdeveloper.pebblepost.platform.Store;
import net.minecraft.core.RegistryAccess;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A player's Cobblemon party and PC. The stores are looked up again on every call, so this always works on the live
 * ones: Cobblemon caches each player's stores by UUID, and an offline player's are loaded from disk into that same
 * cache, so they are the very stores the player gets if they join.
 */
final class CobblemonStore implements Store {

    private final UUID owner;
    private final RegistryAccess registries;

    CobblemonStore(UUID owner, RegistryAccess registries) {
        this.owner = owner;
        this.registries = registries;
    }

    PlayerPartyStore partyStore() {
        return Cobblemon.INSTANCE.getStorage().getParty(owner, registries);
    }

    PCStore pcStore() {
        return Cobblemon.INSTANCE.getStorage().getPC(owner, registries);
    }

    @Nullable
    private Mon wrap(@Nullable Pokemon pokemon) {
        return pokemon == null ? null : new CobblemonMon(pokemon, registries);
    }

    @Override
    public UUID owner() {
        return owner;
    }

    @Override
    public List<@Nullable Mon> party() {
        PlayerPartyStore party = partyStore();
        List<Mon> out = new ArrayList<>(PARTY_SIZE);
        for (int slot = 0; slot < PARTY_SIZE; slot++) {
            out.add(wrap(party.get(slot)));
        }
        return out;
    }

    @Override
    public int pcBoxes() {
        return pcStore().getBoxes().size();
    }

    @Override
    public List<@Nullable Mon> pcBox(int box) {
        List<PCBox> boxes = pcStore().getBoxes();
        List<Mon> out = new ArrayList<>(BOX_SIZE);
        PCBox pcBox = box >= 0 && box < boxes.size() ? boxes.get(box) : null;
        for (int slot = 0; slot < BOX_SIZE; slot++) {
            out.add(pcBox == null ? null : wrap(pcBox.get(slot)));
        }
        return out;
    }

    @Override
    @Nullable
    public Mon find(UUID uuid) {
        Pokemon pokemon = locate(uuid);
        return pokemon == null ? null : wrap(pokemon);
    }

    /** The Pokémon with this UUID if it really sits in a slot of this party or PC, else null. */
    @Nullable
    private Pokemon locate(UUID uuid) {
        PlayerPartyStore party = partyStore();
        Pokemon pokemon = party.get(uuid);
        if (pokemon != null && sitsIn(pokemon, party)) {
            return pokemon;
        }
        PCStore pc = pcStore();
        pokemon = pc.get(uuid);
        if (pokemon != null && sitsIn(pokemon, pc)) {
            return pokemon;
        }
        return null;
    }

    private static boolean sitsIn(Pokemon pokemon, PokemonStore<?> store) {
        StoreCoordinates<?> coordinates = pokemon.getStoreCoordinates().get();
        if (coordinates == null || coordinates.getStore() != store) {
            return false;
        }
        if (store instanceof PlayerPartyStore party && coordinates.getPosition() instanceof PartyPosition position) {
            return party.get(position) == pokemon;
        }
        if (store instanceof PCStore pc && coordinates.getPosition() instanceof PCPosition position) {
            return pc.get(position) == pokemon;
        }
        return false;
    }

    @Override
    public boolean remove(Mon mon) {
        Pokemon pokemon = locate(mon.uuid());
        if (pokemon == null) {
            return false;
        }
        PlayerPartyStore party = partyStore();
        PCStore pc = pcStore();
        boolean removed = sitsIn(pokemon, party) ? party.remove(pokemon) : pc.remove(pokemon);
        return removed && locate(mon.uuid()) == null;
    }

    @Override
    public int freeSlots() {
        PlayerPartyStore party = partyStore();
        int free = 0;
        for (int slot = 0; slot < PARTY_SIZE; slot++) {
            if (party.get(slot) == null) {
                free++;
            }
        }
        for (PCBox box : pcStore().getBoxes()) {
            free += box.getUnoccupiedSlots();
        }
        return free;
    }

    @Override
    @Nullable
    public Place add(Mon mon, @Nullable Place preferred) {
        if (!(mon instanceof CobblemonMon cobblemonMon)) {
            return null;
        }
        Pokemon pokemon = cobblemonMon.pokemon();
        if (pokemon.getStoreCoordinates().get() != null) {
            // Only a detached Pokémon, as built by the platform, may be added.
            return null;
        }
        PlayerPartyStore party = partyStore();
        PCStore pc = pcStore();
        Place place = null;
        if (preferred != null && free(preferred, party, pc)) {
            place = preferred;
        }
        for (int slot = 0; place == null && slot < PARTY_SIZE; slot++) {
            if (party.get(slot) == null) {
                place = new Place(Place.PARTY, slot);
            }
        }
        if (place == null) {
            PCPosition position = pc.getFirstAvailablePosition();
            if (position != null) {
                place = new Place(position.getBox(), position.getSlot());
            }
        }
        if (place == null) {
            return null;
        }
        // As PlayerPartyStore.add does: a Pokémon with no original trainer gets its new owner as one.
        if (pokemon.getOriginalTrainerType() == OriginalTrainerType.NONE) {
            pokemon.setOriginalTrainer(owner);
        }
        pokemon.refreshOriginalTrainer();
        if (place.isParty()) {
            party.set(new PartyPosition(place.slot()), pokemon);
        } else {
            pc.set(new PCPosition(place.box(), place.slot()), pokemon);
        }
        return place;
    }

    private static boolean free(Place place, PlayerPartyStore party, PCStore pc) {
        if (place.isParty()) {
            return place.slot() >= 0 && place.slot() < PARTY_SIZE && party.get(place.slot()) == null;
        }
        PCPosition position = new PCPosition(place.box(), place.slot());
        return pc.isValidPosition(position) && pc.get(position) == null;
    }

    @Override
    public void save() {
        CobblemonSaver.saveNow(partyStore(), registries);
        CobblemonSaver.saveNow(pcStore(), registries);
    }
}
