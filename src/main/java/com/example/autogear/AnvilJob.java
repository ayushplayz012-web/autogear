package com.example.autogear;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Does the planned anvil steps one by one and checks every result. */
final class AnvilJob {
    /** Describes a stack so we can find exactly the right one again. */
    private record Spec(Item item, Map<String, Integer> enchants, int penalty) {}

    private record Step(Spec left, Spec right, Spec result, int cost) {}

    private static final List<Step> steps = new ArrayList<>();
    private static BlockPos anvil;
    private static List<Vec3> path;
    private static int phase, ticks, levelNeeded;

    private AnvilJob() {}

    static void start() {
        Minecraft mc = Minecraft.getInstance();
        Bot.stop("Stopped the old job.");
        if (!prepare(mc, true)) return;
        anvil = null;
        path = null;
        phase = ticks = levelNeeded = 0;
        Bot.beginAnvil();
        Bot.say(mc, steps.size() + " anvil step(s). Sneak to stop.");
    }

    /** Builds the step list. Returns false if there is nothing that can be done. */
    static boolean prepare(Minecraft mc, boolean needBooks) {
        steps.clear();
        for (ApplyScreen.Page page : ApplyScreen.plan(mc)) {
            String name = page.gear().getHoverName().getString();
            if (page.root() == null) continue;
            if (needBooks && page.missing() > 0) {
                Bot.say(mc, "Skipped " + name + ": books missing.");
            } else if (needBooks && page.slot() >= 36) {
                Bot.say(mc, "Skipped " + name + ": take it off and keep it in your inventory.");
            } else {
                Spec base = new Spec(page.gear().getItem(), read(page.gear().getEnchantments()),
                        page.gear().getOrDefault(DataComponents.REPAIR_COST, 0));
                add(page.root(), base, page.books());
            }
        }
        if (steps.isEmpty()) Bot.say(mc, "Nothing to apply. Pick gear and enchants, and get the books.");
        return !steps.isEmpty();
    }

    private static Spec add(ApplyScreen.Node node, Spec base, Map<String, Map<String, Integer>> books) {
        if (node.left() == null) {
            Map<String, Integer> book = books.get(node.label());
            return book == null ? base : new Spec(Items.ENCHANTED_BOOK, book, node.penalty());
        }
        Spec left = add(node.left(), base, books);
        Spec right = add(node.right(), base, books);
        Map<String, Integer> merged = new HashMap<>(left.enchants());
        right.enchants().forEach((k, v) -> merged.merge(k, v, Math::max));
        Spec result = new Spec(left.item(), merged, node.penalty());
        steps.add(new Step(left, right, result, node.step()));
        return result;
    }

    static List<Integer> costs() {
        return steps.stream().map(Step::cost).toList();
    }

    private static Map<String, Integer> read(ItemEnchantments enchants) {
        Map<String, Integer> map = new HashMap<>();
        enchants.keySet().forEach(e -> map.put(e.getRegisteredName(), enchants.getLevel(e)));
        return map;
    }

    private static boolean matches(ItemStack s, Spec spec, boolean checkPenalty) {
        if (!s.is(spec.item())) return false;
        if (checkPenalty && s.getOrDefault(DataComponents.REPAIR_COST, 0) != spec.penalty()) return false;
        ItemEnchantments found = spec.item() == Items.ENCHANTED_BOOK
                ? s.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY)
                : s.getEnchantments();
        return read(found).equals(spec.enchants());
    }

    static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (steps.isEmpty()) {
            Bot.stop("All anvil steps done.");
            return;
        }
        Step step = steps.get(0);
        if (phase == 2) { // check what we got
            boolean got = false;
            for (int i = 0; i < 36; i++) got |= matches(player.getInventory().getItem(i), step.result(), false);
            if (!got) {
                Bot.stop("Stopped: the result was not what the plan expected.");
                return;
            }
            steps.remove(0);
            Bot.say(mc, "Step done. " + steps.size() + " left.");
            phase = 0;
            return;
        }
        if (player.containerMenu instanceof AnvilMenu menu) {
            work(mc, menu, step);
            return;
        }
        phase = 0;
        if (!player.getAbilities().instabuild && player.experienceLevel < Math.max(levelNeeded, step.cost() + Bot.reserve)) {
            drink(mc);
            return;
        }
        if (anvil == null || !isAnvil(mc.level.getBlockState(anvil))) {
            anvil = nearest(mc);
            path = null;
            if (anvil == null) {
                Bot.stop("Stopped: no anvil in range.");
                return;
            }
        }
        if (path == null) {
            path = PathFinder.find(mc, anvil);
            ticks = 0;
            if (path == null) {
                Bot.stop("Stopped: I can't find a way to the anvil.");
                return;
            }
        }
        if (!path.isEmpty()) {
            if (!Bot.follow(mc, path)) path = null;
            return;
        }
        Bot.release(mc);
        if (ticks % 20 == 0) {
            Vec3 centre = Vec3.atCenterOf(anvil);
            Bot.look(player, centre);
            mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(centre, Direction.UP, anvil, false));
        }
        if (++ticks > 60) Bot.stop("Stopped: the anvil would not open.");
    }

    private static void work(Minecraft mc, AnvilMenu menu, Step step) {
        Bot.release(mc);
        if (phase == 0) {
            if (!menu.getCarried().isEmpty() || menu.getSlot(0).hasItem() || menu.getSlot(1).hasItem()) {
                Bot.stop("Stopped: the anvil was not empty.");
                return;
            }
            int left = -1, right = -1;
            for (int i = 3; i < menu.slots.size(); i++) {
                ItemStack s = menu.getSlot(i).getItem();
                if (left < 0 && matches(s, step.left(), true)) left = i;
                else if (right < 0 && matches(s, step.right(), true)) right = i;
            }
            if (left < 0 || right < 0) {
                Bot.stop("Stopped: an item or book for this step is missing.");
                return;
            }
            move(mc, menu, left, 0);
            move(mc, menu, right, 1);
            phase = 1;
            ticks = 0;
            Bot.pause(15);
            return;
        }
        ItemStack result = menu.getSlot(2).getItem();
        int cost = menu.getCost();
        if (result.isEmpty() || cost <= 0) {
            if (++ticks > 40) Bot.stop("Stopped: the anvil gave no result.");
            return;
        }
        boolean creative = mc.player.getAbilities().instabuild;
        if (!matches(result, step.result(), false) || (!creative && cost >= 40)) {
            Bot.stop("Stopped before using anything: result or cost is wrong.");
            return;
        }
        if (!creative && mc.player.experienceLevel < cost + Bot.reserve) {
            levelNeeded = cost + Bot.reserve;
            mc.player.closeContainer(); // your items come back
            phase = 0;
            Bot.pause(10);
            return;
        }
        Bot.click(mc, menu, 2, 0, ClickType.QUICK_MOVE);
        levelNeeded = 0;
        phase = 2;
        Bot.pause(20);
    }

    private static void move(Minecraft mc, AnvilMenu menu, int from, int to) {
        Bot.click(mc, menu, from, 0, ClickType.PICKUP);
        Bot.click(mc, menu, to, 0, ClickType.PICKUP);
    }

    private static void drink(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (!player.getMainHandItem().is(Items.EXPERIENCE_BOTTLE)) {
            for (int i = 0; i < 36; i++) {
                if (!player.getInventory().getItem(i).is(Items.EXPERIENCE_BOTTLE)) continue;
                if (i < 9) player.getInventory().setSelectedSlot(i);
                else mc.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, i,
                        player.getInventory().getSelectedSlot(), ClickType.SWAP, player);
                Bot.pause(6);
                return;
            }
            Bot.stop("Stopped: not enough XP. Tap XP to buy bottles, then Apply again.");
            return;
        }
        player.setXRot(90);
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        Bot.pause(8);
    }

    private static boolean isAnvil(BlockState s) {
        return s.is(Blocks.ANVIL) || s.is(Blocks.CHIPPED_ANVIL) || s.is(Blocks.DAMAGED_ANVIL);
    }

    private static BlockPos nearest(Minecraft mc) {
        BlockPos me = mc.player.blockPosition(), best = null;
        int r = Bot.chestRange;
        for (BlockPos p : BlockPos.betweenClosed(me.offset(-r, -3, -r), me.offset(r, 4, r))) {
            if (isAnvil(mc.level.getBlockState(p)) && (best == null || p.distSqr(me) < best.distSqr(me))) {
                best = p.immutable();
            }
        }
        return best;
    }
}
