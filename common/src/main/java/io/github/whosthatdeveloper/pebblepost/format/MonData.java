package io.github.whosthatdeveloper.pebblepost.format;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One Pokémon in the neutral transfer format. Gson maps it to and from JSON field for field.
 * <p>
 * The shared fields use neither mod's own names: species are national dex numbers, and moves, abilities and forms are
 * Showdown ids, which both mods already know. Whatever the importing mod can't take is reported to the player, never
 * dropped silently. A null field was not known to the exporting mod.
 */
public final class MonData {

    /** National dex number and Showdown species id (lower case, letters and digits only: {@code mrmime}). */
    public Species species = new Species();

    /**
     * The form as a Showdown forme id, lower case, letters and digits only: {@code ""} for the base form,
     * {@code alola}, {@code galar}, {@code hisui}, {@code paldeacombat}, {@code origin}, {@code therian}.
     */
    public String form = "";

    /** The exporting mod's own name for the form, for the report when it doesn't map. */
    @Nullable
    public String formNative;

    public int level = 1;

    /** Experience earned since reaching {@link #level}. Both mods use the same growth curves. */
    public int levelExp;

    public Stats ivs = new Stats();

    /** Stats ({@link Stats#NAMES}) whose IV counts as 31 from Hyper Training. */
    public List<String> hyperTrained = new ArrayList<>();

    public Stats evs = new Stats();

    /** Lower case, {@code adamant}. */
    public String nature = "hardy";

    /** The nature a mint gives it for stats, or null if it has not had one. */
    @Nullable
    public String mintNature;

    public Ability ability = new Ability();

    /** Up to four, in order. */
    public List<Move> moves = new ArrayList<>();

    public int friendship;

    public boolean shiny;

    /** {@code male}, {@code female} or {@code none}. */
    public String gender = "none";

    /** The ball's plain name: {@code poke_ball}, {@code ultra_ball}, {@code beast_ball}. */
    public String ball = "poke_ball";

    /** Plain text, or null for none. */
    @Nullable
    public String nickname;

    @Nullable
    public Trainer originalTrainer;

    @Nullable
    public HeldItem heldItem;

    public Size size = new Size();

    /**
     * The look, where it is more than shiny or not: a Pixelmon palette name (such as PixelPebbles' {@code cobblemon}
     * or {@code cobblemon_shiny}, or an event palette), or null for the default look.
     */
    @Nullable
    public String palette;

    /** Cobblemon's aspects that are not the form or shininess (a pattern, a colour), for the report and same-mod use. */
    public List<String> aspects = new ArrayList<>();

    /** Lower-case type name ({@code fire}), or null if none was set. */
    @Nullable
    public String teraType;

    public boolean gmaxFactor;

    /** Null if it is not an egg. */
    @Nullable
    public Egg egg;

    /** The Pokémon's UUID on the server it came from, for the record. It gets a new one on import. */
    @Nullable
    public String originalUuid;

    /**
     * Everything the exporting mod knows about it, in its own save format (SNBT), so a transfer between two servers
     * running the same mod loses nothing. The other mod ignores it.
     */
    @Nullable
    public Native nativeData;

    /** Things the exporting mod had that this format has no field for, by name, so the importer can report them. */
    public List<String> unmapped = new ArrayList<>();

    /** Extras a backend wants to carry over, all strings. */
    public Map<String, String> extra = new LinkedHashMap<>();

    public static final class Species {
        public int dex;
        public String id = "";
    }

    public static final class Stats {
        public static final String[] NAMES = {"hp", "atk", "def", "spa", "spd", "spe"};

        public int hp;
        public int atk;
        public int def;
        public int spa;
        public int spd;
        public int spe;

        public Stats() {
        }

        public Stats(int[] values) {
            hp = values[0];
            atk = values[1];
            def = values[2];
            spa = values[3];
            spd = values[4];
            spe = values[5];
        }

        /** In the order of {@link #NAMES}. */
        public int[] array() {
            return new int[]{hp, atk, def, spa, spd, spe};
        }

        public int total() {
            return hp + atk + def + spa + spd + spe;
        }
    }

    public static final class Ability {
        /** Showdown ability id, {@code lightningrod}. */
        public String id = "";
        /** Whether it was the species' hidden ability where it came from. */
        public boolean hidden;
    }

    public static final class Move {
        /** Showdown move id, {@code thunderbolt}. */
        public String id = "";
        public int ppUps;

        public Move() {
        }

        public Move(String id, int ppUps) {
            this.id = id;
            this.ppUps = ppUps;
        }
    }

    public static final class Trainer {
        public String name = "";
        /** Null for a trainer with no player UUID. */
        @Nullable
        public String uuid;
    }

    public static final class HeldItem {
        /** Full item id: {@code pixelmon:leftovers}, {@code cobblemon:leftovers}, {@code minecraft:stick}. */
        public String id = "";
        public int count = 1;
        /** The item's changed data components as SNBT, if any. Only applied when the item id resolves as is. */
        @Nullable
        public String components;
    }

    public static final class Size {
        /** 1.0 is ordinary. */
        public float scale = 1.0F;
        /** Pixelmon's growth ({@code ordinary}, {@code huge}), if it came from Pixelmon. */
        @Nullable
        public String growth;
    }

    public static final class Egg {
        /** Egg cycles left until it hatches (one cycle is 255 steps in the games). */
        public int cyclesLeft;
    }

    public static final class Native {
        /** {@code pixelmon} or {@code cobblemon}. */
        public String platform = "";
        public String version = "";
        /** The mod's own saved form of the Pokémon, as SNBT. */
        public String snbt = "";
    }
}
