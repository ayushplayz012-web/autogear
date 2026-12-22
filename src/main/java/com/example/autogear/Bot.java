package com.example.autogear;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Runs one job at a time: chests, crafting or buying. Sneak stops it. */
final class Bot {
    private enum Job { CHESTS, CRAFT, BUY, RECORD, XP, ANVIL }

    private record Want(Holder<Enchantment> enchant, int level, int total) {}

    static int chestRange = 50;
    static int reserve = 5;
    static boolean paused;
    static final List<String> LOG = new ArrayList<>();
    private static List<Vec3> path;
    private static int bottles, bottlesBefore;
    private static boolean buyingBottle;
    static int maxPrice = 40;

    private static Job job;
    private static Object world;
    private static boolean hooked, opened;
    private static int wait, walkTicks, openTicks, index, step;
    private static final List<BlockPos> chests = new ArrayList<>();
    private static final List<Want> wants = new ArrayList<>();
    private static final List<Vec3> route = new ArrayList<>();
    private static final Set<Integer> visited = new HashSet<>();
    private static final Map<Want, Integer> dearest = new LinkedHashMap<>();
    private static Entity villager;
    private static boolean boughtHere, clicked;
    private static Want pending;
    private static int pendingBefore;

    private Bot() {}

    static boolean recording() {
        return job == Job.RECORD;
    }

    static int routeSize() {
        if (route.isEmpty()) loadRoute();
        return route.size();
    }

    // ---- start and stop ----

    private static boolean begin(Job next) {
        Minecraft mc = Minecraft.getInstance();
        stop("Stopped the old job.");
        if (!hooked) {
            ClientTickEvents.END_CLIENT_TICK.register(Bot::tick);
            hooked = true;
        }
        job = next;
        paused = false;
        path = null;
        buyingBottle = false;
        world = mc.level;
        wait = walkTicks = openTicks = index = step = 0;
        opened = false;
        villager = null;
        pending = null;
        mc.setScreen(null);
        return true;
    }

    static void stop(String reason) {
        if (job == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (job == Job.RECORD) saveRoute();
        job = null;
        paused = false;
        release(mc);
        // Closing returns anything left in a trade or anvil to your inventory.
        if (mc.player != null && mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
        say(mc, reason);
    }

    static String status() {
        return job == null ? "nothing running" : job.name().toLowerCase() + (paused ? " (paused)" : "");
    }

    static void beginAnvil() {
        begin(Job.ANVIL);
    }

    static void pause(int ticks) {
        wait = ticks;
    }

    static void buyXp() {
        Minecraft mc = Minecraft.getInstance();
        stop("Stopped the old job.");
        if (!AnvilJob.prepare(mc, false)) return;
        int level = mc.player.experienceLevel;
        int points = 0;
        for (int cost : AnvilJob.costs()) {
            int want = cost + reserve;
            if (level < want) {
                points += xp(want) - xp(level);
                level = want;
            }
            level -= cost;
        }
        bottles = (points + 6) / 7; // a bottle gives about 7 XP
        if (bottles <= count(mc, Items.EXPERIENCE_BOTTLE)) {
            say(mc, "You already have enough XP or bottles.");
            return;
        }
        if (routeSize() < 2 || mc.player.position().distanceTo(route.get(0)) > 4) {
            say(mc, "Record a route past a cleric, and stand at its start.");
            return;
        }
        begin(Job.XP);
        visited.clear();
        say(mc, "Buying about " + bottles + " XP bottles in total.");
    }

    private static int xp(int level) {
        if (level <= 16) return level * level + 6 * level;
        if (level <= 31) return (int) (2.5 * level * level - 40.5 * level + 360);
        return (int) (4.5 * level * level - 162.5 * level + 2220);
    }

    static boolean running() {
        return job != null;
    }

    static void takeFromChests() {
        Minecraft mc = Minecraft.getInstance();
        readWants(mc);
        BlockPos me = mc.player.blockPosition();
        chests.clear();
        int r = chestRange;
        for (BlockPos p : BlockPos.betweenClosed(me.offset(-r, -3, -r), me.offset(r, 4, r))) {
            BlockState state = mc.level.getBlockState(p);
            if (state.is(Blocks.CHEST) || state.is(Blocks.TRAPPED_CHEST) || state.is(Blocks.BARREL)) {
                chests.add(p.immutable());
            }
        }
        chests.sort(Comparator.comparingDouble(p -> p.distSqr(me)));
        if (chests.isEmpty()) {
            say(mc, "No chest or barrel within " + r + " blocks.");
            return;
        }
        begin(Job.CHESTS);
        say(mc, "Checking " + chests.size() + " chest(s). Sneak to stop.");
    }

    static void craftBlocks() {
        begin(Job.CRAFT);
    }

    static void record() {
        begin(Job.RECORD);
        route.clear();
        say(Minecraft.getInstance(), "Recording. Walk past every librarian, then open +gear and tap Stop.");
    }

    static void buy() {
        Minecraft mc = Minecraft.getInstance();
        readWants(mc);
        if (wants.isEmpty() || allBought(mc)) {
            say(mc, "No books to buy. Pick gear and enchants first.");
            return;
        }
        if (routeSize() < 2) {
            say(mc, "Record your route first.");
            return;
        }
        if (mc.player.position().distanceTo(route.get(0)) > 4) {
            say(mc, "Stand where you started recording the route.");
            return;
        }
        begin(Job.BUY);
        visited.clear();
        dearest.clear();
        say(mc, "Walking the hall. Sneak to stop.");
    }

    // ---- tick ----

    private static void tick(Minecraft mc) {
        if (job == null || mc.isPaused()) return;
        if (mc.player == null || mc.level != world) {
            if (job == Job.RECORD) saveRoute();
            job = null;
            release(mc);
            return;
        }
        if (job == Job.RECORD) {
            Vec3 here = mc.player.position();
            if (route.isEmpty() || route.get(route.size() - 1).distanceTo(here) >= 1.2) route.add(here);
            return;
        }
        if (mc.options.keyShift.isDown()) {
            stop("Stopped.");
            return;
        }
        if (paused) {
            release(mc);
            return;
        }
        // Wait while you have the chat or a menu open.
        if (mc.screen != null && mc.player.containerMenu == mc.player.inventoryMenu) {
            release(mc);
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        switch (job) {
            case CHESTS -> chests(mc);
            case CRAFT -> craft(mc);
            case BUY, XP -> shop(mc);
            case ANVIL -> AnvilJob.tick(mc);
            default -> {}
        }
    }

    // ---- chests ----

    private static void chests(Minecraft mc) {
        if (index >= chests.size()) {
            stop("Finished checking chests.");
            return;
        }
        BlockPos pos = chests.get(index);
        LocalPlayer player = mc.player;
        if (player.containerMenu == player.inventoryMenu) {
            if (opened) {
                stop("Stopped: the chest was closed.");
                return;
            }
            Vec3 centre = Vec3.atCenterOf(pos);
            if (path == null) {
                path = PathFinder.find(mc, pos);
                walkTicks = 0;
                if (path == null) {
                    nextChest("Skipped a chest with no way to it.");
                    return;
                }
            }
            if (!path.isEmpty()) {
                if (!follow(mc, path)) nextChest("Skipped a chest: I got stuck.");
                return;
            }
            release(mc);
            if (openTicks % 20 == 0) {
                look(player, centre);
                mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(centre, Direction.UP, pos, false));
            }
            if (++openTicks > 60) nextChest("Skipped a chest that wouldn't open.");
            return;
        }
        if (!opened) {
            opened = true;
            wait = 10;
            return;
        }
        if (player.containerMenu instanceof ChestMenu menu) {
            for (int slot = 0; slot < menu.getRowCount() * 9; slot++) {
                ItemStack s = menu.getSlot(slot).getItem();
                if (wanted(mc, s)) click(mc, menu, slot, 0, ClickType.QUICK_MOVE);
            }
        }
        player.closeContainer();
        nextChest(null);
    }

    private static boolean wanted(Minecraft mc, ItemStack s) {
        if (s.is(Items.EMERALD) || s.is(Items.EMERALD_BLOCK)) return true;
        if (s.is(Items.BOOK)) {
            int need = 0;
            for (Want w : wants) need += Math.max(0, w.total() - owned(mc, w));
            return count(mc, Items.BOOK) < need;
        }
        if (s.is(Items.ENCHANTED_BOOK)) {
            for (Want w : wants) {
                if (stored(s).getLevel(w.enchant()) == w.level() && owned(mc, w) < w.total()) return true;
            }
        }
        return false;
    }

    private static void nextChest(String note) {
        Minecraft mc = Minecraft.getInstance();
        if (note != null) say(mc, note);
        release(mc);
        index++;
        path = null;
        opened = false;
        openTicks = walkTicks = 0;
        wait = 6;
    }

    // ---- emerald blocks to emeralds, using your own 2x2 grid ----

    private static void craft(Minecraft mc) {
        AbstractContainerMenu menu = mc.player.inventoryMenu;
        if (mc.player.containerMenu != menu || !menu.getCarried().isEmpty()) {
            stop("Stopped: close other screens and empty your cursor.");
            return;
        }
        if (step == 0) {
            int source = -1;
            for (int i = 9; i < 45 && source < 0; i++) {
                if (menu.getSlot(i).getItem().is(Items.EMERALD_BLOCK)) source = i;
            }
            if (source < 0) {
                stop("No emerald blocks left.");
                return;
            }
            for (int i = 1; i <= 4; i++) {
                if (menu.getSlot(i).hasItem()) {
                    stop("Stopped: clear your crafting grid first.");
                    return;
                }
            }
            int room = 0;
            for (int i = 9; i < 45; i++) {
                ItemStack s = menu.getSlot(i).getItem();
                if (s.isEmpty()) room += 64;
                else if (s.is(Items.EMERALD)) room += 64 - s.getCount();
            }
            int blocks = Math.min(menu.getSlot(source).getItem().getCount(), room / 9);
            if (blocks == 0) {
                stop("Inventory is full.");
                return;
            }
            click(mc, menu, source, 0, ClickType.PICKUP);
            for (int i = 0; i < blocks; i++) click(mc, menu, 1, 1, ClickType.PICKUP);
            if (!menu.getCarried().isEmpty()) click(mc, menu, source, 0, ClickType.PICKUP);
            step = 1;
        } else if (step == 1) {
            click(mc, menu, 0, 0, ClickType.QUICK_MOVE);
            step = 2;
        } else {
            if (menu.getSlot(1).hasItem()) click(mc, menu, 1, 0, ClickType.QUICK_MOVE);
            step = 0;
        }
        wait = 8;
    }

    // ---- librarians ----

    private static void shop(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player.containerMenu instanceof MerchantMenu menu) {
            if (job == Job.XP) tradeXp(mc, menu);
            else trade(mc, menu);
            return;
        }
        if (opened) {
            stop("Stopped: the trade screen was closed.");
            return;
        }
        if (villager == null) {
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e.getType() == EntityType.VILLAGER && e instanceof LivingEntity living && !living.isBaby()
                        && !visited.contains(e.getId()) && player.distanceTo(e) <= 3 && player.hasLineOfSight(e)) {
                    villager = e;
                    openTicks = 0;
                    break;
                }
            }
        }
        if (villager != null) {
            release(mc);
            if (openTicks % 20 == 0) {
                look(player, villager.getEyePosition());
                mc.gameMode.interact(player, villager, InteractionHand.MAIN_HAND);
            }
            if (++openTicks > 40) {
                visited.add(villager.getId()); // no trades
                villager = null;
            }
            return;
        }
        if (index >= route.size()) {
            if (job == Job.XP) stop("End of route. Not all bottles bought.");
            else finish(mc, "End of route.");
            return;
        }
        Vec3 point = route.get(index);
        double dx = point.x - player.getX(), dz = point.z - player.getZ();
        if (dx * dx + dz * dz < 0.5 && Math.abs(point.y - player.getY()) < 1.5) {
            index++;
            walkTicks = 0;
            return;
        }
        walkTo(mc, point);
        if (walkTicks > 100) stop("Stopped: I'm stuck on the route.");
    }

    private static void trade(Minecraft mc, MerchantMenu menu) {
        release(mc);
        if (!opened) {
            opened = true;
            boughtHere = false;
            wait = 15;
            return;
        }
        if (pending != null) {
            // Take the result only once, or we would buy extra books.
            if (!clicked && menu.getSlot(2).hasItem() && menu.getCarried().isEmpty()) {
                clicked = true;
                click(mc, menu, 2, 0, ClickType.PICKUP);
                for (int i = 3; i < menu.slots.size(); i++) {
                    if (!menu.getSlot(i).hasItem()) {
                        click(mc, menu, i, 0, ClickType.PICKUP);
                        break;
                    }
                }
                wait = 10;
                return;
            }
            if (owned(mc, pending) <= pendingBefore) {
                finish(mc, "Stopped: a trade did not go through.");
                return;
            }
            say(mc, "Bought " + name(pending));
            boughtHere = true;
            pending = null;
        }
        boolean soldOut = false;
        for (int i = 0; i < menu.getOffers().size(); i++) {
            MerchantOffer offer = menu.getOffers().get(i);
            if (!offer.getResult().is(Items.ENCHANTED_BOOK)) continue;
            for (Want w : wants) {
                if (stored(offer.getResult()).getLevel(w.enchant()) != w.level() || owned(mc, w) >= w.total()) continue;
                int price = offer.getCostA().getCount();
                if (price > maxPrice) {
                    dearest.merge(w, price, Math::min);
                } else if (offer.isOutOfStock()) {
                    soldOut = true;
                } else if (count(mc, Items.EMERALD) + inPayment(menu, Items.EMERALD) < price
                        || count(mc, Items.BOOK) + inPayment(menu, Items.BOOK) < 1) {
                    finish(mc, "Stopped: not enough emeralds or plain books.");
                    return;
                } else if (mc.player.getInventory().getFreeSlot() < 0) {
                    finish(mc, "Stopped: inventory is full.");
                    return;
                } else {
                    pending = w;
                    clicked = false;
                    pendingBefore = owned(mc, w);
                    menu.setSelectionHint(i);
                    menu.tryMoveItems(i);
                    mc.getConnection().send(new ServerboundSelectTradePacket(i));
                    wait = 10;
                    return;
                }
            }
        }
        // Open the same librarian again if it restocks instantly and we bought something.
        if (!(soldOut && boughtHere)) visited.add(villager == null ? -1 : villager.getId());
        mc.player.closeContainer();
        opened = false;
        villager = null;
        wait = 10;
        if (allBought(mc)) finish(mc, "All books bought.");
    }

    /** Items already sitting in the two payment slots of the trade screen. */
    private static int inPayment(MerchantMenu menu, Item item) {
        int total = 0;
        for (int i = 0; i < 2; i++) {
            ItemStack s = menu.getSlot(i).getItem();
            if (s.is(item)) total += s.getCount();
        }
        return total;
    }

    private static void finish(Minecraft mc, String reason) {
        if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
        for (Want w : wants) {
            int missing = w.total() - owned(mc, w);
            if (missing <= 0) continue;
            Integer price = dearest.get(w);
            say(mc, "Still need " + missing + " x " + name(w)
                    + (price == null ? "" : " (cheapest too dear: " + price + ")"));
        }
        stop(reason);
    }

    private static void tradeXp(Minecraft mc, MerchantMenu menu) {
        release(mc);
        if (!opened) {
            opened = true;
            boughtHere = false;
            wait = 15;
            return;
        }
        if (buyingBottle) {
            if (!clicked && menu.getSlot(2).hasItem() && menu.getCarried().isEmpty()) {
                clicked = true;
                click(mc, menu, 2, 0, ClickType.PICKUP);
                // Top up a bottle stack first, then use empty slots.
                for (int pass = 0; pass < 2 && !menu.getCarried().isEmpty(); pass++) {
                    for (int i = 3; i < menu.slots.size() && !menu.getCarried().isEmpty(); i++) {
                        ItemStack s = menu.getSlot(i).getItem();
                        if (pass == 0 ? s.is(Items.EXPERIENCE_BOTTLE) && s.getCount() < 64 : s.isEmpty()) {
                            click(mc, menu, i, 0, ClickType.PICKUP);
                        }
                    }
                }
                wait = 8;
                return;
            }
            if (count(mc, Items.EXPERIENCE_BOTTLE) <= bottlesBefore) {
                stop("Stopped: a trade did not go through.");
                return;
            }
            buyingBottle = false;
            boughtHere = true;
        }
        boolean soldOut = false;
        if (count(mc, Items.EXPERIENCE_BOTTLE) < bottles) {
            for (int i = 0; i < menu.getOffers().size(); i++) {
                MerchantOffer offer = menu.getOffers().get(i);
                if (!offer.getResult().is(Items.EXPERIENCE_BOTTLE) || offer.getCostA().getCount() > maxPrice) continue;
                if (offer.isOutOfStock()) {
                    soldOut = true;
                } else if (count(mc, Items.EMERALD) + inPayment(menu, Items.EMERALD) < offer.getCostA().getCount()) {
                    stop("Stopped: not enough emeralds.");
                    return;
                } else if (mc.player.getInventory().getFreeSlot() < 0) {
                    stop("Stopped: inventory is full.");
                    return;
                } else {
                    buyingBottle = true;
                    clicked = false;
                    bottlesBefore = count(mc, Items.EXPERIENCE_BOTTLE);
                    menu.setSelectionHint(i);
                    menu.tryMoveItems(i);
                    mc.getConnection().send(new ServerboundSelectTradePacket(i));
                    wait = 8;
                    return;
                }
            }
        }
        if (!(soldOut && boughtHere)) visited.add(villager == null ? -1 : villager.getId());
        mc.player.closeContainer();
        opened = false;
        villager = null;
        wait = 10;
        if (count(mc, Items.EXPERIENCE_BOTTLE) >= bottles) stop("Got the XP bottles. Now tap Apply.");
    }

    // ---- what to buy ----

    private static void readWants(Minecraft mc) {
        GearPlan.refresh();
        Map<String, Want> found = new LinkedHashMap<>();
        GearPlan.SELECTED.forEach((slot, entry) -> {
            ItemStack gear = mc.player.getInventory().getItem(slot);
            entry.enchants.forEach((enchant, level) -> {
                if (EnchantmentHelper.getItemEnchantmentLevel(enchant, gear) >= level) return;
                String key = enchant.getRegisteredName() + " " + level;
                Want old = found.get(key);
                int extra = old == null ? BooksScreen.SPARE.getOrDefault(key, 0) : 0;
                found.put(key, new Want(enchant, level, (old == null ? extra : old.total()) + 1));
            });
        });
        wants.clear();
        wants.addAll(found.values());
    }

    private static boolean allBought(Minecraft mc) {
        for (Want w : wants) {
            if (owned(mc, w) < w.total()) return false;
        }
        return true;
    }

    private static int owned(Minecraft mc, Want w) {
        int total = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.is(Items.ENCHANTED_BOOK) && stored(s).getLevel(w.enchant()) == w.level()) total += s.getCount();
        }
        return total;
    }

    private static int count(Minecraft mc, Item item) {
        int total = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.is(item)) total += s.getCount();
        }
        return total;
    }

    private static ItemEnchantments stored(ItemStack s) {
        return s.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
    }

    private static String name(Want w) {
        return Enchantment.getFullname(w.enchant(), w.level()).getString();
    }

    // ---- movement, clicks, files ----

    /** Walks along the points. Returns false if stuck. */
    static boolean follow(Minecraft mc, List<Vec3> points) {
        LocalPlayer player = mc.player;
        Vec3 next = points.get(0);
        double dx = next.x - player.getX(), dz = next.z - player.getZ();
        if (dx * dx + dz * dz < 0.2 && Math.abs(next.y - player.getY()) < 1.2) {
            points.remove(0);
            walkTicks = 0;
            if (points.isEmpty()) release(mc);
            return true;
        }
        walkTo(mc, next);
        if (next.y > player.getY() + 0.6) mc.options.keyJump.setDown(true);
        return walkTicks <= 60;
    }

    private static void walkTo(Minecraft mc, Vec3 target) {
        LocalPlayer player = mc.player;
        walkTicks++;
        double dx = target.x - player.getX(), dz = target.z - player.getZ();
        player.setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90));
        mc.options.keyUp.setDown(true);
        mc.options.keyJump.setDown(player.horizontalCollision);
    }

    static void look(LocalPlayer player, Vec3 target) {
        Vec3 eye = player.getEyePosition();
        double dx = target.x - eye.x, dy = target.y - eye.y, dz = target.z - eye.z;
        player.setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90));
        player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
    }

    static void release(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
    }

    static void click(Minecraft mc, AbstractContainerMenu menu, int slot, int button, ClickType type) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, button, type, mc.player);
    }

    static void say(Minecraft mc, String text) {
        LOG.add(text);
        if (LOG.size() > 7) LOG.remove(0);
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[AutoGear] " + text), false);
    }

    private static Path routeFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("autogear-route.txt");
    }

    private static void saveRoute() {
        List<String> lines = new ArrayList<>();
        for (Vec3 p : route) lines.add(p.x + " " + p.y + " " + p.z);
        try {
            Files.write(routeFile(), lines);
        } catch (Exception e) {
            say(Minecraft.getInstance(), "Could not save the route.");
        }
    }

    private static void loadRoute() {
        if (!Files.exists(routeFile())) return;
        try {
            for (String line : Files.readAllLines(routeFile())) {
                String[] p = line.split(" ");
                route.add(new Vec3(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])));
            }
        } catch (Exception e) {
            route.clear();
        }
    }
}
