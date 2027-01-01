package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.WorkLines;
import dev.hallonia.spike.paper.JoinChecks.Throwing;
import dev.hallonia.spike.paper.items.ItemBytes;
import dev.hallonia.spike.paper.work.Toolbelt;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BundleMeta;

/**
 * Step 4 of the fix for #434, a piece in the companion's pack that is in no record, as its bytes can't be made: the
 * owner is told of it once, and at a quit or the plugin's stop it goes to them, once. The game's own player
 * ({@link RealPlayer}) over a demo whose records are live ({@link RecordUse#LIVE}). What each check demands is the
 * stored-record page's section 3 and the ruling on this hand-over, not what a run gave; the pieces are counted from the
 * player's file and the world afterwards.
 *
 * <p>The door refuses such a piece from outside, but with items in doubt it is not asked ({@link WithItemsInDoubt}). In
 * every other check it becomes one inside the pack: the item codec takes amounts from 1 to 99, and a stack that lies in
 * a slot is made 100. A piece too big for the record is not staged (16 MiB); the core's tests have it. The
 * README names what each check has been run on, and what makes it fail.
 */
final class LeftOutPieceChecks {
    private static final Material BONE = Material.BONE;
    /** Slots that {@link JoinChecks#aPackOfItsOwn} leaves empty. */
    private static final int BONES_SLOT = 5;
    private static final int TWINS_SLOT = 6;
    /** The largest amount the item codec takes, and one more. */
    private static final int STORABLE = 99;
    private static final int TOO_MANY = 100;

    private LeftOutPieceChecks() {
    }

    static List<Check> all() {
        return List.of(new GoesToTheOwnerAtAQuit(), new WithNoRoomForIt(), new TwinOfAStoredOne(),
                new BeforeASecondLogin(), new AtTheStop(), new IsToldOfOnce(), new WithItemsInDoubt());
    }

    private static Map<Integer, ItemStack> with(Map<Integer, ItemStack> pack, int slot, ItemStack item) {
        Map<Integer, ItemStack> changed = new TreeMap<>(pack);
        changed.put(slot, item);
        return changed;
    }

    /** A companion with a pack of its own and, once the check says so, pieces no record can hold. */
    private abstract static class LeftOutCheck extends FreezeChecks.FreezeCheck {
        LeftOutCheck(int number) {
            super(number);
        }

        // ---- the piece ----

        /** What lies in this slot is made a stack of 100, in place: from now on no bytes can be made of it. */
        final void becomesUnstorable(int slot) {
            packInventory().getItem(slot).setAmount(TOO_MANY);
            ItemStack piece = packInventory().getItem(slot);
            expect(piece.getAmount() == TOO_MANY && hasNoBytes(piece), "not staged: " + piece + " can be stored");
        }

        final void hasUnstorable(Material kind, int slot) {
            setSlot(slot, new ItemStack(kind, STORABLE));
            becomesUnstorable(slot);
        }

        static boolean hasNoBytes(ItemStack piece) {
            try {
                ItemBytes.write(piece);
                return false;
            } catch (RuntimeException asStaged) {
                return true;
            }
        }

        // ---- the scene ----

        /** Their body is there, and the record holds exactly this pack. */
        final List<Step> hasRecorded(Map<Integer, ItemStack> pack) {
            return List.of(
                    () -> companion == null ? Outcome.fail("nobody came to begin with") : null,
                    until(this::hasABody),
                    doIt(() -> packIs(pack)),
                    until(() -> recordHolds(pack)));
        }

        /**
         * Off the server, by an ordinary quit.
         *
         * @param writes how many writes of the record that quit makes
         * @param look asked once the game has saved the player
         */
        final List<Step> leaves(String when, int writes, Runnable look) {
            int[] before = new int[1];
            return List.of(doIt(() -> {
                // What changed since the tick is written first, so that only the quit's own write is counted.
                demo.recordNow(login.id());
                before[0] = writesOfNoTry;
                logOut();
            }), until(() -> !isOn()), doIt(() -> {
                expect(writesOfNoTry == before[0] + writes, when + ": not staged, " + (writesOfNoTry - before[0])
                        + " writes at the quit (" + writes + ")");
                look.run();
            }));
        }

        final List<Step> joins(Runnable look) {
            return List.of(doIt(() -> {
                logIn();
                look.run();
            }));
        }

        // ---- what there is ----

        private static int bonesIn(Map<Material, Integer> tally) {
            return tally.getOrDefault(BONE, 0);
        }

        /** Counted from the player's own file and the world. */
        final void expectBonesSaved(String when, int withTheOwner, int inTheRecord, int onTheGround) {
            Player file = fromItsFile();
            int owners = bonesIn(inInventory(file));
            int stored = bonesIn(inTheRecordOf(file));
            int lying = bonesIn(onTheGround());
            expect(owners == withTheOwner && stored == inTheRecord && lying == onTheGround, when
                    + ": bones in the file, the owner's " + owners + " (" + withTheOwner + ") and the record's "
                    + stored + " (" + inTheRecord + "), and on the ground " + lying + " (" + onTheGround + ")");
        }

        /** The companion of this join has this pack and nothing beside it, and its owner so many bones. */
        final void expectBackWith(String when, Map<Integer, ItemStack> pack, int bonesWithTheOwner) {
            expectPack(when, pack);
            int owners = bonesIn(inInventory(self()));
            expect(owners == bonesWithTheOwner, when + ": the owner has " + owners + " bones (" + bonesWithTheOwner
                    + ")");
        }

        /** How often the owner of this login has been told that such a piece can't be saved. */
        final long toldOf(Material kind) {
            String line = WorkLines.cannotSave(Toolbelt.name(new ItemStack(kind)));
            return player.told().stream().filter(line::equals).count();
        }
    }

    /**
     * A quit with something to write, told to the demo twice, and one with nothing to write whose record left the piece
     * out ticks before: each time it is the owner's once, and the record never had it.
     */
    private static final class GoesToTheOwnerAtAQuit extends LeftOutCheck {
        GoesToTheOwnerAtAQuit() {
            super(90);
        }

        @Override
        public String id() {
            return "left_out_piece_goes_to_the_owner_at_a_quit";
        }

        @Override
        public String claim() {
            return "A quit with a stack in the pack that no record can hold, its last write good, and the event told"
                    + " twice, or with nothing left to write: the player's file has the stack with the owner once, not"
                    + " in the record, and nothing is on the ground; so it is after the next join";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            return oneAfterTheOther(
                    hasRecorded(own),
                    List.of(doIt(() -> beforeTheQuit(() -> {
                        hasUnstorable(BONE, BONES_SLOT);
                        // So that there is something to write.
                        companion.hunger().set(JoinChecks.HUNGRY, 0.0F);
                        demo.onQuit(new PlayerQuitEvent(self(), Component.empty()));
                    }))),
                    leaves("a good write", 1, () -> expectBonesSaved("a good write", TOO_MANY, 0, 0)),
                    joins(() -> expectBackWith("a good write, the join", own, TOO_MANY)),
                    asANewPlayer(() -> { }, () -> { }),
                    hasRecorded(own),
                    List.of(doIt(() -> hasUnstorable(BONE, BONES_SLOT)), ticks(3),
                            doIt(() -> expectRecord("before the unchanged quit", own))),
                    leaves("unchanged", 0, () -> expectBonesSaved("unchanged", TOO_MANY, 0, 0)),
                    joins(() -> expectBackWith("unchanged, the join", own, TOO_MANY)),
                    List.of(this::whatCame));
        }
    }

    /** Refuses the bones dropped near this place, as another plugin may: the drop throws nothing in the game. */
    private static final class RefusesBones implements Listener {
        private final Location near;
        private int refused;

        RefusesBones(Location near) {
            this.near = near;
        }

        @EventHandler
        public void onItemSpawn(ItemSpawnEvent event) {
            Location at = event.getLocation();
            if (event.getEntity().getItemStack().getType() == BONE && at.getWorld().equals(near.getWorld())
                    && at.distance(near) < 12.0) {
                event.setCancelled(true);
                refused++;
            }
        }
    }

    /**
     * The owner's inventory is full: the stack is on the ground, once. If another plugin refuses that drop too it is
     * tried once, named in the log, and stays with the companion, who waits for a second login.
     */
    private static final class WithNoRoomForIt extends LeftOutCheck {
        WithNoRoomForIt() {
            super(91);
        }

        @Override
        public String id() {
            return "left_out_piece_with_no_room_is_on_the_ground_or_in_the_log";
        }

        @Override
        public String claim() {
            return "A quit with a stack no record can hold and the owner's inventory full: it lies on the ground once."
                    + " With that drop refused by another plugin it is dropped once and no more, the log names it once,"
                    + " neither the file nor the ground has it, and at a second login the companion does, once";
        }

        private long saidNotTaken() {
            return lines.stream().filter(line -> line.contains("not surely taken") && line.contains(TOO_MANY + " bone"))
                    .count();
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            RefusesBones refuses = new RefusesBones(floor.middle());
            ending.onEnd(() -> HandlerList.unregisterAll(refuses));
            return oneAfterTheOther(
                    hasRecorded(own),
                    List.of(doIt(this::hasNoRoomForThem), ticks(2)),
                    leaves("no room", 0, () -> {
                        expectBonesSaved("no room", 0, 0, TOO_MANY);
                        expect(saidNotTaken() == 0, "no room: the log has " + lines);
                    }),
                    joins(() -> {
                        expectBackWith("no room, the join", own, 0);
                        expect(onTheGround().equals(Map.of(BONE, TOO_MANY)), "no room, the join: on the ground is "
                                + onTheGround());
                    }),
                    asANewPlayer(() -> { }, () -> { }),
                    hasRecorded(own),
                    List.of(doIt(() -> {
                        hasNoRoomForThem();
                        Checks.listen(refuses);
                    }), ticks(2)),
                    secondLogin(() -> {
                        HandlerList.unregisterAll(refuses);
                        expect(refuses.refused == 1, "dropped " + refuses.refused + " times (1)");
                        expectBonesSaved("refused", 0, 0, 0);
                        expect(saidNotTaken() == 1, "refused: the log has " + lines);
                    }, () -> {
                        expectTheSameCompanion("refused");
                        expect(everything().getOrDefault(BONE, 0) == TOO_MANY
                                && inPack().getOrDefault(BONE, 0) == TOO_MANY, "refused, the second login: in the pack"
                                + " is " + inPack() + ", in all " + everything());
                    }),
                    // Beside the pack until its next meal's tick; in two stacks in the pack it can be stored.
                    List.of(until(() -> inTheRecordOf(self()).getOrDefault(BONE, 0) == TOO_MANY),
                            doIt(() -> {
                                self().saveData();
                                expectBonesSaved("refused, ticks on", 0, TOO_MANY, 0);
                                expect(beside().isEmpty(), "still beside the pack: " + beside());
                            }),
                            this::whatCame));
        }

        private void hasNoRoomForThem() {
            fillInventoryWith(Material.COBBLESTONE);
            hasUnstorable(BONE, BONES_SLOT);
        }
    }

    /**
     * Two equal stacks, one of which the container may hold: its row of 99 is read as 100 while the quit runs. The
     * last write throws. If the old record stayed one stack goes to the owner and the other is that row; if the new
     * one took, which leaves both out, both go.
     */
    private static final class TwinOfAStoredOne extends LeftOutCheck {
        private boolean readsOneMore;

        TwinOfAStoredOne() {
            super(92);
        }

        @Override
        public String id() {
            return "left_out_twin_of_a_stored_piece_goes_alone";
        }

        @Override
        public String claim() {
            return "Two equal stacks no record can hold, the container's old record with a row for one of them, and a"
                    + " last write that throws: the owner gets one if that record stayed, and both if the new one took;"
                    + " the player's file has each stack once";
        }

        @Override
        Function<byte[], Optional<ItemStack>> decoding(Function<byte[], Optional<ItemStack>> usual) {
            Function<byte[], Optional<ItemStack>> thrower = super.decoding(usual);
            return raw -> thrower.apply(raw).map(item -> readsOneMore && item.getType() == BONE
                    ? item.asQuantity(item.getAmount() + 1) : item);
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            Map<Integer, ItemStack> withOne = with(own, TWINS_SLOT, new ItemStack(BONE, STORABLE));
            return oneAfterTheOther(
                    quitThatThrows(Throwing.THE_FIRST_SET_BEFORE_IT_TOOK, withOne, TOO_MANY, STORABLE),
                    joins(() -> expectBackWith("the old record stayed, the join", withOne, TOO_MANY)),
                    asANewPlayer(() -> { }, () -> { }),
                    quitThatThrows(Throwing.THE_FIRST_SET_AFTER_IT_TOOK, withOne, 2 * TOO_MANY, 0),
                    joins(() -> expectBackWith("the new record took, the join", own, 2 * TOO_MANY)),
                    List.of(this::whatCame));
        }

        private List<Step> quitThatThrows(Throwing step, Map<Integer, ItemStack> pack, int withTheOwner,
                                          int inTheRecord) {
            String when = step.toString();
            return oneAfterTheOther(
                    hasRecorded(pack),
                    List.of(doIt(() -> beforeTheQuit(() -> {
                        becomesUnstorable(TWINS_SLOT);
                        hasUnstorable(BONE, BONES_SLOT);
                        expect(packInventory().getItem(TWINS_SLOT).equals(packInventory().getItem(BONES_SLOT)),
                                when + ": not staged, the two are not equal");
                        companion.hunger().set(JoinChecks.HUNGRY, 0.0F);
                        readsOneMore = true;
                        nowThrowsAt(step, false);
                    }))),
                    leaves(when, 1, () -> {
                        readsOneMore = false;
                        expectItThrew(when);
                        expectBonesSaved(when, withTheOwner, inTheRecord, 0);
                    }));
        }
    }

    /** One stack in the pack and an equal one beside it: a second login goes on with that pack, and has neither. */
    private static final class BeforeASecondLogin extends LeftOutCheck {
        BeforeASecondLogin() {
            super(93);
        }

        @Override
        public String id() {
            return "left_out_piece_is_gone_from_the_pack_at_a_second_login";
        }

        @Override
        public String claim() {
            return "A second login after a quit that handed over a stack from the pack and an equal one from beside it,"
                    + " on the record that quit left: the same companion goes on with neither, the owner has both once,"
                    + " and so it is a login later";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            return oneAfterTheOther(
                    hasRecorded(own),
                    List.of(doIt(() -> hasUnstorable(BONE, BONES_SLOT)), ticks(2),
                            // At a tick it would go into the pack, in two stacks that can be stored.
                            doIt(() -> beforeTheQuit(() ->
                                    companion.keepsBesideThePack(new ItemStack(BONE, TOO_MANY))))),
                    secondLogin(() -> expectBonesSaved("the first login's quit", 2 * TOO_MANY, 0, 0), () -> {
                        expectTheSameCompanion("the second login");
                        expectBackWith("the second login", own, 2 * TOO_MANY);
                    }),
                    List.of(ticks(2), doIt(() -> {
                        // Else the record was read into the pack, and the scene is another one.
                        expectToldOfTheLastSave("the second login", false);
                        expectBackWith("ticks on", own, 2 * TOO_MANY);
                    })),
                    again(() -> expectBackWith("the login after", own, 2 * TOO_MANY)),
                    List.of(this::whatCame));
        }
    }

    /** The demo's stop with its owner on: the game saves them after it. */
    private static final class AtTheStop extends LeftOutCheck {
        AtTheStop() {
            super(94);
        }

        @Override
        public String id() {
            return "left_out_piece_goes_to_the_owner_at_the_stop";
        }

        @Override
        public String claim() {
            return "The demo's stop, its owner on, with a stack in the pack that no record can hold: the owner has it"
                    + " as the stop returns, the file saved after that has it once, and after a start and a join the"
                    + " companion comes without it";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            return oneAfterTheOther(
                    hasRecorded(own),
                    List.of(doIt(() -> hasUnstorable(BONE, BONES_SLOT)), ticks(2), doIt(() -> {
                        companion.hunger().set(JoinChecks.HUNGRY, 0.0F);
                        int before = writesOfNoTry;
                        stopTheDemo.run();
                        expect(writesOfNoTry == before + 1, "not staged: " + (writesOfNoTry - before)
                                + " writes at the stop (1)");
                        expectRecord("the stop", own);
                        self().saveData();
                        expectBonesSaved("the stop", TOO_MANY, 0, 0);
                        putAtWork();
                    })),
                    again(() -> expectBackWith("the next join", own, TOO_MANY)),
                    List.of(this::whatCame));
        }
    }

    /**
     * The line, by the piece's name: once however long the piece stays and whatever its amount, again for a further
     * piece, and not while the owner can take nothing out, frozen or put away, but after it.
     */
    private static final class IsToldOfOnce extends LeftOutCheck {
        private static final Material WHILE_FROZEN = Material.STRING;
        private static final Material WHILE_AWAY = Material.LEATHER;
        private static final int A_MINUTE = 60;
        private static final int A_FEW_TICKS = 4;

        IsToldOfOnce() {
            super(95);
        }

        @Override
        public String id() {
            return "left_out_piece_is_told_of_once";
        }

        @Override
        public String claim() {
            return "The owner is told once of a stack no record can hold, not again as ticks pass or its amount"
                    + " changes, again for a second one and for one that is back; one that comes while the record is"
                    + " frozen, written but not found in the file, or while the companion is put away is told of only"
                    + " after that";
        }

        private void expectTold(String when, Material kind, int times) {
            expect(toldOf(kind) == times, when + ": told of " + kind + " " + toldOf(kind) + " times (" + times + ")");
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    hasRecorded(JoinChecks.aPackOfItsOwn()),
                    List.of(doIt(() -> hasUnstorable(BONE, BONES_SLOT)), ticks(A_FEW_TICKS),
                            doIt(() -> {
                                expectTold("the first", BONE, 1);
                                packInventory().getItem(BONES_SLOT).setAmount(TOO_MANY + 1);
                            }), ticks(A_FEW_TICKS),
                            doIt(() -> {
                                expectTold("ticks on", BONE, 1);
                                hasUnstorable(BONE, TWINS_SLOT);
                            }), ticks(A_FEW_TICKS),
                            doIt(() -> {
                                expectTold("a second", BONE, 2);
                                setSlot(TWINS_SLOT, null);
                            }), ticks(2),
                            doIt(() -> hasUnstorable(BONE, TWINS_SLOT)), ticks(A_FEW_TICKS),
                            doIt(() -> expectTold("the second gone and back", BONE, 3))),
                    whileItIsFrozen(),
                    whileItIsAway(),
                    List.of(doIt(() -> expectTold("at the end", BONE, 3)), this::whatCame));
        }

        /** Its writes work again and leave the piece out, but no save has them: still frozen. */
        private List<Step> whileItIsFrozen() {
            return List.of(
                    doIt(() -> {
                        // So that there is a file to look into.
                        self().saveData();
                        savingDoes(gamesOwn -> { });
                        freezesOnce("the coal put in", () -> {
                            setSlot(0, new ItemStack(Material.COAL, 5));
                            hasUnstorable(WHILE_FROZEN, 1);
                        });
                    }),
                    until(() -> savedAt.size() == 1 && !demo.aTryIsUnderWay(login.id())),
                    ticks(A_FEW_TICKS),
                    doIt(() -> {
                        expect(isFrozen(), "not staged: no longer frozen");
                        expectTold("frozen", WHILE_FROZEN, 0);
                        savingDoes(Runnable::run);
                        passes(A_MINUTE);
                    }),
                    until(() -> !isFrozen()),
                    ticks(A_FEW_TICKS),
                    doIt(() -> expectTold("lifted", WHILE_FROZEN, 1)));
        }

        private List<Step> whileItIsAway() {
            return List.of(
                    doIt(() -> expect(demo.leaveFor(login.id()), "the companion did not begin to leave")),
                    until(() -> demo.isPutAway(login.id())),
                    doIt(() -> hasUnstorable(WHILE_AWAY, 2)),
                    ticks(A_FEW_TICKS),
                    doIt(() -> {
                        expectTold("put away", WHILE_AWAY, 0);
                        expect(demo.bringBack(login.id()), "the companion did not come back");
                    }),
                    until(this::hasABody),
                    ticks(A_FEW_TICKS),
                    doIt(() -> expectTold("back", WHILE_AWAY, 1)));
        }
    }

    /**
     * Items in doubt (issue 450): nothing is moved, so such a stack is not handed back at a quit and is lost with its
     * companion. A known limit, LIM-20: the owner is warned before, the log says it, and the next companion comes.
     *
     * <p>No door is asked in doubt, so one stack comes in by a click; one becomes so in the pack, which passes no door
     * at any time. A click puts at most a slot's fill into the pack, so the stack clicked in is one bundle with 100
     * bones in it. Both are counted in the quit's own event, after the demo's handler: the game's own save would leave
     * that bundle out of the player's file (fact P14 of the page), so the file alone could not show a hand-over.
     */
    private static final class WithItemsInDoubt extends LeftOutCheck {
        private static final Material BUNDLE = Material.BUNDLE;
        private static final int A_FEW_TICKS = 4;

        /** The quits whose event was seen. */
        private int quits;

        WithItemsInDoubt() {
            super(108);
        }

        @Override
        public String id() {
            return "left_out_piece_with_items_in_doubt_is_lost_at_a_quit_and_said_so";
        }

        @Override
        public String claim() {
            return "Items in doubt over a live record: a stack no record can hold is shift-clicked into the pack, or"
                    + " becomes so in it. The owner is told once, with the warning that it can't be handed back. At an"
                    + " ordinary quit nothing is given or dropped, one line in the log names the stack and says that"
                    + " it is not handed back and why, and at the next join a companion comes with what the record"
                    + " holds";
        }

        private static ItemStack bundleWith(int bones) {
            ItemStack bundle = new ItemStack(BUNDLE);
            bundle.editMeta(BundleMeta.class, meta -> meta.addItem(new ItemStack(BONE, bones)));
            return bundle;
        }

        private void isClickedIn() {
            player.clickNow(ShadowRecordChecks.HOTBAR_RAW, 0, "QUICK_MOVE");
            expect(inPack().getOrDefault(BUNDLE, 0) == 1 && inInventory(self()).isEmpty(), "not staged: clicked, in the"
                    + " pack is " + inPack() + ", with the owner " + inInventory(self()));
            self().closeInventory();
        }

        /** The words are spelled out, so that a line without the warning fails here. */
        private long warnedOf(String name) {
            String line = "I can't save this: " + name + ". Something went wrong as I moved items, so I can't hand it"
                    + " back when you log out, and you can lose it if it is still in my pack then. Please take it out"
                    + " now.";
            return player.told().stream().filter(line::equals).count();
        }

        private long saidLost(String amountAndName) {
            return lines.stream().filter(line -> line.contains("lost if it is still here when")
                    && line.contains("items are in doubt") && line.contains("no record can hold")
                    && line.contains("not supported") && line.contains("[" + amountAndName + "]")).count();
        }

        private void expectInDoubtAndLeftOut(String when, Material kind, String name, Map<Integer, ItemStack> own) {
            expect(pack().moves().inDoubt() && !isFrozen(), when + ": not staged, in doubt "
                    + pack().moves().inDoubt() + ", frozen " + isFrozen());
            expectRecord(when, own);
            expect(warnedOf(name) == 1 && toldOf(kind) == 0, when + ": warned of " + name + " " + warnedOf(name)
                    + " times (1), told of it without the warning " + toldOf(kind) + " times (0): " + player.told());
            atTheQuit(container -> isNotHandedBack(when, kind));
        }

        /** In the quit's own event: the demo's handler is done, and the game has not saved the player yet. */
        private void isNotHandedBack(String when, Material kind) {
            atTheQuit(container -> { });
            quits++;
            expectNoneOutsideThePack(when + ", the quit", kind);
        }

        private void expectNoneOutsideThePack(String when, Material kind) {
            int owners = inInventory(self()).getOrDefault(kind, 0);
            int lying = onTheGround().getOrDefault(kind, 0);
            expect(owners == 0 && lying == 0, when + ": of " + kind + " the owner has " + owners
                    + " (0), and on the ground are " + lying + " (0)");
        }

        private List<Step> isLostAtTheQuit(String when, Material kind, String amountAndName,
                                           Map<Integer, ItemStack> own) {
            return oneAfterTheOther(
                    leaves(when, 0, () -> expect(saidLost(amountAndName) == 1, when + ": the log says "
                            + saidLost(amountAndName) + " times (1) that " + amountAndName + " is lost: " + lines)),
                    joins(() -> {
                        expectPack(when + ", the join", own);
                        expectNoneOutsideThePack(when + ", the join", kind);
                        expect(companion != null && !pack().moves().inDoubt(), when
                                + ", the join: nobody came, or items are still in doubt");
                    }));
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            return oneAfterTheOther(
                    hasRecorded(own),
                    List.of(doIt(() -> {
                        OneMoveChecks.putInDoubt(pack());
                        expect(hasNoBytes(bundleWith(TOO_MANY)) && !hasNoBytes(bundleWith(STORABLE)),
                                "not staged: the bundle of " + TOO_MANY + " can be stored, or that of " + STORABLE
                                        + " can't");
                        self().getInventory().setItem(0, bundleWith(TOO_MANY));
                        self().openInventory(packInventory());
                    }), doIt(this::isClickedIn), ticks(A_FEW_TICKS),
                            doIt(() -> expectInDoubtAndLeftOut("clicked in", BUNDLE, "bundle", own))),
                    isLostAtTheQuit("clicked in", BUNDLE, "1 bundle", own),
                    asANewPlayer(() -> { }, () -> { }),
                    hasRecorded(own),
                    List.of(doIt(() -> {
                        OneMoveChecks.putInDoubt(pack());
                        hasUnstorable(BONE, BONES_SLOT);
                    }), ticks(A_FEW_TICKS),
                            doIt(() -> expectInDoubtAndLeftOut("became so in the pack", BONE, "bone", own))),
                    isLostAtTheQuit("became so in the pack", BONE, TOO_MANY + " bone", own),
                    List.of(doIt(() -> expect(quits == 2, "the quit's event was seen " + quits + " times (2)")),
                            this::whatCame));
        }
    }
}
