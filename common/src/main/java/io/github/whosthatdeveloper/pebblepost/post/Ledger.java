package io.github.whosthatdeveloper.pebblepost.post;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.whosthatdeveloper.pebblepost.PebblePost;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The claim ledger: an append-only file of JSON lines, one per event, that says which parcels have been claimed.
 * A parcel id that is in it can't be claimed again, here or on any server that shares the file.
 * <p>
 * Every check-and-record happens under an exclusive file lock, after reading whatever other servers appended since
 * the last look, so two servers sharing one ledger can't both claim the same parcel. The line is forced to disk before
 * the Pokémon is handed over: after a crash the parcel stays claimed (and can be released by an admin who has
 * checked), rather than being claimable twice.
 * <p>
 * Lines: {@code claim} (recorded before handing over), {@code done} (after the player's storage was saved) and
 * {@code release} (an admin made a stuck claim claimable again).
 * <p>
 * A claim line can also carry a {@code once} key: a second parcel with the same key can't be claimed while the first
 * stands. Migrations use it (one per source server and player), because exporting twice writes two parcels with
 * different ids for the same Pokémon.
 */
public final class Ledger {

    public enum State {
        /** Recorded, but the server stopped before it said the Pokémon were stored. An admin should look. */
        PENDING,
        DONE,
        RELEASED
    }

    public record Claim(String id, State state, String player, String playerName, String server, long at, String keyFingerprint) {
    }

    private final Path file;
    private final Map<String, Claim> claims = new LinkedHashMap<>();
    /** The parcel id that took each {@code once} key; the latest one wins. */
    private final Map<String, String> once = new LinkedHashMap<>();
    private long readTo;

    public Ledger(Path file) throws IOException {
        this.file = file;
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (FileChannel channel = open(); FileLock ignored = channel.lock()) {
            catchUp(channel);
        }
    }

    public Path file() {
        return file;
    }

    private FileChannel open() throws IOException {
        return FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
    }

    /** Reads the lines appended since the last look. A half-written last line (from a crash) is left for later. */
    private void catchUp(FileChannel channel) throws IOException {
        long size = channel.size();
        if (size <= readTo) {
            return;
        }
        ByteBuffer buffer = ByteBuffer.allocate((int) Math.min(Integer.MAX_VALUE - 8, size - readTo));
        channel.read(buffer, readTo);
        byte[] bytes = buffer.array();
        int end = buffer.position();
        int lineStart = 0;
        for (int i = 0; i < end; i++) {
            if (bytes[i] == '\n') {
                apply(new String(bytes, lineStart, i - lineStart, StandardCharsets.UTF_8));
                lineStart = i + 1;
            }
        }
        readTo += lineStart;
    }

    private void apply(String line) {
        if (line.isBlank()) {
            return;
        }
        try {
            JsonObject json = JsonParser.parseString(line).getAsJsonObject();
            String type = json.get("t").getAsString();
            String id = json.get("id").getAsString();
            switch (type) {
                case "claim" -> {
                    claims.put(id, new Claim(id, State.PENDING, str(json, "player"), str(json, "name"), str(json, "server"),
                            json.has("at") ? json.get("at").getAsLong() : 0, str(json, "key")));
                    if (!str(json, "once").isEmpty()) {
                        once.put(str(json, "once"), id);
                    }
                }
                case "done" -> {
                    Claim claim = claims.get(id);
                    if (claim != null) {
                        claims.put(id, new Claim(id, State.DONE, claim.player(), claim.playerName(), claim.server(), claim.at(), claim.keyFingerprint()));
                    }
                }
                case "release" -> {
                    Claim claim = claims.get(id);
                    if (claim != null) {
                        claims.put(id, new Claim(id, State.RELEASED, claim.player(), claim.playerName(), claim.server(), claim.at(), claim.keyFingerprint()));
                    }
                }
                default -> PebblePost.LOGGER.warn("Unknown ledger line type {} in {}", type, file);
            }
        } catch (RuntimeException e) {
            // A line that isn't valid is kept in the file but can't mark anything claimed. Say so loudly.
            PebblePost.LOGGER.error("Unreadable line in the claim ledger {}: {}", file, line);
        }
    }

    private static String str(JsonObject json, String key) {
        return json.has(key) && !json.get(key).isJsonNull() ? json.get(key).getAsString() : "";
    }

    /**
     * Records the claim if the parcel has not been claimed, and no other claim holds its {@code once} key; returns the
     * earlier claim (and records nothing) if one does. Throws if the ledger can't be written, in which case nothing
     * may be handed over.
     */
    @Nullable
    public synchronized Claim claim(String id, @Nullable String onceKey, String player, String playerName, String server, String keyFingerprint,
                                    String payloadSha256) throws IOException {
        try (FileChannel channel = open(); FileLock ignored = channel.lock()) {
            catchUp(channel);
            Claim earlier = standingNow(id, onceKey);
            if (earlier != null) {
                return earlier;
            }
            long now = System.currentTimeMillis();
            JsonObject json = new JsonObject();
            json.addProperty("t", "claim");
            json.addProperty("id", id);
            if (onceKey != null) {
                json.addProperty("once", onceKey);
            }
            json.addProperty("player", player);
            json.addProperty("name", playerName);
            json.addProperty("server", server);
            json.addProperty("key", keyFingerprint);
            json.addProperty("sha256", payloadSha256);
            json.addProperty("at", now);
            append(channel, json);
            return null;
        }
    }

    public synchronized void done(String id) throws IOException {
        mark("done", id, null);
    }

    public synchronized void release(String id, String by) throws IOException {
        mark("release", id, by);
    }

    private void mark(String type, String id, @Nullable String by) throws IOException {
        try (FileChannel channel = open(); FileLock ignored = channel.lock()) {
            catchUp(channel);
            JsonObject json = new JsonObject();
            json.addProperty("t", type);
            json.addProperty("id", id);
            if (by != null) {
                json.addProperty("by", by);
            }
            json.addProperty("at", System.currentTimeMillis());
            append(channel, json);
        }
    }

    private void append(FileChannel channel, JsonObject json) throws IOException {
        byte[] bytes = (Envelope.GSON.toJson(json) + "\n").getBytes(StandardCharsets.UTF_8);
        long at = channel.size();
        channel.write(ByteBuffer.wrap(bytes), at);
        channel.force(true);
        // Read our own line back through the same path as everyone else's.
        catchUp(channel);
    }

    /** The claim that stops this parcel being claimed now, freshly read: its own, or another holding its once key. */
    @Nullable
    public synchronized Claim standing(String id, @Nullable String onceKey) throws IOException {
        try (FileChannel channel = open(); FileLock ignored = channel.lock()) {
            catchUp(channel);
        }
        return standingNow(id, onceKey);
    }

    /** As {@link #standing}, from what has been read already (the caller holds the lock). */
    @Nullable
    private Claim standingNow(String id, @Nullable String onceKey) {
        Claim own = claims.get(id);
        if (own != null && own.state() != State.RELEASED) {
            return own;
        }
        if (onceKey != null && once.containsKey(onceKey)) {
            Claim other = claims.get(once.get(onceKey));
            if (other != null && other.state() != State.RELEASED) {
                return other;
            }
        }
        return null;
    }

    /** The claim for a parcel id, freshly read. */
    @Nullable
    public synchronized Claim get(String id) throws IOException {
        try (FileChannel channel = open(); FileLock ignored = channel.lock()) {
            catchUp(channel);
        }
        return claims.get(id);
    }

    /** Claims recorded but never finished: a server stopped between the two. */
    public synchronized List<Claim> pending() {
        List<Claim> out = new ArrayList<>();
        for (Claim claim : claims.values()) {
            if (claim.state() == State.PENDING) {
                out.add(claim);
            }
        }
        return out;
    }

    public synchronized int size() {
        return claims.size();
    }
}
