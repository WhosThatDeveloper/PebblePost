package io.github.whosthatdeveloper.pebblepost.pixelmon;

import com.mojang.authlib.GameProfile;
import com.pixelmonmod.pixelmon.api.pokemon.Pokemon;
import com.pixelmonmod.pixelmon.api.storage.FlatFileStorageSaveAdapter;
import com.pixelmonmod.pixelmon.api.storage.PCBox;
import com.pixelmonmod.pixelmon.api.storage.PCStorage;
import com.pixelmonmod.pixelmon.api.storage.PlayerPartyStorage;
import com.pixelmonmod.pixelmon.api.storage.PokemonStorage;
import com.pixelmonmod.pixelmon.api.storage.StorageProxy;
import com.pixelmonmod.pixelmon.api.storage.StorageSaveAdapter;
import com.pixelmonmod.pixelmon.storage.adapters.NBTStorageSaveAdapter;
import com.pixelmonmod.pixelmon.storage.schedulers.PixelmonStorageAsyncScheduler;
import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import io.github.whosthatdeveloper.pebblepost.platform.Store;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.GameProfileCache;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

/**
 * One player's Pixelmon party and PC.
 * <p>
 * Both come from Pixelmon's storage manager, online or offline, so there is only ever one live copy of a player's
 * storage: an offline player's is loaded from disk into Pixelmon's cache, just as Pixelmon's own commands do.
 */
final class PixelmonStore implements Store {

    private static final Logger LOG = LoggerFactory.getLogger("pebblepost");

    /** How long to wait for Pixelmon to load a storage from disk before giving up. */
    private static final long LOAD_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(30);
    /** How long to wait for Pixelmon's async saver to finish a save already under way. */
    private static final long SAVE_LOCK_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(10);

    private final MinecraftServer server;
    private final UUID owner;
    private final PlayerPartyStorage party;
    private final PCStorage pc;

    private PixelmonStore(MinecraftServer server, UUID owner, PlayerPartyStorage party, PCStorage pc) {
        this.server = server;
        this.owner = owner;
        this.party = party;
        this.pc = pc;
    }

    /** The player's storage, waiting for Pixelmon to load it if it isn't yet. Null if it can't be loaded. */
    @Nullable
    static PixelmonStore load(MinecraftServer server, UUID owner) {
        PlayerPartyStorage party = await(server, StorageProxy.getStorageManager().getParty(owner), "party", owner);
        PCStorage pc = await(server, StorageProxy.getStorageManager().getPCForPlayer(owner), "PC", owner);
        if (party == null || pc == null) {
            return null;
        }
        if (pc.getPlayerUUID() == null) {
            // Pixelmon only links a PC to its player at login. Its boxes take the player's name for new arrivals'
            // original trainer, and this store relies on the link to know whose PC it is.
            pc.setPlayerUUID(owner);
        }
        if (pc.getPlayerName() == null) {
            String name = playerName(server, owner, party);
            if (name != null) {
                pc.setPlayerName(name);
            }
        }
        return new PixelmonStore(server, owner, party, pc);
    }

    /**
     * Waits for a storage future on the server thread without deadlocking. With Pixelmon's standard scheduler the
     * load runs as a server task, which is queued (not run inline) while the server is already running a task such
     * as a command, so a plain {@code join()} would wait forever; {@code managedBlock} runs queued tasks meanwhile.
     */
    @Nullable
    private static <T> T await(MinecraftServer server, CompletableFuture<T> future, String what, UUID owner) {
        try {
            if (!future.isDone() && server.isSameThread()) {
                long deadline = System.nanoTime() + LOAD_TIMEOUT_NANOS;
                server.managedBlock(() -> future.isDone() || System.nanoTime() - deadline > 0);
                if (!future.isDone()) {
                    LOG.error("Timed out loading the Pixelmon {} of {}", what, owner);
                    return null;
                }
            }
            return future.get(LOAD_TIMEOUT_NANOS, TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            LOG.error("Couldn't load the Pixelmon {} of {}", what, owner, e);
            return null;
        }
    }

    @Nullable
    private static String playerName(MinecraftServer server, UUID owner, @Nullable PlayerPartyStorage party) {
        ServerPlayer online = server.getPlayerList().getPlayer(owner);
        if (online != null) {
            return online.getGameProfile().getName();
        }
        if (party != null && party.getPlayerName() != null && !party.getPlayerName().isEmpty()) {
            return party.getPlayerName();
        }
        GameProfileCache cache = server.getProfileCache();
        if (cache != null) {
            Optional<GameProfile> profile = cache.get(owner);
            if (profile.isPresent()) {
                return profile.get().getName();
            }
        }
        return null;
    }

    @Override
    public UUID owner() {
        return owner;
    }

    /** The real party, also while a temporary battle party stands in for it. */
    private Pokemon[] originals() {
        return party.getOriginalParty();
    }

    @Override
    public List<@Nullable Mon> party() {
        Pokemon[] originals = originals();
        List<@Nullable Mon> out = new ArrayList<>(PARTY_SIZE);
        for (int slot = 0; slot < PARTY_SIZE; slot++) {
            out.add(slot < originals.length ? PixelmonMon.wrap(originals[slot]) : null);
        }
        return out;
    }

    @Override
    public int pcBoxes() {
        return pc.getBoxCount();
    }

    @Override
    public List<@Nullable Mon> pcBox(int box) {
        List<@Nullable Mon> out = new ArrayList<>(BOX_SIZE);
        PCBox pcBox = box >= 0 && box < pc.getBoxCount() ? pc.getBox(box) : null;
        for (int slot = 0; slot < BOX_SIZE; slot++) {
            out.add(pcBox == null ? null : PixelmonMon.wrap(pcBox.get(slot)));
        }
        return out;
    }

    /** Where this exact Pokémon object is stored, checked slot by slot; null if it isn't in this store. */
    @Nullable
    private Place locate(Pokemon pokemon) {
        Pokemon[] originals = originals();
        for (int slot = 0; slot < originals.length && slot < PARTY_SIZE; slot++) {
            if (originals[slot] == pokemon && pokemon.getStorage() == party) {
                return new Place(Place.PARTY, slot);
            }
        }
        for (int box = 0; box < pc.getBoxCount(); box++) {
            PCBox pcBox = pc.getBox(box);
            for (int slot = 0; slot < BOX_SIZE; slot++) {
                if (pcBox.get(slot) == pokemon && pokemon.getStorage() == pcBox) {
                    return new Place(box, slot);
                }
            }
        }
        return null;
    }

    @Override
    @Nullable
    public Mon find(UUID uuid) {
        // A Pokémon that has left the party or PC can still point at it, so match the slots themselves.
        Pokemon[] originals = originals();
        for (int slot = 0; slot < originals.length && slot < PARTY_SIZE; slot++) {
            Pokemon pokemon = originals[slot];
            if (pokemon != null && uuid.equals(pokemon.getUUID()) && pokemon.getStorage() == party) {
                return new PixelmonMon(pokemon);
            }
        }
        for (int box = 0; box < pc.getBoxCount(); box++) {
            PCBox pcBox = pc.getBox(box);
            for (int slot = 0; slot < BOX_SIZE; slot++) {
                Pokemon pokemon = pcBox.get(slot);
                if (pokemon != null && uuid.equals(pokemon.getUUID()) && pokemon.getStorage() == pcBox) {
                    return new PixelmonMon(pokemon);
                }
            }
        }
        return null;
    }

    @Override
    public boolean remove(Mon mon) {
        if (!(mon instanceof PixelmonMon pixelmonMon)) {
            return false;
        }
        Pokemon pokemon = pixelmonMon.pokemon();
        Place place = locate(pokemon);
        if (place == null || place.isParty() && party.inTemporaryMode()) {
            // Not here, or in a party that a battle has swapped out and will put back as it was.
            return false;
        }
        pokemon.clearOwnerShoulder();
        pokemon.retrieve("pebblepost");
        if (place.isParty()) {
            party.set(place.slot(), null);
        } else {
            pc.set(place.box(), place.slot(), null);
        }
        return locate(pokemon) == null && find(pokemon.getUUID()) == null;
    }

    private boolean partyUsable() {
        return !party.inTemporaryMode();
    }

    private boolean isFree(Place place) {
        if (place.slot() < 0) {
            return false;
        }
        if (place.isParty()) {
            Pokemon[] originals = originals();
            return partyUsable() && place.slot() < PARTY_SIZE && place.slot() < originals.length
                    && originals[place.slot()] == null;
        }
        return place.box() >= 0 && place.box() < pc.getBoxCount() && place.slot() < BOX_SIZE
                && pc.getBox(place.box()).get(place.slot()) == null;
    }

    @Override
    public int freeSlots() {
        int free = 0;
        if (partyUsable()) {
            for (Pokemon pokemon : originals()) {
                if (pokemon == null) {
                    free++;
                }
            }
        }
        for (int box = 0; box < pc.getBoxCount(); box++) {
            PCBox pcBox = pc.getBox(box);
            for (int slot = 0; slot < BOX_SIZE; slot++) {
                if (pcBox.get(slot) == null) {
                    free++;
                }
            }
        }
        return free;
    }

    @Nullable
    private Place firstFree() {
        if (partyUsable()) {
            for (int slot = 0; slot < PARTY_SIZE; slot++) {
                Place place = new Place(Place.PARTY, slot);
                if (isFree(place)) {
                    return place;
                }
            }
        }
        for (int box = 0; box < pc.getBoxCount(); box++) {
            PCBox pcBox = pc.getBox(box);
            for (int slot = 0; slot < BOX_SIZE; slot++) {
                if (pcBox.get(slot) == null) {
                    return new Place(box, slot);
                }
            }
        }
        return null;
    }

    @Override
    @Nullable
    public Place add(Mon mon, @Nullable Place preferred) {
        if (!(mon instanceof PixelmonMon pixelmonMon)) {
            throw new IllegalArgumentException("Not a Pixelmon Pokémon: " + mon);
        }
        Pokemon pokemon = pixelmonMon.pokemon();
        Place place = preferred != null && isFree(preferred) ? preferred : firstFree();
        if (place == null) {
            return null;
        }
        String ot = pokemon.getOriginalTrainer();
        if ((ot == null || ot.isEmpty()) && pokemon.getOriginalTrainerUUID() == null) {
            // Set here rather than left to the storage: a PC box would give it the box's own UUID.
            String name = playerName(server, owner, party);
            pokemon.setOriginalTrainer(owner, name == null ? "" : name);
        }
        if (place.isParty()) {
            party.set(place.slot(), pokemon);
        } else {
            pc.set(place.box(), place.slot(), pokemon);
        }
        return place;
    }

    // Saving

    @Override
    public void save() {
        write(party);
        write(pc);
    }

    /**
     * Writes one storage to disk now, on this thread. Pixelmon's own {@code save} for its default file format logs
     * and swallows write errors, so that format is written here (the same bytes, to the same file, through a temp
     * file and an atomic rename) so a failure reaches the caller. Any other save adapter (a database) is called
     * directly. Pixelmon's "changed" flag is left alone, so its own next save writes the same state again.
     */
    private void write(PokemonStorage storage) {
        StorageSaveAdapter adapter = StorageProxy.getSaveAdapter();
        AtomicBoolean lock = asyncSaveLock();
        boolean held = lock != null && acquire(lock);
        try {
            if (adapter.getClass() == NBTStorageSaveAdapter.class) {
                CompoundTag nbt = storage.writeToNBT(new CompoundTag(), server.registryAccess());
                writeFile(nbt, ((FlatFileStorageSaveAdapter) adapter).getFile(storage).toPath());
            } else {
                adapter.save(storage, server.registryAccess());
            }
        } finally {
            if (held) {
                lock.set(false);
            }
        }
    }

    private static void writeFile(CompoundTag nbt, Path file) {
        Path temp = file.resolveSibling(file.getFileName() + ".pebblepost");
        try {
            Files.createDirectories(file.getParent());
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING);
                 DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Channels.newOutputStream(channel)))) {
                NbtIo.write(nbt, out);
                out.flush();
                channel.force(true);
            }
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't write Pixelmon storage " + file.getFileName(), e);
        }
    }

    // Pixelmon's async scheduler saves on its own thread while holding a flag. Holding the same flag while writing
    // here keeps it from writing an older copy of the same file at the same moment.

    private static volatile boolean lockLookedUp;
    @Nullable
    private static Field savingField;

    @Nullable
    private static AtomicBoolean asyncSaveLock() {
        if (!(StorageProxy.getSaveScheduler() instanceof PixelmonStorageAsyncScheduler scheduler)) {
            return null;
        }
        if (!lockLookedUp) {
            try {
                Field field = PixelmonStorageAsyncScheduler.class.getDeclaredField("saving");
                field.setAccessible(true);
                savingField = field;
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOG.warn("Can't reach Pixelmon's async save lock; saving without it", e);
            }
            lockLookedUp = true;
        }
        Field field = savingField;
        if (field == null) {
            return null;
        }
        try {
            return field.get(scheduler) instanceof AtomicBoolean flag ? flag : null;
        } catch (IllegalAccessException e) {
            return null;
        }
    }

    private static boolean acquire(AtomicBoolean lock) {
        long deadline = System.nanoTime() + SAVE_LOCK_TIMEOUT_NANOS;
        while (!lock.compareAndSet(false, true)) {
            if (System.nanoTime() - deadline > 0) {
                LOG.warn("Pixelmon's async saver held its save lock for over {} s; writing anyway",
                        TimeUnit.NANOSECONDS.toSeconds(SAVE_LOCK_TIMEOUT_NANOS));
                return false;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
        return true;
    }
}
