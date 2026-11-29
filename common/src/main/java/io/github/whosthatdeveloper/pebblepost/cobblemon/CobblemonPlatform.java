package io.github.whosthatdeveloper.pebblepost.cobblemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import io.github.whosthatdeveloper.pebblepost.PebblePost;
import io.github.whosthatdeveloper.pebblepost.format.MonData;
import io.github.whosthatdeveloper.pebblepost.format.Report;
import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import io.github.whosthatdeveloper.pebblepost.platform.Platform;
import io.github.whosthatdeveloper.pebblepost.platform.Refusal;
import io.github.whosthatdeveloper.pebblepost.platform.Store;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Cobblemon 1.8. Loaded by name only when Cobblemon is installed. */
public final class CobblemonPlatform implements Platform {

    static final String ID = "cobblemon";

    @Nullable
    private String version;

    public CobblemonPlatform() {
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String name() {
        return "Cobblemon";
    }

    @Override
    public String version() {
        if (version == null) {
            version = findVersion();
        }
        return version;
    }

    /**
     * Cobblemon's own VERSION constant, read by reflection so the compiler doesn't copy in the version this was built
     * against; else the jar's metadata; else "1.8".
     */
    private static String findVersion() {
        for (String holder : new String[]{"com.cobblemon.mod.common.CobblemonBuildDetails", "com.cobblemon.mod.common.Cobblemon"}) {
            try {
                Object value = Class.forName(holder).getField("VERSION").get(null);
                if (value instanceof String text && !text.isBlank() && !text.contains("{{")) {
                    return text;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // Try the next place.
            }
        }
        String implementation = Cobblemon.class.getPackage() == null ? null : Cobblemon.class.getPackage().getImplementationVersion();
        if (implementation != null && !implementation.isBlank()) {
            return implementation;
        }
        String fromMetadata = metadataVersion();
        return fromMetadata != null ? fromMetadata : "1.8";
    }

    /** Reads the version from the metadata files of the jar Cobblemon's own class came from. */
    @Nullable
    private static String metadataVersion() {
        URL self = Cobblemon.class.getResource("Cobblemon.class");
        String suffix = "com/cobblemon/mod/common/Cobblemon.class";
        if (self == null || !self.toString().endsWith(suffix)) {
            return null;
        }
        String root = self.toString().substring(0, self.toString().length() - suffix.length());
        try (InputStream in = URI.create(root + "META-INF/MANIFEST.MF").toURL().openStream()) {
            String value = new Manifest(in).getMainAttributes().getValue("Implementation-Version");
            if (value != null && !value.isBlank()) {
                return value;
            }
        } catch (IOException | RuntimeException ignored) {
            // Try the next file.
        }
        Pattern version = Pattern.compile("(?m)^\\s*\"?version\"?\\s*[=:]\\s*\"([^\"$]+)\"");
        for (String file : new String[]{"META-INF/neoforge.mods.toml", "fabric.mod.json"}) {
            try (InputStream in = URI.create(root + file).toURL().openStream()) {
                Matcher matcher = version.matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                if (matcher.find()) {
                    return matcher.group(1);
                }
            } catch (IOException | RuntimeException ignored) {
                // Try the next file.
            }
        }
        return null;
    }

    @Override
    public Store store(ServerPlayer player) {
        return new CobblemonStore(player.getUUID(), player.registryAccess());
    }

    @Override
    @Nullable
    public Store store(MinecraftServer server, UUID player) {
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) {
            return store(online);
        }
        CobblemonStore store = new CobblemonStore(player, server.registryAccess());
        try {
            // Loads both from disk into Cobblemon's cache (or makes empty ones), as it would when they join.
            store.partyStore();
            store.pcStore();
            return store;
        } catch (RuntimeException e) {
            PebblePost.LOGGER.warn("Could not load the Cobblemon party and PC of {}", player, e);
            return null;
        }
    }

    @Override
    public java.util.List<UUID> storedOwners(MinecraftServer server) {
        // Cobblemon's default file storage: world/pokemon/playerpartystore/<2 chars>/<uuid>.dat, and pcstore alike.
        java.nio.file.Path root = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("pokemon");
        java.util.LinkedHashSet<UUID> out = new java.util.LinkedHashSet<>(Platform.ownersIn(root.resolve("playerpartystore"), ".dat"));
        out.addAll(Platform.ownersIn(root.resolve("pcstore"), ".dat"));
        return new java.util.ArrayList<>(out);
    }

    @Override
    public boolean partyLocked(ServerPlayer player) {
        // Cobblemon battles use the party itself, not a temporary one; the core checks inBattle separately.
        return false;
    }

    @Override
    public boolean inBattle(ServerPlayer player) {
        return BattleRegistry.getBattleByParticipatingPlayer(player) != null;
    }

    @Override
    public MonData export(Mon mon, Report report) {
        CobblemonMon cobblemon = (CobblemonMon) mon;
        return CobblemonExport.export(cobblemon.pokemon(), cobblemon.registries(), version(), report);
    }

    @Override
    public Mon build(MonData data, MinecraftServer server, Report report) throws Refusal {
        return new CobblemonMon(CobblemonBuild.build(data, server.registryAccess(), report), server.registryAccess());
    }
}
