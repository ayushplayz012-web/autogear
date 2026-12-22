package com.example.autogear;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Save, load, copy and delete presets. Stored in config/autogear-presets.json. */
class PresetScreen extends Screen {
    private static final class Piece {
        String item;
        Map<String, Integer> enchants = new LinkedHashMap<>();
    }

    private static final class Preset {
        List<Piece> gear = new ArrayList<>();
        Map<String, Integer> spare = new LinkedHashMap<>();
    }

    private static final int MAX = 8;
    private final Screen parent;
    private Map<String, Preset> presets = new LinkedHashMap<>();
    private boolean broken;
    private String name = "";
    private String confirm = "";
    private String message = "Type a name, or tap a preset";
    private EditBox box;

    PresetScreen(Screen parent) {
        super(Component.literal("Presets"));
        this.parent = parent;
        load();
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("autogear-presets.json");
    }

    private void load() {
        if (!Files.exists(file())) return;
        try {
            Map<String, Preset> read = new Gson().fromJson(Files.readString(file()),
                    new TypeToken<LinkedHashMap<String, Preset>>() {}.getType());
            if (read != null) presets = read;
        } catch (Exception e) {
            broken = true;
            message = "Could not read the presets file";
        }
    }

    private void write() {
        if (broken) return;
        try {
            Path temp = file().resolveSibling("autogear-presets.tmp");
            Files.writeString(temp, new Gson().toJson(presets));
            Files.move(temp, file(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            message = "Could not save to file";
        }
    }

    @Override
    protected void init() {
        int top = height / 2 - 100, left = width / 2 - 154;
        box = new EditBox(font, left, top + 14, 308, 18, Component.literal("Preset name"));
        box.setMaxLength(24);
        box.setValue(name);
        box.setResponder(text -> name = text);
        addRenderableWidget(box);

        int i = 0;
        for (String key : presets.keySet()) {
            addRenderableWidget(Button.builder(Component.literal(key), b -> {
                name = key;
                box.setValue(key);
                confirm = "";
                message = "Chosen: " + key;
            }).bounds(left + (i % 2) * 156, top + 52 + (i / 2) * 22, 152, 20).build());
            i++;
        }

        action("Save", left, top + 156, this::save);
        action("Load", left + 78, top + 156, this::apply);
        action("Copy", left + 156, top + 156, this::copy);
        action("Delete", left + 234, top + 156, this::delete);
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> minecraft.setScreen(parent))
                .bounds(left, top + 180, 308, 20).build());
    }

    private void action(String label, int x, int y, Runnable task) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            if (broken) return;
            task.run();
            rebuildWidgets();
        }).bounds(x, y, 74, 20).build());
    }

    private String freeName(String base) {
        int n = 1;
        while (presets.containsKey(base + " " + n)) n++;
        return base + " " + n;
    }

    private void save() {
        GearPlan.refresh();
        if (GearPlan.SELECTED.isEmpty()) {
            message = "Pick gear first (Gear button)";
            return;
        }
        String key = name.isBlank() ? freeName("Preset") : name.trim();
        if (presets.containsKey(key) && !confirm.equals("save " + key)) {
            confirm = "save " + key;
            message = "Tap Save again to replace " + key;
            return;
        }
        if (!presets.containsKey(key) && presets.size() >= MAX) {
            message = "8 presets is the limit. Delete one first";
            return;
        }
        Preset preset = new Preset();
        GearPlan.SELECTED.values().forEach(entry -> {
            Piece piece = new Piece();
            piece.item = BuiltInRegistries.ITEM.getKey(entry.item).toString();
            entry.enchants.forEach((e, level) -> piece.enchants.put(e.getRegisteredName(), level));
            preset.gear.add(piece);
        });
        preset.spare.putAll(BooksScreen.SPARE);
        presets.put(key, preset);
        name = key;
        confirm = "";
        message = "Saved " + key;
        write();
    }

    private void apply() {
        Preset preset = presets.get(name.trim());
        if (preset == null) {
            message = "Tap a preset first";
            return;
        }
        GearPlan.refresh();
        GearPlan.SELECTED.clear();
        BooksScreen.SPARE.clear();
        BooksScreen.SPARE.putAll(preset.spare);
        var inventory = minecraft.player.getInventory();
        Set<Integer> used = new HashSet<>();
        int missing = 0;
        for (Piece piece : preset.gear) {
            boolean found = false;
            for (int slot = 0; slot < inventory.getContainerSize() && !found; slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (stack.isEmpty() || used.contains(slot)
                        || !BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(piece.item)) continue;
                GearPlan.Entry entry = new GearPlan.Entry(stack.getItem());
                for (var enchant : GearPlan.enchantsFor(stack)) {
                    Integer level = piece.enchants.get(enchant.getRegisteredName());
                    if (level != null) entry.enchants.put(enchant, level);
                }
                GearPlan.SELECTED.put(slot, entry);
                used.add(slot);
                found = true;
            }
            if (!found) missing++;
        }
        confirm = "";
        message = missing == 0 ? "Loaded " + name : "Loaded, but " + missing + " item(s) not in inventory";
    }

    private void copy() {
        Preset preset = presets.get(name.trim());
        if (preset == null) {
            message = "Tap a preset first";
        } else if (presets.size() >= MAX) {
            message = "8 presets is the limit. Delete one first";
        } else {
            name = freeName("Copy");
            presets.put(name, preset);
            message = "Made " + name;
            write();
        }
    }

    private void delete() {
        String key = name.trim();
        if (!presets.containsKey(key)) {
            message = "Tap a preset first";
        } else if (!confirm.equals("delete " + key)) {
            confirm = "delete " + key;
            message = "Tap Delete again to remove " + key;
        } else {
            presets.remove(key);
            name = "";
            confirm = "";
            message = "Deleted " + key;
            write();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        int top = height / 2 - 100;
        graphics.drawCenteredString(font, title, width / 2, top, 0xFFFFFFFF);
        graphics.drawCenteredString(font, message, width / 2, top + 142, 0xFFFFFF55);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}