package io.github.whosthatdeveloper.pebblepost.platform;

import io.github.whosthatdeveloper.pebblepost.format.MonData;
import io.github.whosthatdeveloper.pebblepost.format.Report;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * A Pokémon mod: Pixelmon or Cobblemon. Only one is active, picked at start-up from what is installed. Everything is
 * called on the server thread.
 * <p>
 * A backend only converts and stores. Every rule (who may send what, signatures, the claim ledger, blacklists) is in
 * the core, so it is the same on both mods.
 */
public interface Platform {

    /** {@code pixelmon} or {@code cobblemon}: the value of {@link MonData.Native#platform}. */
    String id();

    /** For people: {@code Pixelmon}. */
    String name();

    /** The installed mod's version. */
    String version();

    /** The online player's live storage. */
    Store store(ServerPlayer player);

    /**
     * Any player's storage by UUID: the live one if they are online, else loaded from disk (empty if they have none).
     * Null only if it can't be loaded at all. Call {@link Store#save()} after changing an offline one.
     */
    @Nullable
    Store store(MinecraftServer server, UUID player);

    /** True while the player's party can't be changed, such as Pixelmon's temporary battle parties. */
    boolean partyLocked(ServerPlayer player);

    boolean inBattle(ServerPlayer player);

    /**
     * Describes the Pokémon in the neutral format, including {@link MonData#nativeData}. Never changes it. Anything
     * the format has no field for goes in {@link MonData#unmapped} and the report.
     */
    MonData export(Mon mon, Report report);

    /**
     * Makes a new Pokémon from the neutral format, with a new UUID, in no storage and with no owner yet. If the data
     * came from this same mod ({@code nativeData.platform == id()}), it is restored from the native data, so nothing is
     * lost. Otherwise every field is mapped, and every one that can't be kept exactly gets a line in the report.
     * Values out of range are clamped, with a line. The Pokémon is healed.
     *
     * @throws Refusal if it can't exist on this mod at all: an unknown species, or an egg on a mod without eggs.
     */
    Mon build(MonData data, MinecraftServer server, Report report) throws Refusal;

    /**
     * Everyone this Pokémon mod keeps storage for, read from its save files, so a migration finds players whose vanilla
     * player file is gone. May include players the server has never seen join.
     */
    default List<UUID> storedOwners(MinecraftServer server) {
        return List.of();
    }

    /** The UUIDs named by files {@code <uuid><suffix>} under a folder, at any depth; empty if the folder is missing. */
    static List<UUID> ownersIn(Path folder, String suffix) {
        List<UUID> out = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return out;
        }
        try (Stream<Path> files = Files.walk(folder, 3)) {
            files.forEach(file -> {
                String name = file.getFileName().toString();
                if (name.endsWith(suffix) && name.length() == 36 + suffix.length()) {
                    try {
                        out.add(UUID.fromString(name.substring(0, 36)));
                    } catch (IllegalArgumentException ignored) {
                        // Not a player's file.
                    }
                }
            });
        } catch (IOException ignored) {
            // A folder that can't be read lists no one; the vanilla player files are still used.
        }
        return out;
    }
}
