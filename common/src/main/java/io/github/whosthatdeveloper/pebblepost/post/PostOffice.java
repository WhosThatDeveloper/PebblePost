package io.github.whosthatdeveloper.pebblepost.post;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import io.github.whosthatdeveloper.pebblepost.Lang;
import io.github.whosthatdeveloper.pebblepost.PebblePost;
import io.github.whosthatdeveloper.pebblepost.config.PostConfig;
import io.github.whosthatdeveloper.pebblepost.format.MonData;
import io.github.whosthatdeveloper.pebblepost.format.Report;
import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import io.github.whosthatdeveloper.pebblepost.platform.Options;
import io.github.whosthatdeveloper.pebblepost.platform.Platform;
import io.github.whosthatdeveloper.pebblepost.platform.Platforms;
import io.github.whosthatdeveloper.pebblepost.platform.Refusal;
import io.github.whosthatdeveloper.pebblepost.platform.Store;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.security.GeneralSecurityException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Sending and claiming parcels: every rule about who may move which Pokémon, and the order things happen in so that
 * nothing is ever duplicated. One per running server. Everything runs on the server thread.
 * <p>
 * Sending: the parcel is written to a temporary file, then the Pokémon is removed and the player's storage saved,
 * and only then is the file renamed to a parcel. A crash part-way leaves either the Pokémon or the parcel, never both:
 * at start-up a leftover temporary file becomes a parcel only if the Pokémon is gone.
 * <p>
 * Claiming: every check runs first (imports on, signature, trusted key, recipient, expiry, blacklist, room), then the
 * claim is forced into the ledger, then the Pokémon are stored and saved, then the ledger records it done and the
 * file moves to {@code claimed/}. The ledger, not the file, is what stops a second claim.
 */
public final class PostOffice {

    public static final String SUFFIX = ".pebble.json";
    private static final String TEMP_SUFFIX = ".pebble.tmp";
    private static final int MAX_ENTRIES = 20000;
    private static final int MAX_LETTERS = 5000;

    @Nullable
    private static PostOffice instance;

    private final MinecraftServer server;
    private final Path serverDir;
    private final Path dataDir;
    private final Keys keys;
    private Ledger ledger;
    private final Map<Path, Cached> cache = new HashMap<>();
    /** Players to look for migration parcels for, with the tick to do it on (after their storage has loaded). */
    private final Map<UUID, Integer> arrivals = new HashMap<>();

    private record Cached(FileTime modified, long size, Letter letter) {
    }

    /** One file in the inbox: opened, or what is wrong with it. */
    public record Letter(Path file, @Nullable Envelope.Opened opened, @Nullable Refusal problem) {

        public Parcel parcel() {
            return opened == null ? null : opened.parcel();
        }
    }

    /** One Pokémon of a parcel, built for this server but not stored: what it would be, or why it can't come in. */
    public record Arrival(Parcel.Entry entry, @Nullable Mon mon, Report report, @Nullable Refusal refusal) {
    }

    public record Claimed(Letter letter, List<Arrival> stored, List<Arrival> refused, List<Store.Place> places) {
    }

    private PostOffice(MinecraftServer server) throws IOException, GeneralSecurityException {
        this.server = server;
        this.serverDir = server.getServerDirectory().toAbsolutePath().normalize();
        this.dataDir = serverDir.resolve("pebblepost");
        Files.createDirectories(dataDir);
        this.keys = Keys.loadOrCreate(dataDir.resolve("keys"));
        this.ledger = new Ledger(resolve(PostConfig.ledger()));
        Files.createDirectories(outbox());
        Files.createDirectories(inbox());
    }

    // Lifecycle

    public static void start(MinecraftServer server) {
        Lang.load(server.getServerDirectory().resolve("config").resolve("pebblepost"));
        try {
            instance = new PostOffice(server);
        } catch (IOException | GeneralSecurityException e) {
            instance = null;
            PebblePost.LOGGER.error("Pebble Post could not start: sending and claiming are off until this is fixed", e);
            return;
        }
        PebblePost.LOGGER.info("Pebble Post: this server's key is {} (fingerprint {}). Imports are {}.", instance.keys.publicText(),
                instance.keys.fingerprint(), PostConfig.importsEnabled() ? "on" : "off");
        instance.recover();
        for (Ledger.Claim claim : instance.ledger.pending()) {
            PebblePost.LOGGER.warn("Pebble Post: parcel {} was being claimed by {} when a server stopped. Check that player's Pokémon, then"
                    + " use /pebblepost ledger release {} only if they did not get them.", claim.id(), claim.playerName(), claim.id());
        }
    }

    public static void stop() {
        instance = null;
    }

    @Nullable
    public static PostOffice get() {
        return instance;
    }

    public Keys keys() {
        return keys;
    }

    public Ledger ledger() {
        return ledger;
    }

    /** Re-reads the folders and the ledger path from the config. */
    public void reload() throws IOException {
        Path path = resolve(PostConfig.ledger());
        if (!path.equals(ledger.file())) {
            ledger = new Ledger(path);
        }
        Files.createDirectories(outbox());
        Files.createDirectories(inbox());
        cache.clear();
        Lang.load(serverDir.resolve("config").resolve("pebblepost"));
    }

    public Path resolve(String configured) {
        Path path = Path.of(configured);
        return (path.isAbsolute() ? path : serverDir.resolve(path)).normalize();
    }

    public Path outbox() {
        return resolve(PostConfig.outbox());
    }

    public Path inbox() {
        return resolve(PostConfig.inbox());
    }

    /** Shows a path relative to the server folder where it can, so no absolute paths end up in chat. */
    public String show(Path path) {
        Path normal = path.toAbsolutePath().normalize();
        return normal.startsWith(serverDir) ? serverDir.relativize(normal).toString().replace('\\', '/') : normal.getFileName().toString();
    }

    private static Platform platform() throws Refusal {
        Platform platform = Platforms.get();
        if (platform == null) {
            throw new Refusal("no_platform");
        }
        Options.useNativeData = PostConfig.useNative();
        Options.pixelPebblesPalettes = PostConfig.pixelPebbles();
        return platform;
    }

    // Sending

    /** Checks that the player may send this Pokémon right now; returns it, freshly looked up. */
    public Mon checkSend(ServerPlayer player, UUID uuid) throws Refusal {
        Platform platform = platform();
        if (!PostConfig.sendEnabled()) {
            throw new Refusal("sending_disabled");
        }
        if (platform.partyLocked(player) || platform.inBattle(player)) {
            throw new Refusal("in_battle");
        }
        Store store = platform.store(player);
        Mon mon = store.find(uuid);
        if (mon == null) {
            throw new Refusal("gone");
        }
        if (!PostConfig.sendPc() && !inParty(store, uuid)) {
            throw new Refusal("pc_disabled");
        }
        if (mon.owner() != null && !player.getUUID().equals(mon.owner())) {
            throw new Refusal("not_yours");
        }
        if (mon.isInBattle()) {
            throw new Refusal("in_battle");
        }
        if (mon.isInRanch()) {
            throw new Refusal("in_ranch");
        }
        if (mon.isEgg() && !PostConfig.sendEggs()) {
            throw new Refusal("eggs_disabled");
        }
        if (!mon.isTradeable() && !PostConfig.sendUntradeable()) {
            throw new Refusal("untradeable");
        }
        if (PostConfig.sendBlacklisted(mon)) {
            throw new Refusal("send_blacklisted", mon.name());
        }
        return mon;
    }

    private static boolean inParty(Store store, UUID uuid) {
        for (Mon mon : store.party()) {
            if (mon != null && mon.uuid().equals(uuid)) {
                return true;
            }
        }
        return false;
    }

    /** Sends one of the player's own Pokémon: it leaves their storage, and a signed parcel addressed to them is posted. */
    public Path send(ServerPlayer player, UUID uuid) throws Refusal {
        Platform platform = platform();
        Mon mon = checkSend(player, uuid);
        Store store = platform.store(player);

        Report report = new Report();
        MonData data = platform.export(mon, report);
        Parcel parcel = newParcel(Parcel.KIND_SEND, player.getUUID(), player.getGameProfile().getName(), platform);
        Parcel.Entry entry = new Parcel.Entry();
        entry.mon = data;
        parcel.entries.add(entry);
        report.lines().forEach(line -> parcel.notes.add(line.toString()));
        if (PostConfig.expiryDays() > 0) {
            parcel.expiresAt = parcel.issuedAt + PostConfig.expiryDays() * 86_400_000L;
        }
        String text = Envelope.seal(parcel, keys);

        Path folder = outbox();
        String base = fileName(player.getGameProfile().getName(), parcel.id);
        Path temp = folder.resolve(base + TEMP_SUFFIX);
        Path target = folder.resolve(base + SUFFIX);
        try {
            Files.createDirectories(folder);
            writeDurably(temp, text);
        } catch (IOException e) {
            PebblePost.LOGGER.error("Could not write a parcel to {}", folder, e);
            throw new Refusal("write_failed");
        }
        if (!store.remove(mon)) {
            deleteQuietly(temp);
            throw new Refusal("gone");
        }
        try {
            store.save();
        } catch (RuntimeException e) {
            // Not saved: put it back rather than risk a crash bringing it back while the parcel exists.
            PebblePost.LOGGER.error("Could not save {}'s storage after sending; the Pokémon was put back", player.getGameProfile().getName(), e);
            store.add(mon, null);
            deleteQuietly(temp);
            throw new Refusal("write_failed");
        }
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            // The Pokémon is gone and saved; the parcel is complete in the temp file. Start-up recovery finishes this.
            PebblePost.LOGGER.error("Could not rename {} to {}; it will be finished at the next start", temp, target, e);
        }
        log("sent.log", String.format(Locale.ROOT, "%s sent %s %s (%s) parcel %s -> %s", player.getGameProfile().getName(),
                player.getUUID(), data.species.id, data.originalUuid, parcel.id, show(target)));
        return target;
    }

    private Parcel newParcel(String kind, UUID recipient, String recipientName, Platform platform) {
        Parcel parcel = new Parcel();
        parcel.id = UUID.randomUUID().toString();
        parcel.kind = kind;
        parcel.issuedAt = System.currentTimeMillis();
        parcel.origin.server = PostConfig.serverName();
        parcel.origin.platform = platform.id();
        parcel.origin.platformVersion = platform.version();
        parcel.origin.minecraft = SharedConstants.getCurrentVersion().getName();
        parcel.origin.pebblePost = modVersion();
        parcel.recipient.uuid = recipient.toString();
        parcel.recipient.name = recipientName;
        return parcel;
    }

    private static String modVersion() {
        String version = PostOffice.class.getPackage().getImplementationVersion();
        return version == null ? "dev" : version;
    }

    private static String fileName(String player, String id) {
        return player.replaceAll("[^A-Za-z0-9_]", "_") + "-" + id.substring(0, 8);
    }

    private static void writeDurably(Path file, String text) throws IOException {
        Files.writeString(file, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
            channel.force(true);
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            PebblePost.LOGGER.error("Could not delete {}", file, e);
        }
    }

    /** Finishes sends a crash interrupted: a temp parcel becomes real only if its Pokémon really left. */
    private void recover() {
        Platform platform = Platforms.get();
        if (platform == null) {
            return;
        }
        try (Stream<Path> files = Files.list(outbox())) {
            for (Path temp : files.filter(f -> f.getFileName().toString().endsWith(TEMP_SUFFIX)).toList()) {
                recover(platform, temp);
            }
        } catch (IOException e) {
            PebblePost.LOGGER.error("Could not look for unfinished sends in {}", outbox(), e);
        }
    }

    private void recover(Platform platform, Path temp) {
        try {
            Envelope.Opened opened = Envelope.open(Files.readString(temp, StandardCharsets.UTF_8));
            Parcel parcel = opened.parcel();
            Store store = platform.store(server, UUID.fromString(parcel.recipient.uuid));
            boolean stillThere = false;
            for (Parcel.Entry entry : parcel.entries) {
                if (store != null && entry.mon.originalUuid != null && store.find(UUID.fromString(entry.mon.originalUuid)) != null) {
                    stillThere = true;
                }
            }
            if (store == null || stillThere) {
                Files.delete(temp);
                PebblePost.LOGGER.warn("Pebble Post: dropped unfinished parcel {}: the Pokémon is still with {}", parcel.id, parcel.recipient.name);
            } else {
                String name = temp.getFileName().toString();
                Path target = temp.resolveSibling(name.substring(0, name.length() - TEMP_SUFFIX.length()) + SUFFIX);
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
                PebblePost.LOGGER.warn("Pebble Post: finished unfinished parcel {} for {}", parcel.id, parcel.recipient.name);
            }
        } catch (Refusal | IOException | IllegalArgumentException e) {
            PebblePost.LOGGER.error("Pebble Post: could not recover {}; left as it is for an admin to look at", temp, e);
        }
    }

    // The inbox

    /** Every parcel file in the inbox folder and below, except claimed/. Unchanged files are not re-read. */
    public List<Letter> letters() {
        Path inbox = inbox();
        List<Letter> out = new ArrayList<>();
        if (!Files.isDirectory(inbox)) {
            return out;
        }
        Path claimed = inbox.resolve("claimed");
        List<Path> files;
        try (Stream<Path> walk = Files.walk(inbox, 4)) {
            files = walk.filter(f -> !f.startsWith(claimed) && f.getFileName().toString().endsWith(SUFFIX) && Files.isRegularFile(f))
                    .sorted().limit(MAX_LETTERS).toList();
        } catch (IOException e) {
            PebblePost.LOGGER.error("Could not read the inbox {}", inbox, e);
            return out;
        }
        Set<Path> seen = new LinkedHashSet<>(files);
        cache.keySet().retainAll(seen);
        for (Path file : files) {
            out.add(letter(file));
        }
        out.sort(Comparator.comparingLong((Letter l) -> l.parcel() == null ? 0 : l.parcel().issuedAt).reversed());
        return out;
    }

    private Letter letter(Path file) {
        try {
            FileTime modified = Files.getLastModifiedTime(file);
            long size = Files.size(file);
            Cached cached = cache.get(file);
            if (cached != null && cached.modified().equals(modified) && cached.size() == size) {
                return cached.letter();
            }
            Letter letter;
            if (size > PostConfig.maxParcelBytes()) {
                letter = new Letter(file, null, new Refusal("too_big"));
            } else {
                try {
                    Envelope.Opened opened = Envelope.open(Files.readString(file, StandardCharsets.UTF_8));
                    letter = new Letter(file, opened, null);
                } catch (Refusal refusal) {
                    letter = new Letter(file, null, refusal);
                }
            }
            cache.put(file, new Cached(modified, size, letter));
            return letter;
        } catch (IOException e) {
            return new Letter(file, null, new Refusal("malformed"));
        }
    }

    /** The parcels addressed to this player, whether or not they can be claimed. */
    public List<Letter> lettersFor(UUID player, String name) {
        List<Letter> out = new ArrayList<>();
        for (Letter letter : letters()) {
            if (letter.parcel() != null && isRecipient(letter.parcel(), player, name)) {
                out.add(letter);
            }
        }
        return out;
    }

    private static boolean isRecipient(Parcel parcel, UUID player, String name) {
        if (PostConfig.matchByName()) {
            return parcel.recipient.name != null && parcel.recipient.name.equalsIgnoreCase(name);
        }
        return player.toString().equalsIgnoreCase(parcel.recipient.uuid);
    }

    /** Finds an inbox file by a path relative to the inbox. Refuses anything outside it. */
    public Optional<Letter> find(String relative) {
        Path inbox = inbox();
        Path file = inbox.resolve(relative).normalize();
        if (!file.startsWith(inbox) || file.startsWith(inbox.resolve("claimed")) || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.of(letter(file));
    }

    /** The name of the trusted key that signed it, or null. */
    @Nullable
    public String trustedName(Envelope.Opened opened) {
        for (PostConfig.Trusted trusted : PostConfig.trusted()) {
            try {
                if (Keys.canonical(trusted.key()).equals(opened.key())) {
                    return trusted.name();
                }
            } catch (GeneralSecurityException e) {
                PebblePost.LOGGER.warn("Ignoring a trusted_keys entry that isn't a key: {}", trusted.name());
            }
        }
        return null;
    }

    /**
     * Every check on the parcel itself, cheapest first. Passing it means this player may claim it now, as far as the
     * parcel goes; {@link #prepare} then checks each Pokémon.
     */
    public Parcel check(Letter letter, UUID player, String name) throws Refusal {
        if (!PostConfig.importsEnabled()) {
            throw new Refusal("imports_disabled");
        }
        if (letter.problem() != null) {
            throw letter.problem();
        }
        Envelope.Opened opened = letter.opened();
        Parcel parcel = opened.parcel();
        if (trustedName(opened) == null) {
            throw new Refusal("untrusted_key", opened.keyFingerprint());
        }
        if (!isRecipient(parcel, player, name)) {
            throw new Refusal("not_recipient", parcel.recipient.name);
        }
        if (parcel.expiresAt > 0 && System.currentTimeMillis() > parcel.expiresAt) {
            throw new Refusal("expired");
        }
        if (parcel.entries.isEmpty() || parcel.entries.size() > MAX_ENTRIES) {
            throw new Refusal("malformed");
        }
        try {
            Ledger.Claim claim = ledger.standing(parcel.id, onceKey(opened, player));
            if (claim != null) {
                throw alreadyClaimed(parcel, claim);
            }
        } catch (IOException e) {
            PebblePost.LOGGER.error("Could not read the claim ledger", e);
            throw new Refusal("ledger_failed");
        }
        return parcel;
    }

    /** Builds each Pokémon as it would arrive here, and checks it against the import blacklist. Stores nothing. */
    public List<Arrival> prepare(Parcel parcel) throws Refusal {
        Platform platform = platform();
        List<Arrival> out = new ArrayList<>();
        for (Parcel.Entry entry : parcel.entries) {
            Report report = new Report();
            if (entry == null || entry.mon == null || entry.mon.species == null) {
                out.add(new Arrival(entry, null, report, new Refusal("malformed")));
                continue;
            }
            try {
                Mon mon = platform.build(entry.mon, server, report);
                if (PostConfig.importBlacklisted(mon)) {
                    out.add(new Arrival(entry, mon, report, new Refusal("blacklisted", mon.name())));
                } else {
                    out.add(new Arrival(entry, mon, report, null));
                }
            } catch (Refusal refusal) {
                out.add(new Arrival(entry, null, report, refusal));
            } catch (RuntimeException e) {
                PebblePost.LOGGER.error("Could not build {} from parcel {}", entry.mon.species.id, parcel.id, e);
                out.add(new Arrival(entry, null, report, new Refusal("build_failed", entry.mon.species.id)));
            }
        }
        return out;
    }

    /**
     * A migration moves a whole account, and the old server keeps its Pokémon, so a second migration parcel from the
     * same server for the same player (an export run twice) would duplicate them. Only one may be claimed.
     */
    @Nullable
    private static String onceKey(Envelope.Opened opened, UUID player) {
        return Parcel.KIND_MIGRATION.equals(opened.parcel().kind) ? "migration " + opened.keyFingerprint() + " " + player : null;
    }

    private static Refusal alreadyClaimed(Parcel parcel, Ledger.Claim claim) {
        return claim.id().equals(parcel.id)
                ? new Refusal("already_claimed", claim.playerName(), claim.server(), date(claim.at()))
                : new Refusal("migration_claimed", claim.playerName(), claim.server(), date(claim.at()));
    }

    /**
     * Claims a parcel for a player, online or not: every check, then the ledger, then their storage. Throws, and
     * changes nothing, if anything fails before the ledger is written.
     */
    public Claimed claim(Letter letter, UUID player, String name, @Nullable ServerPlayer online) throws Refusal {
        Platform platform = platform();
        Parcel parcel = check(letter, player, name);
        if (online != null && (platform.partyLocked(online) || platform.inBattle(online))) {
            throw new Refusal("in_battle");
        }
        List<Arrival> arrivals = prepare(parcel);
        List<Arrival> ok = new ArrayList<>();
        List<Arrival> refused = new ArrayList<>();
        for (Arrival arrival : arrivals) {
            (arrival.refusal() == null ? ok : refused).add(arrival);
        }
        boolean skip = Parcel.KIND_MIGRATION.equals(parcel.kind) && PostConfig.migrationSkipRefused();
        if (!refused.isEmpty() && (!skip || ok.isEmpty())) {
            throw refused.getFirst().refusal();
        }
        Store store = online != null ? platform.store(online) : platform.store(server, player);
        if (store == null) {
            throw new Refusal("no_storage");
        }
        if (store.freeSlots() < ok.size()) {
            throw new Refusal("no_room", ok.size(), store.freeSlots());
        }

        Envelope.Opened opened = letter.opened();
        try {
            Ledger.Claim earlier = ledger.claim(parcel.id, onceKey(opened, player), player.toString(), name, PostConfig.serverName(),
                    opened.keyFingerprint(), opened.payloadSha256());
            if (earlier != null) {
                throw alreadyClaimed(parcel, earlier);
            }
        } catch (IOException e) {
            PebblePost.LOGGER.error("Could not write the claim ledger; nothing was handed over", e);
            throw new Refusal("ledger_failed");
        }

        // From here the parcel is spent. Store what we can and record anything that went wrong for an admin.
        List<Store.Place> places = new ArrayList<>();
        List<Arrival> stored = new ArrayList<>();
        for (Arrival arrival : ok) {
            Store.Place preferred = arrival.entry().box != null && arrival.entry().slot != null
                    ? new Store.Place(arrival.entry().box, arrival.entry().slot) : null;
            Store.Place place = null;
            try {
                place = store.add(arrival.mon(), preferred);
            } catch (RuntimeException e) {
                PebblePost.LOGGER.error("Could not store {} from parcel {}", arrival.entry().mon.species.id, parcel.id, e);
            }
            if (place == null) {
                refused.add(new Arrival(arrival.entry(), null, arrival.report(), new Refusal("no_room", 1, 0)));
            } else {
                places.add(place);
                stored.add(arrival);
            }
        }
        try {
            store.save();
            ledger.done(parcel.id);
        } catch (IOException | RuntimeException e) {
            PebblePost.LOGGER.error("Parcel {} was claimed but saving or the ledger's done line failed", parcel.id, e);
        }
        moveToClaimed(letter.file());
        if (!refused.isEmpty()) {
            writeRefused(parcel, refused);
        }
        logClaim(parcel, name, player, stored, refused, places);
        return new Claimed(letter, stored, refused, places);
    }

    private void moveToClaimed(Path file) {
        try {
            Path claimed = inbox().resolve("claimed");
            Files.createDirectories(claimed);
            Path target = claimed.resolve(file.getFileName());
            if (Files.exists(target)) {
                target = claimed.resolve(System.currentTimeMillis() + "-" + file.getFileName());
            }
            Files.move(file, target, StandardCopyOption.ATOMIC_MOVE);
            cache.remove(file);
        } catch (IOException e) {
            // Harmless: the ledger already refuses a second claim. It just stays visible in the inbox.
            PebblePost.LOGGER.warn("Could not move claimed parcel {} out of the inbox", file, e);
        }
    }

    private void writeRefused(Parcel parcel, List<Arrival> refused) {
        JsonObject out = new JsonObject();
        out.addProperty("parcel", parcel.id);
        out.addProperty("recipient", parcel.recipient.name + " " + parcel.recipient.uuid);
        out.addProperty("from", parcel.origin.server);
        out.addProperty("note", "These Pokémon were in a claimed parcel but could not come in. This file is a record, not a parcel.");
        JsonArray list = new JsonArray();
        for (Arrival arrival : refused) {
            JsonObject item = new JsonObject();
            item.addProperty("reason", arrival.refusal() == null ? "" : arrival.refusal().reason().getString());
            item.add("pokemon", Envelope.GSON.toJsonTree(arrival.entry()));
            list.add(item);
        }
        out.add("refused", list);
        try {
            Path folder = dataDir.resolve("refused");
            Files.createDirectories(folder);
            Files.writeString(folder.resolve(parcel.id + ".json"), new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(out));
        } catch (IOException e) {
            PebblePost.LOGGER.error("Could not write the refused record for parcel {}", parcel.id, e);
        }
    }

    private void logClaim(Parcel parcel, String name, UUID player, List<Arrival> stored, List<Arrival> refused, List<Store.Place> places) {
        StringBuilder text = new StringBuilder();
        text.append(String.format(Locale.ROOT, "%s (%s) claimed %s parcel %s from %s (%s %s): %d stored, %d refused%n", name, player,
                parcel.kind, parcel.id, parcel.origin.server, parcel.origin.platform, parcel.origin.platformVersion, stored.size(), refused.size()));
        for (int i = 0; i < stored.size(); i++) {
            Arrival arrival = stored.get(i);
            text.append("  ").append(arrival.entry().mon.species.id).append(" -> ").append(places.get(i)).append(System.lineSeparator());
            arrival.report().lines().forEach(line -> text.append("    ").append(line).append(System.lineSeparator()));
        }
        for (Arrival arrival : refused) {
            text.append("  refused ").append(arrival.entry() == null || arrival.entry().mon == null ? "?" : arrival.entry().mon.species.id)
                    .append(": ").append(arrival.refusal() == null ? "" : arrival.refusal().reason().getString()).append(System.lineSeparator());
        }
        log("claims.log", text.toString().stripTrailing());
    }

    private void log(String file, String line) {
        try {
            Path logs = dataDir.resolve("logs");
            Files.createDirectories(logs);
            Files.writeString(logs.resolve(file), "[" + LocalDateTime.now().withNano(0) + "] " + line + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            PebblePost.LOGGER.error("Could not write to the Pebble Post log {}", file, e);
        }
        PebblePost.LOGGER.info(line);
    }

    public static String date(long millis) {
        return java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().withNano(0).toString().replace('T', ' ');
    }

    // Bulk migration

    public record ExportSummary(Path folder, int players, int pokemon, int failed) {
    }

    /** Every player this server has seen: those with a save in the world's playerdata folder, and anyone online. */
    public List<UUID> knownPlayers() {
        Set<UUID> out = new LinkedHashSet<>();
        Path playerData = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        if (Files.isDirectory(playerData)) {
            try (DirectoryStream<Path> files = Files.newDirectoryStream(playerData, "*.dat")) {
                for (Path file : files) {
                    String name = file.getFileName().toString();
                    try {
                        out.add(UUID.fromString(name.substring(0, name.length() - 4)));
                    } catch (IllegalArgumentException ignored) {
                        // Not a player file.
                    }
                }
            } catch (IOException e) {
                PebblePost.LOGGER.error("Could not list {}", playerData, e);
            }
        }
        Platform platform = Platforms.get();
        if (platform != null) {
            out.addAll(platform.storedOwners(server));
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            out.add(player.getUUID());
        }
        return new ArrayList<>(out);
    }

    public String nameOf(UUID player) {
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) {
            return online.getGameProfile().getName();
        }
        if (server.getProfileCache() != null) {
            Optional<GameProfile> profile = server.getProfileCache().get(player);
            if (profile.isPresent()) {
                return profile.get().getName();
            }
        }
        return player.toString();
    }

    /**
     * Writes one migration parcel per player (their whole party and PC, with each Pokémon's place) to a new folder in
     * the outbox. The Pokémon stay where they are: this is for moving a whole server, after which the old one is shut.
     */
    public ExportSummary exportMigration(List<UUID> players) throws Refusal {
        Platform platform = platform();
        Path folder = outbox().resolve("migration-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        int written = 0;
        int pokemon = 0;
        int failed = 0;
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            throw new Refusal("write_failed");
        }
        for (UUID uuid : players) {
            try {
                Store store = platform.store(server, uuid);
                if (store == null) {
                    failed++;
                    PebblePost.LOGGER.error("Migration: could not load the storage of {}", uuid);
                    continue;
                }
                String name = nameOf(uuid);
                Parcel parcel = newParcel(Parcel.KIND_MIGRATION, uuid, name, platform);
                addAll(platform, parcel, store.party(), Store.Place.PARTY);
                for (int box = 0; box < store.pcBoxes(); box++) {
                    addAll(platform, parcel, store.pcBox(box), box);
                }
                if (parcel.entries.isEmpty()) {
                    continue;
                }
                Path target = folder.resolve(fileName(name, parcel.id) + SUFFIX);
                writeDurably(target, Envelope.seal(parcel, keys));
                written++;
                pokemon += parcel.entries.size();
            } catch (IOException | RuntimeException e) {
                failed++;
                PebblePost.LOGGER.error("Migration: could not export {}", uuid, e);
            }
        }
        log("migration.log", String.format(Locale.ROOT, "Exported %d players, %d Pokémon to %s (%d failed)", written, pokemon, show(folder), failed));
        return new ExportSummary(folder, written, pokemon, failed);
    }

    private static void addAll(Platform platform, Parcel parcel, List<@Nullable Mon> slots, int box) {
        for (int slot = 0; slot < slots.size(); slot++) {
            Mon mon = slots.get(slot);
            if (mon == null) {
                continue;
            }
            Report report = new Report();
            Parcel.Entry entry = new Parcel.Entry();
            entry.box = box;
            entry.slot = slot;
            entry.mon = platform.export(mon, report);
            parcel.entries.add(entry);
        }
    }

    public record ImportSummary(int parcels, int pokemon, int refusedPokemon, List<String> problems) {
    }

    /** Claims every claimable migration parcel in the inbox for its recipient, online or not. */
    public ImportSummary importMigrations() throws Refusal {
        platform();
        if (!PostConfig.importsEnabled()) {
            throw new Refusal("imports_disabled");
        }
        int parcels = 0;
        int pokemon = 0;
        int refused = 0;
        List<String> problems = new ArrayList<>();
        for (Letter letter : letters()) {
            Parcel parcel = letter.parcel();
            if (parcel == null || !Parcel.KIND_MIGRATION.equals(parcel.kind)) {
                continue;
            }
            try {
                UUID uuid = UUID.fromString(parcel.recipient.uuid);
                ServerPlayer online = server.getPlayerList().getPlayer(uuid);
                Claimed claimed = claim(letter, uuid, parcel.recipient.name, online);
                parcels++;
                pokemon += claimed.stored().size();
                refused += claimed.refused().size();
                if (online != null) {
                    online.sendSystemMessage(Lang.tr("pebblepost.migration.arrived", claimed.stored().size(), parcel.origin.server));
                }
            } catch (Refusal refusal) {
                problems.add(parcel.recipient.name + ": " + refusal.reason().getString());
            } catch (IllegalArgumentException e) {
                problems.add(letter.file().getFileName() + ": bad recipient");
            }
        }
        return new ImportSummary(parcels, pokemon, refused, problems);
    }

    // Arrivals: migration parcels claimed at login

    public void playerJoined(ServerPlayer player) {
        if (PostConfig.autoClaimMigrations() || PostConfig.importsEnabled()) {
            // Give the Pokémon mod a couple of seconds to load their storage first.
            arrivals.put(player.getUUID(), server.getTickCount() + 60);
        }
    }

    public void tick() {
        if (arrivals.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        List<UUID> due = new ArrayList<>();
        arrivals.forEach((uuid, tick) -> {
            if (now >= tick) {
                due.add(uuid);
            }
        });
        for (UUID uuid : due) {
            arrivals.remove(uuid);
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null) {
                greet(player);
            }
        }
    }

    private void greet(ServerPlayer player) {
        if (!PostConfig.importsEnabled()) {
            return;
        }
        int waiting = 0;
        for (Letter letter : lettersFor(player.getUUID(), player.getGameProfile().getName())) {
            Parcel parcel = letter.parcel();
            boolean claimable;
            try {
                check(letter, player.getUUID(), player.getGameProfile().getName());
                claimable = true;
            } catch (Refusal refusal) {
                claimable = false;
            }
            if (!claimable) {
                continue;
            }
            if (Parcel.KIND_MIGRATION.equals(parcel.kind) && PostConfig.autoClaimMigrations()) {
                try {
                    Claimed claimed = claim(letter, player.getUUID(), player.getGameProfile().getName(), player);
                    player.sendSystemMessage(Lang.tr("pebblepost.migration.arrived", claimed.stored().size(), parcel.origin.server)
                            .withStyle(net.minecraft.ChatFormatting.GREEN));
                    if (!claimed.refused().isEmpty()) {
                        player.sendSystemMessage(Lang.tr("pebblepost.migration.some_refused", claimed.refused().size())
                                .withStyle(net.minecraft.ChatFormatting.GOLD));
                    }
                } catch (Refusal refusal) {
                    player.sendSystemMessage(Lang.tr("pebblepost.migration.failed", refusal.reason()).withStyle(net.minecraft.ChatFormatting.RED));
                }
            } else {
                waiting++;
            }
        }
        if (waiting > 0) {
            player.sendSystemMessage(Lang.tr("pebblepost.inbox.waiting", waiting).withStyle(net.minecraft.ChatFormatting.AQUA));
        }
    }

    public MinecraftServer server() {
        return server;
    }

    /** For the status command. */
    public Component describe() {
        return Lang.tr("pebblepost.status", Platforms.get() == null ? "-" : Platforms.get().name() + " " + Platforms.get().version(),
                PostConfig.serverName(), keys.fingerprint(), PostConfig.importsEnabled() ? "on" : "off", PostConfig.trusted().size(),
                ledger.size(), letters().size(), show(outbox()), show(inbox()));
    }
}
