package io.github.whosthatdeveloper.pebblepost;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Text for players, from {@code assets/pebblepost/lang/en_us.json}, turned into plain text on the server.
 * <p>
 * Pebble Post is server-side only, so a player's client has no lang file of ours to look keys up in. The server reads
 * the bundled file, then {@code config/pebblepost/lang.json} if there is one, so a server can translate or reword any
 * line by copying the file there and editing it.
 */
public final class Lang {

    private static final Map<String, String> LINES = new HashMap<>();

    private Lang() {
    }

    public static synchronized void load(Path configFolder) {
        LINES.clear();
        try (InputStream in = Lang.class.getResourceAsStream("/assets/pebblepost/lang/en_us.json")) {
            if (in != null) {
                read(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
            }
        } catch (Exception e) {
            PebblePost.LOGGER.error("Could not read the bundled lang file", e);
        }
        Path override = configFolder.resolve("lang.json");
        if (Files.exists(override)) {
            try {
                read(JsonParser.parseString(Files.readString(override, StandardCharsets.UTF_8)).getAsJsonObject());
                PebblePost.LOGGER.info("Using the text overrides in {}", override);
            } catch (Exception e) {
                PebblePost.LOGGER.error("Could not read {}; using the bundled text", override, e);
            }
        }
    }

    private static void read(JsonObject json) {
        json.entrySet().forEach(entry -> LINES.put(entry.getKey(), entry.getValue().getAsString()));
    }

    /** The line for a key with {@code %s} filled in; the key itself if there is no such line. */
    public static String text(String key, Object... args) {
        if (LINES.isEmpty()) {
            load(Path.of("config", "pebblepost"));
        }
        String pattern = LINES.getOrDefault(key, key);
        Object[] plain = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            plain[i] = args[i] instanceof Component component ? component.getString() : String.valueOf(args[i]);
        }
        try {
            return String.format(pattern, plain);
        } catch (RuntimeException e) {
            return pattern;
        }
    }

    public static MutableComponent tr(String key, Object... args) {
        return Component.literal(text(key, args));
    }
}
