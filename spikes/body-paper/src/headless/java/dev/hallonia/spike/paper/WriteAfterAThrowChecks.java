package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.CompanionSettings;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

/**
 * A call of ours outside the tick that gives the owner an item and then throws, over the live record. The page's rule
 * (docs/companion-persistence-stored-record.md, sections 3 and 6): such a call writes the record at its end, so that
 * what any save writes, the owner's inventory and the record together, holds each item once. A throw is no exception
 * from it. In each check the item is the companion's meal, which finds its pack full and goes to its owner; the save is
 * taken in the call of the throw, before a tick can write.
 */
final class WriteAfterAThrowChecks {
    private WriteAfterAThrowChecks() {
    }

    static List<Check> all() {
        return List.of(new FreshWhoseOldBodyWillNotGo(), new FreshWhoseNewBodyThrows(), new LeaveWhoseLogThrows());
    }

    /** A companion eats its only stew, its pack full; the call is made while the record has the stew beside the pack. */
    private abstract static class InAMealWithAFullPack extends ShadowRecordChecks.ShadowCheck {
        private static final int HUNGRY = 10;
        private Map<Material, Integer> total = Map.of();

        InAMealWithAFullPack(int number) {
            super(number, RecordUse.LIVE);
        }

        /** Makes the call throw, makes it, and says what is wrong with the scene it left; the fault ends with it. */
        abstract void callThatThrows();

        /** How the bodies of this check's companions are made and taken out. */
        BodyMaker<MannequinBody> bodies(BodyMaker<MannequinBody> usual) {
            return usual;
        }

        @Override
        final DemoMode demoOf(SpikePlugin plugin) {
            CompanionMaker maker = new CompanionMaker(plugin.heldBodies(), plugin.bedMarks(), DemoMode.COMPANION_NAME,
                    event -> { }, this::bodies, PackHandOver.PLAIN, PackHandOver.PLAIN_LOOK);
            DemoMode made = new DemoMode(plugin, maker, LoopCompanions.NONE, CompanionSettings.DEFAULTS,
                    InstantSource.system(), CheckRecordFolders.fresh(), RecordUse.LIVE);
            made.liveSeams(new LiveRecord.Seams(UnaryOperator.identity(), UnaryOperator.identity(), bound(),
                    lines::add, LiveRecord.TrySeams.NONE), () -> { });
            return made;
        }

        @Override
        final List<Step> script() {
            return List.of(
                    until(() -> companion.body() != null && companion.body().isValid()),
                    doIt(() -> {
                        clearScene();
                        for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
                            setSlot(slot, new ItemStack(Material.COBBLESTONE, 64));
                        }
                        setSlot(0, new ItemStack(Material.MUSHROOM_STEW));
                        companion.hunger().set(HUNGRY, 0.0F);
                    }),
                    whenAMealIsUnderWay(() -> {
                        setSlot(0, new ItemStack(Material.COBBLESTONE, 64));
                        demo.recordNow(login.id());
                        expect(stewsIn(inShadow(self())) == 1 && stewsIn(inInventory(self())) == 0,
                                "not staged: the record does not have the stew in hand, or its owner has one");
                        total = everything();
                        callThatThrows();
                        companion = demo.of(login.id());
                        expect(stewsIn(inInventory(self())) == 1, "not staged: the stew did not go to its owner");
                        wrong.addAll(ShadowRecordChecks.conservation(total, savedNow(), onTheGround()));
                        expect(shadowIsPack(), "the record is not the pack as the call threw");
                    }),
                    ticks(2),
                    () -> {
                        wrong.addAll(ShadowRecordChecks.conservation(total, savedNow(), onTheGround()));
                        expect(shadowIsPack(), "the record is not the pack two ticks on");
                        return verdict("the stew once in the file, with its owner; in the file " + savedInFile());
                    });
        }

        /** Does the work, which must throw what this check staged to its caller. */
        final void expectTheThrow(Runnable work) {
            try {
                work.run();
                wrong.add("the throw did not reach the caller");
            } catch (IllegalStateException thrown) {
                expect(id().equals(thrown.getMessage()), "another throw reached the caller: " + thrown);
            }
        }

        final void typeFresh() {
            demo.command().onCommand(self(), null, "companion", new String[] {"fresh"});
        }

        private static int stewsIn(Map<Material, Integer> items) {
            return items.getOrDefault(Material.MUSHROOM_STEW, 0);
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
            return at -> new MannequinBody(usual.make(at).mannequin(), RealPlayerChecks.plugin().heldBodies()) {
                @Override
                public void takeOutOfTheWorld() {
                    if (bodyStays) {
                        throw new IllegalStateException(id());
                    }
                    super.takeOutOfTheWorld();
                }
            };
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
}
