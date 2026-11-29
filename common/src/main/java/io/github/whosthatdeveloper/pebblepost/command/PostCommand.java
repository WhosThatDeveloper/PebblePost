package io.github.whosthatdeveloper.pebblepost.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.whosthatdeveloper.pebblepost.Lang;
import io.github.whosthatdeveloper.pebblepost.PebblePost;
import io.github.whosthatdeveloper.pebblepost.config.PostConfig;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.github.whosthatdeveloper.pebblepost.format.MonData;
import io.github.whosthatdeveloper.pebblepost.format.Report;
import io.github.whosthatdeveloper.pebblepost.menu.Menus;
import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import io.github.whosthatdeveloper.pebblepost.platform.Platform;
import io.github.whosthatdeveloper.pebblepost.platform.Platforms;
import io.github.whosthatdeveloper.pebblepost.platform.Refusal;
import io.github.whosthatdeveloper.pebblepost.post.Envelope;
import io.github.whosthatdeveloper.pebblepost.post.Keys;
import io.github.whosthatdeveloper.pebblepost.post.Ledger;
import io.github.whosthatdeveloper.pebblepost.post.Parcel;
import io.github.whosthatdeveloper.pebblepost.post.PostOffice;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * {@code /pebblepost}: the menu, {@code send} and {@code inbox} for players; {@code status}, {@code key},
 * {@code trust}, {@code imports}, {@code inspect}, {@code ledger}, {@code migrate} and {@code reload} for admins.
 * Permission levels come from the config.
 */
public final class PostCommand {

    private PostCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("pebblepost")
                .requires(source -> source.hasPermission(PostConfig.playerLevel()))
                .executes(context -> player(context, Menus::main))
                .then(Commands.literal("send").executes(context -> player(context, Menus::sendParty)))
                .then(Commands.literal("inbox").executes(context -> player(context, p -> Menus.inbox(p, 0))))
                .then(admin("status").executes(PostCommand::status))
                .then(admin("key").executes(PostCommand::key))
                .then(admin("trust")
                        .then(Commands.literal("list").executes(PostCommand::trustList))
                        .then(Commands.literal("add")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .then(Commands.argument("key", StringArgumentType.greedyString()).executes(PostCommand::trustAdd))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                PostConfig.trusted().stream().map(PostConfig.Trusted::name).toList(), builder))
                                        .executes(PostCommand::trustRemove))))
                .then(admin("imports")
                        .executes(context -> imports(context, null))
                        .then(Commands.literal("on").executes(context -> imports(context, true)))
                        .then(Commands.literal("off").executes(context -> imports(context, false))))
                .then(admin("inspect")
                        .executes(PostCommand::inspectAll)
                        .then(Commands.argument("file", StringArgumentType.greedyString()).executes(PostCommand::inspect)))
                .then(admin("ledger")
                        .then(Commands.literal("show").then(Commands.argument("id", StringArgumentType.word()).executes(PostCommand::ledgerShow)))
                        .then(Commands.literal("release").then(Commands.argument("id", StringArgumentType.word()).executes(PostCommand::ledgerRelease)))
                        .then(Commands.literal("pending").executes(PostCommand::ledgerPending)))
                .then(admin("migrate")
                        .then(Commands.literal("export")
                                .then(Commands.literal("all").executes(context -> migrateExport(context, null)))
                                .then(Commands.argument("players", GameProfileArgument.gameProfile())
                                        .executes(context -> migrateExport(context, GameProfileArgument.getGameProfiles(context, "players")))))
                        .then(Commands.literal("import").executes(PostCommand::migrateImport)))
                .then(admin("reload").executes(PostCommand::reload))
                .then(admin("dump")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("slot", IntegerArgumentType.integer(1, 6)).executes(PostCommand::dump))));
        dispatcher.register(root);
    }

    /** Prints a party Pokémon in the transfer format, as a parcel would carry it (without the native data). */
    private static int dump(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        int slot = IntegerArgumentType.getInteger(context, "slot");
        Platform platform = Platforms.get();
        if (platform == null) {
            return fail(context, Lang.tr("pebblepost.refuse.no_platform"));
        }
        Mon mon = platform.store(player).party().get(slot - 1);
        if (mon == null) {
            return fail(context, Lang.tr("pebblepost.gui.empty"));
        }
        Report report = new Report();
        MonData data = platform.export(mon, report);
        data.nativeData = null;
        String json = Envelope.GSON.toJson(data);
        PebblePost.LOGGER.info("dump {} slot {}: {}", player.getGameProfile().getName(), slot, json);
        report.lines().forEach(line -> PebblePost.LOGGER.info("dump {} slot {} report: {}", player.getGameProfile().getName(), slot, line));
        ok(context, Component.literal(json).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> admin(String name) {
        return Commands.literal(name).requires(source -> source.hasPermission(PostConfig.adminLevel()));
    }

    private interface PlayerAction {
        void run(ServerPlayer player);
    }

    private static int player(CommandContext<CommandSourceStack> context, PlayerAction action) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        if (office(context) == null) {
            return 0;
        }
        action.run(player);
        return 1;
    }

    private static PostOffice office(CommandContext<CommandSourceStack> context) {
        PostOffice office = PostOffice.get();
        if (office == null) {
            context.getSource().sendFailure(Lang.tr("pebblepost.refuse.no_platform"));
        }
        return office;
    }

    private static void ok(CommandContext<CommandSourceStack> context, Component message, boolean broadcast) {
        context.getSource().sendSuccess(() -> message, broadcast);
    }

    private static int fail(CommandContext<CommandSourceStack> context, Component message) {
        context.getSource().sendFailure(message);
        return 0;
    }

    // Admin

    private static int status(CommandContext<CommandSourceStack> context) {
        PostOffice office = office(context);
        if (office == null) {
            return 0;
        }
        ok(context, office.describe(), false);
        return 1;
    }

    private static int key(CommandContext<CommandSourceStack> context) {
        PostOffice office = office(context);
        if (office == null) {
            return 0;
        }
        String key = office.keys().publicText();
        String trustLine = "/pebblepost trust add " + PostConfig.serverName().replaceAll("[^A-Za-z0-9_.+-]", "_") + " " + key;
        MutableComponent keyText = Component.literal(key).withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, trustLine))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Lang.tr("pebblepost.key.copy"))));
        ok(context, Lang.tr("pebblepost.key", PostConfig.serverName(), office.keys().fingerprint()).append(keyText), false);
        ok(context, Lang.tr("pebblepost.key.how").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int trustList(CommandContext<CommandSourceStack> context) {
        List<PostConfig.Trusted> trusted = PostConfig.trusted();
        if (trusted.isEmpty()) {
            ok(context, Lang.tr("pebblepost.trust.none"), false);
            return 0;
        }
        for (PostConfig.Trusted entry : trusted) {
            String fingerprint;
            try {
                fingerprint = Keys.fingerprint(Keys.canonical(entry.key()));
            } catch (GeneralSecurityException e) {
                fingerprint = "invalid: " + e.getMessage();
            }
            String shown = fingerprint;
            ok(context, Lang.tr("pebblepost.trust.entry", entry.name(), shown), false);
        }
        return trusted.size();
    }

    private static int trustAdd(CommandContext<CommandSourceStack> context) {
        String name = StringArgumentType.getString(context, "name");
        String key;
        try {
            key = Keys.canonical(StringArgumentType.getString(context, "key"));
        } catch (GeneralSecurityException e) {
            return fail(context, Lang.tr("pebblepost.trust.bad_key", e.getMessage()));
        }
        List<PostConfig.Trusted> trusted = new ArrayList<>(PostConfig.trusted());
        trusted.removeIf(entry -> entry.name().equalsIgnoreCase(name) || keyEquals(entry.key(), key));
        trusted.add(new PostConfig.Trusted(name, key));
        PostConfig.setTrusted(trusted);
        String fingerprint = Keys.fingerprint(key);
        PostOffice office = PostOffice.get();
        if (office != null && office.keys().publicText().equals(key)) {
            ok(context, Lang.tr("pebblepost.trust.own_key").withStyle(ChatFormatting.GOLD), false);
        }
        ok(context, Lang.tr("pebblepost.trust.added", name, fingerprint), true);
        return 1;
    }

    private static boolean keyEquals(String a, String b) {
        try {
            return Keys.canonical(a).equals(Keys.canonical(b));
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private static int trustRemove(CommandContext<CommandSourceStack> context) {
        String name = StringArgumentType.getString(context, "name");
        List<PostConfig.Trusted> trusted = new ArrayList<>(PostConfig.trusted());
        if (!trusted.removeIf(entry -> entry.name().equalsIgnoreCase(name))) {
            return fail(context, Lang.tr("pebblepost.trust.unknown", name));
        }
        PostConfig.setTrusted(trusted);
        ok(context, Lang.tr("pebblepost.trust.removed", name), true);
        return 1;
    }

    private static int imports(CommandContext<CommandSourceStack> context, Boolean enable) {
        if (enable != null) {
            PostConfig.setImportsEnabled(enable);
            if (enable && PostConfig.trusted().isEmpty()) {
                ok(context, Lang.tr("pebblepost.imports.no_keys").withStyle(ChatFormatting.GOLD), false);
            }
        }
        ok(context, Lang.tr(PostConfig.importsEnabled() ? "pebblepost.imports.on" : "pebblepost.imports.off"), enable != null);
        return PostConfig.importsEnabled() ? 1 : 0;
    }

    private static int inspectAll(CommandContext<CommandSourceStack> context) {
        PostOffice office = office(context);
        if (office == null) {
            return 0;
        }
        List<PostOffice.Letter> letters = office.letters();
        ok(context, Lang.tr("pebblepost.inspect.count", letters.size(), office.show(office.inbox())), false);
        int shown = 0;
        for (PostOffice.Letter letter : letters) {
            if (shown++ >= 20) {
                ok(context, Lang.tr("pebblepost.gui.and_more", letters.size() - 20), false);
                break;
            }
            ok(context, line(office, letter), false);
        }
        return letters.size();
    }

    private static Component line(PostOffice office, PostOffice.Letter letter) {
        String file = office.inbox().relativize(letter.file()).toString().replace('\\', '/');
        MutableComponent name = Component.literal(file).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/pebblepost inspect " + file)));
        if (letter.problem() != null) {
            return name.append(Component.literal(" - ").append(letter.problem().reason()).withStyle(ChatFormatting.RED));
        }
        Parcel parcel = letter.parcel();
        String trusted = office.trustedName(letter.opened());
        return name.append(Component.literal(" - " + parcel.kind + ", " + parcel.entries.size() + " for " + parcel.recipient.name + " from "
                + parcel.origin.server + " (" + (trusted == null ? "untrusted key " + letter.opened().keyFingerprint() : trusted) + ")")
                .withStyle(trusted == null ? ChatFormatting.RED : ChatFormatting.GRAY));
    }

    /** A dry run of a claim: every check, and what each Pokémon would become here. Changes nothing. */
    private static int inspect(CommandContext<CommandSourceStack> context) {
        PostOffice office = office(context);
        if (office == null) {
            return 0;
        }
        String file = StringArgumentType.getString(context, "file");
        PostOffice.Letter letter = office.find(file).orElse(null);
        if (letter == null) {
            return fail(context, Lang.tr("pebblepost.refuse.letter_gone"));
        }
        ok(context, line(office, letter), false);
        if (letter.parcel() == null) {
            return 0;
        }
        Parcel parcel = letter.parcel();
        try {
            office.check(letter, UUID.fromString(parcel.recipient.uuid), parcel.recipient.name);
            ok(context, Lang.tr("pebblepost.inspect.claimable").withStyle(ChatFormatting.GREEN), false);
        } catch (Refusal refusal) {
            ok(context, Lang.tr("pebblepost.inspect.not_claimable", refusal.reason()).withStyle(ChatFormatting.RED), false);
        } catch (IllegalArgumentException e) {
            ok(context, Lang.tr("pebblepost.refuse.malformed").withStyle(ChatFormatting.RED), false);
        }
        try {
            int shown = 0;
            for (PostOffice.Arrival arrival : office.prepare(parcel)) {
                if (shown++ >= 10) {
                    ok(context, Lang.tr("pebblepost.gui.and_more", parcel.entries.size() - 10), false);
                    break;
                }
                String species = arrival.entry().mon.species.id + (arrival.entry().mon.form.isEmpty() ? "" : "-" + arrival.entry().mon.form);
                Component head = arrival.refusal() == null
                        ? Component.literal(species + ": " + arrival.report().lines().size() + " lines").withStyle(ChatFormatting.WHITE)
                        : Component.literal(species + ": ").append(arrival.refusal().reason()).withStyle(ChatFormatting.RED);
                ok(context, head, false);
                arrival.report().lines().forEach(l -> ok(context, Component.literal("  " + l).withStyle(ChatFormatting.GRAY), false));
            }
        } catch (Refusal refusal) {
            return fail(context, refusal.reason());
        }
        return 1;
    }

    private static int ledgerShow(CommandContext<CommandSourceStack> context) {
        PostOffice office = office(context);
        if (office == null) {
            return 0;
        }
        String id = StringArgumentType.getString(context, "id");
        try {
            Ledger.Claim claim = office.ledger().get(id);
            if (claim == null) {
                ok(context, Lang.tr("pebblepost.ledger.none", id), false);
                return 0;
            }
            ok(context, Lang.tr("pebblepost.ledger.entry", claim.id(), claim.state().name().toLowerCase(), claim.playerName(), claim.server(),
                    PostOffice.date(claim.at())), false);
            return 1;
        } catch (IOException e) {
            return fail(context, Lang.tr("pebblepost.refuse.ledger_failed"));
        }
    }

    private static int ledgerPending(CommandContext<CommandSourceStack> context) {
        PostOffice office = office(context);
        if (office == null) {
            return 0;
        }
        List<Ledger.Claim> pending = office.ledger().pending();
        ok(context, Lang.tr("pebblepost.ledger.pending", pending.size()), false);
        for (Ledger.Claim claim : pending) {
            ok(context, Lang.tr("pebblepost.ledger.entry", claim.id(), "pending", claim.playerName(), claim.server(), PostOffice.date(claim.at())), false);
        }
        return pending.size();
    }

    private static int ledgerRelease(CommandContext<CommandSourceStack> context) {
        PostOffice office = office(context);
        if (office == null) {
            return 0;
        }
        String id = StringArgumentType.getString(context, "id");
        try {
            Ledger.Claim claim = office.ledger().get(id);
            if (claim == null) {
                return fail(context, Lang.tr("pebblepost.ledger.none", id));
            }
            if (claim.state() != Ledger.State.PENDING) {
                // Releasing a finished claim would let the same Pokémon be claimed twice.
                return fail(context, Lang.tr("pebblepost.ledger.not_pending", id));
            }
            office.ledger().release(id, context.getSource().getTextName());
            ok(context, Lang.tr("pebblepost.ledger.released", id), true);
            PebblePost.LOGGER.warn("{} released claim {} in the ledger", context.getSource().getTextName(), id);
            return 1;
        } catch (IOException e) {
            return fail(context, Lang.tr("pebblepost.refuse.ledger_failed"));
        }
    }

    private static int migrateExport(CommandContext<CommandSourceStack> context, Collection<com.mojang.authlib.GameProfile> profiles) {
        PostOffice office = office(context);
        if (office == null) {
            return 0;
        }
        List<UUID> players = profiles == null ? office.knownPlayers() : profiles.stream().map(com.mojang.authlib.GameProfile::getId).toList();
        ok(context, Lang.tr("pebblepost.migrate.exporting", players.size()), false);
        try {
            PostOffice.ExportSummary summary = office.exportMigration(players);
            ok(context, Lang.tr("pebblepost.migrate.exported", summary.players(), summary.pokemon(), office.show(summary.folder()), summary.failed()), true);
            ok(context, Lang.tr("pebblepost.migrate.export_note").withStyle(ChatFormatting.GOLD), false);
            return summary.players();
        } catch (Refusal refusal) {
            return fail(context, refusal.reason());
        }
    }

    private static int migrateImport(CommandContext<CommandSourceStack> context) {
        PostOffice office = office(context);
        if (office == null) {
            return 0;
        }
        try {
            PostOffice.ImportSummary summary = office.importMigrations();
            ok(context, Lang.tr("pebblepost.migrate.imported", summary.parcels(), summary.pokemon(), summary.refusedPokemon()), true);
            int shown = 0;
            for (String problem : summary.problems()) {
                if (shown++ >= 15) {
                    ok(context, Lang.tr("pebblepost.gui.and_more", summary.problems().size() - 15), false);
                    break;
                }
                ok(context, Component.literal("  " + problem).withStyle(ChatFormatting.RED), false);
            }
            return summary.parcels();
        } catch (Refusal refusal) {
            return fail(context, refusal.reason());
        }
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        PostOffice office = office(context);
        if (office == null) {
            return 0;
        }
        try {
            office.reload();
            ok(context, Lang.tr("pebblepost.reloaded"), false);
            return 1;
        } catch (IOException e) {
            return fail(context, Component.literal(e.getMessage()));
        }
    }
}
