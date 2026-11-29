package io.github.whosthatdeveloper.pebblepost.pixelmon;

import com.pixelmonmod.pixelmon.api.pokemon.species.Species;
import com.pixelmonmod.pixelmon.api.pokemon.species.Stats;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pixelmon's names for species, forms, abilities, balls and items, and the Showdown ids the neutral format uses.
 * <p>
 * A Showdown id is the English name in lower case with everything but letters and digits removed. Pixelmon's own
 * names mostly give the right id that way; this class holds the exceptions.
 */
final class ShowdownNames {

    private ShowdownNames() {
    }

    /** Lower case, letters and digits only: Showdown's {@code toID}. */
    static String id(String name) {
        StringBuilder out = new StringBuilder(name.length());
        for (char c : name.toLowerCase(Locale.ROOT).toCharArray()) {
            if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
                out.append(c);
            }
        }
        return out.toString();
    }

    // Species

    private static final Map<String, String> SPECIES = Map.of(
            "nidoranfemale", "nidoranf",
            "nidoranmale", "nidoranm");

    static String species(Species species) {
        String id = id(species.getName());
        return SPECIES.getOrDefault(id, id);
    }

    // Forms

    /** Per dex: Pixelmon's name for the form Showdown treats as the base form (forme id ""). */
    private static final Map<Integer, String> BASE_FORM = new HashMap<>();
    /** Per dex: Pixelmon form name to Showdown forme id, where squashing the name doesn't give it. */
    private static final Map<Integer, Map<String, String>> FORM = new HashMap<>();

    private static void base(String form, int... dexes) {
        for (int dex : dexes) {
            BASE_FORM.put(dex, form);
        }
    }

    private static void form(String form, String showdown, int... dexes) {
        for (int dex : dexes) {
            FORM.computeIfAbsent(dex, d -> new HashMap<>()).put(form, showdown);
        }
    }

    static {
        base("a", 201);
        base("plant", 412, 413);
        base("overcast", 421);
        base("west", 422, 423);
        base("altered", 487);
        base("land", 492);
        base("red", 550);
        base("spring", 585, 586);
        base("incarnate", 641, 642, 645, 905);
        base("ordinary", 647);
        base("aria", 648);
        base("natural", 676);
        base("shield", 681);
        base("active", 716);
        base("fifty_percent", 718);
        base("confined", 720);
        base("baile", 741);
        base("midday", 745);
        base("solo", 746);
        base("core", 774);
        base("disguised", 778);
        base("amped", 849);
        base("phony", 854, 855);
        base("ice_face", 875);
        base("male", 876, 902, 916);
        base("fullbelly", 877);
        base("hero", 888, 889);
        base("ordinary", 890);
        base("singlestrike", 892);
        base("family_three", 925);
        base("green", 931);
        base("zero", 964);
        base("curly", 978);
        base("two_segment", 982);
        base("chest", 999);
        base("counterfeit", 1012);
        base("unremarkable", 1013);
        base("teal", 1017);
        base("normal", 1024);

        form("spiky", "spikyeared", 172);
        form("ice", "snowy", 351);
        form("rain", "rainy", 351);
        form("sun", "sunny", 351);
        form("blue", "bluestriped", 550);
        form("white", "whitestriped", 550);
        form("battle_bond", "bond", 658);
        form("az", "eternal", 670);
        form("ten_percent", "10", 718);
        form("dusk", "duskmane", 800);
        form("dawn", "dawnwings", 800);
        form("original_color", "original", 801);
        form("noice_face", "noice", 875);
        form("female", "f", 876, 902, 916);
        form("gmaxss", "gmax", 892);
        form("gmaxrs", "rapidstrikegmax", 892);
        form("icerider", "ice", 898);
        form("shadowrider", "shadow", 898);
        form("family_four", "four", 925);
    }

    /** The Showdown forme id of one of a species' forms: {@code ""} for its base form. */
    static String form(Species species, Stats form) {
        String name = form.getName().toLowerCase(Locale.ROOT);
        int dex = species.getDex();
        if (name.isEmpty() || name.equals("base") || name.equals(BASE_FORM.get(dex))) {
            return "";
        }
        if (!BASE_FORM.containsKey(dex)) {
            List<String> defaults = species.getDefaultFormNames();
            if (!defaults.isEmpty() && name.equalsIgnoreCase(defaults.get(0))) {
                return "";
            }
        }
        Map<String, String> special = FORM.get(dex);
        if (special != null && special.containsKey(name)) {
            return special.get(name);
        }
        return id(name.replace("alolan", "alola").replace("galarian", "galar").replace("hisuian", "hisui")
                .replace("paldean", "paldea"));
    }

    // Abilities: Pixelmon names them by class, in British spelling for a few.

    private static final Map<String, String> ABILITY_OUT = Map.of(
            "battlearmour", "battlearmor",
            "shellarmour", "shellarmor");

    private static final Map<String, String> ABILITY_IN = new HashMap<>();

    static {
        ABILITY_OUT.forEach((pixelmon, showdown) -> ABILITY_IN.put(showdown, pixelmon));
        ABILITY_IN.put("asoneglastrier", "asone");
        ABILITY_IN.put("asonespectrier", "asone");
        for (String mask : List.of("teal", "wellspring", "hearthflame", "cornerstone")) {
            ABILITY_IN.put("embodyaspect" + mask, "embodyaspect");
        }
    }

    /** The Showdown id of an ability, which for a few depends on the form that has it. */
    static String ability(String pixelmonName, Stats form) {
        String id = id(pixelmonName);
        if (id.equals("asone")) {
            return form.getName().equalsIgnoreCase("shadowrider") ? "asonespectrier" : "asoneglastrier";
        }
        if (id.equals("embodyaspect")) {
            String mask = form.getName().toLowerCase(Locale.ROOT);
            return "embodyaspect" + (mask.contains("wellspring") ? "wellspring" : mask.contains("hearthflame")
                    ? "hearthflame" : mask.contains("cornerstone") ? "cornerstone" : "teal");
        }
        return ABILITY_OUT.getOrDefault(id, id);
    }

    /** The squashed Pixelmon ability name for a Showdown ability id. */
    static String abilityIn(String showdown) {
        String id = id(showdown);
        return ABILITY_IN.getOrDefault(id, id);
    }

    // Balls: Cobblemon has Hisuian balls Pixelmon has without the "ancient_" prefix.

    private static final Map<String, String> BALL_IN = Map.of(
            "ancient_leaden_ball", "leaden_ball",
            "ancient_gigaton_ball", "gigaton_ball",
            "ancient_feather_ball", "feather_ball",
            "ancient_wing_ball", "wing_ball",
            "ancient_jet_ball", "jet_ball",
            "ancient_origin_ball", "origin_ball");

    static String ballIn(String name) {
        String plain = name.toLowerCase(Locale.ROOT);
        int colon = plain.indexOf(':');
        if (colon >= 0) {
            plain = plain.substring(colon + 1);
        }
        return BALL_IN.getOrDefault(plain, plain);
    }

    // Held items whose Pixelmon id differs from the other mod's.

    static final Map<String, String> ITEM_IN = Map.of(
            "everstone", "ever_stone",
            "upgrade", "up_grade");
}
