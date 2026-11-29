package io.github.whosthatdeveloper.pebblepost.menu;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A read-only chest menu: a vanilla screen on the client, so the client needs nothing of ours to show it. Every click
 * is swallowed on the server and turned into a button press; no item ever moves, in the menu or the player's
 * inventory, while it is open.
 */
final class PickerMenu extends ChestMenu {

    private final Map<Integer, Consumer<ServerPlayer>> buttons;

    private PickerMenu(MenuType<?> type, int id, Inventory inventory, SimpleContainer container, int rows, Map<Integer, Consumer<ServerPlayer>> buttons) {
        super(type, id, inventory, container, rows);
        this.buttons = buttons;
    }

    static PickerMenu create(int id, Inventory inventory, Builder builder) {
        MenuType<?> type = switch (builder.rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
        return new PickerMenu(type, id, inventory, builder.container, builder.rows, builder.buttons);
    }

    @Override
    public void clicked(int slot, int button, ClickType clickType, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        // Undo whatever the client predicted, then act on a plain left or right click of one of our slots.
        setCarried(ItemStack.EMPTY);
        sendAllDataToRemote();
        if (clickType != ClickType.PICKUP && clickType != ClickType.QUICK_MOVE) {
            return;
        }
        Consumer<ServerPlayer> action = buttons.get(slot);
        if (action != null) {
            action.accept(serverPlayer);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, net.minecraft.world.inventory.Slot slot) {
        return false;
    }

    @Override
    public boolean canDragTo(net.minecraft.world.inventory.Slot slot) {
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public void removed(Player player) {
        // Never hand the display items to the player.
        setCarried(ItemStack.EMPTY);
        super.removed(player);
        getContainer().clearContent();
    }

    static final class Builder {

        final int rows;
        final SimpleContainer container;
        final Map<Integer, Consumer<ServerPlayer>> buttons = new HashMap<>();

        Builder(int rows) {
            this.rows = rows;
            this.container = new SimpleContainer(rows * 9);
        }

        Builder item(int slot, ItemStack stack) {
            container.setItem(slot, stack);
            return this;
        }

        Builder button(int slot, ItemStack stack, Consumer<ServerPlayer> action) {
            container.setItem(slot, stack);
            buttons.put(slot, action);
            return this;
        }
    }
}
