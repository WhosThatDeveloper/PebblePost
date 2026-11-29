package io.github.whosthatdeveloper.pebblepost.cobblemon;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.abilities.Abilities;
import com.cobblemon.mod.common.api.abilities.AbilityTemplate;
import com.cobblemon.mod.common.api.abilities.PotentialAbility;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.api.pokemon.Natures;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.experience.ExperienceGroup;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.api.types.tera.TeraType;
import com.cobblemon.mod.common.api.types.tera.TeraTypes;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Gender;
import com.cobblemon.mod.common.pokemon.Nature;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.pokemon.abilities.HiddenAbility;
import com.cobblemon.mod.common.pokemon.activestate.InactivePokemonState;
import io.github.whosthatdeveloper.pebblepost.format.MonData;
import io.github.whosthatdeveloper.pebblepost.format.Report;
import io.github.whosthatdeveloper.pebblepost.platform.Options;
import io.github.whosthatdeveloper.pebblepost.platform.Refusal;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The neutral format to a new, detached, healed Cobblemon Pokémon. */
final class CobblemonBuild {

    private static final int MAX_IV = 31;
    private static final int MAX_EV = 252;
    private static final int MAX_EV_TOTAL = 510;
    private static final int MAX_MOVES = 4;
    private static final int MAX_PP_UPS = 3;

    /** Held items whose Cobblemon id isn't just {@code cobblemon:<the same path>}. */
    private static final Map<String, String> ITEM_RENAMES = Map.ofEntries(
            Map.entry("ever_stone", "everstone"),
            Map.entry("up_grade", "upgrade"),
            Map.entry("charcoal", "charcoal_stick"),
            Map.entry("leek", "medicinal_leek"),
            Map.entry("stick", "medicinal_leek"),
            Map.entry("deepsea_tooth", "deep_sea_tooth"),
            Map.entry("deepsea_scale", "deep_sea_scale"),
            Map.entry("king_rock", "kings_rock"),
            Map.entry("kings_rock", "kings_rock"),
            Map.entry("nevermeltice", "never_melt_ice"),
            Map.entry("blackglasses", "black_glasses"),
            Map.entry("twistedspoon", "twisted_spoon"),
            Map.entry("silkscarf", "silk_scarf"),
            Map.entry("blackbelt", "black_belt"),
            Map.entry("heavy_duty_boots", "heavy_duty_boots"),
            Map.entry("heavydutyboots", "heavy_duty_boots"));

    /** PixelPebbles' palettes that mean "the Cobblemon look", so nothing is lost here. */
    private static final Set<String> COBBLEMON_PALETTES = Set.of("cobblemon", "cobblemon_shiny");

    private CobblemonBuild() {
    }

    static Pokemon build(MonData data, RegistryAccess registries, Report report) throws Refusal {
        if (data.egg != null) {
            throw new Refusal("egg_unsupported");
        }
        if (Options.useNativeData && data.nativeData != null && CobblemonPlatform.ID.equals(data.nativeData.platform)
                && data.nativeData.snbt != null && !data.nativeData.snbt.isBlank()) {
            Pokemon restored = restore(data, registries, report);
            if (restored != null) {
                return restored;
            }
        }
        return map(data, registries, report);
    }

    // Same mod: restore everything from the saved Pokémon.

    @Nullable
    private static Pokemon restore(MonData data, RegistryAccess registries, Report report) {
        Pokemon pokemon;
        CompoundTag tag;
        try {
            tag = TagParser.parseTag(data.nativeData.snbt);
            pokemon = Pokemon.Companion.loadFromNBT(registries, tag);
        } catch (Exception e) {
            report.note("nativeData", "the Cobblemon data could not be read here (" + e.getMessage() + "), so it was mapped field by field");
            return null;
        }
        pokemon.setUuid(UUID.randomUUID());
        pokemon.recalculateCharacteristic();
        pokemon.setTetheringId(null);
        pokemon.setState(new InactivePokemonState());
        pokemon.getStoreCoordinates().set(null);

        int maxLevel = maxLevel();
        int savedLevel = tag.contains("Level") ? tag.getInt("Level") : data.level;
        if (savedLevel > maxLevel || pokemon.getLevel() > maxLevel) {
            pokemon.setLevel(maxLevel);
            report.changed("level", "level " + savedLevel + " is above this server's maximum, now " + maxLevel);
        }
        int maxFriendship = maxFriendship();
        int savedFriendship = tag.contains("Friendship") ? tag.getInt("Friendship") : data.friendship;
        if (savedFriendship > maxFriendship) {
            pokemon.setFriendship(maxFriendship, true);
            report.changed("friendship", "friendship " + savedFriendship + " is above this server's maximum, now " + maxFriendship);
        }
        if (pokemon.getStatus() != null) {
            report.note("status", "its status condition was healed on arrival");
        }
        pokemon.heal();
        return pokemon;
    }

    // Another mod (or native data off): map field by field.

    /** Gson leaves a field null when the JSON says null; treat those as the format's defaults. */
    private static void fillNulls(MonData data) {
        MonData defaults = new MonData();
        if (data.species == null) data.species = defaults.species;
        if (data.form == null) data.form = defaults.form;
        if (data.ivs == null) data.ivs = defaults.ivs;
        if (data.evs == null) data.evs = defaults.evs;
        if (data.hyperTrained == null) data.hyperTrained = defaults.hyperTrained;
        if (data.ability == null) data.ability = defaults.ability;
        if (data.moves == null) data.moves = defaults.moves;
        if (data.size == null) data.size = defaults.size;
        if (data.aspects == null) data.aspects = defaults.aspects;
        if (data.unmapped == null) data.unmapped = defaults.unmapped;
    }

    private static Pokemon map(MonData data, RegistryAccess registries, Report report) throws Refusal {
        fillNulls(data);
        Species species = species(data);
        if (species == null) {
            String id = data.species.id == null || data.species.id.isEmpty() ? "" : data.species.id + " ";
            throw new Refusal("unknown_species", id + "#" + data.species.dex);
        }
        if (!species.getImplemented()) {
            report.note("species", species.getName() + " is not fully implemented in Cobblemon yet (it may have no model)");
        }

        Pokemon pokemon = new Pokemon();
        pokemon.setSpecies(species);
        form(pokemon, data, registries, report);
        pokemon.initialize();
        aspects(pokemon, data, registries, report);

        pokemon.setShiny(data.shiny);
        gender(pokemon, data, report);
        level(pokemon, data, report);
        ivs(pokemon, data, report);
        evs(pokemon, data, report);
        natures(pokemon, data, report);
        ability(pokemon, data, report);
        moves(pokemon, data, report);
        friendship(pokemon, data, report);
        ball(pokemon, data, report);
        if (data.nickname != null && !data.nickname.isBlank()) {
            pokemon.setNickname(Component.literal(data.nickname));
        }
        trainer(pokemon, data);
        heldItem(pokemon, data, registries, report);
        size(pokemon, data, report);
        palette(pokemon, data, registries, report);
        tera(pokemon, data, report);
        if (data.gmaxFactor) {
            pokemon.setGmaxFactor(true);
            if (!pokemon.getGmaxFactor()) {
                report.dropped("gmaxFactor", species.getName() + " has no Gigantamax form in Cobblemon");
            }
        }
        for (String entry : data.unmapped) {
            report.dropped(entry, "Cobblemon has no equivalent");
        }
        pokemon.heal();
        return pokemon;
    }

    @Nullable
    private static Species species(MonData data) {
        Species species = PokemonSpecies.getByPokedexNumber(data.species.dex, Cobblemon.MODID);
        if (species != null) {
            return species;
        }
        for (String namespace : PokemonSpecies.getNamespaces()) {
            species = PokemonSpecies.getByPokedexNumber(data.species.dex, namespace);
            if (species != null) {
                return species;
            }
        }
        return null;
    }

    private static void form(Pokemon pokemon, MonData data, RegistryAccess registries, Report report) {
        String wanted = CobblemonForms.showdown(data.form);
        if (wanted.isEmpty()) {
            return;
        }
        String name = data.formNative != null && !data.formNative.isBlank() ? data.formNative : data.form;
        Species species = pokemon.getSpecies();
        FormData target = CobblemonForms.findForm(species, wanted);
        if (target == null) {
            CobblemonForms.Variant look = CobblemonForms.lookFor(species, wanted);
            if (look != null && CobblemonForms.applyLook(pokemon, look, registries)) {
                report.note("form", name + " is a look rather than a form in Cobblemon, kept as " + look.key() + "=" + look.value());
            } else {
                report.changed("form", "Cobblemon has no " + name + " form of " + species.getName() + ", it arrives in its base form");
            }
        } else if (CobblemonForms.isTemporary(target)) {
            report.changed("form", name + " is a battle-only form in Cobblemon, it arrives in its base form");
        } else if (!CobblemonForms.applyForm(pokemon, target, registries)) {
            report.changed("form", "the " + name + " form of " + species.getName() + " could not be set, it arrives as " + pokemon.getForm().getName());
        }
    }

    private static void aspects(Pokemon pokemon, MonData data, RegistryAccess registries, Report report) {
        for (String aspect : data.aspects) {
            if (aspect == null || aspect.isBlank()) {
                continue;
            }
            if (!CobblemonForms.applyAspect(pokemon, aspect, registries)) {
                report.dropped("aspects", aspect + " can't be set on " + pokemon.getSpecies().getName() + " here");
            }
        }
    }

    private static void gender(Pokemon pokemon, MonData data, Report report) {
        Gender wanted = switch (data.gender == null ? "" : data.gender.toLowerCase(Locale.ROOT)) {
            case "male" -> Gender.MALE;
            case "female" -> Gender.FEMALE;
            default -> Gender.GENDERLESS;
        };
        pokemon.setGender(wanted);
        if (pokemon.getGender() != wanted) {
            report.changed("gender", pokemon.getSpecies().getName() + " can't be " + name(wanted) + " in Cobblemon, it is " + name(pokemon.getGender()));
        }
    }

    private static String name(Gender gender) {
        return switch (gender) {
            case MALE -> "male";
            case FEMALE -> "female";
            default -> "genderless";
        };
    }

    private static void level(Pokemon pokemon, MonData data, Report report) {
        int max = maxLevel();
        int level = data.level;
        if (level < 1 || level > max) {
            level = Math.clamp(level, 1, max);
            report.changed("level", "level " + data.level + " is outside 1-" + max + " on this server, now " + level);
        }
        ExperienceGroup group = pokemon.getExperienceGroup();
        int start = group.getExperience(level);
        int exp = Math.max(0, data.levelExp);
        if (level >= max) {
            exp = 0;
        } else {
            int span = group.getExperience(level + 1) - start;
            if (exp >= span) {
                exp = Math.max(0, span - 1);
                report.changed("levelExp", data.levelExp + " experience into level " + level + " is more than the level holds, now " + exp);
            }
        }
        pokemon.setLevel(level);
        pokemon.setExperienceAndUpdateLevel(start + exp);
    }

    private static void ivs(Pokemon pokemon, MonData data, Report report) {
        int[] values = data.ivs.array();
        for (int i = 0; i < values.length; i++) {
            int value = Math.clamp(values[i], 0, MAX_IV);
            if (value != values[i]) {
                report.changed("ivs", MonData.Stats.NAMES[i] + " IV " + values[i] + " is outside 0-31, now " + value);
            }
            pokemon.setIV(CobblemonExport.STATS[i], value);
        }
        for (String name : data.hyperTrained) {
            int index = statIndex(name);
            if (index < 0) {
                report.dropped("hyperTrained", "unknown stat " + name);
                continue;
            }
            Stats stat = CobblemonExport.STATS[index];
            if (valueOf(pokemon.getIvs().get(stat)) < MAX_IV) {
                pokemon.hyperTrainIV(stat, MAX_IV);
            }
        }
    }

    private static void evs(Pokemon pokemon, MonData data, Report report) {
        int[] values = data.evs.array();
        int[] kept = new int[values.length];
        for (int i = 0; i < values.length; i++) {
            kept[i] = Math.clamp(values[i], 0, MAX_EV);
            if (kept[i] != values[i]) {
                report.changed("evs", MonData.Stats.NAMES[i] + " EV " + values[i] + " is outside 0-252, now " + kept[i]);
            }
        }
        int total = 0;
        for (int value : kept) {
            total += value;
        }
        if (total > MAX_EV_TOTAL) {
            int excess = total - MAX_EV_TOTAL;
            for (int i = kept.length - 1; i >= 0 && excess > 0; i--) {
                int cut = Math.min(kept[i], excess);
                kept[i] -= cut;
                excess -= cut;
            }
            report.changed("evs", "EVs totalled " + total + ", more than 510; trimmed from the last stats");
        }
        for (int i = 0; i < kept.length; i++) {
            pokemon.setEV(CobblemonExport.STATS[i], kept[i]);
        }
    }

    private static void natures(Pokemon pokemon, MonData data, Report report) {
        Nature nature = nature(data.nature);
        if (nature == null) {
            nature = Natures.getNature("hardy");
            report.changed("nature", "unknown nature " + data.nature + ", now hardy");
        }
        if (nature != null) {
            pokemon.setNature(nature);
        }
        if (data.mintNature != null && !data.mintNature.isBlank()) {
            Nature mint = nature(data.mintNature);
            if (mint == null) {
                report.dropped("mintNature", "unknown nature " + data.mintNature);
            } else {
                pokemon.setMintedNature(mint);
            }
        }
    }

    @Nullable
    private static Nature nature(@Nullable String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String plain = name.toLowerCase(Locale.ROOT);
        int colon = plain.indexOf(':');
        if (colon >= 0) {
            plain = plain.substring(colon + 1);
        }
        try {
            return Natures.getNature(plain);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void ability(Pokemon pokemon, MonData data, Report report) {
        FormData form = pokemon.getForm();
        AbilityTemplate template = Abilities.get(CobblemonForms.showdown(data.ability.id));
        PotentialAbility chosen = null;
        PotentialAbility sameTemplate = null;
        PotentialAbility firstRegular = null;
        PotentialAbility firstHidden = null;
        for (PotentialAbility potential : form.getAbilities()) {
            boolean hidden = potential instanceof HiddenAbility;
            if (hidden && firstHidden == null) {
                firstHidden = potential;
            }
            if (!hidden && firstRegular == null) {
                firstRegular = potential;
            }
            if (template != null && potential.getTemplate() == template) {
                if (hidden == data.ability.hidden && chosen == null) {
                    chosen = potential;
                }
                if (sameTemplate == null) {
                    sameTemplate = potential;
                }
            }
        }
        if (chosen == null) {
            chosen = sameTemplate;
        }
        if (chosen == null) {
            PotentialAbility fallback = data.ability.hidden && firstHidden != null ? firstHidden : firstRegular != null ? firstRegular : firstHidden;
            if (fallback == null) {
                report.changed("ability", data.ability.id + " could not be kept, it has " + pokemon.getAbility().getName());
                return;
            }
            chosen = fallback;
            String why = template == null ? "Cobblemon has no ability " + data.ability.id
                    : data.ability.id + " is not one of " + pokemon.getSpecies().getName() + "'s abilities in Cobblemon";
            report.changed("ability", why + ", now " + fallback.getTemplate().getName());
        }
        pokemon.updateAbility(chosen.getTemplate().create(false, chosen.getPriority()));
    }

    private static void moves(Pokemon pokemon, MonData data, Report report) {
        List<MonData.Move> wanted = data.moves;
        if (wanted.size() > MAX_MOVES) {
            report.changed("moves", "it had " + wanted.size() + " moves, Cobblemon keeps the first 4");
            wanted = wanted.subList(0, MAX_MOVES);
        }
        List<MoveTemplate> templates = new ArrayList<>();
        List<Integer> ppUps = new ArrayList<>();
        Set<MoveTemplate> seen = new HashSet<>();
        for (MonData.Move move : wanted) {
            MoveTemplate template = move.id == null ? null : Moves.getByName(CobblemonForms.showdown(move.id));
            if (template == null) {
                report.dropped("moves", "Cobblemon has no move " + move.id);
                continue;
            }
            if (!seen.add(template)) {
                report.dropped("moves", move.id + " was listed twice");
                continue;
            }
            int ups = Math.clamp(move.ppUps, 0, MAX_PP_UPS);
            if (ups != move.ppUps) {
                report.changed("moves", move.id + " had " + move.ppUps + " PP Ups, now " + ups);
            }
            templates.add(template);
            ppUps.add(ups);
        }
        if (templates.isEmpty()) {
            if (!data.moves.isEmpty()) {
                report.changed("moves", "none of its moves exist in Cobblemon, it knows its level-up moves instead");
            }
            return;
        }
        pokemon.getMoveSet().clear();
        for (int i = 0; i < templates.size(); i++) {
            MoveTemplate template = templates.get(i);
            pokemon.getMoveSet().setMove(i, template.create(template.getPp(), ppUps.get(i)));
        }
    }

    private static void friendship(Pokemon pokemon, MonData data, Report report) {
        int max = maxFriendship();
        int value = Math.clamp(data.friendship, 0, max);
        if (value != data.friendship) {
            report.changed("friendship", "friendship " + data.friendship + " is outside 0-" + max + " on this server, now " + value);
        }
        pokemon.setFriendship(value, true);
    }

    private static void ball(Pokemon pokemon, MonData data, Report report) {
        String name = data.ball == null ? "" : data.ball.toLowerCase(Locale.ROOT);
        int colon = name.indexOf(':');
        String plain = colon >= 0 ? name.substring(colon + 1) : name;
        PokeBall ball = null;
        ResourceLocation id = ResourceLocation.tryBuild(Cobblemon.MODID, plain);
        if (id != null) {
            ball = PokeBalls.getPokeBall(id);
        }
        if (ball == null) {
            ball = PokeBalls.INSTANCE.getPOKE_BALL();
            report.changed("ball", (data.ball == null || data.ball.isBlank() ? "no ball" : data.ball) + " has no Cobblemon equivalent, using poke_ball");
        }
        pokemon.setCaughtBall(ball);
    }

    private static void trainer(Pokemon pokemon, MonData data) {
        MonData.Trainer trainer = data.originalTrainer;
        if (trainer == null) {
            return;
        }
        UUID uuid = null;
        if (trainer.uuid != null) {
            try {
                uuid = UUID.fromString(trainer.uuid);
            } catch (IllegalArgumentException ignored) {
                // Not a UUID: keep the name only.
            }
        }
        if (uuid != null) {
            pokemon.setOriginalTrainer(uuid);
            if (trainer.name != null && !trainer.name.isBlank()) {
                pokemon.setOriginalTrainerName(trainer.name);
            }
            // Uses this server's name for that UUID if it knows one.
            pokemon.refreshOriginalTrainer();
        } else if (trainer.name != null && !trainer.name.isBlank()) {
            pokemon.setOriginalTrainer(trainer.name);
            pokemon.refreshOriginalTrainer();
        }
    }

    private static void heldItem(Pokemon pokemon, MonData data, RegistryAccess registries, Report report) {
        MonData.HeldItem held = data.heldItem;
        if (held == null || held.id == null || held.id.isBlank()) {
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(held.id.toLowerCase(Locale.ROOT));
        if (id != null && id.getNamespace().equals("minecraft") && id.getPath().equals("air")) {
            return;
        }
        Item item = id == null ? null : item(id);
        boolean exact = item != null;
        if (item == null && id != null) {
            item = item(ResourceLocation.fromNamespaceAndPath(Cobblemon.MODID, id.getPath()));
            if (item == null) {
                String renamed = ITEM_RENAMES.get(id.getPath());
                if (renamed == null) {
                    renamed = ITEM_RENAMES.get(id.getPath().replace("_", ""));
                }
                if (renamed != null) {
                    item = item(ResourceLocation.fromNamespaceAndPath(Cobblemon.MODID, renamed));
                }
            }
        }
        if (item == null) {
            report.dropped("heldItem", held.id + " has no Cobblemon equivalent");
            return;
        }
        ItemStack stack = new ItemStack(item);
        if (exact && held.components != null && !held.components.isBlank()) {
            try {
                Tag tag = TagParser.parseTag(held.components);
                DataComponentPatch patch = DataComponentPatch.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag)
                        .result().orElse(null);
                if (patch != null) {
                    stack.applyComponents(patch);
                } else {
                    report.dropped("heldItem", "the data of " + held.id + " could not be read");
                }
            } catch (Exception e) {
                report.dropped("heldItem", "the data of " + held.id + " could not be read");
            }
        }
        if (!exact) {
            String now = BuiltInRegistries.ITEM.getKey(item).toString();
            if (held.components != null && !held.components.isBlank()) {
                report.changed("heldItem", held.id + " became " + now + ", without its item data");
            } else {
                report.note("heldItem", held.id + " is " + now + " in Cobblemon");
            }
        }
        if (held.count > 1) {
            report.changed("heldItem", "a Cobblemon Pokémon holds one item, so 1 of " + held.count + " " + held.id + " was kept");
        }
        pokemon.swapHeldItem(stack, false, true);
    }

    @Nullable
    private static Item item(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id).orElse(null);
    }

    private static void size(Pokemon pokemon, MonData data, Report report) {
        float scale = data.size == null ? 1.0F : data.size.scale;
        if (!Float.isFinite(scale) || scale <= 0) {
            report.changed("size", "scale " + scale + " is not a size, now 1.0");
            scale = 1.0F;
        }
        pokemon.setScaleModifier(scale);
        if (data.size != null && data.size.growth != null && !data.size.growth.isBlank()) {
            report.note("size", "Pixelmon growth " + data.size.growth + " is shown as scale " + scale);
        }
    }

    private static void palette(Pokemon pokemon, MonData data, RegistryAccess registries, Report report) {
        if (data.palette == null || data.palette.isBlank() || COBBLEMON_PALETTES.contains(data.palette.toLowerCase(Locale.ROOT))) {
            return;
        }
        // Some Pixelmon palettes are a Cobblemon look: Vivillon's icy_snow is vivillon_wings=icy-snow here.
        String plain = data.palette.toLowerCase(Locale.ROOT);
        if (plain.endsWith("_shiny")) {
            plain = plain.substring(0, plain.length() - "_shiny".length());
        }
        CobblemonForms.Variant look = CobblemonForms.lookFor(pokemon.getSpecies(), plain);
        if (look != null && CobblemonForms.applyLook(pokemon, look, registries)) {
            report.note("palette", "the " + data.palette + " look is kept as " + look.key() + "=" + look.value());
            return;
        }
        // Or a form here: Cobblemon's Vivillon patterns are forms, set through an aspect.
        FormData target = CobblemonForms.findForm(pokemon.getSpecies(), CobblemonForms.showdown(plain));
        if (target != null && !CobblemonForms.isTemporary(target) && (data.form == null || data.form.isEmpty())
                && CobblemonForms.applyForm(pokemon, target, registries)) {
            report.note("palette", "the " + data.palette + " look is the " + target.getName() + " form in Cobblemon");
            return;
        }
        report.dropped("palette", "Cobblemon has no palettes, so the " + data.palette + " look is lost");
    }

    private static void tera(Pokemon pokemon, MonData data, Report report) {
        TeraType type = null;
        if (data.teraType != null && !data.teraType.isBlank()) {
            String plain = data.teraType.toLowerCase(Locale.ROOT);
            int colon = plain.indexOf(':');
            if (colon >= 0) {
                plain = plain.substring(colon + 1);
            }
            try {
                type = TeraTypes.get(plain);
            } catch (RuntimeException ignored) {
                type = null;
            }
            if (type == null) {
                report.changed("teraType", "Cobblemon has no tera type " + data.teraType + ", it has its first type");
            }
        }
        // A new Pokémon's tera type follows the species it was made with, not this one, so always set it.
        pokemon.setTeraType(type != null ? type : TeraTypes.forElementalType(pokemon.getPrimaryType()));
    }

    static int maxLevel() {
        return Cobblemon.INSTANCE.getConfig().getMaxPokemonLevel();
    }

    static int maxFriendship() {
        return Cobblemon.INSTANCE.getConfig().getMaxPokemonFriendship();
    }

    private static int statIndex(String name) {
        for (int i = 0; i < MonData.Stats.NAMES.length; i++) {
            if (MonData.Stats.NAMES[i].equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }

    private static int valueOf(Integer value) {
        return value == null ? 0 : value;
    }
}
