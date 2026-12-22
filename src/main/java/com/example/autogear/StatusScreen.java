package com.example.autogear;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Progress, warnings, pause, emergency stop and settings. */
class StatusScreen extends Screen {
    private final Screen parent;

    StatusScreen(Screen parent) {
        super(Component.literal("Status and Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int left = width / 2 - 154, y = height / 2 + 30;
        add(Bot.paused ? "Resume" : "Pause", left, y, 152, () -> Bot.paused = !Bot.paused);
        add("EMERGENCY STOP", left + 156, y, 152, () -> Bot.stop("Emergency stop."));
        add("XP reserve -", left, y + 22, 100, () -> Bot.reserve = Math.max(0, Bot.reserve - 1));
        add("Price -", left + 104, y + 22, 100, () -> Bot.maxPrice = Math.max(5, Bot.maxPrice - 5));
        add("Range -", left + 208, y + 22, 100, () -> Bot.chestRange = Math.max(5, Bot.chestRange - 5));
        add("XP reserve +", left, y + 44, 100, () -> Bot.reserve = Math.min(30, Bot.reserve + 1));
        add("Price +", left + 104, y + 44, 100, () -> Bot.maxPrice = Math.min(64, Bot.maxPrice + 5));
        add("Range +", left + 208, y + 44, 100, () -> Bot.chestRange = Math.min(50, Bot.chestRange + 5));
        add("Back", left, y + 68, 308, () -> minecraft.setScreen(parent));
    }

    private void add(String label, int x, int y, int w, Runnable task) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            task.run();
            rebuildWidgets();
        }).bounds(x, y, w, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        int top = height / 2 - 100, left = width / 2 - 154;
        graphics.drawCenteredString(font, title, width / 2, top, 0xFFFFFFFF);
        graphics.drawString(font, "Job: " + Bot.status(), left, top + 16, 0xFFFFFF55, true);
        int y = top + 30;
        for (String line : Bot.LOG) {
            graphics.drawString(font, line, left, y, 0xFFCCCCCC, true);
            y += 11;
        }
        graphics.drawString(font, "XP reserve " + Bot.reserve + "   Price " + Bot.maxPrice
                + "   Range " + Bot.chestRange, left, top + 118, 0xFFFFFFFF, true);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
