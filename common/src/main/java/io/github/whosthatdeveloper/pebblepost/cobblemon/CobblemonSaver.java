package io.github.whosthatdeveloper.pebblepost.cobblemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.storage.PokemonStore;
import com.cobblemon.mod.common.api.storage.PokemonStoreManager;
import com.cobblemon.mod.common.api.storage.adapter.flatfile.FileStoreAdapter;
import com.cobblemon.mod.common.api.storage.factory.FileBackedPokemonStoreFactory;
import net.minecraft.core.RegistryAccess;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Writes a party or PC to disk (or to MongoDB) right now. Cobblemon only saves stores on a timer, from a background
 * thread, through {@link FileBackedPokemonStoreFactory}, and has no public way to save one store and wait. So this
 * finds the factory that holds the store, waits for any save it has already queued (so an older copy can't land on
 * top of ours afterwards), and then writes the store through the factory's own adapter on this thread.
 * <p>
 * The factory list, adapter and executor are private in Cobblemon 1.8, so they are read by reflection.
 */
final class CobblemonSaver {

    private static final long WAIT_SECONDS = 30;

    private CobblemonSaver() {
    }

    static void saveNow(PokemonStore<?> store, RegistryAccess registries) {
        FileBackedPokemonStoreFactory<?> factory = factoryOf(store);
        if (factory == null) {
            throw new IllegalStateException("No Cobblemon store factory holds " + store.getClass().getSimpleName() + " " + store.getUuid());
        }
        drain(factory);
        FileStoreAdapter<?> adapter = adapterOf(factory);
        if (adapter != null) {
            write(adapter, store, registries);
            return;
        }
        // No adapter: queue Cobblemon's own save and wait for it.
        factory.save(store, registries);
        drain(factory);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void write(FileStoreAdapter adapter, PokemonStore store, RegistryAccess registries) {
        Object serialized = adapter.serialize(store, registries);
        adapter.save(store.getClass(), store.getUuid(), serialized);
    }

    /** Waits until everything the factory has queued to save is written. */
    private static void drain(FileBackedPokemonStoreFactory<?> factory) {
        ExecutorService executor = executorOf(factory);
        if (executor == null || executor.isShutdown()) {
            return;
        }
        try {
            executor.submit(() -> {
            }).get(WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted waiting for Cobblemon's save queue", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Cobblemon's save queue did not finish", e);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Shut down between the check and the submit: nothing more will be written by it.
        }
    }

    @Nullable
    private static FileBackedPokemonStoreFactory<?> factoryOf(PokemonStore<?> store) {
        Object list = field(PokemonStoreManager.class, "factories", Cobblemon.INSTANCE.getStorage());
        if (!(list instanceof Iterable<?> factories)) {
            return null;
        }
        for (Object factory : factories) {
            if (factory instanceof FileBackedPokemonStoreFactory<?> fileBacked && fileBacked.isCached(store)) {
                return fileBacked;
            }
        }
        return null;
    }

    @Nullable
    private static FileStoreAdapter<?> adapterOf(FileBackedPokemonStoreFactory<?> factory) {
        Object adapter = getter(factory, "getAdapter");
        if (adapter == null) {
            adapter = field(FileBackedPokemonStoreFactory.class, "adapter", factory);
        }
        return adapter instanceof FileStoreAdapter<?> fileAdapter ? fileAdapter : null;
    }

    @Nullable
    private static ExecutorService executorOf(FileBackedPokemonStoreFactory<?> factory) {
        Object executor = getter(factory, "getSaveExecutor");
        if (executor == null) {
            executor = field(FileBackedPokemonStoreFactory.class, "saveExecutor", factory);
        }
        return executor instanceof ExecutorService service ? service : null;
    }

    @Nullable
    private static Object getter(Object target, String name) {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Method method = type.getDeclaredMethod(name);
                method.setAccessible(true);
                return method.invoke(target);
            } catch (NoSuchMethodException e) {
                // Try the superclass.
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    @Nullable
    private static Object field(Class<?> owner, String name, Object target) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
