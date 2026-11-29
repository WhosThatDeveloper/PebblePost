package io.github.whosthatdeveloper.pebblepost.pixelmon;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.DataResult;
import com.pixelmonmod.pixelmon.api.config.PixelmonConfigProxy;
import com.pixelmonmod.pixelmon.api.battles.attack.AttackRegistry;
import com.pixelmonmod.pixelmon.api.pokemon.Nature;
import com.pixelmonmod.pixelmon.api.pokemon.Pokemon;
import com.pixelmonmod.pixelmon.api.pokemon.PokemonFactory;
import com.pixelmonmod.pixelmon.api.pokemon.ability.Ability;
import com.pixelmonmod.pixelmon.api.pokemon.growth.Growth;
import com.pixelmonmod.pixelmon.api.pokemon.growth.GrowthData;
import com.pixelmonmod.pixelmon.api.pokemon.item.pokeball.PokeBall;
import com.pixelmonmod.pixelmon.api.pokemon.item.pokeball.PokeBallRegistry;
import com.pixelmonmod.pixelmon.api.pokemon.ribbon.Ribbon;
import com.pixelmonmod.pixelmon.api.pokemon.species.Species;
import com.pixelmonmod.pixelmon.api.pokemon.species.Stats;
import com.pixelmonmod.pixelmon.api.pokemon.species.gender.Gender;
import com.pixelmonmod.pixelmon.api.pokemon.species.gender.GenderProperties;
import com.pixelmonmod.pixelmon.api.pokemon.species.palette.PaletteProperties;
import com.pixelmonmod.pixelmon.api.pokemon.stats.BattleStatsType;
import com.pixelmonmod.pixelmon.api.pokemon.stats.ExtraStats;
import com.pixelmonmod.pixelmon.api.pokemon.stats.Moveset;
import com.pixelmonmod.pixelmon.api.pokemon.type.Type;
import com.pixelmonmod.pixelmon.api.registries.PixelmonPalettes;
import com.pixelmonmod.pixelmon.api.registries.PixelmonSpecies;
import com.pixelmonmod.pixelmon.api.storage.NbtKeys;
import com.pixelmonmod.pixelmon.api.util.helpers.RegistryHelper;
import com.pixelmonmod.pixelmon.battles.attacks.Attack;
import com.pixelmonmod.pixelmon.battles.attacks.ImmutableAttack;
import com.pixelmonmod.pixelmon.battles.status.NoStatus;
import com.pixelmonmod.pixelmon.battles.status.StatusPersist;
import com.pixelmonmod.pixelmon.init.registry.PixelmonRegistry;
import io.github.whosthatdeveloper.pebblepost.format.MonData;
import io.github.whosthatdeveloper.pebblepost.format.Report;
import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import io.github.whosthatdeveloper.pebblepost.platform.Options;
import io.github.whosthatdeveloper.pebblepost.platform.Refusal;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pixelmon Pokémon to and from the neutral format.
 * <p>
 * Size: Pixelmon 9.4 stores a continuous size per Pokémon, drawn from a normal distribution per form
 * ({@link GrowthData}: mean, standard deviation and a render-scale range), and names its growth (small, ordinary,
 * large) from how many standard deviations it is from the mean. The format's scale is Pixelmon's own render scale,
 * {@code 1 + z / 15} for z standard deviations from the mean, clamped to the form's range, so 1.0 is a Pokémon of
 * exactly mean size. With Pixelmon's default growths that gives:
 * <pre>
 *   small     z below -2       scale below 0.867
 *   ordinary  z from -2 to 2   scale 0.867 to 1.133 (1.0 at the mean)
 *   large     z above 2        scale above 1.133
 * </pre>
 * On import the scale is turned back into a size the same way, so a scale inside the form's range comes back exactly.
 */
final class PixelmonConverter {

    static final String PLATFORM = "pixelmon";
    private static final String COBBLEMON = "cobblemon";

    private PixelmonConverter() {
    }

    private static RegistryAccess registryAccess() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server != null ? server.registryAccess() : RegistryHelper.registryAccess();
    }

    private static int maxLevel() {
        return PixelmonConfigProxy.getGeneral().getMaxLevel();
    }

    // Export

    static MonData export(Pokemon pokemon, String version, Report report) {
        MonData data = new MonData();
        Species species = pokemon.getSpecies();
        data.species.dex = species.getDex();
        data.species.id = ShowdownNames.species(species);

        Stats form = pokemon.getForm();
        if (pokemon.isMegaOutsideOfBattle() && pokemon.getPreviousForm() != null) {
            // Mega Evolved for a while outside battle: send the form it goes back to.
            Stats previous = species.getForm(pokemon.getPreviousForm());
            if (previous != null) {
                form = previous;
            }
        }
        data.form = ShowdownNames.form(species, form);
        data.formNative = form.getName();

        data.level = pokemon.getPokemonLevel();
        data.levelExp = pokemon.getExperience();

        data.ivs = new MonData.Stats(pokemon.getIVs().getArray());
        boolean[] hyperTrained = pokemon.getIVs().getHypertrainedArray();
        for (int i = 0; i < hyperTrained.length && i < MonData.Stats.NAMES.length; i++) {
            if (hyperTrained[i]) {
                data.hyperTrained.add(MonData.Stats.NAMES[i]);
            }
        }
        data.evs = new MonData.Stats(pokemon.getEVs().getArray());
        data.nature = pokemon.getBaseNature().name().toLowerCase(Locale.ROOT);
        data.mintNature = pokemon.getMintNature() == null ? null : pokemon.getMintNature().name().toLowerCase(Locale.ROOT);

        Ability ability = pokemon.getAbility();
        data.ability.id = ability == null ? "" : ShowdownNames.ability(ability.getName(), pokemon.getForm());
        data.ability.hidden = pokemon.hasHiddenAbility();

        for (Attack attack : pokemon.getMoveset()) {
            if (attack != null && attack.getActualMove() != null) {
                data.moves.add(new MonData.Move(ShowdownNames.id(attack.getActualMove().getAttackName()), attack.getPPLevel()));
            }
        }

        data.friendship = pokemon.getFriendship();
        data.shiny = pokemon.isShiny();
        data.gender = switch (pokemon.getGender()) {
            case MALE -> "male";
            case FEMALE -> "female";
            default -> "none";
        };
        data.ball = pokemon.getBall().getName();
        data.nickname = pokemon.hasNickname() ? pokemon.getNickname().getString() : null;

        String otName = pokemon.getOriginalTrainer();
        UUID otUuid = pokemon.getOriginalTrainerUUID();
        if (otName != null && !otName.isEmpty() || otUuid != null) {
            MonData.Trainer trainer = new MonData.Trainer();
            trainer.name = otName == null ? "" : otName;
            trainer.uuid = otUuid == null ? null : otUuid.toString();
            data.originalTrainer = trainer;
        }

        ItemStack held = pokemon.getHeldItem();
        if (held != null && !held.isEmpty()) {
            MonData.HeldItem item = new MonData.HeldItem();
            item.id = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
            item.count = held.getCount();
            DataComponentPatch patch = held.getComponentsPatch();
            if (!patch.isEmpty()) {
                item.components = DataComponentPatch.CODEC
                        .encodeStart(registryAccess().createSerializationContext(NbtOps.INSTANCE), patch)
                        .result().map(Tag::toString).orElse(null);
                if (item.components == null) {
                    report.dropped("heldItem", "its item data couldn't be written");
                }
            }
            data.heldItem = item;
        }

        GrowthData growthData = pokemon.getForm().getGrowthData();
        data.size.scale = (float) growthData.getRenderScale(pokemon.getSize());
        data.size.growth = growthName(pokemon);

        PaletteProperties palette = pokemon.getPalette();
        data.palette = palette == null || isDefaultLook(pokemon.getGenderProperties(), palette) ? null : palette.getName();

        Holder<Type> tera = pokemon.getTeraType();
        data.teraType = tera == null || tera.is(Type.MYSTERY) ? null
                : tera.unwrapKey().map(key -> key.location().getPath()).orElse(null);
        data.gmaxFactor = pokemon.hasGigantamaxFactor();

        if (pokemon.isEgg()) {
            MonData.Egg egg = new MonData.Egg();
            egg.cyclesLeft = Math.max(0, pokemon.getEggCycles());
            data.egg = egg;
        }
        data.originalUuid = pokemon.getUUID().toString();

        MonData.Native nativeData = new MonData.Native();
        nativeData.platform = PLATFORM;
        nativeData.version = version;
        nativeData.snbt = pokemon.writeToNBT(new CompoundTag(), registryAccess()).toString();
        data.nativeData = nativeData;

        unmapped(pokemon, data, report);
        return data;
    }

    /** Pixelmon data the format has no field for: kept only in the native data. */
    private static void unmapped(Pokemon pokemon, MonData data, Report report) {
        Map<String, String> found = new LinkedHashMap<>();
        if (!pokemon.getRibbons().isEmpty()) {
            List<String> names = new ArrayList<>();
            for (Ribbon ribbon : pokemon.getRibbons()) {
                names.add(ribbon.getType().getKey());
            }
            found.put("ribbons", String.join(", ", names));
        }
        if (pokemon.getDisplayedRibbon() != null) {
            found.put("displayed ribbon", pokemon.getDisplayedRibbon().getType().getKey());
        }
        if (pokemon.getDynamaxLevel() > 0) {
            found.put("dynamax level", String.valueOf(pokemon.getDynamaxLevel()));
        }
        StatusPersist status = pokemon.getStatus();
        if (status != null && !(status instanceof NoStatus)) {
            found.put("status", status.getClass().getSimpleName());
        }
        if (pokemon.getPokerus() != null) {
            found.put("pokerus", "infected");
        }
        if (!pokemon.getFlags().isEmpty()) {
            found.put("flags", String.join(", ", pokemon.getFlags()));
        }
        ExtraStats extra = pokemon.getExtraStats();
        if (extra != null && extra.getValue() != 0) {
            found.put("extra stats", extra.getClass().getSimpleName() + " " + extra.getValue());
        }
        if (!pokemon.doesLevel()) {
            found.put("does not level", "set");
        }
        if (pokemon.getBonusStats() != null && pokemon.getBonusStats().getStatModificationRank() != 0) {
            found.put("bonus stats", pokemon.getBonusStats().getStatModified() + " "
                    + pokemon.getBonusStats().getStatModificationRank());
        }
        if (!pokemon.getPersistentData().isEmpty()) {
            found.put("persistent data", String.join(", ", pokemon.getPersistentData().getAllKeys()));
        }
        if (!pokemon.getMoveset().getReminderMoves().isEmpty()) {
            found.put("move reminder", pokemon.getMoveset().getReminderMoves().size() + " moves");
        }
        if (pokemon.isMegaOutsideOfBattle()) {
            found.put("mega evolution", pokemon.getForm().getName());
        }
        if (pokemon.isEgg() && pokemon.getEggSteps() > 0) {
            found.put("egg steps", String.valueOf(pokemon.getEggSteps()));
        }
        found.forEach((name, value) -> {
            data.unmapped.add(name + ": " + value);
            report.note(name, value + " (kept only for Pixelmon)");
        });
    }

    @Nullable
    private static String growthName(Pokemon pokemon) {
        try {
            Holder<Growth> growth = pokemon.getGrowth();
            ResourceLocation key = RegistryHelper.getKey(PixelmonRegistry.GROWTH_REGISTRY, growth.value());
            return key == null ? null : key.getPath();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The plain look: the default palette, or the plain shiny one. */
    private static boolean isDefaultLook(GenderProperties gender, PaletteProperties palette) {
        String name = palette.getName();
        if (name.equals(PixelmonPalettes.NONE) || name.equals(PixelmonPalettes.SHINY) || gender.isDefaultPalette(palette)) {
            return true;
        }
        PaletteProperties plain = gender.getDefaultPalette();
        return palette.isShiny() && plain != null && name.equals(plain.getName() + "_shiny");
    }

    // Build

    static Pokemon build(MonData data, MinecraftServer server, Report report) throws Refusal {
        if (Options.useNativeData && data.nativeData != null && PLATFORM.equals(data.nativeData.platform)) {
            Pokemon restored = restore(data, server, report);
            if (restored != null) {
                return restored;
            }
        }
        return map(data, server, report);
    }

    /** Restores from Pixelmon's own save format; null (with a note) if that can't be used. */
    @Nullable
    private static Pokemon restore(MonData data, MinecraftServer server, Report report) {
        CompoundTag nbt;
        Pokemon pokemon;
        try {
            nbt = TagParser.parseTag(data.nativeData.snbt);
            pokemon = PokemonFactory.create(nbt, server.registryAccess());
        } catch (CommandSyntaxException | RuntimeException e) {
            report.note("nativeData", "Pixelmon's own data couldn't be read, so it was rebuilt field by field");
            return null;
        }
        if (pokemon == null || pokemon.getSpecies() == null || pokemon.getSpecies().getDex() <= 0
                || data.species.dex > 0 && pokemon.getSpecies().getDex() != data.species.dex) {
            report.note("nativeData", "Pixelmon's own data names another species, so it was rebuilt field by field");
            return null;
        }
        pokemon.setUUID(UUID.randomUUID());
        int max = maxLevel();
        if (nbt.contains(NbtKeys.LEVEL) && nbt.getInt(NbtKeys.LEVEL) > max) {
            pokemon.setLevel(max);
            report.changed("level", "lowered from " + nbt.getInt(NbtKeys.LEVEL) + " to this server's maximum, " + max);
        }
        pokemon.heal();
        report.note("health", "healed on arrival");
        return pokemon;
    }

    /** Builds field by field. */
    private static Pokemon map(MonData data, MinecraftServer server, Report report) throws Refusal {
        Species species = PixelmonSpecies.fromDex(data.species.dex).orElse(null);
        if (species == null || species.getDex() == 0) {
            throw new Refusal("unknown_species", data.species.id.isEmpty() ? String.valueOf(data.species.dex) : data.species.id);
        }
        boolean fromCobblemon = data.nativeData != null && COBBLEMON.equals(data.nativeData.platform);
        Set<String> usedAspects = new HashSet<>();

        Pokemon pokemon = PokemonFactory.create(species);
        pokemon.setUUID(UUID.randomUUID());

        // Form first: the gender, palettes and abilities depend on it.
        // A form Pixelmon lacks may be one of its palettes instead (Cobblemon's Vivillon patterns are forms), so a miss
        // is only reported once the look has had a chance to use it: {squashed id, name as sent}.
        String[] missedForm = new String[2];
        Stats form = findForm(species, data, usedAspects, missedForm);
        pokemon.setForm(form);

        gender(pokemon, data, report);

        nature(pokemon, data, report);
        stats(pokemon, data, report);

        int level = clamp(data.level, 1, maxLevel());
        if (level != data.level && data.egg == null) {
            report.changed("level", "changed from " + data.level + " to " + level + " (this server allows 1 to " + maxLevel() + ")");
        }
        pokemon.setLevel(level);
        int expCap = Math.max(0, pokemon.getExperienceToLevelUp() - 1);
        int exp = clamp(data.levelExp, 0, expCap);
        if (exp != data.levelExp && data.egg == null) {
            report.changed("levelExp", "experience towards the next level changed from " + data.levelExp + " to " + exp);
        }
        pokemon.setExperience(exp);

        moves(pokemon, data, report);
        ability(pokemon, data, report);

        int friendship = clamp(data.friendship, 0, 255);
        if (friendship != data.friendship) {
            report.changed("friendship", "changed from " + data.friendship + " to " + friendship + " (0 to 255)");
        }
        pokemon.setFriendship(friendship);

        ball(pokemon, data, report);

        if (data.nickname != null && !data.nickname.isBlank()) {
            pokemon.setNickname(Component.literal(data.nickname));
        }

        if (data.originalTrainer != null) {
            UUID otUuid = null;
            if (data.originalTrainer.uuid != null) {
                try {
                    otUuid = UUID.fromString(data.originalTrainer.uuid);
                } catch (IllegalArgumentException e) {
                    report.dropped("originalTrainer", "the trainer's UUID '" + data.originalTrainer.uuid + "' isn't valid");
                }
            }
            String otName = data.originalTrainer.name == null ? "" : data.originalTrainer.name;
            if (!otName.isEmpty() || otUuid != null) {
                pokemon.setOriginalTrainer(otUuid, otName);
            }
        }

        heldItem(pokemon, data, server, report);
        size(pokemon, data, report);
        look(pokemon, data, fromCobblemon, usedAspects, missedForm, report);
        if (missedForm[0] != null) {
            report.changed("form", "Pixelmon has no '" + missedForm[1] + "' form for this species; it is in its base form");
        }
        tera(pokemon, data, report);

        pokemon.setGigantamaxFactor(data.gmaxFactor);
        if (data.gmaxFactor && !pokemon.hasGigantamaxFactor()) {
            report.dropped("gmaxFactor", "this form can't have the Gigantamax factor in Pixelmon");
        }

        if (data.egg != null) {
            pokemon.makeEgg();
            int cycles = Math.max(0, data.egg.cyclesLeft);
            if (cycles != data.egg.cyclesLeft) {
                report.changed("egg", "egg cycles left changed from " + data.egg.cyclesLeft + " to " + cycles);
            }
            pokemon.setEggCycles(cycles, false);
            pokemon.setEggSteps(0);
        }

        for (String aspect : data.aspects) {
            if (!usedAspects.contains(aspect)) {
                report.dropped("aspects", "'" + aspect + "' has no Pixelmon equivalent");
            }
        }
        for (String entry : data.unmapped) {
            report.dropped("unmapped", entry);
        }

        // Pixelmon's random set-up when making a Pokémon can give it Pokérus; it had none in the parcel.
        pokemon.setPokerus(null);
        pokemon.getStats().recalculateStats();
        pokemon.heal();
        report.note("health", "healed on arrival");
        return pokemon;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Forms a Pokémon can be sent in: not Mega, Gigantamax or other battle-only forms. */
    private static List<Stats> keptForms(Species species) {
        List<Stats> out = new ArrayList<>();
        for (Stats form : species.getForms()) {
            if (!form.isTemporary() && !form.isMegaForm() && !form.isGigantamaxForm()) {
                out.add(form);
            }
        }
        return out;
    }

    private static Stats findForm(Species species, MonData data, Set<String> usedAspects, String[] missedForm) {
        List<Stats> forms = keptForms(species);
        String wanted = ShowdownNames.id(data.form == null ? "" : data.form);
        for (Stats form : forms) {
            if (ShowdownNames.form(species, form).equals(wanted)) {
                if (!wanted.isEmpty()) {
                    return form;
                }
                // The base form: unless it is a look-only forme sent as an aspect, below.
                Stats fromAspect = formFromAspects(forms, data, usedAspects);
                return fromAspect != null ? fromAspect : form;
            }
        }
        if (!wanted.isEmpty()) {
            for (Stats form : forms) {
                if (ShowdownNames.id(form.getName()).equals(wanted)) {
                    return form;
                }
            }
        }
        if (data.formNative != null && !data.formNative.isEmpty()) {
            String nativeName = ShowdownNames.id(data.formNative);
            for (Stats form : forms) {
                if (form.getName().equalsIgnoreCase(data.formNative) || ShowdownNames.id(form.getName()).equals(nativeName)) {
                    return form;
                }
            }
        }
        if (wanted.isEmpty()) {
            Stats fromAspect = formFromAspects(forms, data, usedAspects);
            if (fromAspect != null) {
                return fromAspect;
            }
        }
        Stats base = species.getDefaultForm();
        for (Stats form : forms) {
            if (ShowdownNames.form(species, form).isEmpty()) {
                base = form;
                break;
            }
        }
        if (!wanted.isEmpty()) {
            missedForm[0] = wanted;
            missedForm[1] = data.formNative != null && !data.formNative.isEmpty() ? data.formNative : data.form;
        }
        return base;
    }

    /** A form named by one of the aspects, where a look-only Cobblemon forme is a Pixelmon form. */
    @Nullable
    private static Stats formFromAspects(List<Stats> forms, MonData data, Set<String> usedAspects) {
        for (String aspect : data.aspects) {
            String squashed = ShowdownNames.id(aspect);
            if (squashed.isEmpty()) {
                continue;
            }
            for (Stats form : forms) {
                if (ShowdownNames.id(form.getName()).equals(squashed)) {
                    usedAspects.add(aspect);
                    return form;
                }
            }
        }
        return null;
    }

    private static void gender(Pokemon pokemon, MonData data, Report report) {
        Gender wanted = switch (data.gender == null ? "" : data.gender.toLowerCase(Locale.ROOT)) {
            case "male" -> Gender.MALE;
            case "female" -> Gender.FEMALE;
            default -> Gender.NONE;
        };
        Stats form = pokemon.getForm();
        if (form.isPossibleGender(wanted)) {
            pokemon.setGender(wanted);
            return;
        }
        Gender given = Gender.getRandomGender(form);
        pokemon.setGender(given);
        if (given == wanted) {
            return;
        }
        report.changed("gender", "this species can't be " + data.gender + " in Pixelmon; it is "
                + given.name().toLowerCase(Locale.ROOT));
    }

    @Nullable
    private static Nature natureByName(@Nullable String name) {
        if (name == null) {
            return null;
        }
        for (Nature nature : Nature.values()) {
            if (nature.name().equalsIgnoreCase(name.trim())) {
                return nature;
            }
        }
        return null;
    }

    private static void nature(Pokemon pokemon, MonData data, Report report) {
        Nature nature = natureByName(data.nature);
        if (nature == null) {
            nature = Nature.HARDY;
            report.changed("nature", "unknown nature '" + data.nature + "'; it is Hardy");
        }
        pokemon.setNature(nature);
        Nature mint = null;
        if (data.mintNature != null) {
            mint = natureByName(data.mintNature);
            if (mint == null) {
                report.dropped("mintNature", "unknown mint nature '" + data.mintNature + "'");
            }
        }
        pokemon.setMintNature(mint);
    }

    private static void stats(Pokemon pokemon, MonData data, Report report) {
        int[] ivs = data.ivs.array();
        List<String> clamped = new ArrayList<>();
        for (int i = 0; i < ivs.length; i++) {
            int value = clamp(ivs[i], 0, 31);
            if (value != ivs[i]) {
                clamped.add(MonData.Stats.NAMES[i] + " " + ivs[i] + " to " + value);
                ivs[i] = value;
            }
        }
        if (!clamped.isEmpty()) {
            report.changed("ivs", "kept within 0 to 31: " + String.join(", ", clamped));
        }
        pokemon.getIVs().fillFromArray(ivs);
        BattleStatsType[] order = BattleStatsType.EV_IV_STATS;
        List<String> unknownHyper = new ArrayList<>();
        for (String stat : data.hyperTrained) {
            int index = Arrays.asList(MonData.Stats.NAMES).indexOf(stat == null ? "" : stat.toLowerCase(Locale.ROOT));
            if (index < 0) {
                unknownHyper.add(stat);
            } else {
                pokemon.getIVs().setHyperTrained(order[index], true);
            }
        }
        if (!unknownHyper.isEmpty()) {
            report.dropped("hyperTrained", "unknown stats: " + String.join(", ", unknownHyper));
        }

        int[] evs = data.evs.array();
        clamped.clear();
        for (int i = 0; i < evs.length; i++) {
            int value = clamp(evs[i], 0, 252);
            if (value != evs[i]) {
                clamped.add(MonData.Stats.NAMES[i] + " " + evs[i] + " to " + value);
                evs[i] = value;
            }
        }
        if (!clamped.isEmpty()) {
            report.changed("evs", "kept within 0 to 252: " + String.join(", ", clamped));
        }
        int total = Arrays.stream(evs).sum();
        if (total > 510) {
            // Take the excess off the last stats first, so the order of investment stays readable.
            int excess = total - 510;
            for (int i = evs.length - 1; i >= 0 && excess > 0; i--) {
                int cut = Math.min(evs[i], excess);
                evs[i] -= cut;
                excess -= cut;
            }
            report.changed("evs", "total lowered from " + total + " to 510, taken from the last stats first");
        }
        pokemon.getEVs().fillFromArray(evs);
    }

    private static Map<String, ImmutableAttack> attacksById;

    private static Map<String, ImmutableAttack> attacks() {
        Map<String, ImmutableAttack> map = attacksById;
        if (map == null) {
            map = new LinkedHashMap<>();
            for (ImmutableAttack attack : AttackRegistry.getAllAttacks()) {
                map.putIfAbsent(ShowdownNames.id(attack.getAttackName()), attack);
            }
            attacksById = map;
        }
        return map;
    }

    private static void moves(Pokemon pokemon, MonData data, Report report) {
        Attack[] attacks = new Attack[4];
        int count = 0;
        for (MonData.Move move : data.moves) {
            String id = ShowdownNames.id(move.id == null ? "" : move.id);
            if (count >= 4) {
                report.dropped("moves", "'" + move.id + "': a Pokémon knows at most four moves");
                continue;
            }
            ImmutableAttack base = attacks().get(id);
            if (base == null && id.startsWith("hiddenpower") && id.length() > "hiddenpower".length()) {
                base = attacks().get("hiddenpower");
                if (base != null) {
                    report.changed("moves", "'" + move.id + "' is plain Hidden Power in Pixelmon, its type set by IVs");
                }
            }
            if (base == null) {
                report.dropped("moves", "Pixelmon has no move '" + move.id + "'");
                continue;
            }
            Attack attack = new Attack(base);
            int ppUps = clamp(move.ppUps, 0, 3);
            if (ppUps != move.ppUps) {
                report.changed("moves", "PP Ups on " + move.id + " changed from " + move.ppUps + " to " + ppUps);
            }
            attack.setPPLevel(ppUps);
            attacks[count++] = attack;
        }
        if (count == 0) {
            pokemon.rerollMoveset();
            if (!data.moves.isEmpty()) {
                report.changed("moves", "none of its moves exist in Pixelmon; it knows its level-up moves instead");
            }
            return;
        }
        pokemon.setMoveset(new Moveset(attacks, pokemon.getAbility()));
    }

    private static void ability(Pokemon pokemon, MonData data, Report report) {
        Ability[] all = pokemon.getForm().getAbilities().getAll();
        String wanted = ShowdownNames.abilityIn(data.ability.id == null ? "" : data.ability.id);
        Ability found = null;
        for (Ability ability : all) {
            if (ability != null && ShowdownNames.id(ability.getName()).equals(wanted)) {
                found = ability;
                break;
            }
        }
        if (found == null) {
            Ability[] regular = pokemon.getForm().getAbilities().getAbilities();
            found = regular.length > 0 ? regular[0] : all.length > 0 ? all[0] : null;
            if (found != null) {
                report.changed("ability", "'" + data.ability.id + "' isn't one of this species' abilities in Pixelmon; it has "
                        + ShowdownNames.ability(found.getName(), pokemon.getForm()));
            }
        }
        if (found == null) {
            return;
        }
        pokemon.setAbility(found.getNewInstance());
        pokemon.overrideAbilitySlot();
    }

    private static void ball(Pokemon pokemon, MonData data, Report report) {
        String wanted = ShowdownNames.ballIn(data.ball == null ? "" : data.ball);
        PokeBall pokeBall = null;
        PokeBall plain = null;
        for (PokeBall ball : PokeBallRegistry.getAll()) {
            if (ball.getName().equals(wanted)) {
                pokeBall = ball;
            }
            if (ball.getName().equals("poke_ball")) {
                plain = ball;
            }
        }
        if (pokeBall == null) {
            pokeBall = plain;
            report.changed("ball", "Pixelmon has no " + data.ball + "; it is in a Poké Ball");
        }
        if (pokeBall != null) {
            pokemon.setBall(pokeBall);
        }
    }

    @Nullable
    private static Item item(@Nullable ResourceLocation id) {
        if (id == null) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return item == Items.AIR ? null : item;
    }

    private static void heldItem(Pokemon pokemon, MonData data, MinecraftServer server, Report report) {
        MonData.HeldItem held = data.heldItem;
        if (held == null || held.id == null || held.id.isEmpty()) {
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(held.id);
        Item item = item(id);
        boolean exact = item != null;
        if (item == null && id != null) {
            item = item(ResourceLocation.fromNamespaceAndPath(PLATFORM, id.getPath()));
            if (item != null) {
                report.note("heldItem", held.id + " is " + BuiltInRegistries.ITEM.getKey(item) + " here");
            } else {
                String renamed = ShowdownNames.ITEM_IN.get(id.getPath());
                item = renamed == null ? null : item(ResourceLocation.fromNamespaceAndPath(PLATFORM, renamed));
                if (item != null) {
                    report.changed("heldItem", held.id + " became " + BuiltInRegistries.ITEM.getKey(item));
                }
            }
        }
        if (item == null) {
            report.dropped("heldItem", "there is no item " + held.id + " here");
            return;
        }
        ItemStack stack = new ItemStack(item);
        int count = clamp(held.count, 1, stack.getMaxStackSize());
        if (count != held.count) {
            report.changed("heldItem", "count changed from " + held.count + " to " + count);
        }
        stack.setCount(count);
        if (held.components != null && !held.components.isEmpty()) {
            if (!exact) {
                report.dropped("heldItem", "the item's data, as it belongs to " + held.id);
            } else {
                try {
                    CompoundTag tag = TagParser.parseTag(held.components);
                    DataResult<DataComponentPatch> patch = DataComponentPatch.CODEC
                            .parse(server.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag);
                    Optional<DataComponentPatch> result = patch.result();
                    if (result.isPresent()) {
                        stack.applyComponents(result.get());
                    } else {
                        report.dropped("heldItem", "the item's data couldn't be read");
                    }
                } catch (CommandSyntaxException e) {
                    report.dropped("heldItem", "the item's data couldn't be read");
                }
            }
        }
        if (!pokemon.setHeldItem(stack) || pokemon.getHeldItem().isEmpty()) {
            report.dropped("heldItem", "Pixelmon wouldn't let it hold " + BuiltInRegistries.ITEM.getKey(item));
        }
    }

    private static void size(Pokemon pokemon, MonData data, Report report) {
        GrowthData growth = pokemon.getForm().getGrowthData();
        double scale = data.size.scale;
        double kept = Math.max(growth.minRenderScale(), Math.min(growth.maxRenderScale(), scale));
        if (Double.isNaN(scale)) {
            kept = 1.0;
        }
        double size = growth.mean() + (kept - 1.0) * 15.0 * growth.standardDeviation();
        if (!(size > 0)) {
            size = growth.mean();
            kept = 1.0;
        }
        pokemon.setSize(size);
        String name = growthName(pokemon);
        if (Math.abs(kept - scale) > 1e-4) {
            report.changed("size", String.format(Locale.ROOT, "scale %.3f is outside what this form can be; it is %.3f%s",
                    scale, kept, name == null ? "" : " (" + name + ")"));
        } else if (data.size.growth != null && name != null && !data.size.growth.equalsIgnoreCase(name)) {
            report.changed("size", "was " + data.size.growth + "; at the same scale it is " + name + " here");
        }
    }

    /**
     * The palette, and so shininess: the data's own palette if this form has it (or its shiny or plain twin); else one
     * the aspects name; else, for a Pokémon from Cobblemon with {@link Options#pixelPebblesPalettes} on, PixelPebbles'
     * {@code cobblemon} or {@code cobblemon_shiny} palette if the form has it; else the plain look, shiny or not.
     */
    private static void look(Pokemon pokemon, MonData data, boolean fromCobblemon, Set<String> usedAspects, String[] missedForm,
                             Report report) {
        GenderProperties gender = pokemon.getGenderProperties();
        String chosen = null;
        if (data.palette != null && !data.palette.isEmpty()) {
            chosen = pick(gender, data.palette, data.shiny);
        }
        if (chosen == null) {
            chosen = fromAspects(gender, data, usedAspects);
        }
        if (chosen == null && missedForm[0] != null) {
            chosen = looksByKey(gender, data.shiny).get(missedForm[0]);
            if (chosen != null) {
                missedForm[0] = null;
            }
        }
        if (chosen == null && fromCobblemon && Options.pixelPebblesPalettes) {
            String name = data.shiny ? "cobblemon_shiny" : "cobblemon";
            if (gender.getPalette(name) != null) {
                chosen = name;
            }
        }
        if (chosen == null) {
            chosen = defaultLook(gender, data.shiny);
        }
        if (chosen != null) {
            pokemon.setPalette(chosen);
        }
        String now = pokemon.getPalette() == null ? "" : pokemon.getPalette().getName();
        if (data.palette != null && !data.palette.isEmpty() && !data.palette.equals(now)) {
            report.changed("palette", "this form has no '" + data.palette + "' look in Pixelmon; it has '" + now + "'");
        }
        if (pokemon.isShiny() != data.shiny) {
            report.changed("shiny", data.shiny ? "this form has no shiny look in Pixelmon" : "this form only has a shiny look in Pixelmon");
        }
    }

    /** A palette by name, or its shiny or plain twin to match the wanted shininess. */
    @Nullable
    private static String pick(GenderProperties gender, String name, boolean shiny) {
        PaletteProperties palette = gender.getPalette(name);
        if (palette != null && palette.isShiny() == shiny) {
            return name;
        }
        if (shiny && gender.getPalette(name + "_shiny") != null) {
            return name + "_shiny";
        }
        if (!shiny && name.endsWith("_shiny") && gender.getPalette(name.substring(0, name.length() - 6)) != null) {
            return name.substring(0, name.length() - 6);
        }
        return palette != null ? name : null;
    }

    /**
     * A palette named by the aspects: Cobblemon gives a look-only variant (a Vivillon pattern, an Alcremie cream and
     * sweet) as aspects, and Pixelmon as one palette, such as {@code icy_snow} or {@code strawberry_vanilla_cream},
     * with {@code _shiny} on the end when shiny. Two aspects together are tried before one alone.
     */
    @Nullable
    private static String fromAspects(GenderProperties gender, MonData data, Set<String> usedAspects) {
        if (data.aspects.isEmpty()) {
            return null;
        }
        Map<String, String> byKey = looksByKey(gender, data.shiny);
        List<String> aspects = data.aspects;
        for (String first : aspects) {
            for (String second : aspects) {
                if (first.equals(second)) {
                    continue;
                }
                String name = byKey.get(ShowdownNames.id(first) + ShowdownNames.id(second));
                if (name != null) {
                    usedAspects.add(first);
                    usedAspects.add(second);
                    return name;
                }
            }
        }
        for (String aspect : aspects) {
            String name = byKey.get(ShowdownNames.id(aspect));
            if (name != null) {
                usedAspects.add(aspect);
                return name;
            }
        }
        return null;
    }

    /** This form's palettes of the wanted shininess, by name squashed to letters and digits, without "shiny". */
    private static Map<String, String> looksByKey(GenderProperties gender, boolean shiny) {
        Map<String, String> byKey = new LinkedHashMap<>();
        for (PaletteProperties palette : gender.getPalettes()) {
            if (palette.isShiny() != shiny) {
                continue;
            }
            String key = ShowdownNames.id(palette.getName());
            if (shiny && key.endsWith("shiny")) {
                key = key.substring(0, key.length() - 5);
            }
            if (!key.isEmpty()) {
                byKey.putIfAbsent(key, palette.getName());
            }
        }
        return byKey;
    }

    /** The plain look, shiny or not, for this form and gender. */
    @Nullable
    private static String defaultLook(GenderProperties gender, boolean shiny) {
        PaletteProperties plain = gender.getDefaultPalette();
        if (!shiny) {
            return plain == null ? null : plain.getName();
        }
        if (gender.getPalette(PixelmonPalettes.SHINY) != null) {
            return PixelmonPalettes.SHINY;
        }
        if (plain != null && gender.getPalette(plain.getName() + "_shiny") != null) {
            return plain.getName() + "_shiny";
        }
        for (PaletteProperties palette : gender.getPalettes()) {
            if (palette.isShiny()) {
                return palette.getName();
            }
        }
        return plain == null ? null : plain.getName();
    }

    private static void tera(Pokemon pokemon, MonData data, Report report) {
        if (data.teraType == null || data.teraType.isEmpty()) {
            return;
        }
        // find() checks the type registry; parseOrNull() would make a key for a type that doesn't exist.
        Holder<Type> found = Type.find(data.teraType.toLowerCase(Locale.ROOT));
        ResourceKey<Type> wanted = found == null ? null : found.unwrapKey().orElse(null);
        if (wanted == null || Type.MYSTERY.equals(wanted)) {
            report.changed("teraType", "Pixelmon has no " + data.teraType + " type; its Tera Type is "
                    + pokemon.getTeraType().unwrapKey().map(key -> key.location().getPath()).orElse("unchanged"));
            return;
        }
        if (!pokemon.getTeraType().is(wanted) && !pokemon.setTeraType(wanted)) {
            report.changed("teraType", "this species' Tera Type is fixed in Pixelmon; it is "
                    + pokemon.getTeraType().unwrapKey().map(key -> key.location().getPath()).orElse("unchanged"));
        }
    }

    /** For {@link PixelmonPlatform#export}: a Mon this backend made. */
    static Pokemon unwrap(Mon mon) {
        if (mon instanceof PixelmonMon pixelmonMon) {
            return pixelmonMon.pokemon();
        }
        throw new IllegalArgumentException("Not a Pixelmon Pokémon: " + mon);
    }
}
