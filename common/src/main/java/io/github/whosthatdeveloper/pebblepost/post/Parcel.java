package io.github.whosthatdeveloper.pebblepost.post;

import io.github.whosthatdeveloper.pebblepost.format.MonData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What a parcel says, before it is signed: who it is for, where it came from, and the Pokémon in it. It travels as
 * the {@code payload} of an {@link Envelope}, and every byte of it is covered by the signature.
 */
public final class Parcel {

    public static final String FORMAT = "pebblepost-parcel";
    public static final int VERSION = 1;

    public static final String KIND_SEND = "send";
    public static final String KIND_MIGRATION = "migration";

    public String format = FORMAT;
    public int version = VERSION;

    /** A random UUID. The claim ledger records it, so each parcel can be claimed once. */
    public String id = "";

    /** {@link #KIND_SEND}: a player posted it. {@link #KIND_MIGRATION}: an admin's bulk export of a whole account. */
    public String kind = KIND_SEND;

    /** Milliseconds since 1970. */
    public long issuedAt;

    /** Milliseconds since 1970, or 0 for never. */
    public long expiresAt;

    public Origin origin = new Origin();

    public Recipient recipient = new Recipient();

    public List<Entry> entries = new ArrayList<>();

    /** What the exporting server already knew would not carry over. */
    public List<String> notes = new ArrayList<>();

    public static final class Origin {
        /** The sending server's name from its config, for people. */
        public String server = "";
        /** {@code pixelmon} or {@code cobblemon}. */
        public String platform = "";
        public String platformVersion = "";
        public String minecraft = "";
        public String pebblePost = "";
    }

    public static final class Recipient {
        public String uuid = "";
        public String name = "";
    }

    public static final class Entry {
        /** For migrations: where it was, {@code -1} for the party. Null for a single send. */
        @Nullable
        public Integer box;
        @Nullable
        public Integer slot;
        public MonData mon = new MonData();
    }
}
