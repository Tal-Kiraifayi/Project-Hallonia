package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.Check.Outcome;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * A totem of undying that saved a companion is gone from its pack and from the record at once (HAL-DEF-41). The body
 * holds copies of the pack's items, so what the game uses up on the body's copy is the pack's own to lose. The same
 * claim as the mod's {@code pack_totem_is_used_up}. Each check is a demo of its own with a stand-in owner, hit for
 * real, and reads the pack and the owner's record in the same tick as the hit. No check stops at a fixed tick: a step
 * waits for what it needs to see. Tested in GitHub run 53111885139: 5 of 5 Paper starts, and the planted faults
 * turned them red.
 */
final class TotemChecks {
    private static final int DEADLY = 1000;
    private static final Material TOTEM = Material.TOTEM_OF_UNDYING;
    private static final int MAIN_HAND = 40;
    private static final int OFF_HAND = 41;

    private TotemChecks() {
    }

    static List<Check> all() {
        return List.of(new EachTotemIsUsedUp(), new OneOfAStackAndOnlyInTheHand(), new ACancelledRescueKeepsTheTotem(),
                new AnUncancelledRescueWithASword());
    }

    /** A demo with a stand-in owner and a companion in the arena, ticked by the check; no screen is opened. */
    private abstract static class Scene implements Check {
        private final StringBuilder seen = new StringBuilder();
        private final List<Listener> listeners = new ArrayList<>();
        DemoMode demo;
        AiOrderChecks.TypedScene typed;
        private int stage;

        @Override
        public final void start(Arena arena) {
            JavaPlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
            demo = new DemoMode(plugin, arena.held, arena.beds, CheckRecordFolders.fresh(), CheckDemoRecord.DEFAULT);
            listeners.addAll(demo.packListeners());
            listeners.forEach(listener -> Bukkit.getPluginManager().registerEvents(listener, plugin));
            typed = AiOrderChecks.TypedScene.joined(arena, demo, StandInPlayer.NAME, 0);
        }

        @Override
        public final Outcome tick(Arena arena, int tick) {
            demo.tick();
            DemoCompanion companion = typed.companion();
            if (companion == null || companion.body() == null) {
                return null;
            }
            Outcome outcome = step(companion, stage);
            if (outcome != null) {
                return end(outcome);
            }
            return null;
        }

        /** One step of the script; the scene moves on at {@link #next}. Null means wait for what the step needs. */
        abstract Outcome step(DemoCompanion companion, int stage);

        final void next() {
            stage++;
        }

        final void say(String what) {
            seen.append(seen.isEmpty() ? "" : "; ").append(what);
        }

        final String said() {
            return seen.toString();
        }

        final Outcome verdict(boolean pass) {
            return pass ? Outcome.pass(said()) : Outcome.fail(said());
        }

        final void listen(Listener extra) {
            listeners.add(extra);
            Bukkit.getPluginManager().registerEvents(extra, JavaPlugin.getPlugin(SpikePlugin.class));
        }

        private Outcome end(Outcome outcome) {
            listeners.forEach(listener -> HandlerList.unregisterAll(listener));
            demo.removeAll();
            return outcome;
        }

        @Override
        public final Outcome onTimeout(Arena arena) {
            return end(Outcome.fail("timed out at step " + stage + "; " + said()));
        }

        @Override
        public final void onThrow(Arena arena) {
            end(Outcome.fail("threw"));
        }

        final void totemsIn(CompanionPack pack, Mannequin body, String when) {
            say(when + ": pack main hand " + slot(pack, MAIN_HAND) + ", off hand " + slot(pack, OFF_HAND)
                    + ", carried " + carried(pack) + ", in the record " + StoredPack.count(typed.player, TOTEM)
                    + ", body main hand " + body.getEquipment().getItemInMainHand().getAmount()
                    + ", off hand " + body.getEquipment().getItemInOffHand().getAmount());
        }

        static int slot(CompanionPack pack, int index) {
            ItemStack item = pack.getInventory().getItem(index);
            return item != null && item.getType() == TOTEM ? item.getAmount() : 0;
        }

        static int carried(CompanionPack pack) {
            int total = 0;
            for (int index = 0; index < CompanionPack.STORAGE_SLOTS; index++) {
                total += slot(pack, index);
            }
            return total;
        }

        static int all(CompanionPack pack) {
            return carried(pack) + slot(pack, MAIN_HAND) + slot(pack, OFF_HAND);
        }

        /** Hits for real; only once the last one's protection has run out, else the game would not count it. */
        static boolean canBeHit(Mannequin body) {
            return body.isValid() && !body.isDead() && body.getNoDamageTicks() == 0;
        }
    }

    /** The mod's check, in the game's own words: a totem in each hand, two deadly hits survived, dead at the third. */
    private static final class EachTotemIsUsedUp extends Scene {
        @Override
        public String id() {
            return "pack_totem_is_used_up";
        }

        @Override
        public String claim() {
            return "A companion with a totem in each hand survives two deadly hits and dies of the third: each totem is"
                    + " gone from the pack and from the owner's record in the same tick as the hit, the main hand's"
                    + " first, and stays gone";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        Outcome step(DemoCompanion companion, int stage) {
            CompanionPack pack = companion.pack();
            Mannequin body = companion.body();
            switch (stage) {
                case 0 -> {
                    pack.getInventory().setItem(MAIN_HAND, new ItemStack(TOTEM));
                    pack.getInventory().setItem(OFF_HAND, new ItemStack(TOTEM));
                    companion.dress();
                    demo.recordNow(typed.player.id());
                    totemsIn(pack, body, "staged");
                    next();
                }
                case 1 -> {
                    if (canBeHit(body)) {
                        body.damage(DEADLY);
                        totemsIn(pack, body, "after the first hit, alive " + !body.isDead());
                        boolean right = !body.isDead() && slot(pack, MAIN_HAND) == 0 && slot(pack, OFF_HAND) == 1
                                && StoredPack.count(typed.player, TOTEM) == 1;
                        if (!right) {
                            return verdict(false);
                        }
                        next();
                    }
                }
                case 2 -> {
                    if (canBeHit(body)) {
                        body.damage(DEADLY);
                        totemsIn(pack, body, "after the second hit, alive " + !body.isDead());
                        boolean right = !body.isDead() && all(pack) == 0 && StoredPack.count(typed.player, TOTEM) == 0;
                        if (!right) {
                            return verdict(false);
                        }
                        next();
                    }
                }
                default -> {
                    if (canBeHit(body)) {
                        body.damage(DEADLY);
                        say("after the third hit, dead " + body.isDead());
                        return verdict(body.isDead());
                    }
                }
            }
            return null;
        }
    }

    /**
     * Three totems in the main hand: one goes, two stay. Then the stack is moved to a carried slot while the body still
     * holds its copy (a dressing that has not happened yet): the next rescue is the body's copy, and one totem goes
     * from the pack all the same. With the body dressed again its hands are empty, and the one totem that lies in the
     * pack saves nobody: the game uses only what is in a hand. It stays.
     */
    private static final class OneOfAStackAndOnlyInTheHand extends Scene {
        @Override
        public String id() {
            return "pack_totem_of_a_stack_goes_one_for_one_rescue";
        }

        @Override
        public String claim() {
            return "Of 3 totems in the main hand one goes at a rescue, also when the pack was changed since the body"
                    + " was dressed; one that lies in the pack only saves nobody and stays; the record agrees"
                    + " each time";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        Outcome step(DemoCompanion companion, int stage) {
            CompanionPack pack = companion.pack();
            Mannequin body = companion.body();
            switch (stage) {
                case 0 -> {
                    pack.getInventory().setItem(MAIN_HAND, new ItemStack(TOTEM, 3));
                    companion.dress();
                    demo.recordNow(typed.player.id());
                    totemsIn(pack, body, "staged");
                    next();
                }
                case 1 -> {
                    if (canBeHit(body)) {
                        body.damage(DEADLY);
                        totemsIn(pack, body, "after the first hit, alive " + !body.isDead());
                        if (body.isDead() || slot(pack, MAIN_HAND) != 2 || StoredPack.count(typed.player, TOTEM) != 2) {
                            return verdict(false);
                        }
                        // As a click on the pack does it, before the tidying that dresses the body a tick later.
                        pack.getInventory().setItem(0, pack.getInventory().getItem(MAIN_HAND));
                        pack.getInventory().setItem(MAIN_HAND, null);
                        pack.markEmptySlots();
                        demo.recordNow(typed.player.id());
                        next();
                    }
                }
                case 2 -> {
                    if (canBeHit(body)) {
                        body.damage(DEADLY);
                        totemsIn(pack, body, "after the second hit (the pack changed, the body not dressed), alive "
                                + !body.isDead());
                        if (body.isDead() || all(pack) != 1 || StoredPack.count(typed.player, TOTEM) != 1) {
                            return verdict(false);
                        }
                        companion.dress();
                        say("dressed again, body main hand " + body.getEquipment().getItemInMainHand().getAmount());
                        next();
                    }
                }
                default -> {
                    if (canBeHit(body)) {
                        body.damage(DEADLY);
                        totemsIn(pack, body, "after the third hit, dead " + body.isDead());
                        return verdict(body.isDead() && all(pack) == 1 && StoredPack.count(typed.player, TOTEM) == 1);
                    }
                }
            }
            return null;
        }
    }

    /** Another plugin cancels the resurrection: the game keeps the totem, so the pack keeps it and the body dies. */
    private static final class ACancelledRescueKeepsTheTotem extends Scene {
        private boolean cancelling;

        @Override
        public String id() {
            return "pack_totem_a_cancelled_rescue_is_not_used";
        }

        @Override
        public String claim() {
            return "A plugin that cancels the resurrection of a companion with a totem in its main hand: it dies,"
                    + " and the totem is still in the pack and in the owner's record";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        Outcome step(DemoCompanion companion, int stage) {
            CompanionPack pack = companion.pack();
            Mannequin body = companion.body();
            if (stage == 0) {
                pack.getInventory().setItem(MAIN_HAND, new ItemStack(TOTEM));
                companion.dress();
                demo.recordNow(typed.player.id());
                listen(new Canceller(body));
                totemsIn(pack, body, "staged, and a listener cancels the rescue");
                next();
            } else if (canBeHit(body)) {
                body.damage(DEADLY);
                totemsIn(pack, body, "after the hit, dead " + body.isDead());
                return verdict(body.isDead() && slot(pack, MAIN_HAND) == 1
                        && StoredPack.count(typed.player, TOTEM) == 1);
            }
            return null;
        }

        /** Cancels at HIGH, as a protection plugin would; the plugin's own listener hears it last, at MONITOR. */
        private static final class Canceller implements Listener {
            private final Mannequin body;

            Canceller(Mannequin body) {
                this.body = body;
            }

            @EventHandler(priority = EventPriority.HIGH)
            public void onResurrect(EntityResurrectEvent event) {
                if (event.getEntity().equals(body)) {
                    event.setCancelled(true);
                }
            }
        }
    }

    /** Another plugin un-cancels a rescue that has no totem: the game takes nothing, so the pack loses nothing. */
    private static final class AnUncancelledRescueWithASword extends Scene {
        @Override
        public String id() {
            return "pack_totem_an_uncancelled_rescue_with_a_sword_takes_nothing";
        }

        @Override
        public String claim() {
            return "A plugin that un-cancels the resurrection of a companion holding an iron sword, no totem: it lives,"
                    + " and the sword is still in the pack's main hand, one of it";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        Outcome step(DemoCompanion companion, int stage) {
            CompanionPack pack = companion.pack();
            Mannequin body = companion.body();
            if (stage == 0) {
                pack.getInventory().setItem(MAIN_HAND, new ItemStack(Material.IRON_SWORD));
                companion.dress();
                listen(new Uncanceller(body));
                say("staged, and a listener un-cancels the rescue");
                next();
            } else if (canBeHit(body)) {
                body.damage(DEADLY);
                ItemStack held = pack.getInventory().getItem(MAIN_HAND);
                say("after the hit, alive " + !body.isDead() + ": pack main hand "
                        + (held == null ? "nothing" : held.getType() + " x" + held.getAmount()));
                return verdict(!body.isDead() && held != null && held.getType() == Material.IRON_SWORD
                        && held.getAmount() == 1);
            }
            return null;
        }

        /** At HIGH, as a plugin that lets a rescue through would. */
        private static final class Uncanceller implements Listener {
            private final Mannequin body;

            Uncanceller(Mannequin body) {
                this.body = body;
            }

            @EventHandler(priority = EventPriority.HIGH)
            public void onResurrect(EntityResurrectEvent event) {
                if (event.getEntity().equals(body)) {
                    event.setCancelled(false);
                }
            }
        }
    }
}
