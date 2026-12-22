package com.example.autogear;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Preview only: cheapest anvil order and XP levels. Nothing is clicked or used. */
class ApplyScreen extends Screen {
    /** A book or item. step = levels paid to make it, cost = all levels paid so far. */
    record Node(int penalty, int cost, int step, String label, Node left, Node right) {}

    private record Book(int value, int penalty, String label) {}

    record Page(int slot, ItemStack gear, List<String> steps, List<String> warnings, int total,
            Node root, Map<String, Map<String, Integer>> books, int missing) {}

    private final Screen parent;
    private final List<Page> pages = new ArrayList<>();
    private int index;

    ApplyScreen(Screen parent) {
        super(Component.literal("Anvil Plan"));
        this.parent = parent;
    }

    // ---- planning ----

    private static void keep(Map<Integer, Node> best, Node node) {
        best.merge(node.penalty(), node, (a, b) -> a.cost() <= b.cost() ? a : b);
    }

    private static void combine(Map<Integer, Node> out, Map<Integer, Node> lefts, Map<Integer, Node> rights, int value) {
        for (Node l : lefts.values()) {
            for (Node r : rights.values()) {
                int step = l.penalty() + r.penalty() + value;
                if (step > 39) continue; // the anvil says Too Expensive
                keep(out, new Node(Math.max(l.penalty(), r.penalty()) * 2 + 1,
                        l.cost() + r.cost() + step, step, null, l, r));
            }
        }
    }

    /** Tries every combine order. Returns null if all of them are Too Expensive. */
    private static Node cheapest(String itemName, int itemPenalty, List<Book> books) {
        int size = 1 << books.size();
        int[] value = new int[size];
        List<Map<Integer, Node>> book = new ArrayList<>();
        List<Map<Integer, Node>> item = new ArrayList<>();
        for (int mask = 0; mask < size; mask++) {
            book.add(new HashMap<>());
            item.add(new HashMap<>());
        }
        keep(item.get(0), new Node(itemPenalty, 0, 0, itemName, null, null));
        for (int i = 0; i < books.size(); i++) {
            Book b = books.get(i);
            keep(book.get(1 << i), new Node(b.penalty(), 0, 0, b.label(), null, null));
        }
        for (int mask = 1; mask < size; mask++) {
            int low = Integer.numberOfTrailingZeros(mask);
            value[mask] = value[mask & (mask - 1)] + books.get(low).value();
            for (int right = (mask - 1) & mask; right > 0; right = (right - 1) & mask) {
                combine(book.get(mask), book.get(mask ^ right), book.get(right), value[right]);
            }
            for (int right = mask; right > 0; right = (right - 1) & mask) {
                combine(item.get(mask), item.get(mask ^ right), book.get(right), value[right]);
            }
        }
        Node best = null;
        for (Node n : item.get(size - 1).values()) {
            if (best == null || n.cost() < best.cost()
                    || (n.cost() == best.cost() && n.penalty() < best.penalty())) best = n;
        }
        return best;
    }

    /** Writes the steps in order and returns the name of this node's result. */
    private static String describe(Node node, boolean isItem, List<String> steps) {
        if (node.left() == null) return node.label();
        String left = describe(node.left(), isItem, steps);
        String right = describe(node.right(), false, steps);
        int number = steps.size() + 1;
        steps.add(number + ". " + left + " + " + right + "  (" + node.step() + " lvl)");
        return (isItem ? "Item" : "Book") + " from step " + number;
    }

    // ---- reading the inventory ----

    /** Cheapest unused book holding only this enchant, or null. */
    private static Integer takeBook(Holder<Enchantment> enchant, int level, int[] left) {
        var inventory = Minecraft.getInstance().player.getInventory();
        int found = -1;
        int penalty = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (left[i] <= 0 || !stack.is(Items.ENCHANTED_BOOK)) continue;
            ItemEnchantments stored = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
            if (stored.size() != 1 || stored.getLevel(enchant) != level) continue;
            int p = stack.getOrDefault(DataComponents.REPAIR_COST, 0);
            if (found < 0 || p < penalty) {
                found = i;
                penalty = p;
            }
        }
        if (found < 0) return null;
        left[found]--;
        return penalty;
    }

    static List<Page> plan(Minecraft mc) {
        GearPlan.refresh();
        List<Page> result = new ArrayList<>();
        var inventory = mc.player.getInventory();
        int[] left = new int[inventory.getContainerSize()];
        for (int i = 0; i < left.length; i++) left[i] = inventory.getItem(i).getCount();

        GearPlan.SELECTED.forEach((slot, entry) -> {
            ItemStack gear = inventory.getItem(slot);
            List<Book> books = new ArrayList<>();
            List<String> warnings = new ArrayList<>();
            int missing = 0;
            Map<String, Map<String, Integer>> leaves = new HashMap<>();
            Node root = null;
            for (var wanted : entry.enchants.entrySet()) {
                Holder<Enchantment> enchant = wanted.getKey();
                int level = wanted.getValue();
                if (EnchantmentHelper.getItemEnchantmentLevel(enchant, gear) >= level) continue;
                String label = Enchantment.getFullname(enchant, level).getString();
                boolean clash = gear.getEnchantments().keySet().stream()
                        .anyMatch(other -> !other.equals(enchant) && !Enchantment.areCompatible(other, enchant));
                if (clash) {
                    warnings.add(label + " clashes with this item. Skipped");
                    continue;
                }
                Integer penalty = takeBook(enchant, level, left);
                if (penalty == null) missing++;
                int value = Math.max(1, enchant.value().getAnvilCost() / 2) * level;
                books.add(new Book(value, penalty == null ? 0 : penalty, label));
                leaves.put(label, Map.of(enchant.getRegisteredName(), level));
            }
            if (missing > 0) warnings.add(missing + " book(s) not in inventory yet");

            List<String> steps = new ArrayList<>();
            int total = 0;
            if (books.isEmpty()) {
                warnings.add("Nothing to add");
            } else if (books.size() > 10) {
                warnings.add("Too many enchants to plan");
            } else {
                Node best = cheapest(gear.getHoverName().getString(),
                        gear.getOrDefault(DataComponents.REPAIR_COST, 0), books);
                if (best == null) {
                    warnings.add("Too Expensive: pick fewer enchants");
                } else {
                    describe(best, true, steps);
                    root = best;
                    total = best.cost();
                }
            }
            result.add(new Page(slot, gear, steps, warnings, total, root, leaves, missing));
        });
        return result;
    }

    // ---- screen ----

    @Override
    protected void init() {
        pages.clear();
        pages.addAll(plan(minecraft));
        index = Math.min(index, Math.max(0, pages.size() - 1));
        int bottom = height / 2 + 72;
        addRenderableWidget(Button.builder(Component.literal("Apply now (uses books and XP)"), b -> AnvilJob.start())
                .bounds(width / 2 - 154, bottom + 22, 308, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> minecraft.setScreen(parent))
                .bounds(width / 2 - 154, bottom, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Previous item"), b -> move(-1))
                .bounds(width / 2 - 50, bottom, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Next item"), b -> move(1))
                .bounds(width / 2 + 54, bottom, 100, 20).build());
    }

    private void move(int step) {
        if (!pages.isEmpty()) index = Math.floorMod(index + step, pages.size());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        int top = height / 2 - 100, left = width / 2 - 154;
        graphics.drawCenteredString(font, title, width / 2, top, 0xFFFFFFFF);
        if (pages.isEmpty()) {
            graphics.drawCenteredString(font, "Pick gear first (Gear button)", width / 2, top + 60, 0xFFFFFF55);
            return;
        }
        Page page = pages.get(index);
        graphics.renderItem(page.gear(), left, top + 10);
        graphics.drawString(font, page.gear().getHoverName(), left + 22, top + 14, 0xFFFFFFFF, true);
        graphics.drawString(font, (index + 1) + " / " + pages.size(), left + 270, top + 14, 0xFFFFFFFF, true);
        int y = top + 32;
        for (String line : page.steps()) {
            graphics.drawString(font, line, left, y, 0xFFFFFFFF, true);
            y += 11;
        }
        for (String line : page.warnings()) {
            graphics.drawString(font, line, left, y + 2, 0xFFFF5555, true);
            y += 11;
        }
        if (!page.steps().isEmpty()) {
            graphics.drawString(font, "Total: " + page.total() + " levels. You have "
                    + minecraft.player.experienceLevel, left, y + 5, 0xFFFFFF55, true);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
