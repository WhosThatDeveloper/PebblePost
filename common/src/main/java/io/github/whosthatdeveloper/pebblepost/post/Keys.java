package io.github.whosthatdeveloper.pebblepost.post;

import io.github.whosthatdeveloper.pebblepost.PebblePost;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

/**
 * The server's signing key (Ed25519, built into Java) and the text form of public keys.
 * <p>
 * A public key is written {@code pp1:} and the 32 raw key bytes in URL-safe base64: 47 characters, short enough to
 * paste into a command. The private key never leaves {@code pebblepost/keys/server.key}.
 */
public final class Keys {

    private static final String PREFIX = "pp1:";
    /** Ed25519 public keys in X.509 form are this fixed header followed by the 32 key bytes. */
    private static final byte[] X509_HEADER = HexFormat.of().parseHex("302a300506032b6570032100");

    private final PrivateKey privateKey;
    private final PublicKey publicKey;
    private final String publicText;

    private Keys(KeyPair pair) {
        this.privateKey = pair.getPrivate();
        this.publicKey = pair.getPublic();
        this.publicText = text(publicKey);
    }

    /** Loads the key pair from the folder, or makes one and saves it there if there is none. */
    public static Keys loadOrCreate(Path folder) throws IOException, GeneralSecurityException {
        Path privateFile = folder.resolve("server.key");
        Path publicFile = folder.resolve("server.pub");
        KeyFactory factory = KeyFactory.getInstance("Ed25519");
        if (Files.exists(privateFile) && Files.exists(publicFile)) {
            byte[] privateBytes = Base64.getDecoder().decode(Files.readString(privateFile, StandardCharsets.US_ASCII).strip());
            PublicKey publicKey = parse(Files.readString(publicFile, StandardCharsets.US_ASCII).strip());
            PrivateKey privateKey = factory.generatePrivate(new PKCS8EncodedKeySpec(privateBytes));
            Keys keys = new Keys(new KeyPair(publicKey, privateKey));
            // A key pair that doesn't match would sign parcels nobody can verify: refuse to start with it.
            byte[] probe = "pebblepost key check".getBytes(StandardCharsets.UTF_8);
            if (!verify(publicKey, probe, keys.sign(probe))) {
                throw new GeneralSecurityException("server.key and server.pub in " + folder + " are not a pair");
            }
            return keys;
        }
        Files.createDirectories(folder);
        KeyPair pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Keys keys = new Keys(pair);
        writeAtomically(privateFile, Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()) + "\n");
        writeAtomically(publicFile, keys.publicText + "\n");
        PebblePost.LOGGER.info("Made a new signing key for this server: {}", keys.publicText);
        return keys;
    }

    private static void writeAtomically(Path file, String text) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, text, StandardCharsets.US_ASCII);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    public String publicText() {
        return publicText;
    }

    /** Short id for logs and file names: the first 12 hex digits of the key's SHA-256. */
    public String fingerprint() {
        return fingerprint(publicText);
    }

    public byte[] sign(byte[] data) {
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initSign(privateKey);
            signature.update(data);
            return signature.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Ed25519 signing failed", e);
        }
    }

    public PublicKey publicKey() {
        return publicKey;
    }

    // Public keys as text

    public static String text(PublicKey key) {
        byte[] encoded = key.getEncoded();
        byte[] raw = Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    /** Parses {@code pp1:...}; throws if it isn't a well-formed Ed25519 public key. */
    public static PublicKey parse(String text) throws GeneralSecurityException {
        String trimmed = text.strip();
        if (!trimmed.startsWith(PREFIX)) {
            throw new GeneralSecurityException("not a Pebble Post key (should start with " + PREFIX + ")");
        }
        byte[] raw;
        try {
            raw = Base64.getUrlDecoder().decode(trimmed.substring(PREFIX.length()));
        } catch (IllegalArgumentException e) {
            throw new GeneralSecurityException("not valid base64");
        }
        if (raw.length != 32) {
            throw new GeneralSecurityException("wrong length");
        }
        byte[] x509 = new byte[X509_HEADER.length + 32];
        System.arraycopy(X509_HEADER, 0, x509, 0, X509_HEADER.length);
        System.arraycopy(raw, 0, x509, X509_HEADER.length, 32);
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(x509));
    }

    /** The canonical text of a key, for comparing: parsing and printing again drops whitespace and odd padding. */
    public static String canonical(String text) throws GeneralSecurityException {
        return text(parse(text));
    }

    public static boolean verify(PublicKey key, byte[] data, byte[] signatureBytes) {
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initVerify(key);
            signature.update(data);
            return signature.verify(signatureBytes);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    public static String fingerprint(String publicText) {
        return sha256(publicText.getBytes(StandardCharsets.US_ASCII)).substring(0, 12);
    }

    public static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)).toLowerCase(Locale.ROOT);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
