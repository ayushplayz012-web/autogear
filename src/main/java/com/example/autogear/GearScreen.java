package com.example.autogear;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The main chest-style menu: 9 columns, 4 rows. */
public class GearScreen extends Screen {
    private record Button(int slot, Item icon, String name) {}

    private static final Button[] BUTTONS = {
            new Button(11, Items.DIAMOND_SWORD, "Gear"),
            new Button(12, Items.ENCHANTED_BOOK, "Buy Books"),
            new Button(13, Items.ANVIL, "Apply"),
            new Button(14, Items.EMERALD, "Resources"),
            new Button(15, Items.VILLAGER_SPAWN_EGG, "Villagers"),
            new Button(20, Items.EXPERIENCE_BOTTLE, "XP"),
            new Button(21, Items.CHEST, "Presets"),
            new Button(22, Items.COMPASS, "Status"),
            new Button(23, Items.REDSTONE, "Settings"),
            new Button(24, Items.BARRIER, "STOP")
    };

    private static final int CELL_W = 40, CELL_H = 36;
    private static final int WIDTH = CELL_W * 9 + 16, HEIGHT = CELL_H * 4 + 26;
    private String message = "";

    public GearScreen() {
        super(Component.literal("Auto Gear"));
    }

    private int cellX(int slot) {
        return (width - WIDTH) / 2 + 8 + (slot % 9) * CELL_W;
    }

    private int cellY(int slot) {
        return (height - HEIGHT) / 2 + 18 + (slot / 9) * CELL_H;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        int left = (width - WIDTH) / 2, top = (height - HEIGHT) / 2;
        graphics.fill(left, top, left + WIDTH, top + HEIGHT, 0xFFC6C6C6);
        graphics.drawString(font, title, left + 8, top + 6, 0xFF404040, false);

        for (int slot = 0; slot < 36; slot++) {
            int x = cellX(slot), y = cellY(slot);
            graphics.fill(x, y, x + CELL_W - 1, y + CELL_H - 1, 0xFFFFFFFF);
            graphics.fill(x, y, x + CELL_W - 2, y + CELL_H - 2, 0xFF373737);
            graphics.fill(x + 1, y + 1, x + CELL_W - 2, y + CELL_H - 2, 0xFF6B6B6B);
        }
        for (Button button : BUTTONS) {
            int x = cellX(button.slot()), y = cellY(button.slot());
            graphics.renderItem(new ItemStack(button.icon()), x + 11, y + 5);
            // Smaller text so names fit inside the cell.
            graphics.pose().pushMatrix();
            graphics.pose().translate(x + CELL_W / 2f, y + 25);
            graphics.pose().scale(0.7f, 0.7f);
            graphics.drawString(font, button.name(), -font.width(button.name()) / 2, 0, 0xFFFFFFFF, true);
            graphics.pose().popMatrix();
        }
        graphics.drawCenteredString(font, message, width / 2, top + HEIGHT + 6, 0xFFFFFF55);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (Button button : BUTTONS) {
            int x = cellX(button.slot()), y = cellY(button.slot());
            if (event.x() >= x && event.x() < x + CELL_W && event.y() >= y && event.y() < y + CELL_H) {
                if (button.name().equals("Gear")) {
                    minecraft.setScreen(new SelectScreen(this));
                    return true;
                }
                if (button.name().equals("Buy Books")) {
                    minecraft.setScreen(new BooksScreen(this));
                    return true;
                }
                if (button.name().equals("Presets")) {
                    minecraft.setScreen(new PresetScreen(this));
                    return true;
                }
                if (button.name().equals("Apply")) {
                    minecraft.setScreen(new ApplyScreen(this));
                    return true;
                }
                if (button.name().equals("Resources")) {
                    minecraft.setScreen(new ResourceScreen(this));
                    return true;
                }
                if (button.name().equals("Villagers")) {
                    minecraft.setScreen(new VillagerScreen(this));
                    return true;
                }
                switch (button.name()) {
                    case "XP" -> {
                        Bot.buyXp();
                        message = "See chat or Status.";
                    }
                    case "Status", "Settings" -> minecraft.setScreen(new StatusScreen(this));
                    case "STOP" -> {
                        message = Bot.running() ? "Stopped." : "Nothing is running.";
                        Bot.stop("Stopped.");
                    }
                    default -> {}
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
