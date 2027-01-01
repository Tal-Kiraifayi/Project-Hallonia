package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.DragImage;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.paper.JoinChecks.Throwing;
import dev.hallonia.spike.paper.body.MannequinBody;
import dev.hallonia.spike.paper.errand.CraftErrand;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.items.ItemBytes;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.TradeSelectEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Step 4 of the fix for #434, a second login while the companion waits in memory: the game's own player
 * ({@link RealPlayer}) is thrown out by a second login of the same account, over a demo whose records are live
 * ({@link RecordUse#LIVE}), as the plugin's own is. A failed save is staged as it leaves the disk: the check puts
 * the older file back once the first login is off. What each check demands is the stored-record page's rule for it
 * (sections 3, 6 and 10.2, the second table), not what a run gave.
 *
 * <p>Tested in GitHub run 53142802017, five of five passes: on connections in memory, not a real second
 * login. What makes each check fail is named in the README.
 */
final class SecondLoginChecks {
    private static final int HELMET = JoinChecks.HELMET;
    private static final Material PICKAXE = Material.WOODEN_PICKAXE;
    private static final Material COAL = Material.COAL;
    private static final Material STICK = Material.STICK;

    private SecondLoginChecks() {
    }

    static List<Check> all() {
        return List.of(new AfterAGoodSave(), new AfterAFailedSave(), new CountsOne(), new ThatThrowsAtEachStep(),
                new ThirdLoginAloneWrites(), new DoubledJoinEvent(), new HandOverStaysWithTheOwner(),
                new AfterAQuitThatThrew(), new MealWithNoRoom(), new ErrorAtTheQuit(), new EventsOfAnOldLogin(),
                new FrozenRecord(), new OnAPackItCannotRead());
    }

    /** A companion that waits for a second login of its owner. */
    abstract static class SecondLoginCheck extends JoinChecks.ThrowingCheck {
        /** The companion the last second login found, or should have found, in memory. */
        DemoCompanion waited;
        /** While true, no body goes out of the world; one that stayed goes at the check's end. */
        boolean bodiesStay;
        private Runnable beforeTheQuit = () -> { };
        private Throwing atTheNextAskOfTheBody;

        SecondLoginCheck(int number) {
            super(number);
        }

        // ---- the second login ----

        /** Before the demo's own quit handler, in the same event. */
        @EventHandler(priority = EventPriority.LOWEST)
        public void onTheQuitFirst(PlayerQuitEvent event) {
            if (isMine(event.getPlayer())) {
                Runnable now = beforeTheQuit;
                beforeTheQuit = () -> { };
                now.run();
            }
        }

        /** Done once, just before the demo hears of the next quit: no tick can come between. */
        final void beforeTheQuit(Runnable change) {
            beforeTheQuit = change;
        }

        /**
         * A second login of the same player: the first is thrown out and saved, then the second joins.
         *
         * @param beforeTheJoin once the first is off
         * @param look asked in the call of the join, before any tick
         */
        final List<Step> secondLogin(Runnable beforeTheJoin, Runnable look) {
            return oneAfterTheOther(List.of(doIt(this::beginTheSecondLogin)),
                    theJoinAfterItsBegin(beforeTheJoin, look));
        }

        /** The first login is thrown out and saved: for a check that begins it in the call of its own staging. */
        final void beginTheSecondLogin() {
            waited = companion;
            RealPlayer.beginSecondLogin(login);
        }

        /**
         * Arms the throw at a meal's end in the quit's own event, and only if a meal is under way there: a meal the
         * clock ended before is a failure with its reason, never a pass without a staging.
         */
        final void armTheEndOfAMeal(boolean error) {
            beforeTheQuit(() -> {
                if (!aMealIsUnderWay()) {
                    wrong.add("not staged: the meal was over before the quit (" + aboutTheMeal() + ")");
                    return;
                }
                nowThrowsAt(Throwing.THE_END_OF_A_MEAL, error);
                nextAskOfTheBodyThrows(Throwing.THE_END_OF_A_MEAL);
            });
        }

        /** What follows {@link #beginTheSecondLogin}: the wait for the first to be off, then the join. */
        final List<Step> theJoinAfterItsBegin(Runnable beforeTheJoin, Runnable look) {
            return List.of(
                    until(() -> !isOn()),
                    doIt(() -> {
                        beforeTheJoin.run();
                        logIn();
                        look.run();
                    }));
        }

        final void expectTheSameCompanion(String when) {
            expect(companion != null && companion == waited, when + ": the companion in memory did not go on, but "
                    + (companion == null ? "nobody" : "another") + " came");
        }

        final void expectToldOfTheLastSave(String when, boolean told) {
            String line = JoinLines.asAtTheLastSave(DemoMode.COMPANION_NAME);
            long times = player.told().stream().filter(line::equals).count();
            expect(times == (told ? 1 : 0), when + ": the owner was told " + times + " times that it is as at the last"
                    + " save");
        }

        final void expectWears(String when, ItemStack helmet) {
            expect(hasABody() && helmet.equals(companion.body().getEquipment().getHelmet()), when + ": on its head is "
                    + (hasABody() ? companion.body().getEquipment().getHelmet() : "no body") + ", and should be "
                    + helmet);
        }

        /** The owner's own slots and the ground are bare, as they are in every file these checks put back. */
        final void expectNothingGivenOut(String when) {
            expect(inInventory(self()).isEmpty() && onTheGround().isEmpty(), when + ": given out, the owner has "
                    + inInventory(self()) + " and on the ground is " + onTheGround());
        }

        // ---- the file ----

        private Path file() {
            return RealPlayer.ownFilesOf(login).getFirst();
        }

        /** The player saved with the pack as it is now; the file's bytes, to be put back later. */
        final byte[] savedAsItIs() {
            demo.recordNow(login.id());
            return saved();
        }

        final byte[] saved() {
            self().saveData();
            try {
                return Files.readAllBytes(file());
            } catch (IOException unread) {
                throw new UncheckedIOException(unread);
            }
        }

        /** What a save that failed leaves: the file from before it. */
        final void putBack(byte[] older) {
            try {
                Files.write(file(), older);
            } catch (IOException unwritten) {
                throw new UncheckedIOException(unwritten);
            }
        }

        /** Everything the record of this player holds, in a slot or beside. */
        final Map<Material, Integer> inTheRecordOf(Player owner) {
            PlayerRecord.Items held = PlayerRecord.Items.of(recordOf(owner));
            List<ItemStack> all = new ArrayList<>(held.slots().values());
            all.addAll(held.beside());
            return ShadowRecordChecks.tally(all);
        }

        final CompanionRecord recordOf(Player owner) {
            return stored.read(owner.getPersistentDataContainer()).record();
        }

        // ---- the request screen ----

        /**
         * The owner's coal and stick put on this companion's request screen, and the click that hands them over.
         *
         * @param beforeTheClick once the two lie on the screen
         * @param look asked in the call of the click, the screen still open
         */
        final List<Step> handOver(Supplier<DemoCompanion> to, Runnable beforeTheClick, Runnable look) {
            return List.of(doIt(() -> {
                self().getInventory().setItem(0, new ItemStack(COAL));
                self().getInventory().setItem(1, new ItemStack(STICK));
                demo.requests().open(self(), to.get());
            }), until(() -> self().getOpenInventory().getTopInventory() instanceof MerchantInventory), doIt(() -> {
                Inventory trade = self().getOpenInventory().getTopInventory();
                self().getInventory().clear();
                trade.setItem(0, new ItemStack(COAL));
                trade.setItem(1, new ItemStack(STICK));
                beforeTheClick.run();
                player.clickNow(2, 0, "PICKUP");
                look.run();
            }));
        }

        /** Closes the screen: the coal and the stick are the owner's, once, and this companion has neither. */
        final void expectNotHandedOver(DemoCompanion asked) {
            self().closeInventory();
            expect(whyNot(asked) != null, "the pack takes something in");
            Inventory theirs = asked.pack().getInventory();
            expect(!theirs.contains(COAL) && !theirs.contains(STICK), "the hand-over went into the pack");
            expect(ShadowRecordChecks.plus(inInventory(self()), onTheGround()).equals(Map.of(COAL, 1, STICK, 1)),
                    "the owner has " + inInventory(self()) + ", on the ground is " + onTheGround());
        }

        static String whyNot(DemoCompanion asked) {
            return asked.pack().refusalForHandOver(List.of(new ItemStack(COAL)));
        }

        // ---- the floor ----

        /**
         * This block in the corner of the floor farthest from where the companion stands now, so that it isn't there
         * within a few ticks; the other corners are emptied. It goes at the check's end.
         */
        final Block inTheFarCorner(Material kind) {
            Location stands = companion.body().getLocation();
            Block middle = floor.middle().getBlock();
            List<Block> corners = List.of(middle.getRelative(3, 0, 3), middle.getRelative(3, 0, -4),
                    middle.getRelative(-4, 0, 3), middle.getRelative(-4, 0, -4));
            corners.forEach(corner -> corner.setType(Material.AIR));
            Block farthest = Collections.max(corners,
                    Comparator.comparingDouble(corner -> corner.getLocation().distanceSquared(stands)));
            ending.onEnd(() -> farthest.setType(Material.AIR));
            farthest.setType(kind);
            return farthest;
        }

        // ---- the body ----

        /** The next time the companion looks for its body, this throws, once. */
        final void nextAskOfTheBodyThrows(Throwing step) {
            atTheNextAskOfTheBody = step;
        }

        @Override
        BodyMaker<MannequinBody> bodies(BodyMaker<MannequinBody> usual) {
            BodyMaker<MannequinBody> thrower = super.bodies(usual);
            return at -> Optional.of(new MannequinBody(thrower.make(at).orElseThrow().mannequin(),
                    RealPlayerChecks.plugin().heldBodies()) {
                @Override
                public Mannequin mannequin() {
                    Throwing step = atTheNextAskOfTheBody;
                    atTheNextAskOfTheBody = null;
                    if (step != null) {
                        throwsAt(step);
                    }
                    return super.mannequin();
                }

                @Override
                public void takeOutOfTheWorld() {
                    if (bodiesStay) {
                        ending.onEnd(() -> {
                            bodiesStay = false;
                            takeOutOfTheWorld();
                        });
                        throw new IllegalStateException("staged by a check: a body that will not go");
                    }
                    super.takeOutOfTheWorld();
                }
            });
        }
    }

    /** With a job that walks to a crafting table, set in the call in which the second login begins. */
    private abstract static class WithACraft extends SecondLoginCheck {
        WithACraft(int number) {
            super(number);
        }

        /** What the job needs, in slots a pack of its own leaves free. */
        static Map<Integer, ItemStack> withPlanksAndSticks(Map<Integer, ItemStack> pack) {
            Map<Integer, ItemStack> with = new TreeMap<>(pack);
            with.put(20, new ItemStack(Material.OAK_PLANKS, 3));
            with.put(21, new ItemStack(Material.STICK, 2));
            return with;
        }

        /** The one table, and the job. */
        final void startsToCraft() {
            inTheFarCorner(Material.CRAFTING_TABLE);
            expect(companion.start(new CraftErrand("wooden_pickaxe", 1, RecipeBook.ofServer())),
                    "staging: the job was not taken on");
        }

        final boolean hasCrafted() {
            return inPack().getOrDefault(PICKAXE, 0) == 1;
        }
    }

    /**
     * The container is as the quit left it: the pack in memory goes on, and the job too. Fails on a pack replaced: the
     * record is then read into items, or the owner is told so.
     */
    private static final class AfterAGoodSave extends WithACraft {
        private int decoded;
        private Mannequin body;

        AfterAGoodSave() {
            super(52);
        }

        @Override
        public String id() {
            return "second_login_after_a_good_save";
        }

        @Override
        public String claim() {
            return "A second login on what the quit saved: the same companion, pack and body, nothing read into items,"
                    + " no line about the last save, and the job under way is done with what the pack held";
        }

        @Override
        Function<byte[], Optional<ItemStack>> decoding(Function<byte[], Optional<ItemStack>> usual) {
            Function<byte[], Optional<ItemStack>> thrower = super.decoding(usual);
            return raw -> {
                decoded++;
                return thrower.apply(raw);
            };
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = withPlanksAndSticks(JoinChecks.aPackOfItsOwn());
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        packIs(own);
                        startsToCraft();
                        body = companion.body();
                        decoded = 0;
                    })),
                    secondLogin(() -> { }, () -> {
                        expectTheSameCompanion("the second login");
                        expectPack("the second login", own);
                        expectRecord("the second login", own);
                        expect(decoded == 0, "the record's items were read " + decoded + " times");
                        expect(companion != null && companion.body() == body, "it has another body");
                        expectToldOfTheLastSave("the second login", false);
                    }),
                    List.of(() -> companion == null ? verdict("nobody came") : null,
                            until(this::hasCrafted),
                            doIt(() -> expect(!inPack().containsKey(Material.OAK_PLANKS)
                                    && !inPack().containsKey(Material.STICK), "the job left " + inPack()))),
                    again(() -> expect(companion != null && hasCrafted(), "the next login has not what the job made")),
                    List.of(this::whatCame));
        }
    }

    /** The record has the word: the body wears what it says, and a job goes on with what the pack holds then. */
    private static final class AfterAFailedSave extends WithACraft {
        /**
         * The line the owner's own connection receives: the item is named as the game names it ("Wooden Pickaxe"),
         * since main's change of item names (HAL-DEF-11). A stand-in owner keeps the translation key in braces
         * instead, as {@link CraftChecks#k} gives it; either is the same name read two ways, and nothing else counts.
         */
        private static final List<String> NOT_MADE = List.of(
                DemoMode.COMPANION_NAME + " cannot craft Wooden Pickaxe: ",
                DemoMode.COMPANION_NAME + " cannot craft " + CraftChecks.k("wooden_pickaxe") + ": ");
        private static final int OLDER_FOOD = 15;
        private static final float OLDER_SATURATION = 2.0F;
        private byte[] older;

        AfterAFailedSave() {
            super(53);
        }

        @Override
        public String id() {
            return "second_login_after_a_failed_save_dresses_and_goes_on";
        }

        @Override
        public String claim() {
            return "A second login on the file from before a failed save: the same companion with the pack, the food"
                    + " and the saturation that file has, worn at once, and the owner told so; a job goes on, and one"
                    + " whose wood is gone ends with its line";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            Map<Integer, ItemStack> ownAndPlanks = withPlanksAndSticks(own);
            // No logs either: the job makes its own planks from those.
            Map<Integer, ItemStack> ownWithoutWood = new TreeMap<>(own);
            ownWithoutWood.values().removeIf(stack -> stack.getType() == Material.OAK_LOG);
            Map<Integer, ItemStack> newer = withPlanksAndSticks(JoinChecks.theKit());
            return oneAfterTheOther(
                    onTheOlder("a record with the planks", ownAndPlanks, newer),
                    List.of(until(this::hasCrafted)),
                    onTheOlder("a record without wood", ownWithoutWood, newer),
                    List.of(until(() -> player.told().stream()
                            .anyMatch(line -> NOT_MADE.stream().anyMatch(line::startsWith))),
                            () -> {
                                expectPack("after the job that ended", ownWithoutWood);
                                expectNothingGivenOut("after the job that ended");
                                return whatCame();
                            }));
        }

        private List<Step> onTheOlder(String when, Map<Integer, ItemStack> old, Map<Integer, ItemStack> newer) {
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        packIs(old);
                        companion.hunger().set(OLDER_FOOD, OLDER_SATURATION);
                        older = savedAsItIs();
                        packIs(newer);
                        companion.hunger().set(OLDER_FOOD + 3, OLDER_SATURATION + 2.0F);
                        companion.dress();
                        startsToCraft();
                    })),
                    secondLogin(() -> putBack(older), () -> {
                        expectTheSameCompanion(when);
                        expectPack(when, old);
                        expectRecord(when, old);
                        expectWears(when, old.get(HELMET));
                        expect(companion == null || companion.hunger().foodLevel() == OLDER_FOOD
                                && companion.hunger().saturation() == OLDER_SATURATION, when
                                + ": not the food and saturation of the file");
                        expectToldOfTheLastSave(when, true);
                    }),
                    List.of(() -> companion == null ? verdict("nobody came") : null));
        }
    }

    /**
     * Three diamonds, the X of the page, that went from the one side to the other after the save the file is from: they
     * are where that file has them, once, and stay so through a good save, a quit and a join.
     */
    private static final class CountsOne extends SecondLoginCheck {
        private static final int SLOT = 5;
        private static final ItemStack X = new ItemStack(Material.DIAMOND, 3);
        private byte[] older;

        CountsOne() {
            super(54);
        }

        @Override
        public String id() {
            return "second_login_after_a_failed_save_counts_one";
        }

        @Override
        public String claim() {
            return "Diamonds put into the pack, or taken out of it, after the save the second login's file is from; the"
                    + " same with no record in that file and with one it cannot read (the companion then has an empty"
                    + " pack and no kit): they are there once, and so after a good save, a quit and a join";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            Map<Integer, ItemStack> withX = new TreeMap<>(own);
            withX.put(SLOT, X);
            return oneAfterTheOther(
                    counted("into the pack", true, () -> { }, own),
                    counted("out of the pack", false, () -> { }, withX),
                    counted("no record", true, () -> stored.remove(self().getPersistentDataContainer()),
                            JoinChecks.theKit()),
                    counted("a record it cannot read", true,
                            () -> withFormat(self().getPersistentDataContainer(), NEWER), Map.of()),
                    List.of(() -> verdict("three diamonds each time")));
        }

        /**
         * @param into the diamonds go from the inventory into the pack after the save; else out of it
         * @param toTheContainer done to the container just before that save
         * @param after what the second login's companion has
         */
        private List<Step> counted(String when, boolean into, Runnable toTheContainer, Map<Integer, ItemStack> after) {
            return oneAfterTheOther(
                    asANewPlayer(() -> { }, () -> expect(companion != null, when + ": nobody came to begin with")),
                    List.of(() -> companion == null ? verdict("not staged") : null,
                            until(this::hasABody),
                            doIt(() -> {
                                packIs(JoinChecks.aPackOfItsOwn());
                                lies(into);
                                demo.recordNow(login.id());
                                toTheContainer.run();
                                older = saved();
                                lies(!into);
                            })),
                    secondLogin(() -> putBack(older), () -> isOnce(when, into, after)),
                    List.of(ticks(2)),
                    again(() -> isOnce(when + ", the login after", into, after)));
        }

        /** The diamonds in the owner's inventory and not in the pack, or the other way. */
        private void lies(boolean withTheOwner) {
            self().getInventory().setItem(SLOT, withTheOwner ? X.clone() : null);
            setSlot(SLOT, withTheOwner ? null : X.clone());
        }

        private void isOnce(String when, boolean withTheOwner, Map<Integer, ItemStack> after) {
            expectPack(when, after);
            expectRecord(when, after);
            Map<Material, Integer> outside = withTheOwner ? Map.of(X.getType(), X.getAmount()) : Map.of();
            expect(outside.equals(inInventory(self())) && onTheGround().isEmpty(), when + ": the owner has "
                    + inInventory(self()) + ", and should have " + outside + "; on the ground is " + onTheGround());
        }
    }

    /**
     * Section 10.2, the second table: a throw before the keeper is open ends the companion, with nothing given
     * out and nothing written, but for a first {@code set} that took and then threw: that record, the kit, is
     * there and stays the word. A throw once it is open leaves the companion of the record, who goes on.
     * Everything the companion had since the file's save is out of the world with it, also a piece beside the
     * pack and one in its hand; a login later the pack is the file's either way.
     */
    private static final class ThatThrowsAtEachStep extends SecondLoginCheck {
        private byte[] older;

        ThatThrowsAtEachStep() {
            super(55);
        }

        @Override
        public String id() {
            return "second_login_that_throws_at_each_step";
        }

        @Override
        public String claim() {
            return "A second login on an older file that throws as it reads, decodes, stages a late slot, swaps it, or"
                    + " sets a first record, also with an Error and with a body that will not go: nobody stays, nothing"
                    + " is given out, and nothing is written but a first record that took, which is the kit; one that"
                    + " throws at the welcome or the dressing, or after a meal whose end threw, goes on as the file has"
                    + " it; so does the third login";
        }

        @Override
        void put(CompanionPack pack, int slot, ItemStack item) {
            if (slot == HELMET && waited != null && pack == waited.pack()) {
                throwsAt(Throwing.THE_SWAP);
            }
            super.put(pack, slot, item);
        }

        @Override
        void beforeTheWelcome() {
            super.beforeTheWelcome();
            // The dressing is the next to ask for the body.
            nextAskOfTheBodyThrows(Throwing.THE_DRESSING);
        }

        @Override
        List<Step> script() {
            List<Step> whole = new ArrayList<>();
            for (Throwing step : List.of(Throwing.READING, Throwing.DECODING, Throwing.A_LATE_SLOT,
                    Throwing.THE_SWAP)) {
                whole.addAll(endsThem(step, false, false));
            }
            whole.addAll(endsThem(Throwing.THE_SWAP, true, false));
            whole.addAll(endsThem(Throwing.THE_SWAP, false, true));
            whole.addAll(withNoRecord(Throwing.THE_FIRST_SET_BEFORE_IT_TOOK));
            whole.addAll(withNoRecord(Throwing.THE_FIRST_SET_AFTER_IT_TOOK));
            for (Throwing step : List.of(Throwing.THE_WELCOME, Throwing.THE_DRESSING)) {
                whole.addAll(goesOn(step, false));
                whole.addAll(goesOn(step, true));
            }
            whole.addAll(afterAMealWhoseEndThrew(false));
            whole.addAll(afterAMealWhoseEndThrew(true));
            whole.add(() -> verdict("fourteen second logins that threw, and each third login as the file has it"));
            return whole;
        }

        private static String named(Throwing step, boolean error) {
            return step + (error ? ", an Error" : "");
        }

        private List<Step> endsThem(Throwing step, boolean error, boolean bodyStays) {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            String when = named(step, error) + (bodyStays ? ", a body that will not go" : "");
            return oneAfterTheOther(
                    muchElseSince(when, own, () -> older = savedAsItIs()),
                    secondLogin(() -> {
                        putBack(older);
                        bodiesStay = bodyStays;
                        nowThrowsAt(step, error);
                    }, () -> {
                        bodiesStay = false;
                        expectItThrew(when);
                        expectNobody(when);
                        expectRecord(when, own);
                        expectNothingGivenOut(when);
                    }),
                    thirdLogin(when, own));
        }

        private List<Step> withNoRecord(Throwing step) {
            Map<Integer, ItemStack> kit = JoinChecks.theKit();
            String when = "no record, " + step;
            return oneAfterTheOther(
                    muchElseSince(when, JoinChecks.aPackOfItsOwn(), () -> {
                        stored.remove(self().getPersistentDataContainer());
                        older = saved();
                    }),
                    secondLogin(() -> {
                        putBack(older);
                        nowThrowsAt(step, false);
                    }, () -> {
                        expectItThrew(when);
                        expectNobody(when);
                        // Looked at now: the third login gives a kit where the record is lost, too.
                        if (step == Throwing.THE_FIRST_SET_AFTER_IT_TOOK) {
                            expectRecord(when, kit);
                        } else {
                            expect(reading().kind() == Reading.Kind.MISSING, when + ": the record is "
                                    + reading().kind());
                        }
                        expectNothingGivenOut(when);
                    }),
                    thirdLogin(when, kit));
        }

        private List<Step> goesOn(Throwing step, boolean error) {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            String when = named(step, error);
            return oneAfterTheOther(
                    muchElseSince(when, own, () -> older = savedAsItIs()),
                    secondLogin(() -> {
                        putBack(older);
                        nowThrowsAt(step, error);
                    }, () -> {
                        expectItThrew(when);
                        isAsTheFileHasThem(when, own);
                        if (step != Throwing.THE_DRESSING) {
                            expectWears(when, own.get(HELMET));
                        }
                    }),
                    thirdLogin(when, own));
        }

        /** The piece is still in the companion's hand as the last record is made, and back in the pack after it. */
        private List<Step> afterAMealWhoseEndThrew(boolean error) {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            String when = named(Throwing.THE_END_OF_A_MEAL, error);
            return oneAfterTheOther(
                    muchElseSince(when, own, () -> older = savedAsItIs()),
                    List.of(doIt(() -> {
                                setSlot(0, new ItemStack(Material.BREAD, 8));
                                companion.hunger().set(JoinChecks.HUNGRY, 0.0F);
                            }),
                            whenAMealIsUnderWay(() -> {
                                armTheEndOfAMeal(error);
                                beginTheSecondLogin();
                            })),
                    theJoinAfterItsBegin(() -> {
                        expectItThrew(when);
                        putBack(older);
                    }, () -> isAsTheFileHasThem(when, own)),
                    thirdLogin(when, own));
        }

        /** A new player whose file is from a pack of its own; then cobblestone in every slot, and emeralds beside. */
        private List<Step> muchElseSince(String when, Map<Integer, ItemStack> own, Runnable save) {
            return oneAfterTheOther(
                    asANewPlayer(() -> { }, () -> expect(companion != null, when + ": nobody came to begin with")),
                    List.of(() -> companion == null ? verdict("not staged") : null,
                            until(this::hasABody),
                            doIt(() -> {
                                packIs(own);
                                save.run();
                                packIs(cobblestoneAndAnIronHelmet());
                                companion.dress();
                                companion.keepsBesideThePack(new ItemStack(Material.EMERALD, 2));
                            })));
        }

        private static Map<Integer, ItemStack> cobblestoneAndAnIronHelmet() {
            Map<Integer, ItemStack> full = new TreeMap<>();
            for (int slot = 0; slot < HELMET; slot++) {
                full.put(slot, new ItemStack(Material.COBBLESTONE, 64));
            }
            full.put(HELMET, new ItemStack(Material.IRON_HELMET));
            return full;
        }

        private void isAsTheFileHasThem(String when, Map<Integer, ItemStack> own) {
            expectTheSameCompanion(when);
            expectPack(when, own);
            expectRecord(when, own);
            expectNothingGivenOut(when);
            expect(companion == null || companion.pack().refusalFor(new ItemStack(Material.COAL), null) == null,
                    when + ": the pack takes nothing in");
        }

        private List<Step> thirdLogin(String when, Map<Integer, ItemStack> has) {
            return oneAfterTheOther(
                    List.of(ticks(1)),
                    again(() -> {
                        expectPack(when + ", the third login", has);
                        expectRecord(when + ", the third login", has);
                        expectNothingGivenOut(when + ", the third login");
                    }));
        }
    }

    /**
     * Section 10.8, row 3: a first login's save fails, a second one loads the old file, a third one replaces it; then
     * the quits of the first two come once more, in the reverse order. Only the third login's record is written. The
     * first login's kick and quit come late in the gap before the third, too, when nobody's record is there; and its
     * kick once more before the third login's own quit, which is an ordinary one all the same.
     */
    private static final class ThirdLoginAloneWrites extends SecondLoginCheck {
        private byte[] older;
        private Player first;
        private Player second;
        private CompanionRecord inTheFirst;
        private CompanionRecord inTheSecond;

        ThirdLoginAloneWrites() {
            super(56);
        }

        @Override
        public String id() {
            return "third_login_alone_writes";
        }

        @Override
        public String claim() {
            return "After two second logins, the first on an older file, late quits of the first two players change"
                    + " nothing: the companion stays, their containers are as they were, and the third login's record"
                    + " follows the pack and is what the next login brings; nor does a late kick and quit while the"
                    + " companion waits, and a late kick does not make the third login's quit one that is waited for";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            Map<Integer, ItemStack> ofTheSecond = Map.of(1, new ItemStack(Material.EMERALD, 2),
                    HELMET, new ItemStack(Material.IRON_HELMET));
            Map<Integer, ItemStack> ofTheThird = Map.of(2, new ItemStack(Material.BONE, 5),
                    HELMET, new ItemStack(Material.GOLDEN_HELMET));
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        first = self();
                        packIs(own);
                        older = savedAsItIs();
                        packIs(JoinChecks.theKit());
                    })),
                    secondLogin(() -> putBack(older), () -> {
                        expectTheSameCompanion("the second login");
                        expectPack("the second login", own);
                        second = self();
                        packIs(ofTheSecond);
                    }),
                    List.of(ticks(1)),
                    secondLogin(() -> {
                        // Each alone: as a pair they would leave the companion waiting even if both counted.
                        demo.onQuit(new PlayerQuitEvent(first, Component.empty()));
                        expect(demo.of(login.id()) == waited, "a late quit in the gap ended the wait");
                        demo.onKick(aSecondLoginsKickOf(first));
                    }, () -> {
                        expectTheSameCompanion("the third login");
                        expectPack("the third login", ofTheSecond);
                        expect(first != second && second != self(), "staging: the players are not three");
                        inTheFirst = recordOf(first);
                        inTheSecond = recordOf(second);
                        packIs(ofTheThird);
                        demo.onQuit(new PlayerQuitEvent(second, Component.empty()));
                        demo.onQuit(new PlayerQuitEvent(first, Component.empty()));
                        expect(demo.of(login.id()) == waited, "a late quit took the companion out");
                    }),
                    List.of(() -> companion == null ? verdict("nobody came") : null,
                            ticks(2),
                            doIt(() -> {
                                expect(inTheFirst.equals(recordOf(first)), "the first login's record was written");
                                expect(inTheSecond.equals(recordOf(second)), "the second login's record was written");
                                expectRecord("the third login, 2 ticks on", ofTheThird);
                                demo.onKick(aSecondLoginsKickOf(first));
                            })),
                    again(() -> {
                        expectPack("the login after", ofTheThird);
                        expect(companion != waited, "the companion waited after an ordinary quit");
                    }),
                    List.of(this::whatCame));
        }

        private static PlayerKickEvent aSecondLoginsKickOf(Player kicked) {
            return new PlayerKickEvent(kicked, Component.empty(), Component.empty(),
                    PlayerKickEvent.Cause.DUPLICATE_LOGIN);
        }
    }

    /** One keeper for each login: the same join told twice makes no second one, and the first one goes on writing. */
    private static final class DoubledJoinEvent extends SecondLoginCheck {
        DoubledJoinEvent() {
            super(57);
        }

        @Override
        public String id() {
            return "second_event_of_one_login_is_refused";
        }

        @Override
        public String claim() {
            return "The join event of a login that is on, told a second time: the same companion with the pack it has,"
                    + " no line, and the record goes on following the pack";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            Map<Integer, ItemStack> since = Map.of(3, new ItemStack(Material.EMERALD, 2),
                    HELMET, new ItemStack(Material.IRON_HELMET));
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> packIs(own)), ticks(2), doIt(() -> {
                                // Not in the record yet: a login that began here would take it for another one's.
                                packIs(since);
                                DemoCompanion before = companion;
                                int told = player.told().size();
                                demo.onJoin(new PlayerJoinEvent(self(), Component.empty()));
                                companion = demo.of(login.id());
                                expect(companion == before, "the companion did not stay");
                                expectPack("the event told twice", since);
                                expect(player.told().size() == told, "the owner was told "
                                        + player.told().subList(told, player.told().size()));
                            }),
                            () -> companion == null ? verdict("nobody stayed") : null,
                            ticks(2),
                            doIt(() -> expectRecord("2 ticks on", since))),
                    again(() -> expectPack("the login after", since)),
                    List.of(this::whatCame));
        }
    }

    /**
     * A second login whose read throws, with a body that will not go: the companion is in no session, and yet stands
     * there with its pack. A request screen of theirs takes nothing: the coal and the stick stay the owner's. (A record
     * that cannot be read is no longer the way to this: the companion comes, with an empty pack.)
     */
    private static final class HandOverStaysWithTheOwner extends SecondLoginCheck {
        HandOverStaysWithTheOwner() {
            super(58);
        }

        @Override
        public String id() {
            return "second_login_that_threw_takes_nothing_in";
        }

        @Override
        public String claim() {
            return "While the companion waits for a second login, and after one whose read threw, with their body"
                    + " still there: the pack takes nothing in, and a hand-over's coal and stick stay with the owner";
        }

        @Override
        List<Step> script() {
            String told = JoinLines.couldNotJoin(DemoMode.COMPANION_NAME);
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        packIs(Map.of());
                        expect(whyNot(companion) == null, "staging: the pack takes nothing in to begin with");
                        demo.recordNow(login.id());
                    })),
                    secondLogin(() -> {
                        expect(whyNot(waited) != null, "the pack takes something in while its companion waits");
                        nowThrowsAt(Throwing.READING, false);
                        bodiesStay = true;
                    }, () -> {
                        // The body stays until after the hand-over: with none, the request screen does not open
                        // (issue 115), and the check would prove nothing of what it claims.
                        expectItThrew("the second login");
                        expectNobody("the second login");
                        expect(player.told().contains(told), "the owner was told " + player.told());
                    }),
                    handOver(() -> waited, () -> { }, () -> {
                        bodiesStay = false;
                        expectNotHandedOver(waited);
                    }),
                    List.of(ticks(2), () -> verdict("the coal and the stick with their owner")));
        }
    }

    /**
     * A second login whose record cannot be read (the ruling of 2026-12-27): the same companion goes on with an empty
     * pack and no kit, the first record is over the old bytes, which are set aside, the owner is told once after the
     * welcome and the log has its one line; the login after is told nothing and has the old bytes still.
     */
    private static final class OnAPackItCannotRead extends SecondLoginCheck {
        private static final JoinChecks.OfAPackThatCannotBeRead.Cause CAUSE =
                JoinChecks.OfAPackThatCannotBeRead.Cause.NEWER_FORMAT;
        private byte[] older;
        private PersistentDataContainer planted;
        private int linesBefore;

        OnAPackItCannotRead() {
            super(87);
        }

        @Override
        public String id() {
            return "second_login_on_a_pack_it_cannot_read_comes_empty_and_says_why";
        }

        @Override
        public String claim() {
            return "A second login on a record of a newer format: the same companion goes on with an empty pack and no"
                    + " kit, the owner is told once in the words of the cause, the log has one line, the old bytes are"
                    + " set aside, and the login after is told nothing and keeps them";
        }

        private long toldOfIt() {
            return player.told().stream().filter(CAUSE.ownerLine()::equals).count();
        }

        private List<String> logged() {
            return lines.subList(linesBefore, lines.size()).stream().filter(line -> line.contains("cannot be read"))
                    .toList();
        }

        private void expectTheOldBytes(String when) {
            PersistentDataContainer holder = self().getPersistentDataContainer();
            PersistentDataContainer aside = holder.has(stored.asideKey(), PersistentDataType.TAG_CONTAINER)
                    ? holder.get(stored.asideKey(), PersistentDataType.TAG_CONTAINER) : null;
            expect(planted.equals(aside), when + ": the old bytes are not under " + stored.asideKey());
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        packIs(JoinChecks.aPackOfItsOwn());
                        demo.recordNow(login.id());
                        planted = withFormat(self().getPersistentDataContainer(), NEWER);
                        older = saved();
                        linesBefore = lines.size();
                    })),
                    secondLogin(() -> putBack(older), () -> {
                        expectTheSameCompanion("the second login");
                        expectPack("the second login", Map.of());
                        expectState("the second login", 20, 20.0);
                        expectRecord("the second login", Map.of());
                        expect(toldOfIt() == 1, "the owner was told " + toldOfIt() + " times: " + player.told());
                        expect(logged().size() == 1 && logged().getFirst().contains("owner " + login.id())
                                && logged().getFirst().contains("reason newer-format")
                                && logged().getFirst().contains("format found 99")
                                && logged().getFirst().contains("hallonia:companion_unreadable"),
                                "the log has " + logged());
                        expectTheOldBytes("the second login");
                    }),
                    List.of(ticks(3), doIt(() -> expect(toldOfIt() == 1 && logged().size() == 1,
                            "three ticks on, told " + toldOfIt() + ", logged " + logged().size()))),
                    again(() -> {
                        expectPack("the login after", Map.of());
                        expect(toldOfIt() == 0, "the login after was told: " + player.told());
                        expect(logged().size() == 1, "the login after logged: " + logged());
                        expectTheOldBytes("the login after");
                    }),
                    List.of(this::whatCame));
        }
    }

    /**
     * Section 3, a quit whose last write threw, with 100 bones that no record can hold beside the pack: whichever
     * record the container is left with, they are the owner's, once. If it may have an earlier form of them they are
     * given to nobody, and the log names them.
     */
    private static final class AfterAQuitThatThrew extends SecondLoginCheck {
        private static final Map<Material, Integer> BONES = Map.of(Material.BONE, 100);

        AfterAQuitThatThrew() {
            super(59);
        }

        @Override
        public String id() {
            return "second_login_after_a_quit_that_threw_hands_over_once";
        }

        @Override
        public String claim() {
            return "A quit whose write throws, before or after the container took it, with a stack beside the pack that"
                    + " no record can hold: the owner has all of it once, now and a login later; with a piece in the"
                    + " container that is not in the pack it is given to nobody and the log says so";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            return oneAfterTheOther(
                    quitThatThrows(Throwing.THE_FIRST_SET_BEFORE_IT_TOOK, own, () -> { }, BONES),
                    quitThatThrows(Throwing.THE_FIRST_SET_AFTER_IT_TOOK, own, () -> { }, BONES),
                    List.of(doIt(() -> expect(lines.stream().noneMatch(this::saysKeptBack), "said to be kept back: "
                            + lines))),
                    quitThatThrows(Throwing.THE_FIRST_SET_BEFORE_IT_TOOK, own,
                            () -> setSlot(HELMET, new ItemStack(Material.IRON_HELMET)), Map.of()),
                    List.of(() -> {
                        expect(lines.stream().anyMatch(this::saysKeptBack), "the log does not name them: " + lines);
                        return whatCame();
                    }));
        }

        private boolean saysKeptBack(String line) {
            return line.contains("not handed over") && line.contains("100 ");
        }

        private List<Step> quitThatThrows(Throwing step, Map<Integer, ItemStack> own, Runnable alsoChanged,
                                          Map<Material, Integer> withTheOwner) {
            String when = step + ", " + withTheOwner;
            return oneAfterTheOther(
                    asANewPlayer(() -> { }, () -> expect(companion != null, when + ": nobody came to begin with")),
                    List.of(() -> companion == null ? verdict("not staged") : null,
                            until(this::hasABody),
                            doIt(() -> {
                                packIs(own);
                                expect(cannotBeStored(), "staging: 100 bones can be stored");
                                beforeTheQuit(() -> {
                                    companion.keepsBesideThePack(theBones());
                                    // So that there is something to write.
                                    companion.hunger().set(JoinChecks.HUNGRY, 0.0F);
                                    alsoChanged.run();
                                    nowThrowsAt(step, false);
                                });
                            })),
                    secondLogin(() -> expectItThrew(when), () -> {
                        expectTheSameCompanion(when);
                        expectPack(when, own);
                        expectOwnerHas(when, withTheOwner);
                    }),
                    List.of(ticks(2)),
                    again(() -> {
                        expectPack(when + ", the login after", own);
                        expectOwnerHas(when + ", the login after", withTheOwner);
                    }));
        }

        private static ItemStack theBones() {
            return new ItemStack(Material.BONE, 100);
        }

        private static boolean cannotBeStored() {
            try {
                ItemBytes.write(theBones());
                return false;
            } catch (RuntimeException asStaged) {
                return true;
            }
        }

        private void expectOwnerHas(String when, Map<Material, Integer> items) {
            expect(items.equals(inInventory(self())) && onTheGround().isEmpty(), when + ": the owner has "
                    + inInventory(self()) + ", on the ground is " + onTheGround() + ", and should have " + items);
        }
    }

    /**
     * The quit's record has the bread beside the pack, still in the companion's hand, as looking for the body threw
     * before that write. The meal ends after it, with no room in the pack: the bread is kept beside it, and not laid
     * on the ground, where it would be a second one.
     */
    private static final class MealWithNoRoom extends SecondLoginCheck {
        private static final Material BREAD = Material.BREAD;
        private Duration ahead = Duration.ZERO;

        MealWithNoRoom() {
            super(60);
        }

        @Override
        public String id() {
            return "second_login_during_a_meal_with_a_full_pack_counts_one";
        }

        @Override
        public String claim() {
            return "A quit for a second login during a meal, the pack full since and the meal not ended before the last"
                    + " write: one bread, beside the pack and in the record, none on the ground; one at the second"
                    + " login, and one at a login after the wait ran out";
        }

        @Override
        InstantSource clock() {
            return () -> Instant.now().plus(ahead);
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    eatsWithAFullPack("the second login"),
                    theJoinAfterItsBegin(() -> expectOneBesideThePack("the wait"), () -> {
                        expectTheSameCompanion("the second login");
                        expectOne("the second login");
                    }),
                    eatsWithAFullPack("the wait that runs out"),
                    List.of(until(() -> !isOn()),
                            doIt(() -> {
                                expectOneBesideThePack("the wait that runs out");
                                ahead = Duration.ofSeconds(CompanionSettings.DEFAULTS.secondLoginWaitSeconds() + 1L);
                            }),
                            until(() -> demo.of(login.id()) == null),
                            doIt(() -> {
                                logIn();
                                expectOne("the login after the wait");
                            }),
                            this::whatCame));
        }

        private List<Step> eatsWithAFullPack(String when) {
            return oneAfterTheOther(
                    asANewPlayer(() -> { }, () -> expect(companion != null, when + ": nobody came to begin with")),
                    List.of(() -> companion == null ? verdict("not staged") : null,
                            until(this::hasABody),
                            doIt(() -> {
                                packIs(Map.of(0, new ItemStack(BREAD)));
                                companion.hunger().set(JoinChecks.HUNGRY, 0.0F);
                            }),
                            whenAMealIsUnderWay(() -> {
                                for (int slot = 0; slot < HELMET; slot++) {
                                    setSlot(slot, new ItemStack(Material.STONE, 64));
                                }
                                armTheEndOfAMeal(false);
                                beginTheSecondLogin();
                            })));
        }

        /** The player is off, and the companion waits. */
        private void expectOneBesideThePack(String when) {
            expectItThrew(when);
            Player file = fromItsFile();
            Map<Material, Integer> recorded = inTheRecordOf(file);
            expect(ShadowRecordChecks.tally(beside()).equals(Map.of(BREAD, 1)), when + ": beside the pack is "
                    + beside() + " (" + aboutTheMeal() + ")");
            expect(recorded.getOrDefault(BREAD, 0) == 1, when + ": the file's record holds " + recorded);
            expect(inInventory(file).isEmpty() && onTheGround().isEmpty(), when + ": the owner has "
                    + inInventory(file) + ", on the ground is " + onTheGround());
        }

        private void expectOne(String when) {
            if (companion == null) {
                wrong.add(when + ": nobody came");
                return;
            }
            expect(everything().getOrDefault(BREAD, 0) == 1, when + ": in the pack and beside it is " + inPack()
                    + ", the owner has " + inInventory(self()) + ", on the ground is " + onTheGround());
        }
    }

    /** What a drag only began is not in the last record, though the settling before that write throws an Error. */
    private static final class ErrorAtTheQuit extends SecondLoginCheck {
        private static final int SLOT = 5;
        private static final ItemStack DRAGGED = new ItemStack(Material.DIAMOND, 3);

        ErrorAtTheQuit() {
            super(61);
        }

        @Override
        public String id() {
            return "quit_with_an_error_ends_the_move_before_the_last_write";
        }

        @Override
        public String claim() {
            return "A quit with a drag under way whose settling throws an Error: the file's record has the pack without"
                    + " what the drag would have put there, and the companion waits and goes on";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = JoinChecks.aPackOfItsOwn();
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        packIs(own);
                        beforeTheQuit(() -> {
                            demo.dragUnderWay(login.id(), new DragImage<>(Set.of(SLOT), Map.of(),
                                    Map.of(SLOT, DRAGGED), ItemStack::equals));
                            expect(inTheRecordOf(self()).containsKey(DRAGGED.getType()),
                                    "staging: the drag under way is not in the record");
                            nowThrowsAt(Throwing.THE_END_OF_A_MEAL, true);
                            nextAskOfTheBodyThrows(Throwing.THE_END_OF_A_MEAL);
                        });
                    })),
                    secondLogin(() -> {
                        expectItThrew("the quit");
                        PlayerRecord.Items held = PlayerRecord.Items.of(recordOf(fromItsFile()));
                        expect(own.equals(held.slots()) && held.beside().isEmpty(), "the file's record holds " + held);
                    }, () -> {
                        expectTheSameCompanion("the second login");
                        expectPack("the second login", own);
                    }),
                    List.of(this::whatCame));
        }
    }

    /** Events that name the first login's player after the second has joined, and those of the second beside them. */
    private static final class EventsOfAnOldLogin extends SecondLoginCheck {
        private static final Material ON_THE_CURSOR = Material.DIAMOND;
        private Player first;

        EventsOfAnOldLogin() {
            super(62);
        }

        @Override
        public String id() {
            return "old_login_ends_no_move_and_closes_no_screen";
        }

        @Override
        public String claim() {
            return "After a second login, events of the first player: a click ends no move of the present one, whose"
                    + " own click does, outside the pack too; a closed request screen leaves the present one's, which"
                    + " hands its coal and stick over; a request screen it left open orders nothing; a right-click on"
                    + " the body opens nothing";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        first = self();
                        packIs(Map.of());
                    })),
                    secondLogin(() -> { }, () -> {
                        expectTheSameCompanion("the second login");
                        expect(first != self(), "staging: the players are not two");
                    }),
                    List.of(() -> companion == null ? verdict("nobody came") : null, until(this::hasABody),
                            doIt(this::clicks), doIt(this::rightClicks), doIt(this::requestScreenLeftOpen)),
                    handOver(() -> companion, () -> demo.requests().onClose(new InventoryCloseEvent(
                            PutAwayChecks.screenOf(first, self().getOpenInventory().getTopInventory()))), () -> {
                                Inventory theirs = companion.pack().getInventory();
                                expect(theirs.contains(COAL) && theirs.contains(STICK),
                                        "the present login's screen handed nothing over: the pack has " + inPack());
                                self().closeInventory();
                            }),
                    List.of(() -> verdict("one move, one screen, both the present login's")));
        }

        private void clicks() {
            PackRecordEvents events = windowListener(PackRecordEvents.class);
            self().setItemOnCursor(new ItemStack(ON_THE_CURSOR, 3));
            demo.moveUnderWay(login.id());
            events.onClickBegins(clickOf(first, packInventory()));
            expect(inTheRecordOf(self()).getOrDefault(ON_THE_CURSOR, 0) == 3,
                    "the first login's click ended the move: the record holds " + inTheRecordOf(self()));
            events.onClickBegins(clickOf(self(), self().getInventory()));
            expect(!inTheRecordOf(self()).containsKey(ON_THE_CURSOR), "the present login's click did not end its move");
            self().setItemOnCursor(null);
        }

        private void rightClicks() {
            PlayerInteractEntityEvent click =
                    new PlayerInteractEntityEvent(first, companion.body(), EquipmentSlot.HAND);
            windowListener(PackScreens.class).onRightClick(click);
            expect(!click.isCancelled(), "the first login's right-click was taken for the owner's");
        }

        /** An older login's screen that no event has closed, while the present one has none open. */
        private void requestScreenLeftOpen() {
            StandInPlayer older = new StandInPlayer(companion.body().getLocation(), StandInPlayer.NAME, login.id());
            packIs(Map.of(0, new ItemStack(Material.OAK_LOG, 2)));
            Inventory price = Bukkit.createInventory(null, 9);
            price.setItem(0, new ItemStack(COAL));
            price.setItem(1, new ItemStack(STICK));
            older.carry(new ItemStack(COAL), new ItemStack(STICK));
            demo.requests().open(older.asPlayer(), companion);
            expect(older.tradeScreensOpened() == 1, "staging: the older login has no request screen");
            TradeSelectEvent line = new TradeSelectEvent(AiOrderChecks.screenOf(older), 0);
            demo.requests().onLineChosen(line);
            InventoryClickEvent handOver = new InventoryClickEvent(AiOrderChecks.screenWith(older, price,
                    new MerchantRecipe(new ItemStack(Material.TORCH, 4), 1)), InventoryType.SlotType.RESULT, 2,
                    ClickType.LEFT, InventoryAction.PICKUP_ALL);
            demo.requests().onResultClicked(handOver);
            expect(line.isCancelled() && handOver.isCancelled(), "an older login's order was left to the game");
            expect(!companion.workload().hasErrand() && companion.workload().waitingJobs() == 0,
                    "an older login's screen ordered a job");
            expect(price.contains(COAL) && price.contains(STICK), "an older login's screen handed its items over");
            packIs(Map.of());
        }

        private <L extends Listener> L windowListener(Class<L> kind) {
            return demo.packListeners().stream().filter(kind::isInstance).map(kind::cast).findFirst().orElseThrow();
        }

        private static InventoryClickEvent clickOf(Player who, Inventory top) {
            return new InventoryClickEvent(PutAwayChecks.screenOf(who, top), InventoryType.SlotType.CONTAINER, 0,
                    ClickType.LEFT, InventoryAction.PICKUP_ALL);
        }
    }

    /**
     * A present login whose record is frozen, as a write threw: nothing would be recorded, so nothing comes in. Each
     * set throws until the check has seen all it asks, the tries to lift the freeze too, so that none lifts it.
     */
    private static final class FrozenRecord extends SecondLoginCheck {
        FrozenRecord() {
            super(63);
        }

        @Override
        public String id() {
            return "frozen_record_takes_no_hand_over_in";
        }

        @Override
        public String claim() {
            return "While each write throws, the owner still on: a hand-over's coal and stick stay with the owner, and"
                    + " the next write is skipped";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        packIs(Map.of());
                        demo.recordNow(login.id());
                        expect(whyNot(companion) == null, "staging: the pack takes nothing in to begin with");
                    })),
                    // Frozen once the screen is open: a companion that stands still opens none.
                    handOver(() -> companion, () -> {
                        nowThrowsAt(Throwing.THE_FIRST_SET_BEFORE_IT_TOOK, false);
                        setSlot(3, new ItemStack(Material.EMERALD, 2));
                        demo.recordNow(login.id());
                        expect(!demo.recordIsOpen(login.id()), "staging: the write did not freeze the record");
                    }, () -> expectNotHandedOver(companion)),
                    List.of(doIt(() -> {
                        WriteOutcome next = demo.moveUnderWay(login.id());
                        expect(next == WriteOutcome.SKIPPED, "the next write was " + next);
                        demo.moveEnded(login.id());
                        expect(!demo.recordIsOpen(login.id()), "staging: the freeze was lifted meanwhile");
                        expectItThrew("the write");
                    }), () -> verdict("the coal and the stick with their owner")));
        }
    }
}
