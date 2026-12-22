package com.example.autogear;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Teach the hall route and buy books. */
class VillagerScreen extends Screen {
    private final Screen parent;

    VillagerScreen(Screen parent) {
        super(Component.literal("Villagers"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int top = height / 2 - 70, left = width / 2 - 100;
        add(Bot.recording() ? "Stop recording" : "Record route", left, top + 30, 200, () -> {
            if (Bot.recording()) {
                Bot.stop("Route saved.");
                rebuildWidgets();
            } else {
                Bot.record();
            }
        });
        add("Price -5", left, top + 54, 98, () -> Bot.maxPrice = Math.max(5, Bot.maxPrice - 5));
        add("Price +5", left + 102, top + 54, 98, () -> Bot.maxPrice = Math.min(64, Bot.maxPrice + 5));
        add("Buy books now", left, top + 78, 200, Bot::buy);
        add("Back", left, top + 126, 200, () -> minecraft.setScreen(parent));
    }

    private void add(String label, int x, int y, int w, Runnable task) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> task.run()).bounds(x, y, w, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        int top = height / 2 - 70;
        graphics.drawCenteredString(font, title, width / 2, top, 0xFFFFFFFF);
        graphics.drawCenteredString(font, "Route points: " + Bot.routeSize(), width / 2, top + 14, 0xFFFFFF55);
        graphics.drawCenteredString(font, "Most emeralds per book: " + Bot.maxPrice, width / 2, top + 108, 0xFFFFFF55);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
