package io.github.whosthatdeveloper.pebblepost.cobblemon;

import com.cobblemon.mod.common.api.pokemon.aspect.AspectProvider;
import com.cobblemon.mod.common.api.pokemon.feature.AbstractChoiceSpeciesFeatureProvider;
import com.cobblemon.mod.common.api.pokemon.feature.FlagSpeciesFeature;
import com.cobblemon.mod.common.api.pokemon.feature.FlagSpeciesFeatureProvider;
import com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeature;
import com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeatureProvider;
import com.cobblemon.mod.common.api.pokemon.feature.SpeciesFeatures;
import com.cobblemon.mod.common.api.pokemon.feature.StringSpeciesFeature;
import com.cobblemon.mod.common.pokemon.FormData;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import net.minecraft.core.RegistryAccess;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Forms and aspects. Cobblemon picks a Pokémon's form from its aspects (the last form of its species whose aspects
 * it all has), and most aspects come from species features: a flag such as {@code alolan}, or a choice such as
 * {@code bull_breed=blaze} giving {@code blaze-breed}. So a form is set by turning on the features that give its
 * aspects; setting the form directly would not survive a reload.
 */
final class CobblemonForms {

    /** Labels and aspects of forms that only exist in battle or for a moment; never set on an arriving Pokémon. */
    private static final Set<String> TEMPORARY = Set.of("mega", "mega_x", "mega_y", "gmax", "primal", "ultra_burst",
            "eternamax", "totem");

    /** Aspects Cobblemon works out from other fields, so they are never exported as aspects. */
    private static final Set<String> COMPUTED = Set.of("shiny", "male", "female", "genderless", "alpha");

    private CobblemonForms() {
    }

    /** A feature value that gives an aspect. */
    record Variant(String key, String value, boolean flag) {
        void apply(Pokemon pokemon) {
            if (flag) {
                new FlagSpeciesFeature(key, Boolean.parseBoolean(value)).apply(pokemon);
            } else {
                new StringSpeciesFeature(key, value).apply(pokemon);
            }
        }
    }

    static String showdown(String raw) {
        return raw == null ? "" : raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    static boolean isBase(Species species, FormData form) {
        return form.formOnlyShowdownId().equals(species.getStandardForm().formOnlyShowdownId());
    }

    /** The Showdown forme id: {@code ""} for the base form. */
    static String formId(Pokemon pokemon) {
        FormData form = pokemon.getForm();
        return isBase(pokemon.getSpecies(), form) ? "" : showdown(form.getName());
    }

    static boolean isTemporary(FormData form) {
        for (String label : form.getLabels()) {
            if (TEMPORARY.contains(label.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        for (String aspect : form.getAspects()) {
            if (TEMPORARY.contains(aspect.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    static FormData findForm(Species species, String showdownForme) {
        String wanted = showdown(showdownForme);
        if (wanted.isEmpty()) {
            return species.getStandardForm();
        }
        for (FormData form : species.getForms()) {
            if (form.formOnlyShowdownId().equals(wanted)) {
                return form;
            }
        }
        return null;
    }

    /** The feature value of this Pokémon's species that gives the aspect, or null if none does. */
    @Nullable
    static Variant variantFor(Species species, String aspect) {
        for (SpeciesFeatureProvider<?> provider : SpeciesFeatures.getFeaturesFor(species)) {
            if (provider instanceof FlagSpeciesFeatureProvider flag) {
                if (flag.isAspect() && !flag.getKeys().isEmpty() && flag.getKeys().getFirst().equals(aspect)) {
                    return new Variant(flag.getKeys().getFirst(), "true", true);
                }
            } else if (provider instanceof AbstractChoiceSpeciesFeatureProvider<?> choice && choice.isAspect()) {
                for (String value : choice.examples()) {
                    StringSpeciesFeature feature = choice.fromString(value);
                    if (feature != null && aspect.equals(choice.getAspect(feature))) {
                        return new Variant(feature.getName(), feature.getValue(), false);
                    }
                }
            }
        }
        return null;
    }

    /**
     * Many Showdown formes (Vivillon's patterns, Flabébé's colours) are only a look in Cobblemon: a choice feature
     * rather than a form. This finds the choice whose value is that forme id, or null.
     */
    @Nullable
    static Variant lookFor(Species species, String showdownForme) {
        String wanted = showdown(showdownForme);
        if (wanted.isEmpty()) {
            return null;
        }
        for (SpeciesFeatureProvider<?> provider : SpeciesFeatures.getFeaturesFor(species)) {
            if (provider instanceof AbstractChoiceSpeciesFeatureProvider<?> choice && choice.isAspect()) {
                for (String value : choice.examples()) {
                    if (showdown(value).equals(wanted)) {
                        StringSpeciesFeature feature = choice.fromString(value);
                        if (feature != null) {
                            return new Variant(feature.getName(), feature.getValue(), false);
                        }
                    }
                }
            }
        }
        return null;
    }

    /** Applies a look, tried on a copy first; true if it took without changing the form. */
    static boolean applyLook(Pokemon pokemon, Variant variant, RegistryAccess registries) {
        Pokemon trial = pokemon.clone(false, registries);
        variant.apply(trial);
        if (!trial.getForm().equals(pokemon.getForm()) || !hasValue(trial, variant)) {
            return false;
        }
        variant.apply(pokemon);
        return hasValue(pokemon, variant);
    }

    private static boolean hasValue(Pokemon pokemon, Variant variant) {
        SpeciesFeature feature = pokemon.getFeature(variant.key());
        return feature instanceof StringSpeciesFeature string && string.getValue().equals(variant.value());
    }

    /**
     * Turns on the features that give the form's aspects, tried on a copy first. True if the Pokémon now has that
     * form; false (and the Pokémon unchanged) if its features can't give it.
     */
    static boolean applyForm(Pokemon pokemon, FormData target, RegistryAccess registries) {
        if (pokemon.getForm().formOnlyShowdownId().equals(target.formOnlyShowdownId())) {
            return true;
        }
        Pokemon trial = pokemon.clone(false, registries);
        List<Variant> plan = new ArrayList<>();
        for (String aspect : target.getAspects()) {
            if (trial.getAspects().contains(aspect)) {
                continue;
            }
            Variant variant = variantFor(pokemon.getSpecies(), aspect);
            if (variant == null) {
                return false;
            }
            variant.apply(trial);
            plan.add(variant);
        }
        if (!trial.getForm().formOnlyShowdownId().equals(target.formOnlyShowdownId())) {
            return false;
        }
        for (Variant variant : plan) {
            variant.apply(pokemon);
        }
        return pokemon.getForm().formOnlyShowdownId().equals(target.formOnlyShowdownId());
    }

    /**
     * Sets one aspect through the feature that gives it, if that doesn't change the form. True if the Pokémon now has
     * it.
     */
    static boolean applyAspect(Pokemon pokemon, String aspect, RegistryAccess registries) {
        if (pokemon.getAspects().contains(aspect)) {
            return true;
        }
        Variant variant = variantFor(pokemon.getSpecies(), aspect);
        if (variant == null) {
            return false;
        }
        Pokemon trial = pokemon.clone(false, registries);
        variant.apply(trial);
        if (!trial.getAspects().contains(aspect) || !trial.getForm().equals(pokemon.getForm())) {
            return false;
        }
        variant.apply(pokemon);
        return pokemon.getAspects().contains(aspect);
    }

    /**
     * The aspects worth carrying: those that come from the species' features, plus forced ones, without the form's
     * own aspects and without the ones worked out from shininess, gender or alpha status.
     */
    static List<String> carriedAspects(Pokemon pokemon) {
        Set<String> out = new LinkedHashSet<>();
        for (SpeciesFeatureProvider<?> provider : SpeciesFeatures.getFeaturesFor(pokemon.getSpecies())) {
            if (provider instanceof AspectProvider aspects) {
                out.addAll(aspects.provide(pokemon));
            }
        }
        out.addAll(pokemon.getForcedAspects());
        out.removeAll(pokemon.getForm().getAspects());
        out.removeAll(COMPUTED);
        return new ArrayList<>(out);
    }

    /** Whether a feature of this Pokémon shows up as an aspect (so it travels in {@code aspects}). */
    static boolean isAspectFeature(String featureName, Pokemon pokemon) {
        SpeciesFeatureProvider<?> provider = SpeciesFeatures.getFeature(featureName);
        if (provider instanceof FlagSpeciesFeatureProvider flag) {
            return flag.isAspect();
        }
        if (provider instanceof AbstractChoiceSpeciesFeatureProvider<?> choice) {
            return choice.isAspect();
        }
        return provider instanceof AspectProvider aspects && !aspects.provide(pokemon).isEmpty();
    }
}
