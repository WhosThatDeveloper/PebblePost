package io.github.whosthatdeveloper.pebblepost.menu;

import io.github.whosthatdeveloper.pebblepost.Lang;
import io.github.whosthatdeveloper.pebblepost.config.PostConfig;
import io.github.whosthatdeveloper.pebblepost.format.MonData;
import io.github.whosthatdeveloper.pebblepost.format.Report;
import io.github.whosthatdeveloper.pebblepost.platform.Mon;
import io.github.whosthatdeveloper.pebblepost.platform.Platform;
import io.github.whosthatdeveloper.pebblepost.platform.Platforms;
import io.github.whosthatdeveloper.pebblepost.platform.Refusal;
import io.github.whosthatdeveloper.pebblepost.platform.Store;
import io.github.whosthatdeveloper.pebblepost.post.Parcel;
import io.github.whosthatdeveloper.pebblepost.post.PostOffice;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The chest menus: the post office, picking a Pokémon to send, confirming, the inbox, and a parcel's contents.
 * Vanilla chest screens, so players need nothing installed. Every button re-checks everything on the server when it is
 * clicked: what a menu showed a moment ago is never trusted.
 */
public final class Menus {

    private static final int PER_PAGE = 45;

    private Menus() {
    }

    // The post office

    public static void main(ServerPlayer player) {
        PostOffice office = office(player);
        if (office == null) {
            return;
        }
        PickerMenu.Builder menu = new PickerMenu.Builder(3);
        menu.button(11, named(new ItemStack(Items.FEATHER), Lang.tr("pebblepost.gui.send"),
                Lang.tr("pebblepost.gui.send.desc1").withStyle(ChatFormatting.GRAY),
                Lang.tr("pebblepost.gui.send.desc2").withStyle(ChatFormatting.GRAY)), Menus::sendParty);
        menu.item(13, named(new ItemStack(Items.BOOK), Lang.tr("pebblepost.gui.help"),
                Lang.tr("pebblepost.gui.help1").withStyle(ChatFormatting.GRAY),
                Lang.tr("pebblepost.gui.help2").withStyle(ChatFormatting.GRAY),
                Lang.tr("pebblepost.gui.help3").withStyle(ChatFormatting.GRAY),
                Lang.tr("pebblepost.gui.help4", PostConfig.serverName()).withStyle(ChatFormatting.DARK_GRAY)));
        int waiting = office.lettersFor(player.getUUID(), player.getGameProfile().getName()).size();
        menu.button(15, named(new ItemStack(Items.CHEST, Math.max(1, Math.min(64, waiting))), Lang.tr("pebblepost.gui.inbox"),
                Lang.tr("pebblepost.gui.inbox.desc", waiting).withStyle(ChatFormatting.GRAY),
                (PostConfig.importsEnabled() ? Lang.tr("pebblepost.gui.imports_on").withStyle(ChatFormatting.GREEN)
                        : Lang.tr("pebblepost.gui.imports_off").withStyle(ChatFormatting.RED))), p -> inbox(p, 0));
        menu.button(22, named(new ItemStack(Items.BARRIER), Lang.tr("pebblepost.gui.close")), ServerPlayer::closeContainer);
        open(player, menu, Lang.tr("pebblepost.gui.title"));
    }

    // Choosing a Pokémon to send

    public static void sendParty(ServerPlayer player) {
        PostOffice office = office(player);
        Platform platform = Platforms.get();
        if (office == null || platform == null) {
            return;
        }
        Store store = platform.store(player);
        PickerMenu.Builder menu = new PickerMenu.Builder(3);
        menu.item(4, named(new ItemStack(Items.FEATHER), Lang.tr("pebblepost.gui.send"),
                Lang.tr("pebblepost.gui.send.pick").withStyle(ChatFormatting.GRAY)));
        List<Mon> party = store.party();
        for (int i = 0; i < Store.PARTY_SIZE; i++) {
            int slot = 10 + i + (i >= 3 ? 1 : 0);
            Mon mon = i < party.size() ? party.get(i) : null;
            if (mon == null) {
                menu.item(slot, named(new ItemStack(Items.LIGHT_GRAY_STAINED_GLASS_PANE), Lang.tr("pebblepost.gui.empty")));
            } else {
                sendButton(menu, slot, office, player, mon);
            }
        }
        if (PostConfig.sendPc() && store.pcBoxes() > 0) {
            menu.button(26, named(new ItemStack(Items.ENDER_CHEST), Lang.tr("pebblepost.gui.pc")), p -> sendPc(p, 0));
        }
        menu.button(18, named(new ItemStack(Items.OAK_DOOR), Lang.tr("pebblepost.gui.back")), Menus::main);
        menu.button(22, named(new ItemStack(Items.BARRIER), Lang.tr("pebblepost.gui.close")), ServerPlayer::closeContainer);
        open(player, menu, Lang.tr("pebblepost.gui.send.title"));
    }

    public static void sendPc(ServerPlayer player, int box) {
        PostOffice office = office(player);
        Platform platform = Platforms.get();
        if (office == null || platform == null || !PostConfig.sendPc()) {
            return;
        }
        Store store = platform.store(player);
        int boxes = store.pcBoxes();
        if (boxes <= 0) {
            return;
        }
        int current = Math.floorMod(box, boxes);
        PickerMenu.Builder menu = new PickerMenu.Builder(6);
        List<Mon> contents = store.pcBox(current);
        for (int i = 0; i < Store.BOX_SIZE; i++) {
            int slot = (i / 6) * 9 + (i % 6) + 1;
            Mon mon = i < contents.size() ? contents.get(i) : null;
            if (mon != null) {
                sendButton(menu, slot, office, player, mon);
            }
        }
        menu.button(45, named(new ItemStack(Items.ARROW), Lang.tr("pebblepost.gui.previous")), p -> sendPc(p, current - 1));
        menu.button(48, named(new ItemStack(Items.OAK_DOOR), Lang.tr("pebblepost.gui.back")), Menus::sendParty);
        menu.item(49, named(new ItemStack(Items.CHEST), Lang.tr("pebblepost.gui.box", current + 1, boxes)));
        menu.button(50, named(new ItemStack(Items.BARRIER), Lang.tr("pebblepost.gui.close")), ServerPlayer::closeContainer);
        menu.button(53, named(new ItemStack(Items.ARROW), Lang.tr("pebblepost.gui.next")), p -> sendPc(p, current + 1));
        open(player, menu, Lang.tr("pebblepost.gui.box_title", current + 1));
    }

    private static void sendButton(PickerMenu.Builder menu, int slot, PostOffice office, ServerPlayer player, Mon mon) {
        Component refusal = null;
        try {
            office.checkSend(player, mon.uuid());
        } catch (Refusal r) {
            refusal = r.reason();
        }
        List<Component> lore = new ArrayList<>(summary(mon));
        UUID uuid = mon.uuid();
        if (refusal == null) {
            lore.add(Lang.tr("pebblepost.gui.click_to_send").withStyle(ChatFormatting.GREEN));
            menu.button(slot, named(mon.icon(), mon.name(), lore.toArray(Component[]::new)), p -> confirmSend(p, uuid));
        } else {
            Component why = refusal;
            lore.add(Lang.tr("pebblepost.gui.cant_send", why).withStyle(ChatFormatting.RED));
            menu.button(slot, named(mon.icon(), mon.name(), lore.toArray(Component[]::new)),
                    p -> p.sendSystemMessage(why.copy().withStyle(ChatFormatting.RED)));
        }
    }

    static void confirmSend(ServerPlayer player, UUID uuid) {
        PostOffice office = office(player);
        if (office == null) {
            return;
        }
        Mon mon;
        try {
            mon = office.checkSend(player, uuid);
        } catch (Refusal refusal) {
            refuse(player, refusal);
            return;
        }
        PickerMenu.Builder menu = new PickerMenu.Builder(3);
        List<Component> lore = new ArrayList<>(summary(mon));
        menu.item(13, named(mon.icon(), mon.name(), lore.toArray(Component[]::new)));
        menu.button(11, named(new ItemStack(Items.LIME_CONCRETE), Lang.tr("pebblepost.gui.confirm_send"),
                Lang.tr("pebblepost.gui.confirm_send1").withStyle(ChatFormatting.GOLD),
                Lang.tr("pebblepost.gui.confirm_send2").withStyle(ChatFormatting.GRAY),
                Lang.tr("pebblepost.gui.confirm_send3").withStyle(ChatFormatting.GRAY)), p -> doSend(p, uuid));
        menu.button(15, named(new ItemStack(Items.RED_CONCRETE), Lang.tr("pebblepost.gui.keep")), Menus::sendParty);
        open(player, menu, Lang.tr("pebblepost.gui.confirm_title"));
    }

    private static void doSend(ServerPlayer player, UUID uuid) {
        PostOffice office = office(player);
        if (office == null) {
            return;
        }
        player.closeContainer();
        try {
            Mon mon = office.checkSend(player, uuid);
            Component name = mon.name().copy();
            Path file = office.send(player, uuid);
            player.sendSystemMessage(Lang.tr("pebblepost.sent", name).withStyle(ChatFormatting.GREEN));
            player.sendSystemMessage(Lang.tr("pebblepost.sent.next", file.getFileName().toString()).withStyle(ChatFormatting.GRAY));
        } catch (Refusal refusal) {
            refuse(player, refusal);
        }
    }

    // The inbox

    public static void inbox(ServerPlayer player, int page) {
        PostOffice office = office(player);
        if (office == null) {
            return;
        }
        String name = player.getGameProfile().getName();
        List<PostOffice.Letter> letters = office.lettersFor(player.getUUID(), name);
        int pages = Math.max(1, (letters.size() + PER_PAGE - 1) / PER_PAGE);
        int current = Math.floorMod(page, pages);
        PickerMenu.Builder menu = new PickerMenu.Builder(6);
        for (int i = 0; i < PER_PAGE; i++) {
            int index = current * PER_PAGE + i;
            if (index >= letters.size()) {
                break;
            }
            PostOffice.Letter letter = letters.get(index);
            Parcel parcel = letter.parcel();
            List<Component> lore = new ArrayList<>(parcelLines(office, letter));
            Component status;
            boolean ok;
            try {
                office.check(letter, player.getUUID(), name);
                status = Lang.tr("pebblepost.gui.click_to_open").withStyle(ChatFormatting.GREEN);
                ok = true;
            } catch (Refusal refusal) {
                status = Lang.tr("pebblepost.gui.cant_claim", refusal.reason()).withStyle(ChatFormatting.RED);
                ok = false;
            }
            lore.add(status);
            ItemStack icon = parcel.entries.size() == 1 ? new ItemStack(ok ? Items.PAPER : Items.MAP) : new ItemStack(Items.CHEST);
            Component title = parcel.entries.size() == 1 ? Component.literal(display(parcel.entries.getFirst().mon))
                    : Lang.tr("pebblepost.gui.parcel_many", parcel.entries.size());
            String file = office.inbox().relativize(letter.file()).toString();
            menu.button(i, named(icon, title, lore.toArray(Component[]::new)), p -> contents(p, file));
        }
        if (letters.isEmpty()) {
            menu.item(22, named(new ItemStack(Items.LIGHT_GRAY_STAINED_GLASS_PANE), Lang.tr("pebblepost.gui.inbox_empty"),
                    Lang.tr("pebblepost.gui.inbox_empty.desc").withStyle(ChatFormatting.GRAY)));
        }
        if (pages > 1) {
            menu.button(45, named(new ItemStack(Items.ARROW), Lang.tr("pebblepost.gui.previous")), p -> inbox(p, current - 1));
            menu.button(53, named(new ItemStack(Items.ARROW), Lang.tr("pebblepost.gui.next")), p -> inbox(p, current + 1));
        }
        menu.button(48, named(new ItemStack(Items.OAK_DOOR), Lang.tr("pebblepost.gui.back")), Menus::main);
        menu.item(49, named(new ItemStack(Items.CHEST), Lang.tr("pebblepost.gui.inbox"),
                (PostConfig.importsEnabled() ? Lang.tr("pebblepost.gui.imports_on").withStyle(ChatFormatting.GREEN)
                        : Lang.tr("pebblepost.gui.imports_off").withStyle(ChatFormatting.RED))));
        menu.button(50, named(new ItemStack(Items.BARRIER), Lang.tr("pebblepost.gui.close")), ServerPlayer::closeContainer);
        open(player, menu, Lang.tr("pebblepost.gui.inbox_title", letters.size()));
    }

    /** One parcel: every Pokémon in it as it would arrive here, with what changes, and a claim button if it can be. */
    static void contents(ServerPlayer player, String file) {
        PostOffice office = office(player);
        if (office == null) {
            return;
        }
        PostOffice.Letter letter = office.find(file).orElse(null);
        if (letter == null || letter.parcel() == null) {
            player.closeContainer();
            player.sendSystemMessage(Lang.tr("pebblepost.refuse.letter_gone").withStyle(ChatFormatting.RED));
            return;
        }
        String name = player.getGameProfile().getName();
        Refusal problem = null;
        Refusal blocker = null;
        List<PostOffice.Arrival> arrivals = List.of();
        try {
            office.check(letter, player.getUUID(), name);
            arrivals = office.prepare(letter.parcel());
            // The same rule as the claim itself: one Pokémon that can't come refuses the whole parcel, except in a
            // migration with migration_skip_refused on, where the rest still arrive.
            boolean skip = Parcel.KIND_MIGRATION.equals(letter.parcel().kind) && PostConfig.migrationSkipRefused();
            boolean anyOk = arrivals.stream().anyMatch(a -> a.refusal() == null);
            for (PostOffice.Arrival arrival : arrivals) {
                if (arrival.refusal() != null && (!skip || !anyOk)) {
                    blocker = arrival.refusal();
                    break;
                }
            }
        } catch (Refusal refusal) {
            problem = refusal;
        }
        PickerMenu.Builder menu = new PickerMenu.Builder(6);
        Parcel parcel = letter.parcel();
        if (problem != null) {
            // Still show what is in it, from the parcel itself.
            for (int i = 0; i < Math.min(PER_PAGE, parcel.entries.size()); i++) {
                MonData data = parcel.entries.get(i).mon;
                menu.item(i, named(new ItemStack(Items.PAPER), Component.literal(display(data)), summary(data).toArray(Component[]::new)));
            }
        } else {
            for (int i = 0; i < Math.min(PER_PAGE, arrivals.size()); i++) {
                PostOffice.Arrival arrival = arrivals.get(i);
                List<Component> lore = new ArrayList<>(summary(arrival.entry().mon));
                lore.addAll(reportLines(arrival.report(), 8));
                if (arrival.refusal() != null) {
                    lore.add(Lang.tr("pebblepost.gui.wont_arrive", arrival.refusal().reason()).withStyle(ChatFormatting.RED));
                }
                ItemStack icon = arrival.mon() != null ? arrival.mon().icon() : new ItemStack(Items.BARRIER);
                Component title = arrival.mon() != null ? arrival.mon().name() : Component.literal(display(arrival.entry().mon));
                menu.item(i, named(icon, title, lore.toArray(Component[]::new)));
            }
        }
        List<Component> info = new ArrayList<>(parcelLines(office, letter));
        if (parcel.entries.size() > PER_PAGE) {
            info.add(Lang.tr("pebblepost.gui.and_more", parcel.entries.size() - PER_PAGE).withStyle(ChatFormatting.GRAY));
        }
        menu.item(49, named(new ItemStack(Items.PAPER), Lang.tr("pebblepost.gui.parcel"), info.toArray(Component[]::new)));
        menu.button(48, named(new ItemStack(Items.OAK_DOOR), Lang.tr("pebblepost.gui.back")), p -> inbox(p, 0));
        if (problem == null && blocker == null) {
            long losses = arrivals.stream().mapToLong(a -> a.report().losses()).sum();
            long refused = arrivals.stream().filter(a -> a.refusal() != null).count();
            List<Component> lore = new ArrayList<>();
            lore.add(Lang.tr("pebblepost.gui.claim1").withStyle(ChatFormatting.GRAY));
            if (losses > 0) {
                lore.add(Lang.tr("pebblepost.gui.claim_losses", losses).withStyle(ChatFormatting.GOLD));
            }
            if (refused > 0) {
                lore.add(Lang.tr("pebblepost.gui.claim_refused", refused).withStyle(ChatFormatting.RED));
            }
            menu.button(50, named(new ItemStack(Items.LIME_CONCRETE), Lang.tr("pebblepost.gui.claim"), lore.toArray(Component[]::new)),
                    p -> doClaim(p, file));
        } else {
            Refusal shown = problem != null ? problem : blocker;
            menu.button(50, named(new ItemStack(Items.RED_CONCRETE), Lang.tr("pebblepost.gui.cant_claim", shown.reason())),
                    p -> refuseKeepOpen(p, file));
        }
        menu.button(53, named(new ItemStack(Items.BARRIER), Lang.tr("pebblepost.gui.close")), ServerPlayer::closeContainer);
        open(player, menu, Lang.tr("pebblepost.gui.parcel_title", parcel.origin.server));
    }

    private static void refuseKeepOpen(ServerPlayer player, String file) {
        PostOffice office = office(player);
        if (office == null) {
            return;
        }
        office.find(file).ifPresent(letter -> {
            try {
                office.check(letter, player.getUUID(), player.getGameProfile().getName());
                contents(player, file);
            } catch (Refusal refusal) {
                player.sendSystemMessage(refusal.reason().copy().withStyle(ChatFormatting.RED));
            }
        });
    }

    private static void doClaim(ServerPlayer player, String file) {
        PostOffice office = office(player);
        if (office == null) {
            return;
        }
        player.closeContainer();
        PostOffice.Letter letter = office.find(file).orElse(null);
        if (letter == null) {
            player.sendSystemMessage(Lang.tr("pebblepost.refuse.letter_gone").withStyle(ChatFormatting.RED));
            return;
        }
        try {
            PostOffice.Claimed claimed = office.claim(letter, player.getUUID(), player.getGameProfile().getName(), player);
            tellClaim(player, claimed);
        } catch (Refusal refusal) {
            refuse(player, refusal);
        }
    }

    /** The claim result in chat: each Pokémon, where it went, and every line of what changed. */
    public static void tellClaim(ServerPlayer player, PostOffice.Claimed claimed) {
        player.sendSystemMessage(Lang.tr("pebblepost.claimed", claimed.stored().size(), claimed.letter().parcel().origin.server)
                .withStyle(ChatFormatting.GREEN));
        int shown = 0;
        for (int i = 0; i < claimed.stored().size() && shown < 12; i++, shown++) {
            PostOffice.Arrival arrival = claimed.stored().get(i);
            player.sendSystemMessage(Lang.tr("pebblepost.claimed.one", arrival.mon().name(), claimed.places().get(i).toString())
                    .withStyle(ChatFormatting.WHITE));
            for (Component line : reportLines(arrival.report(), 10)) {
                player.sendSystemMessage(Component.literal("  ").append(line));
            }
        }
        if (claimed.stored().size() > shown) {
            player.sendSystemMessage(Lang.tr("pebblepost.gui.and_more", claimed.stored().size() - shown).withStyle(ChatFormatting.GRAY));
        }
        for (PostOffice.Arrival arrival : claimed.refused()) {
            player.sendSystemMessage(Lang.tr("pebblepost.claimed.refused", display(arrival.entry().mon),
                    arrival.refusal() == null ? "" : arrival.refusal().reason()).withStyle(ChatFormatting.RED));
        }
    }

    // Lines

    private static List<Component> parcelLines(PostOffice office, PostOffice.Letter letter) {
        Parcel parcel = letter.parcel();
        List<Component> out = new ArrayList<>();
        String trusted = office.trustedName(letter.opened());
        out.add(Lang.tr("pebblepost.gui.from", parcel.origin.server, platformName(parcel.origin.platform)).withStyle(ChatFormatting.GRAY));
        out.add(Lang.tr(trusted == null ? "pebblepost.gui.key_untrusted" : "pebblepost.gui.key_trusted",
                trusted == null ? letter.opened().keyFingerprint() : trusted).withStyle(trusted == null ? ChatFormatting.RED : ChatFormatting.DARK_GREEN));
        out.add(Lang.tr("pebblepost.gui.sent_at", PostOffice.date(parcel.issuedAt)).withStyle(ChatFormatting.GRAY));
        out.add(Lang.tr(Parcel.KIND_MIGRATION.equals(parcel.kind) ? "pebblepost.gui.kind_migration" : "pebblepost.gui.kind_send",
                parcel.entries.size()).withStyle(ChatFormatting.GRAY));
        return out;
    }

    private static String platformName(String id) {
        return switch (id) {
            case "pixelmon" -> "Pixelmon";
            case "cobblemon" -> "Cobblemon";
            default -> id;
        };
    }

    /** A live Pokémon's lines, from the same neutral data a parcel would carry. */
    private static List<Component> summary(Mon mon) {
        Platform platform = Platforms.get();
        if (platform == null) {
            return List.of();
        }
        try {
            return summary(platform.export(mon, new Report()));
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private static List<Component> summary(MonData data) {
        List<Component> out = new ArrayList<>();
        if (data == null) {
            return out;
        }
        if (data.egg != null) {
            out.add(Lang.tr("pebblepost.gui.egg").withStyle(ChatFormatting.YELLOW));
            return out;
        }
        String ability = data.ability == null ? "-" : data.ability.id + (data.ability.hidden ? " (HA)" : "");
        out.add(Lang.tr("pebblepost.gui.line1", data.level, cap(data.nature), ability).withStyle(ChatFormatting.GRAY));
        List<String> moves = new ArrayList<>();
        if (data.moves != null) {
            data.moves.forEach(move -> moves.add(move.id));
        }
        out.add(Lang.tr("pebblepost.gui.moves", moves.isEmpty() ? "-" : String.join(", ", moves)).withStyle(ChatFormatting.GRAY));
        if (data.ivs != null && data.evs != null) {
            out.add(Lang.tr("pebblepost.gui.stats", join(data.ivs.array()), join(data.evs.array())).withStyle(ChatFormatting.DARK_GRAY));
        }
        String held = data.heldItem == null ? "-" : data.heldItem.id;
        out.add(Lang.tr("pebblepost.gui.ball_held", data.ball, held).withStyle(ChatFormatting.DARK_GRAY));
        if (data.shiny) {
            out.add(Lang.tr("pebblepost.gui.shiny").withStyle(ChatFormatting.GOLD));
        }
        if (data.originalTrainer != null && data.originalTrainer.name != null && !data.originalTrainer.name.isEmpty()) {
            out.add(Lang.tr("pebblepost.gui.ot", data.originalTrainer.name).withStyle(ChatFormatting.DARK_GRAY));
        }
        return out;
    }

    static List<Component> reportLines(Report report, int max) {
        List<Component> out = new ArrayList<>();
        int shown = 0;
        for (Report.Line line : report.lines()) {
            if (shown++ >= max) {
                out.add(Lang.tr("pebblepost.gui.and_more", report.lines().size() - max).withStyle(ChatFormatting.GRAY));
                break;
            }
            ChatFormatting colour = switch (line.kind()) {
                case CHANGED -> ChatFormatting.GOLD;
                case DROPPED -> ChatFormatting.RED;
                case NOTE -> ChatFormatting.GRAY;
            };
            out.add(Lang.tr("pebblepost.report." + line.kind().name().toLowerCase(Locale.ROOT), line.field(), line.detail()).withStyle(colour));
        }
        return out;
    }

    private static String display(@Nullable MonData data) {
        if (data == null || data.species == null) {
            return "?";
        }
        if (data.egg != null) {
            // What hatches is a surprise, as in the Pokémon mods themselves.
            return Lang.text("pebblepost.gui.egg");
        }
        String species = cap(data.species.id) + (data.form == null || data.form.isEmpty() ? "" : "-" + cap(data.form));
        return data.nickname != null && !data.nickname.isEmpty() ? data.nickname + " (" + species + ")" : species;
    }

    private static String cap(String text) {
        return text == null || text.isEmpty() ? "" : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String join(int[] values) {
        StringBuilder out = new StringBuilder();
        for (int value : values) {
            out.append(out.isEmpty() ? "" : "/").append(value);
        }
        return out.toString();
    }

    // Helpers

    @Nullable
    private static PostOffice office(ServerPlayer player) {
        PostOffice office = PostOffice.get();
        if (office == null || Platforms.get() == null) {
            player.closeContainer();
            player.sendSystemMessage(Lang.tr("pebblepost.refuse.no_platform").withStyle(ChatFormatting.RED));
            return null;
        }
        return office;
    }

    private static void refuse(ServerPlayer player, Refusal refusal) {
        player.closeContainer();
        player.sendSystemMessage(refusal.reason().copy().withStyle(ChatFormatting.RED));
    }

    private static ItemStack named(ItemStack stack, Component name, Component... lore) {
        stack.set(DataComponents.CUSTOM_NAME, name.copy().withStyle(Style.EMPTY.withItalic(false).withColor(ChatFormatting.WHITE)));
        List<Component> lines = new ArrayList<>();
        for (Component line : lore) {
            lines.add(line.copy().withStyle(style -> style.withItalic(false)));
        }
        stack.set(DataComponents.LORE, new ItemLore(lines));
        return stack;
    }

    private static void open(ServerPlayer player, PickerMenu.Builder menu, Component title) {
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> PickerMenu.create(id, inventory, menu), title));
    }
}
