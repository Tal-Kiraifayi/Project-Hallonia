package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.paper.body.MannequinBody;
import dev.hallonia.spike.paper.companion.StartingItems;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackHandOver;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * A call of ours outside the tick that gives the owner an item and then throws, over the live record. The page's rule
 * (docs/companion-persistence-stored-record.md, sections 3 and 6): such a call writes the record at its end, so that
 * what any save writes, the owner's inventory and the record together, holds each item once. A throw is no exception
 * from it. In all but one the item is the companion's meal, which finds its pack full and goes to its owner; in that
 * one it stays beside the pack. The save is taken in the call of the throw, before a tick can write, and what it is to
 * hold is not what the file held before the call: a write that was left out shows.
 */
final class WriteAfterAThrowChecks {
    private WriteAfterAThrowChecks() {
    }

    static List<Check> all() {
        return List.of(new FreshWhoseOldBodyWillNotGo(), new FreshWhoseNewBodyThrows(), new LeaveWhoseLogThrows(),
                new FreshWhoseOldPackWillNotClear(), new FreshInAMealWhoseOldPackWillNotClear());
    }

    /** A player with a full pack and one stew that is not in it, over the live record. */
    private abstract static class WithAFullPack extends ShadowRecordChecks.ShadowCheck {
        private Map<Material, Integer> total = Map.of();

        WithAFullPack(int number) {
            super(number, RecordUse.LIVE);
        }

        /** Makes the call throw, makes it, and says what is wrong with the scene it left; the fault ends with it. */
        abstract void callThatThrows();

        /** For a call that changes nothing the file has: else the file of before it would do for the one after. */
        void changeWhatTheFileDoesNotHaveYet() {
        }

        /** How a slot of a new pack is written, and one of a retired pack cleared. */
        PackHandOver.PackWrite write() {
            return PackHandOver.PLAIN;
        }

        /** How the bodies of this check's companions are made and taken out. */
        BodyMaker<MannequinBody> bodies(BodyMaker<MannequinBody> usual) {
            return usual;
        }

        @Override
        final DemoMode demoOf(SpikePlugin plugin) {
            CompanionMaker maker = new CompanionMaker(plugin.heldBodies(), plugin.bedMarks(), DemoMode.COMPANION_NAME,
                    event -> { }, StartingItems.KIT_AND_BREAD, this::bodies, write(), PackHandOver.PLAIN_LOOK);
            DemoMode made = new DemoMode(plugin, maker, LoopCompanions.NONE, CompanionSettings.DEFAULTS,
                    InstantSource.system(), CheckRecordFolders.fresh(), RecordUse.LIVE);
            made.liveSeams(new LiveRecord.Seams(UnaryOperator.identity(), UnaryOperator.identity(), bound(),
                    lines::add, LiveRecord.TrySeams.NONE), () -> { });
            return made;
        }

        final void fillThePack() {
            clearScene();
            for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
                setSlot(slot, new ItemStack(Material.COBBLESTONE, 64));
            }
        }

        /** The call, with a save in the same call; the record holds the stew beside the full pack as it is made. */
        final void callAndSave() {
            demo.recordNow(login.id());
            expect(stewsIn(inShadow(self())) == 1 && stewsIn(inInventory(self())) == 0,
                    "not staged: the record does not have the stew beside the pack, or its owner has one");
            changeWhatTheFileDoesNotHaveYet();
            total = everything();
            callThatThrows();
            companion = demo.of(login.id());
            expectEachItemOnce("as the call threw");
        }

        /**
         * Two ticks on, still so. Then something changes in the pack, and two more ticks on the file has it: the file
         * can hold that only if the companion there now is one the record is written from.
         */
        final List<Step> stillWrittenAfterwards() {
            return List.of(
                    ticks(2),
                    doIt(() -> {
                        expectEachItemOnce("two ticks on");
                        setSlot(1, new ItemStack(Material.EMERALD, 5));
                        total = everything();
                    }),
                    ticks(2),
                    doIt(() -> {
                        expectEachItemOnce("two ticks after a change in the pack");
                        expect(savedInFile().getOrDefault(Material.EMERALD, 0) == 5,
                                "what went into the pack later is not in the file");
                    }));
        }

        final void expectEachItemOnce(String when) {
            ShadowRecordChecks.conservation(total, savedNow(), onTheGround())
                    .forEach(line -> wrong.add(when + ": " + line));
            expect(shadowIsPack(), "the record is not the pack " + when);
        }

        /** Does the work, which must throw what this check staged to its caller. */
        final void expectTheThrow(Runnable work) {
            try {
                work.run();
                wrong.add("the throw did not reach the caller");
            } catch (IllegalStateException | AssertionError thrown) {
                expect(id().equals(thrown.getMessage()), "another throw reached the caller: " + thrown);
            }
        }

        final void typeFresh() {
            demo.command().onCommand(self(), null, "companion", new String[] {"fresh"});
        }

        static int stewsIn(Map<Material, Integer> items) {
            return items.getOrDefault(Material.MUSHROOM_STEW, 0);
        }
    }

    /** A companion eats its only stew, its pack full; the call is made while the record has the stew beside the pack. */
    private abstract static class InAMealWithAFullPack extends WithAFullPack {
        private static final int HUNGRY = 10;

        InAMealWithAFullPack(int number) {
            super(number);
        }

        @Override
        final List<Step> script() {
            List<Step> steps = new ArrayList<>(List.of(
                    until(() -> companion.body() != null && companion.body().isValid()),
                    doIt(() -> {
                        fillThePack();
                        setSlot(0, new ItemStack(Material.MUSHROOM_STEW));
                        companion.hunger().set(HUNGRY, 0.0F);
                    }),
                    whenAMealIsUnderWay(() -> {
                        setSlot(0, new ItemStack(Material.COBBLESTONE, 64));
                        callAndSave();
                        expect(stewsIn(inInventory(self())) == 1, "not staged: the stew did not go to its owner");
                    })));
            steps.addAll(stillWrittenAfterwards());
            steps.add(() -> verdict("the stew once in the file, with its owner; in the file " + savedInFile()));
            return steps;
        }
    }

    private static final class FreshWhoseOldBodyWillNotGo extends InAMealWithAFullPack {
        private boolean bodyStays;

        FreshWhoseOldBodyWillNotGo() {
            super(57);
        }

        @Override
        public String id() {
            return "fresh_in_a_meal_whose_old_body_will_not_go_is_in_the_record";
        }

        @Override
        public String claim() {
            return "/companion fresh in the middle of a stew, the pack full, and the old body can't be taken out: the"
                    + " stew goes to its owner, the throw reaches the caller and the old companion stays; a save in the"
                    + " same call and one two ticks on hold each item once, the record being the pack";
        }

        @Override
        BodyMaker<MannequinBody> bodies(BodyMaker<MannequinBody> usual) {
            return at -> Optional.of(new MannequinBody(usual.make(at).orElseThrow().mannequin(),
                    RealPlayerChecks.plugin().heldBodies()) {
                @Override
                public void takeOutOfTheWorld() {
                    if (bodyStays) {
                        throw new IllegalStateException(id());
                    }
                    super.takeOutOfTheWorld();
                }
            });
        }

        @Override
        void callThatThrows() {
            DemoCompanion old = companion;
            bodyStays = true;
            expectTheThrow(this::typeFresh);
            bodyStays = false;
            expect(demo.of(login.id()) == old, "the old companion did not stay");
        }
    }

    private static final class FreshWhoseNewBodyThrows extends InAMealWithAFullPack {
        private boolean noBodyIsMade;

        FreshWhoseNewBodyThrows() {
            super(58);
        }

        @Override
        public String id() {
            return "fresh_in_a_meal_whose_new_body_throws_is_in_the_record";
        }

        @Override
        public String claim() {
            return "/companion fresh in the middle of a stew, the pack full, and the new companion's body can't be"
                    + " made: the stew goes to its owner, the throw reaches the caller and the new companion has the"
                    + " pack; a save in the same call and one two ticks on hold each item once, the record being the"
                    + " new pack";
        }

        @Override
        BodyMaker<MannequinBody> bodies(BodyMaker<MannequinBody> usual) {
            return at -> {
                if (noBodyIsMade) {
                    throw new IllegalStateException(id());
                }
                return usual.make(at);
            };
        }

        @Override
        void callThatThrows() {
            DemoCompanion old = companion;
            noBodyIsMade = true;
            expectTheThrow(this::typeFresh);
            noBodyIsMade = false;
            expect(demo.of(login.id()) != null && demo.of(login.id()) != old, "there is no new companion");
        }
    }

    private static final class LeaveWhoseLogThrows extends InAMealWithAFullPack {
        LeaveWhoseLogThrows() {
            super(59);
        }

        @Override
        public String id() {
            return "leave_in_a_meal_whose_log_throws_is_in_the_record";
        }

        @Override
        public String claim() {
            return "A companion leaves by itself in the middle of a stew, the pack full, and the server's log throws at"
                    + " the line that it is put away: the stew goes to its owner, the throw reaches the caller and the"
                    + " companion is put away; a save in the same call and one two ticks on hold each item once, the"
                    + " record being the pack";
        }

        /** On the plugin's log for this one call only: the other checks of this run write to it too. */
        @Override
        void callThatThrows() {
            Handler throwing = new Handler() {
                @Override
                public void publish(LogRecord entry) {
                    if (entry.getMessage().contains(CompanionSession.PUT_AWAY_LINE)) {
                        throw new IllegalStateException(id());
                    }
                }

                @Override
                public void flush() {
                }

                @Override
                public void close() {
                }
            };
            RealPlayerChecks.plugin().getLogger().addHandler(throwing);
            try {
                expectTheThrow(() -> demo.leaveFor(login.id()));
            } finally {
                RealPlayerChecks.plugin().getLogger().removeHandler(throwing);
            }
            expect(demo.isPutAway(login.id()), "the companion is not put away");
        }
    }

    /** Clears no slot of a retired pack while it is told so: an Error comes instead. Every other write is play's. */
    private static final class ClearingThatFails implements PackHandOver.PackWrite {
        private final String error;
        private boolean on;
        private int failed;

        ClearingThatFails(String error) {
            this.error = error;
        }

        @Override
        public void put(CompanionPack pack, int slot, ItemStack item) {
            if (on && item == null) {
                failed++;
                throw new AssertionError(error);
            }
            PackHandOver.PLAIN.put(pack, slot, item);
        }

        /** What must hold once {@code fresh}, during which nothing is cleared, has thrown the Error to its caller. */
        void during(WithAFullPack check, Runnable fresh) {
            DemoCompanion old = check.companion;
            on = true;
            check.expectTheThrow(fresh);
            on = false;
            DemoCompanion now = check.demo.of(check.login.id());
            check.expect(failed > 0, "not staged: no slot of the old pack was cleared");
            check.expect(now != null && now != old, "there is no new companion");
            check.expect(now != null && now.body() != null && now.body().isValid(), "the new companion has no body");
            check.expect(old.pack().takesNothing(), "the old pack was not marked as handed over");
        }
    }

    /** With no meal: the stew was beside the pack already, and an owner's change to the pack is not in the file yet. */
    private static final class FreshWhoseOldPackWillNotClear extends WithAFullPack {
        private final ClearingThatFails clearing = new ClearingThatFails(id());

        FreshWhoseOldPackWillNotClear() {
            super(60);
        }

        @Override
        public String id() {
            return "fresh_whose_old_pack_will_not_clear_keeps_what_was_beside_it";
        }

        @Override
        public String claim() {
            return "/companion fresh with a stew kept beside the full pack and 3 diamonds just put into it, and an"
                    + " Error as the retired pack is cleared: the Error reaches the caller, the new companion stands"
                    + " there with the pack and the stew beside it, the old pack moves nothing any more; a save in the"
                    + " same call has the diamonds and the stew once each, the record being the new pack, and what goes"
                    + " into the pack later is in the file too";
        }

        @Override
        PackHandOver.PackWrite write() {
            return clearing;
        }

        @Override
        void changeWhatTheFileDoesNotHaveYet() {
            setSlot(0, new ItemStack(Material.DIAMOND, 3));
            expect(!inShadow(self()).containsKey(Material.DIAMOND), "not staged: the record has the diamonds already");
        }

        @Override
        void callThatThrows() {
            clearing.during(this, this::typeFresh);
        }

        @Override
        List<Step> script() {
            List<Step> steps = new ArrayList<>(List.of(
                    until(() -> companion.body() != null && companion.body().isValid()),
                    doIt(() -> {
                        fillThePack();
                        companion.keepsBesideThePack(new ItemStack(Material.MUSHROOM_STEW));
                        callAndSave();
                        expect(companion.keptForThePack().equals(List.of(new ItemStack(Material.MUSHROOM_STEW))),
                                "beside the new pack: " + companion.keptForThePack());
                    })));
            steps.addAll(stillWrittenAfterwards());
            steps.add(() -> verdict("the stew once in the file, beside the new pack; in the file " + savedInFile()));
            return steps;
        }
    }

    /** The same Error with the stew on its way to the owner: the file of before the call has it beside the pack. */
    private static final class FreshInAMealWhoseOldPackWillNotClear extends InAMealWithAFullPack {
        private final ClearingThatFails clearing = new ClearingThatFails(id());

        FreshInAMealWhoseOldPackWillNotClear() {
            super(61);
        }

        @Override
        public String id() {
            return "fresh_in_a_meal_whose_old_pack_will_not_clear_is_in_the_record";
        }

        @Override
        public String claim() {
            return "/companion fresh in the middle of a stew, the pack full, and an Error as the retired pack is"
                    + " cleared: the stew goes to its owner, the Error reaches the caller and the new companion stands"
                    + " there with the pack; a save in the same call and one two ticks on hold each item once, the"
                    + " record being the new pack, and what goes into the pack later is in the file too";
        }

        @Override
        PackHandOver.PackWrite write() {
            return clearing;
        }

        @Override
        void callThatThrows() {
            clearing.during(this, this::typeFresh);
        }
    }
}
