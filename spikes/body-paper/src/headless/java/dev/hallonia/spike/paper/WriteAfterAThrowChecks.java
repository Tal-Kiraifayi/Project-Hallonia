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
        return List.of(new FreshWhoseOldBodyWillNotGo(), new FreshWhoseNewBodyThrows(), new LeaveWhoseLogThrows(),
                new FreshWhoseOldPackWillNotClear());
    }

    /** A player with a full pack and one stew that is not in it, over the live record. */
    private abstract static class WithAFullPack extends ShadowRecordChecks.ShadowCheck {
        private Map<Material, Integer> total = Map.of();

        WithAFullPack(int number) {
            super(number, RecordUse.LIVE);
        }

        /** Makes the call throw, makes it, and says what is wrong with the scene it left; the fault ends with it. */
        abstract void callThatThrows();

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
                    event -> { }, this::bodies, write(), PackHandOver.PLAIN_LOOK);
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
            total = everything();
            callThatThrows();
            companion = demo.of(login.id());
            expectEachItemOnce("as the call threw");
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
            return List.of(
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
                    }),
                    ticks(2),
                    () -> {
                        expectEachItemOnce("two ticks on");
                        return verdict("the stew once in the file, with its owner; in the file " + savedInFile());
                    });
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

    private static final class FreshWhoseOldPackWillNotClear extends WithAFullPack {
        private boolean clearingFails;
        private int failed;

        FreshWhoseOldPackWillNotClear() {
            super(60);
        }

        @Override
        public String id() {
            return "fresh_whose_old_pack_will_not_clear_keeps_what_was_beside_it";
        }

        @Override
        public String claim() {
            return "/companion fresh with a stew kept beside the full pack, and an Error as the retired pack is cleared:"
                    + " the Error reaches the caller, the new companion has the pack and the stew beside it, the old"
                    + " pack moves nothing any more; a save in the same call and one two ticks on hold each item once,"
                    + " the record being the new pack";
        }

        @Override
        PackHandOver.PackWrite write() {
            return (pack, slot, item) -> {
                if (clearingFails && item == null) {
                    failed++;
                    throw new AssertionError(id());
                }
                PackHandOver.PLAIN.put(pack, slot, item);
            };
        }

        @Override
        void callThatThrows() {
            DemoCompanion old = companion;
            clearingFails = true;
            expectTheThrow(this::typeFresh);
            clearingFails = false;
            expect(failed > 0, "not staged: no slot of the old pack was cleared");
            expect(demo.of(login.id()) != null && demo.of(login.id()) != old, "there is no new companion");
            expect(old.pack().takesNothing(), "the old pack was not marked as handed over");
        }

        @Override
        List<Step> script() {
            return List.of(
                    until(() -> companion.body() != null && companion.body().isValid()),
                    doIt(() -> {
                        fillThePack();
                        companion.keepsBesideThePack(new ItemStack(Material.MUSHROOM_STEW));
                        callAndSave();
                        expect(companion.keptForThePack().equals(List.of(new ItemStack(Material.MUSHROOM_STEW))),
                                "beside the new pack: " + companion.keptForThePack());
                    }),
                    ticks(2),
                    () -> {
                        expectEachItemOnce("two ticks on");
                        return verdict("the stew once in the file, beside the new pack; in the file " + savedInFile());
                    });
        }
    }
}
