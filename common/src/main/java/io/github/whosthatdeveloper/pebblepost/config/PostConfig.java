package io.github.whosthatdeveloper.pebblepost.config;

import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The config, {@code config/pebblepost-common.toml}: one file per server install, so it is the same for every world
 * and easy to copy between the servers of a network. NeoForge (and Forge Config API Port on Fabric) reloads it when
 * the file changes.
 */
public final class PostConfig {

    public static final ModConfigSpec SPEC;

    private static final ModConfigSpec.ConfigValue<String> SERVER_NAME;
    private static final ModConfigSpec.IntValue ADMIN_LEVEL;
    private static final ModConfigSpec.IntValue PLAYER_LEVEL;
    private static final ModConfigSpec.ConfigValue<String> OUTBOX;
    private static final ModConfigSpec.ConfigValue<String> INBOX;
    private static final ModConfigSpec.ConfigValue<String> LEDGER;

    private static final ModConfigSpec.BooleanValue SEND_ENABLED;
    private static final ModConfigSpec.BooleanValue SEND_PC;
    private static final ModConfigSpec.BooleanValue SEND_EGGS;
    private static final ModConfigSpec.BooleanValue SEND_UNTRADEABLE;
    private static final ModConfigSpec.IntValue EXPIRY_DAYS;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> SEND_BLACKLIST;

    private static final ModConfigSpec.BooleanValue IMPORTS_ENABLED;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> TRUSTED_KEYS;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> IMPORT_BLACKLIST;
    private static final ModConfigSpec.ConfigValue<String> RECIPIENT_MATCH;
    private static final ModConfigSpec.BooleanValue USE_NATIVE;
    private static final ModConfigSpec.BooleanValue PIXELPEBBLES;
    private static final ModConfigSpec.BooleanValue AUTO_CLAIM_MIGRATIONS;
    private static final ModConfigSpec.BooleanValue MIGRATION_SKIP_REFUSED;
    private static final ModConfigSpec.IntValue MAX_PARCEL_KB;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.push("general");
        SERVER_NAME = builder
                .comment("This server's name, written on every parcel it sends so players and admins can see where it came from.")
                .define("server_name", "my-server");
        ADMIN_LEVEL = builder
                .comment("Permission level for the admin commands (keys, trust, imports, migration, ledger). 3 is a normal operator,",
                        "4 is the console and owners only.")
                .defineInRange("admin_permission_level", 3, 0, 4);
        PLAYER_LEVEL = builder
                .comment("Permission level for /pebblepost, send and inbox. 0 lets every player use them.")
                .defineInRange("player_permission_level", 0, 0, 4);
        OUTBOX = builder
                .comment("Folder this server writes parcels to, relative to the server folder or absolute. Copy what is in it to",
                        "the other server's inbox, or point both at one shared folder on a network.")
                .define("outbox_folder", "pebblepost/outbox");
        INBOX = builder
                .comment("Folder this server reads parcels from, and everything under it. Claimed parcels move to its claimed/",
                        "folder.")
                .define("inbox_folder", "pebblepost/inbox");
        LEDGER = builder
                .comment("The claim ledger: the record of every parcel claimed here, so none is claimed twice. On a network where",
                        "several servers import from one shared inbox, point them all at one shared ledger file. Never delete it.")
                .define("ledger_file", "pebblepost/ledger.jsonl");
        builder.pop();

        builder.push("sending");
        SEND_ENABLED = builder
                .comment("Whether players can post their own Pokémon with /pebblepost send. The Pokémon leaves this server at once.")
                .define("enabled", true);
        SEND_PC = builder
                .comment("Whether players can send Pokémon from their PC as well as their party.")
                .define("allow_pc", true);
        SEND_EGGS = builder
                .comment("Whether eggs can be sent. Cobblemon has no eggs, so a Cobblemon server refuses them; they can still be",
                        "claimed on a Pixelmon server.")
                .define("allow_eggs", true);
        SEND_UNTRADEABLE = builder
                .comment("Whether Pokémon the mod marks untradeable can be sent.")
                .define("allow_untradeable", false);
        EXPIRY_DAYS = builder
                .comment("Days a sent parcel can be claimed for. 0 means it never expires.")
                .defineInRange("expiry_days", 0, 0, 36500);
        SEND_BLACKLIST = builder
                .comment("Pokémon players can't send. Each entry is one of:",
                        "  a species name, like \"mewtwo\";",
                        "  a label, with #, like \"#legendary\", \"#mythical\", \"#ultra_beast\", \"#paradox\";",
                        "  \"spec:\" and a Pixelmon spec or Cobblemon properties string, like \"spec:shiny\".")
                .defineListAllowEmpty("blacklist", List.of(), () -> "", PostConfig::isString);
        builder.pop();

        builder.push("receiving");
        IMPORTS_ENABLED = builder
                .comment("Whether this server accepts parcels at all. Off until you have set up trusted_keys.")
                .define("imports_enabled", false);
        TRUSTED_KEYS = builder
                .comment("The servers whose parcels this server accepts: \"<name> <key>\", the key as /pebblepost key prints it on",
                        "that server, like \"old-pixelmon pp1:3q2-...\". A parcel signed by any other key is refused.",
                        "This server's own key is not trusted unless you add it (do that for a network sharing one folder).")
                .defineListAllowEmpty("trusted_keys", List.of(), () -> "", PostConfig::isString);
        IMPORT_BLACKLIST = builder
                .comment("Pokémon this server refuses to take in, in the same format as the sending blacklist. Checked on the",
                        "Pokémon as it would arrive here.")
                .defineListAllowEmpty("blacklist", List.of(), () -> "", PostConfig::isString);
        RECIPIENT_MATCH = builder
                .comment("How a parcel's recipient is matched to a player: \"uuid\" (safe on online-mode servers) or \"name\" (for",
                        "offline-mode servers, where a player's UUID differs from server to server).")
                .define("recipient_match", "uuid", value -> "uuid".equals(value) || "name".equals(value));
        USE_NATIVE = builder
                .comment("When a parcel comes from a server running the same mod, restore the Pokémon exactly from that mod's own",
                        "data instead of mapping it field by field.")
                .define("use_native_data", true);
        PIXELPEBBLES = builder
                .comment("Pixelmon only: give Pokémon arriving from Cobblemon the PixelPebbles \"cobblemon\" palette (or",
                        "\"cobblemon_shiny\") where the species has one, so they keep their Cobblemon look.")
                .define("pixelpebbles_palettes", true);
        AUTO_CLAIM_MIGRATIONS = builder
                .comment("Claim a player's migration parcels for them as they log in.")
                .define("auto_claim_migrations", true);
        MIGRATION_SKIP_REFUSED = builder
                .comment("For migration parcels (a whole account), store the Pokémon that can come in and record the ones that",
                        "can't (blacklisted, unknown here) in pebblepost/refused/, instead of refusing the whole parcel.")
                .define("migration_skip_refused", true);
        MAX_PARCEL_KB = builder
                .comment("Largest parcel file read, in KiB. Bigger files are ignored.")
                .defineInRange("max_parcel_kb", 16384, 16, 1048576);
        builder.pop();

        SPEC = builder.build();
    }

    private PostConfig() {
    }

    private static boolean isString(Object value) {
        return value instanceof String;
    }

    public static String serverName() {
        return SERVER_NAME.get();
    }

    public static int adminLevel() {
        return ADMIN_LEVEL.get();
    }

    public static int playerLevel() {
        return PLAYER_LEVEL.get();
    }

    public static String outbox() {
        return OUTBOX.get();
    }

    public static String inbox() {
        return INBOX.get();
    }

    public static String ledger() {
        return LEDGER.get();
    }

    public static boolean sendEnabled() {
        return SEND_ENABLED.get();
    }

    public static boolean sendPc() {
        return SEND_PC.get();
    }

    public static boolean sendEggs() {
        return SEND_EGGS.get();
    }

    public static boolean sendUntradeable() {
        return SEND_UNTRADEABLE.get();
    }

    public static int expiryDays() {
        return EXPIRY_DAYS.get();
    }

    public static boolean importsEnabled() {
        return IMPORTS_ENABLED.get();
    }

    public static void setImportsEnabled(boolean enabled) {
        IMPORTS_ENABLED.set(enabled);
        IMPORTS_ENABLED.save();
    }

    public static boolean matchByName() {
        return "name".equals(RECIPIENT_MATCH.get());
    }

    public static boolean useNative() {
        return USE_NATIVE.get();
    }

    public static boolean pixelPebbles() {
        return PIXELPEBBLES.get();
    }

    public static boolean autoClaimMigrations() {
        return AUTO_CLAIM_MIGRATIONS.get();
    }

    public static boolean migrationSkipRefused() {
        return MIGRATION_SKIP_REFUSED.get();
    }

    public static long maxParcelBytes() {
        return MAX_PARCEL_KB.get() * 1024L;
    }

    // Trusted keys: "<name> <key>"

    public record Trusted(String name, String key) {
    }

    public static List<Trusted> trusted() {
        List<Trusted> out = new ArrayList<>();
        for (String raw : TRUSTED_KEYS.get()) {
            String entry = raw.strip();
            int space = entry.lastIndexOf(' ');
            if (space < 0) {
                out.add(new Trusted(entry, entry));
            } else {
                out.add(new Trusted(entry.substring(0, space).strip(), entry.substring(space + 1).strip()));
            }
        }
        return out;
    }

    public static void setTrusted(List<Trusted> trusted) {
        List<String> out = new ArrayList<>();
        for (Trusted entry : trusted) {
            out.add(entry.name() + " " + entry.key());
        }
        TRUSTED_KEYS.set(out);
        TRUSTED_KEYS.save();
    }

    // Blacklists

    public static boolean sendBlacklisted(Mon mon) {
        return matchesAny(SEND_BLACKLIST.get(), mon);
    }

    public static boolean importBlacklisted(Mon mon) {
        return matchesAny(IMPORT_BLACKLIST.get(), mon);
    }

    private static boolean matchesAny(List<? extends String> entries, Mon mon) {
        String species = squash(mon.species());
        for (String raw : entries) {
            String entry = raw.strip();
            if (entry.isEmpty()) {
                continue;
            }
            String lower = entry.toLowerCase(Locale.ROOT);
            if (lower.startsWith("spec:")) {
                if (mon.matchesSpec(entry.substring(5).strip())) {
                    return true;
                }
            } else if (lower.startsWith("#")) {
                if (mon.hasLabel(lower.substring(1))) {
                    return true;
                }
            } else if (squash(lower).equals(species)) {
                return true;
            }
        }
        return false;
    }

    /** Species names differ in punctuation between the mods ("mr. mime", "mrmime"): compare letters and digits. */
    private static String squash(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
