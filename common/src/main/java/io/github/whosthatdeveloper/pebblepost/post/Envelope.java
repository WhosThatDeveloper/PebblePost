package io.github.whosthatdeveloper.pebblepost.post;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import io.github.whosthatdeveloper.pebblepost.platform.Refusal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.util.Base64;

/**
 * A signed parcel, as it is written to disk:
 * <pre>
 * {
 *   "pebblepost": 1,
 *   "key": "pp1:...",            the sending server's public key
 *   "signature": "...",          Ed25519, URL-safe base64, over "pebblepost-v1\n" + payload
 *   "payload": "{...}"           the Parcel, as a JSON string
 * }
 * </pre>
 * The payload is kept as the exact text that was signed, so nothing has to be re-serialised the same way to check it.
 * Change one character of it and the signature no longer matches.
 */
public final class Envelope {

    public static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Gson PRETTY = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    private static final byte[] DOMAIN = "pebblepost-v1\n".getBytes(StandardCharsets.US_ASCII);

    /** A parcel whose signature checked out against the key it names. Whether that key is trusted is up to the caller. */
    public record Opened(String key, String keyFingerprint, Parcel parcel, String payloadSha256) {
    }

    private Envelope() {
    }

    public static String seal(Parcel parcel, Keys keys) {
        String payload = GSON.toJson(parcel);
        byte[] signature = keys.sign(signed(payload));
        JsonObject out = new JsonObject();
        out.addProperty("pebblepost", 1);
        out.addProperty("key", keys.publicText());
        out.addProperty("signature", Base64.getUrlEncoder().withoutPadding().encodeToString(signature));
        out.addProperty("payload", payload);
        return PRETTY.toJson(out) + "\n";
    }

    /**
     * Checks the signature and reads the parcel.
     *
     * @throws Refusal {@code malformed} if it isn't a parcel at all, {@code tampered} if the signature doesn't match
     */
    public static Opened open(String text) throws Refusal {
        JsonObject root;
        String key;
        String signature;
        String payload;
        try {
            root = JsonParser.parseString(text).getAsJsonObject();
            if (root.get("pebblepost").getAsInt() != 1) {
                throw new Refusal("unsupported_version", root.get("pebblepost").getAsString());
            }
            key = root.get("key").getAsString();
            signature = root.get("signature").getAsString();
            payload = root.get("payload").getAsString();
        } catch (JsonParseException | IllegalStateException | NullPointerException | UnsupportedOperationException | ClassCastException e) {
            throw new Refusal("malformed");
        }
        PublicKey publicKey;
        byte[] signatureBytes;
        try {
            publicKey = Keys.parse(key);
            signatureBytes = Base64.getUrlDecoder().decode(signature);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new Refusal("malformed");
        }
        if (!Keys.verify(publicKey, signed(payload), signatureBytes)) {
            throw new Refusal("tampered");
        }
        Parcel parcel;
        try {
            parcel = GSON.fromJson(payload, Parcel.class);
        } catch (JsonParseException e) {
            throw new Refusal("malformed");
        }
        if (parcel == null || !Parcel.FORMAT.equals(parcel.format) || parcel.id == null || parcel.id.isBlank()
                || parcel.entries == null || parcel.recipient == null || parcel.origin == null) {
            throw new Refusal("malformed");
        }
        if (parcel.version > Parcel.VERSION) {
            throw new Refusal("unsupported_version", parcel.version);
        }
        String canonicalKey = Keys.text(publicKey);
        return new Opened(canonicalKey, Keys.fingerprint(canonicalKey), parcel, Keys.sha256(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private static byte[] signed(String payload) {
        byte[] body = payload.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[DOMAIN.length + body.length];
        System.arraycopy(DOMAIN, 0, out, 0, DOMAIN.length);
        System.arraycopy(body, 0, out, DOMAIN.length, body.length);
        return out;
    }
}
