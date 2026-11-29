package io.github.whosthatdeveloper.pebblepost.cobblemon;

import com.cobblemon.mod.common.api.abilities.Ability;
import com.cobblemon.mod.common.api.abilities.PotentialAbility;
import com.cobblemon.mod.common.api.mark.Mark;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.pokemon.feature.FlagSpeciesFeature;
import com.cobblemon.mod.common.api.pokemon.feature.IntSpeciesFeature;
import com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeature;
import com.cobblemon.mod.common.api.pokemon.feature.StringSpeciesFeature;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.api.pokemon.stats.Stats;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.IVs;
import com.cobblemon.mod.common.pokemon.Nature;
import com.cobblemon.mod.common.pokemon.OriginalTrainerType;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.pokemon.abilities.HiddenAbility;
import com.cobblemon.mod.common.pokemon.status.PersistentStatusContainer;
import io.github.whosthatdeveloper.pebblepost.format.MonData;
import io.github.whosthatdeveloper.pebblepost.format.Report;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;
import java.util.Map;

/** Cobblemon Pokémon to the neutral format. Reads only; never changes the Pokémon. */
final class CobblemonExport {

    /** Cobblemon's stats in the order of {@link MonData.Stats#NAMES}. */
    static final Stats[] STATS = {Stats.HP, Stats.ATTACK, Stats.DEFENCE, Stats.SPECIAL_ATTACK, Stats.SPECIAL_DEFENCE, Stats.SPEED};

    private CobblemonExport() {
    }

    static MonData export(Pokemon pokemon, RegistryAccess registries, String version, Report report) {
        MonData data = new MonData();
        Species species = pokemon.getSpecies();
        FormData form = pokemon.getForm();

        data.species.dex = species.getNationalPokedexNumber();
        data.species.id = CobblemonForms.showdown(species.showdownId());
        data.form = CobblemonForms.formId(pokemon);
        data.formNative = form.getName();

        data.level = pokemon.getLevel();
        data.levelExp = Math.max(0, pokemon.getExperience() - pokemon.getExperienceGroup().getExperience(pokemon.getLevel()));

        IVs ivs = pokemon.getIvs();
        int[] ivValues = new int[6];
        int[] evValues = new int[6];
        for (int i = 0; i < STATS.length; i++) {
            ivValues[i] = valueOf(ivs.get(STATS[i]));
            evValues[i] = valueOf(pokemon.getEvs().get(STATS[i]));
        }
        data.ivs = new MonData.Stats(ivValues);
        data.evs = new MonData.Stats(evValues);
        for (Map.Entry<Stat, Integer> trained : ivs.getHyperTrainedIVs().entrySet()) {
            String name = statName(trained.getKey());
            if (name == null) {
                continue;
            }
            if (trained.getValue() != null && trained.getValue() == IVs.MAX_VALUE) {
                data.hyperTrained.add(name);
            } else {
                unmapped(data, report, "hyper_training:" + name, "hyper trained to " + trained.getValue() + ", not 31");
            }
        }

        data.nature = natureName(pokemon.getNature());
        data.mintNature = pokemon.getMintedNature() == null ? null : natureName(pokemon.getMintedNature());

        Ability ability = pokemon.getAbility();
        data.ability.id = CobblemonForms.showdown(ability.getName());
        data.ability.hidden = isHidden(ability, form);

        for (Move move : pokemon.getMoveSet().getMoves()) {
            data.moves.add(new MonData.Move(CobblemonForms.showdown(move.getTemplate().getName()), move.getRaisedPpStages()));
        }

        data.friendship = pokemon.getFriendship();
        data.shiny = pokemon.getShiny();
        data.gender = switch (pokemon.getGender()) {
            case MALE -> "male";
            case FEMALE -> "female";
            default -> "none";
        };
        data.ball = pokemon.getCaughtBall().getName().getPath();

        MutableComponent nickname = pokemon.getNickname();
        if (nickname != null && !nickname.getString().isBlank()) {
            data.nickname = nickname.getString();
        }

        data.originalTrainer = trainer(pokemon);

        ItemStack held = pokemon.heldItem();
        if (!held.isEmpty()) {
            MonData.HeldItem item = new MonData.HeldItem();
            item.id = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
            item.count = held.getCount();
            DataComponentPatch patch = held.getComponentsPatch();
            if (!patch.isEmpty()) {
                item.components = DataComponentPatch.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), patch)
                        .result().map(Tag::toString).orElse(null);
            }
            data.heldItem = item;
        }

        data.size.scale = pokemon.getScaleModifier();
        data.size.growth = null;
        data.palette = null;
        data.aspects.addAll(CobblemonForms.carriedAspects(pokemon));
        data.teraType = pokemon.getTeraType().getId().getPath().toLowerCase(Locale.ROOT);
        data.gmaxFactor = pokemon.getGmaxFactor();
        data.egg = null;
        data.originalUuid = pokemon.getUuid().toString();

        MonData.Native nativeData = new MonData.Native();
        nativeData.platform = CobblemonPlatform.ID;
        nativeData.version = version;
        nativeData.snbt = pokemon.saveToNBT(registries, new CompoundTag()).toString();
        data.nativeData = nativeData;

        unmappedExtras(pokemon, data, report);
        return data;
    }

    private static void unmappedExtras(Pokemon pokemon, MonData data, Report report) {
        PersistentStatusContainer status = pokemon.getStatus();
        if (status != null) {
            unmapped(data, report, "status:" + status.getStatus().getName().getPath(), "a lasting status condition");
        }
        if (pokemon.isAlpha()) {
            unmapped(data, report, "alpha", "an alpha Pokémon");
        }
        for (Mark mark : pokemon.getMarks()) {
            unmapped(data, report, "mark:" + mark.getIdentifier().getPath(), "a mark");
        }
        if (pokemon.getActiveMark() != null) {
            unmapped(data, report, "active_mark:" + pokemon.getActiveMark().getIdentifier().getPath(), "the mark shown as its title");
        }
        if (pokemon.getMarkings().stream().anyMatch(marking -> marking != null && marking != 0)) {
            unmapped(data, report, "markings", "the PC markings");
        }
        if (pokemon.getBenchedMoves().iterator().hasNext()) {
            unmapped(data, report, "benched_moves", "moves it knew before and can relearn");
        }
        if (!pokemon.getEvolutionProxy().current().isEmpty()) {
            unmapped(data, report, "pending_evolutions", "evolutions waiting to be accepted");
        }
        if (!pokemon.getEvolutionProxy().current().progress().isEmpty()) {
            unmapped(data, report, "evolution_progress", "progress towards an evolution");
        }
        if (pokemon.getDmaxLevel() > 0) {
            unmapped(data, report, "dynamax_level:" + pokemon.getDmaxLevel(), "the Dynamax level");
        }
        if (!pokemon.getCosmeticItem().isEmpty()) {
            unmapped(data, report, "cosmetic_item:" + BuiltInRegistries.ITEM.getKey(pokemon.getCosmeticItem().getItem()), "the cosmetic item it wears");
        }
        for (SpeciesFeature feature : pokemon.getFeatures()) {
            // A counter at zero or a flag that is off carries nothing, so it is not worth a report line.
            boolean blank = (feature instanceof IntSpeciesFeature number && number.getValue() == 0)
                    || (feature instanceof FlagSpeciesFeature flag && !flag.getEnabled());
            if (!blank && !CobblemonForms.isAspectFeature(feature.getName(), pokemon)) {
                unmapped(data, report, "feature:" + feature.getName() + "=" + featureValue(feature), "a species feature that is not an aspect");
            }
        }
        if (!pokemon.getRideBoosts().isEmpty()) {
            unmapped(data, report, "ride_boosts", "riding stat boosts");
        }
        if (!pokemon.getPersistentData().isEmpty()) {
            unmapped(data, report, "persistent_data", "data other mods stored on it");
        }
    }

    private static void unmapped(MonData data, Report report, String name, String what) {
        data.unmapped.add(name);
        report.note(name, what + " has no field in the transfer format; only a Cobblemon server keeps it");
    }

    private static String featureValue(SpeciesFeature feature) {
        if (feature instanceof StringSpeciesFeature string) {
            return string.getValue();
        }
        if (feature instanceof FlagSpeciesFeature flag) {
            return Boolean.toString(flag.getEnabled());
        }
        if (feature instanceof IntSpeciesFeature number) {
            return Integer.toString(number.getValue());
        }
        return feature.saveToNBT(new CompoundTag()).toString();
    }

    private static MonData.Trainer trainer(Pokemon pokemon) {
        OriginalTrainerType type = pokemon.getOriginalTrainerType();
        String ot = pokemon.getOriginalTrainer();
        if (type == OriginalTrainerType.NONE || ot == null) {
            return null;
        }
        MonData.Trainer trainer = new MonData.Trainer();
        if (type == OriginalTrainerType.PLAYER) {
            trainer.uuid = ot;
            trainer.name = pokemon.getOriginalTrainerName() == null ? "" : pokemon.getOriginalTrainerName();
        } else {
            trainer.uuid = null;
            trainer.name = ot;
        }
        return trainer;
    }

    /** Whether its ability is the hidden one of its form: the pool entry it was given from, else any entry. */
    static boolean isHidden(Ability ability, FormData form) {
        PotentialAbility any = null;
        for (PotentialAbility potential : form.getAbilities()) {
            if (potential.getTemplate() != ability.getTemplate()) {
                continue;
            }
            if (potential.getPriority() == ability.getPriority()) {
                return potential instanceof HiddenAbility;
            }
            if (any == null || !(potential instanceof HiddenAbility)) {
                any = potential;
            }
        }
        return any instanceof HiddenAbility;
    }

    static String natureName(Nature nature) {
        return nature.getName().getPath().toLowerCase(Locale.ROOT);
    }

    private static int valueOf(Integer value) {
        return value == null ? 0 : value;
    }

    private static String statName(Stat stat) {
        for (int i = 0; i < STATS.length; i++) {
            if (STATS[i] == stat) {
                return MonData.Stats.NAMES[i];
            }
        }
        return null;
    }
}
