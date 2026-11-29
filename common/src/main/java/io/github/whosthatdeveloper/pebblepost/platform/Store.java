package io.github.whosthatdeveloper.pebblepost.platform;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * One player's Pokémon storage, their party and PC, whether they are online or not. Every method is called on the
 * server thread.
 */
public interface Store {

    int PARTY_SIZE = 6;
    int BOX_SIZE = 30;

    UUID owner();

    /** The six party slots, in order; an empty slot is null. */
    List<@Nullable Mon> party();

    int pcBoxes();

    /** One PC box's 30 slots, in order; an empty slot is null. An out-of-range box is empty. */
    List<@Nullable Mon> pcBox(int box);

    /**
     * Finds one of the owner's Pokémon by UUID, freshly, in the party or PC, and checks it really is there (not just
     * pointing at this store). Null if it isn't there any more.
     */
    @Nullable
    Mon find(UUID uuid);

    /**
     * Takes the Pokémon out of this store for good. True only if it was in the party or PC and now is in neither; a
     * false return leaves the store as it was.
     */
    boolean remove(Mon mon);

    /** Empty party and PC slots. */
    int freeSlots();

    /**
     * Stores a Pokémon a backend built with {@link Platform#build}: in {@code preferred} if that slot is free, else the
     * first free party slot, else the first free PC slot. The Pokémon becomes the owner's. Returns where it went, or
     * null (and stores nothing) if there is no room.
     */
    @Nullable
    Place add(Mon mon, @Nullable Place preferred);

    /**
     * Writes this store to disk now, online or offline, and returns once it is written (or throws). Pebble Post calls
     * it straight after a send or a claim, so a crash can never undo the change while the parcel or ledger says it
     * happened.
     */
    void save();

    /** A slot: {@code box == PARTY} for the party. Slots count from 0. */
    record Place(int box, int slot) {
        public static final int PARTY = -1;

        public boolean isParty() {
            return box == PARTY;
        }

        @Override
        public String toString() {
            return isParty() ? "party " + (slot + 1) : "box " + (box + 1) + " slot " + (slot + 1);
        }
    }
}
