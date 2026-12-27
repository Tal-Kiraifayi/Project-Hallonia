package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordKeeper;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Step 4 of the fix for #434, a join that reads the companion's record: the game's own player ({@link RealPlayer})
 * logs out and in again, over a demo whose records are live ({@link RecordUse#LIVE}); the plugin's own demo is not.
 * What each check demands is the stored-record page's rule for it (sections 6, 10.2, 10.3 and 10.5), not what a run
 * gave.
 *
 * <p>A join and what the demo does at it are one call, so a check looks at the companion before its first tick.
 * Tested in four local full runs on 2026-12-27 at 4a31f1be. What makes each check fail is named in the README.
 */
final class JoinChecks {
    static final int HELMET = 36;
    private static final int CHESTPLATE = 37;
    private static final int LEGGINGS = 38;
    private static final int BOOTS = 39;
    private static final int MAIN_HAND = 40;
    private static final int OFF_HAND = 41;
    /** Below what heals and above what starves, so that neither changes the health. */
    static final int HUNGRY = 7;
    private static final double HURT = 11.0;
    private static final double FULL_HEALTH = 20.0;

    private JoinChecks() {
    }

    static List<Check> all() {
        return List.of(new BringsTheCompanionAsItWent(), new KitIsGivenOnce(), new AfterTheCompanionDied(),
                new AfterItWasPutAway(), new WithARecordItCannotRead(), new ThatThrowsAtEachStep(),
                new PluginOffAndOn(), new WithAnItemThatCanBeReadAgain(), new FreshThenJoin());
    }

    static ItemStack named(Material kind, String name) {
        ItemStack item = new ItemStack(kind);
        item.editMeta(meta -> meta.displayName(Component.text(name)));
        return item;
    }

    /** The starting kit, by slot: the six pieces it puts on and the bread. */
    static Map<Integer, ItemStack> theKit() {
        return new TreeMap<>(Map.of(0, new ItemStack(Material.BREAD, 8), HELMET, new ItemStack(Material.IRON_HELMET),
                CHESTPLATE, new ItemStack(Material.IRON_CHESTPLATE), LEGGINGS, new ItemStack(Material.IRON_LEGGINGS),
                BOOTS, new ItemStack(Material.IRON_BOOTS), MAIN_HAND, new ItemStack(Material.IRON_SWORD),
                OFF_HAND, new ItemStack(Material.SHIELD)));
    }

    /** A pack no kit looks like: named and worn-down pieces, two worn slots bare, and nothing to eat. */
    static Map<Integer, ItemStack> aPackOfItsOwn() {
        ItemStack chestplate = new ItemStack(Material.IRON_CHESTPLATE);
        chestplate.editMeta(Damageable.class, meta -> meta.setDamage(30));
        return new TreeMap<>(Map.of(4, named(Material.DIAMOND_PICKAXE, "Ranger's own pick"),
                17, new ItemStack(Material.OAK_LOG, 37), HELMET, named(Material.GOLDEN_HELMET, "Ranger's own hat"),
                CHESTPLATE, chestplate, LEGGINGS, new ItemStack(Material.IRON_LEGGINGS),
                MAIN_HAND, named(Material.IRON_AXE, "Ranger's own axe")));
    }

    /** A demo with live records, and a player who logs out and in again. */
    abstract static class JoinCheck extends ShadowRecordChecks.ShadowCheck {
        final PlayerRecord stored = new PlayerRecord(PlayerRecord.KEY);
        /** A form of the record that this version cannot read. */
        static final int NEWER = 99;
        private static final NamespacedKey FORMAT = new NamespacedKey("hallonia", "format");
        /** What is done to the container after the demo's own quit handler and before the game saves the player. */
        private Consumer<PersistentDataContainer> atTheQuit = container -> { };

        JoinCheck(int number) {
            super(number);
        }

        // ---- the demo ----

        @Override
        final DemoMode demoOf(SpikePlugin plugin) {
            CompanionMaker maker = new CompanionMaker(plugin.heldBodies(), plugin.bedMarks(), DemoMode.COMPANION_NAME,
                    event -> { }, this::bodies, this::put, PackHandOver.PLAIN_LOOK);
            DemoMode made = new DemoMode(plugin, maker, LoopCompanions.NONE, CompanionSettings.DEFAULTS,
                    clock(), CheckRecordFolders.fresh(), RecordUse.LIVE);
            made.liveSeams(new LiveRecord.Seams(this::container, this::decoding, RecordBound.BYTES, lines::add,
                    tries()), this::beforeTheWelcome);
            return made;
        }

        /** The time the demo goes by, for a wait to run out. */
        InstantSource clock() {
            return InstantSource.system();
        }

        /** The five places where a check can make a join throw, or not read an item; in play they change nothing. */
        RecordKeeper.Container container(RecordKeeper.Container usual) {
            return usual;
        }

        Function<byte[], Optional<ItemStack>> decoding(Function<byte[], Optional<ItemStack>> usual) {
            return usual;
        }

        void put(CompanionPack pack, int slot, ItemStack item) {
            PackHandOver.PLAIN.put(pack, slot, item);
        }

        BodyMaker<MannequinBody> bodies(BodyMaker<MannequinBody> usual) {
            return usual;
        }

        void beforeTheWelcome() {
        }

        /** What a check changes in the tries to lift a freeze. */
        LiveRecord.TrySeams tries() {
            return LiveRecord.TrySeams.NONE;
        }

        // ---- the player ----

        @EventHandler(priority = EventPriority.MONITOR)
        public void onQuit(PlayerQuitEvent event) {
            if (isMine(event.getPlayer())) {
                atTheQuit.accept(event.getPlayer().getPersistentDataContainer());
            }
        }

        final void atTheQuit(Consumer<PersistentDataContainer> change) {
            atTheQuit = change;
        }

        final void logOut() {
            player.hangUpAfterItsTick();
        }

        final void logIn() {
            player = RealPlayer.join(login, floor.middle());
            companion = demo.of(login.id());
        }

        /** Off the server and on again; {@code look} is asked in the call of the join, before any tick. */
        final List<Step> again(Runnable look) {
            return List.of(doIt(this::logOut), until(() -> !isOn()), doIt(() -> {
                logIn();
                look.run();
            }));
        }

        /** The same login as a player who never was here, with no file and no record; {@code before} its join. */
        final List<Step> asANewPlayer(Runnable before, Runnable look) {
            return List.of(doIt(() -> {
                RealPlayer.takeAway(login);
                floor.itemsLying().forEach(Item::remove);
                before.run();
                logIn();
                look.run();
            }));
        }

        /** The parts of a script, one after the other. */
        @SafeVarargs
        static List<Step> oneAfterTheOther(List<Step>... parts) {
            List<Step> whole = new ArrayList<>();
            for (List<Step> part : parts) {
                whole.addAll(part);
            }
            return whole;
        }

        // ---- the companion ----

        final boolean hasABody() {
            return companion.body() != null && companion.body().isValid();
        }

        /** The pack made exactly this, with its markers where a worn slot is bare. */
        final void packIs(Map<Integer, ItemStack> items) {
            if (companion == null) {
                wrong.add("nobody is there to be given a pack");
                return;
            }
            for (int slot : CompanionPack.CARRIED_SLOTS) {
                ItemStack item = items.get(slot);
                setSlot(slot, item == null ? null : item.clone());
            }
            pack().tidy();
        }

        final void isHungryAndHurt() {
            companion.hunger().set(HUNGRY, 0.0F);
            companion.body().setHealth(HURT);
        }

        /** The companion that this join made has this in its slots, and nothing beside the pack. */
        final void expectPack(String when, Map<Integer, ItemStack> items) {
            if (companion == null) {
                wrong.add(when + ": nobody came");
                return;
            }
            expect(items.equals(carried()), when + ": the pack holds " + carried() + ", and should hold " + items);
            expect(beside().isEmpty(), when + ": beside the pack is " + beside());
        }

        final void expectState(String when, int food, double health) {
            if (companion == null) {
                return;
            }
            double has = companion.healthToStore().orElse(FULL_HEALTH);
            expect(companion.hunger().foodLevel() == food && has == health, when + ": food "
                    + companion.hunger().foodLevel() + " and health " + has + ", and should be " + food + " and "
                    + health);
        }

        /** The verdict, with what the last join brought. */
        final Outcome whatCame() {
            return verdict(companion == null ? "nobody" : "in the pack " + inPack() + ", food "
                    + companion.hunger().foodLevel() + ", " + companion.presence());
        }

        final void expectNobody(String when) {
            expect(companion == null, when + ": a companion came");
        }

        // ---- the record ----

        final Reading reading() {
            return stored.read(self().getPersistentDataContainer());
        }

        final PersistentDataContainer recordIn(PersistentDataContainer container) {
            return container.get(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER);
        }

        /** The record in the container says it has this form; its bytes otherwise as they were. */
        final PersistentDataContainer withFormat(PersistentDataContainer container, int format) {
            PersistentDataContainer inside = recordIn(container);
            inside.set(FORMAT, PersistentDataType.INTEGER, format);
            container.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, inside);
            return inside;
        }

        /** The live container's record has this in its slots, and nothing beside or unread. */
        final void expectRecord(String when, Map<Integer, ItemStack> items) {
            Reading read = reading();
            if (read.record() == null) {
                wrong.add(when + ": the record is " + read.kind());
                return;
            }
            PlayerRecord.Items held = PlayerRecord.Items.of(read.record());
            expect(items.equals(held.slots()) && held.beside().isEmpty() && held.unread().isEmpty(), when
                    + ": the record holds " + held + ", and should hold " + items);
        }
    }

    /** Where a join can be made to throw; the last three only at a second login or the quit before it. */
    enum Throwing { NOWHERE, READING, DECODING, A_LATE_SLOT, THE_FIRST_SET_BEFORE_IT_TOOK, THE_FIRST_SET_AFTER_IT_TOOK,
        THE_BODY, THE_WELCOME, THE_SWAP, THE_DRESSING, THE_END_OF_A_MEAL }

    /** A join check whose seams throw at the step it names, an exception or an Error. */
    abstract static class ThrowingCheck extends JoinCheck {
        private Throwing where = Throwing.NOWHERE;
        private boolean asAnError;
        private boolean threw;

        ThrowingCheck(int number) {
            super(number);
        }

        final void nowThrowsAt(Throwing step, boolean error) {
            where = step;
            asAnError = error;
            threw = false;
        }

        final void throwsAt(Throwing step) {
            if (where == step) {
                threw = true;
                if (asAnError) {
                    throw new AssertionError("staged by a check: " + step);
                }
                throw new IllegalStateException("staged by a check: " + step);
            }
        }

        /** The staged throw came; none comes from now on. */
        final void expectItThrew(String when) {
            expect(threw, when + ": not staged, nothing threw");
            where = Throwing.NOWHERE;
        }

        @Override
        RecordKeeper.Container container(RecordKeeper.Container usual) {
            return new RecordKeeper.Container() {
                @Override
                public Reading read() {
                    throwsAt(Throwing.READING);
                    return usual.read();
                }

                @Override
                public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
                    RecordKeeper.Built built = usual.build(record, ofTry);
                    return new RecordKeeper.Built(built.written(), () -> {
                        throwsAt(Throwing.THE_FIRST_SET_BEFORE_IT_TOOK);
                        built.set().run();
                        throwsAt(Throwing.THE_FIRST_SET_AFTER_IT_TOOK);
                    });
                }
            };
        }

        @Override
        Function<byte[], Optional<ItemStack>> decoding(Function<byte[], Optional<ItemStack>> usual) {
            return raw -> {
                throwsAt(Throwing.DECODING);
                return usual.apply(raw);
            };
        }

        @Override
        void put(CompanionPack pack, int slot, ItemStack item) {
            if (slot == HELMET) {
                throwsAt(Throwing.A_LATE_SLOT);
            }
            super.put(pack, slot, item);
        }

        @Override
        BodyMaker<MannequinBody> bodies(BodyMaker<MannequinBody> usual) {
            return at -> {
                throwsAt(Throwing.THE_BODY);
                return usual.make(at);
            };
        }

        @Override
        void beforeTheWelcome() {
            throwsAt(Throwing.THE_WELCOME);
        }
    }

    /**
     * Named items by slot, the worn row, hungry and hurt; and the same through one more login. Fails if a join gives a
     * new companion.
     */
    private static final class BringsTheCompanionAsItWent extends JoinCheck {
        BringsTheCompanionAsItWent() {
            super(43);
        }

        @Override
        public String id() {
            return "join_brings_the_companion_as_it_went";
        }

        @Override
        public String claim() {
            return "A log-out and a join bring the companion as they went: each named and worn-down piece in its slot,"
                    + " the worn row, the hunger and the hurt; no second kit and no bread; so does one more";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = aPackOfItsOwn();
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        packIs(own);
                        isHungryAndHurt();
                    })),
                    again(() -> {
                        expectPack("the first join", own);
                        expectState("the first join", HUNGRY, HURT);
                    }),
                    List.of(() -> companion == null ? verdict("nobody came") : null,
                            until(() -> hasABody() && own.get(HELMET).equals(companion.body().getEquipment()
                                    .getHelmet()))),
                    again(() -> expectPack("the second join", own)),
                    List.of(this::whatCame));
        }
    }

    /**
     * One kit for one owner: a new one gets it with the first record in the same call, and it is a kit once, whatever
     * is missing from it later. A shadow is no record, and is gone after the join, beside a record too. A pack its
     * owner emptied stays empty. Fails on a kit for an empty record, on a shadow taken for a record.
     */
    private static final class KitIsGivenOnce extends JoinCheck {
        private static final int SHADOWS_SLOT = 5;

        KitIsGivenOnce() {
            super(44);
        }

        @Override
        public String id() {
            return "join_kit_is_given_once";
        }

        @Override
        public String claim() {
            return "No record: one kit, recorded in the same call. Only a shadow: one kit, and the shadow gone. A"
                    + " record, also of a pack its owner emptied: no kit";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> kit = theKit();
            Map<Integer, ItemStack> withoutTheBread = theKit();
            withoutTheBread.remove(0);
            return oneAfterTheOther(
                    asANewPlayer(() -> { }, () -> {
                        expectPack("no record", kit);
                        expectRecord("no record", kit);
                    }),
                    List.of(doIt(() -> packIs(withoutTheBread))),
                    again(() -> expectPack("the kit without its bread", withoutTheBread)),
                    List.of(doIt(() -> atTheQuit(container -> {
                        stored.remove(container);
                        writeAShadow(container);
                    }))),
                    again(() -> {
                        expectPack("only a shadow", kit);
                        expectRecord("only a shadow", kit);
                        expectNoShadow("only a shadow");
                    }),
                    List.of(doIt(() -> {
                        atTheQuit(this::writeAShadow);
                        packIs(Map.of());
                    })),
                    again(() -> {
                        expect(reading().kind() == Reading.Kind.EMPTY, "the emptied pack's record is "
                                + reading().kind());
                        expectPack("an emptied pack", Map.of());
                        expectNoShadow("an emptied pack");
                    }),
                    List.of(ticks(2), () -> {
                        expectPack("an emptied pack, 2 ticks on", Map.of());
                        return whatCame();
                    }));
        }

        private void writeAShadow(PersistentDataContainer container) {
            trial.write(container, new CompanionRecord(
                    Map.of(SHADOWS_SLOT, ItemBytes.write(new ItemStack(Material.DIAMOND, 3))), List.of(), List.of(), 20,
                    5.0, OptionalDouble.empty()));
        }

        private void expectNoShadow(String when) {
            expect(trial.read(self().getPersistentDataContainer()).kind() == Reading.Kind.MISSING,
                    when + ": the shadow is still there");
        }
    }

    /** A log-out while the companion is dead: the pack whole, and full and fed as after any death. */
    private static final class AfterTheCompanionDied extends JoinCheck {
        AfterTheCompanionDied() {
            super(45);
        }

        @Override
        public String id() {
            return "join_after_the_companion_died";
        }

        @Override
        public String claim() {
            return "A log-out while the companion is dead, and a join: the pack whole, no kit, full health and fed, and"
                    + " not dead";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = aPackOfItsOwn();
            return oneAfterTheOther(
                    List.of(until(this::hasABody),
                            doIt(() -> {
                                packIs(own);
                                companion.hunger().set(HUNGRY, 0.0F);
                                companion.body().setHealth(0.0);
                            }),
                            until(() -> companion.presence() == Presence.DEAD)),
                    again(() -> {
                        expectPack("the join", own);
                        expectState("the join", 20, FULL_HEALTH);
                    }),
                    List.of(() -> companion == null ? verdict("nobody came") : null,
                            until(this::hasABody),
                            () -> {
                                expect(companion.presence() == Presence.HERE, "they are " + companion.presence());
                                return whatCame();
                            }));
        }
    }

    /** A log-out while the companion is put away: back beside its owner, hurt and hungry as it was. */
    private static final class AfterItWasPutAway extends JoinCheck {
        AfterItWasPutAway() {
            super(46);
        }

        @Override
        public String id() {
            return "join_after_it_was_put_away";
        }

        @Override
        public String claim() {
            return "A log-out while the companion is put away, and a join: the pack whole, no kit, hurt and hungry as"
                    + " they were, and no longer away";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = aPackOfItsOwn();
            return oneAfterTheOther(
                    List.of(until(this::hasABody),
                            doIt(() -> {
                                packIs(own);
                                isHungryAndHurt();
                                expect(demo.leaveFor(login.id()), "the companion did not begin to leave");
                            }),
                            until(() -> demo.isPutAway(login.id()))),
                    again(() -> {
                        expectPack("the join", own);
                        expectState("the join", HUNGRY, HURT);
                        expect(!demo.isPutAway(login.id()), "they are still away");
                    }),
                    List.of(() -> companion == null ? verdict("nobody came") : null,
                            until(this::hasABody),
                            this::whatCame));
        }
    }

    /**
     * A record in the form of a newer version: nobody comes, the owner is told in one line, and the bytes are as they
     * were after that login's quit. Once it can be read again the companion is as they went. Fails on a write over it.
     */
    private static final class WithARecordItCannotRead extends JoinCheck {
        private PersistentDataContainer asWritten;

        WithARecordItCannotRead() {
            super(47);
        }

        @Override
        public String id() {
            return "join_with_a_record_it_cannot_read";
        }

        @Override
        public String claim() {
            return "A record of a newer form: nobody comes, the owner is told once that nothing is lost, and after a"
                    + " quit the file's record is as it was; readable again, the companion is as they went";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = aPackOfItsOwn();
            String told = JoinLines.cannotReadWhatTheyCarry(DemoMode.COMPANION_NAME);
            return oneAfterTheOther(
                    List.of(doIt(() -> {
                        expect(player.told().contains(JoinLines.welcome(DemoMode.COMPANION_NAME,
                                CompanionCommand.HELP)), "the check does not hear what this player is told: "
                                + player.told());
                        packIs(own);
                        atTheQuit(container -> asWritten = withFormat(container, NEWER));
                    })),
                    again(() -> {
                        expectNobody("the join");
                        atTheQuit(container -> { });
                    }),
                    List.of(ticks(3), doIt(() -> {
                        // Other players' joins and quits, of the checks beside this one, are told here too.
                        expect(player.told().stream().filter(told::equals).count() == 1 && !player.told()
                                .contains(JoinLines.couldNotJoin(DemoMode.COMPANION_NAME)),
                                "the owner was told " + player.told());
                        logOut();
                    }), until(() -> !isOn()), doIt(() -> {
                        PersistentDataContainer inFile = recordIn(fromItsFile().getPersistentDataContainer());
                        expect(asWritten.equals(inFile), "the record in the file is not as it was");
                        logIn();
                        expectNobody("the second join");
                        atTheQuit(container -> withFormat(container, CompanionRecord.FORMAT));
                    })),
                    again(() -> expectPack("readable again", own)),
                    List.of(this::whatCame));
        }
    }

    /**
     * Section 10.2, all or nothing: a join that throws at each of its steps brings nobody and leaves the record as it
     * was, or, once the first one took, with the one kit; that login's quit writes nothing; and the next login brings
     * the pack whole, or one kit. The body and the welcome throw an Error as well, which the session does not contain.
     * Fails on a throw taken for a record that is missing, and on a companion that stays after an Error. That the
     * keeper is opened only once the pack is whole does not show here, as nobody is there to write: the unit tests of
     * {@code RecordAtJoin} have it.
     */
    private static final class ThatThrowsAtEachStep extends ThrowingCheck {
        ThatThrowsAtEachStep() {
            super(48);
        }

        @Override
        public String id() {
            return "join_that_throws_at_each_step";
        }

        @Override
        public String claim() {
            return "A join that throws as it reads, decodes, places a late slot, sets the first record (before and"
                    + " after it took), makes the body or says the welcome, the last two with an Error as well: nobody"
                    + " comes and nothing is written over;"
                    + " the next login brings the pack whole, or one kit";
        }

        @Override
        List<Step> script() {
            List<Step> whole = new ArrayList<>();
            for (Throwing step : List.of(Throwing.READING, Throwing.DECODING, Throwing.A_LATE_SLOT, Throwing.THE_BODY,
                    Throwing.THE_WELCOME)) {
                whole.addAll(withARecord(step, false));
            }
            for (Throwing step : List.of(Throwing.READING, Throwing.THE_FIRST_SET_BEFORE_IT_TOOK,
                    Throwing.THE_FIRST_SET_AFTER_IT_TOOK, Throwing.THE_BODY, Throwing.THE_WELCOME)) {
                whole.addAll(withNoRecord(step, false));
            }
            for (Throwing step : List.of(Throwing.THE_BODY, Throwing.THE_WELCOME)) {
                whole.addAll(withARecord(step, true));
                whole.addAll(withNoRecord(step, true));
            }
            whole.add(() -> verdict("each of the fourteen joins that threw brought nobody, and the next the pack or a"
                    + " kit"));
            return whole;
        }

        private List<Step> withARecord(Throwing step, boolean error) {
            Map<Integer, ItemStack> own = aPackOfItsOwn();
            String when = "a record, " + step + (error ? ", an Error" : "");
            return oneAfterTheOther(
                    asANewPlayer(() -> { }, () -> expect(companion != null, when + ": nobody came to begin with")),
                    List.of(() -> companion == null ? verdict("not staged") : null,
                            until(this::hasABody),
                            doIt(() -> {
                                packIs(own);
                                nowThrowsAt(step, error);
                            })),
                    again(() -> {
                        expectNobodyAsItThrew(when);
                        expectRecord(when, own);
                    }),
                    again(() -> expectPack(when + ", the next login", own)));
        }

        private List<Step> withNoRecord(Throwing step, boolean error) {
            Map<Integer, ItemStack> kit = theKit();
            String when = "no record, " + step + (error ? ", an Error" : "");
            boolean neverTook = step == Throwing.READING || step == Throwing.THE_FIRST_SET_BEFORE_IT_TOOK;
            return oneAfterTheOther(
                    asANewPlayer(() -> nowThrowsAt(step, error), () -> {
                        expectNobodyAsItThrew(when);
                        if (neverTook) {
                            expect(reading().kind() == Reading.Kind.MISSING, when + ": the record is "
                                    + reading().kind());
                        } else {
                            expectRecord(when, kit);
                        }
                    }),
                    again(() -> {
                        expectPack(when + ", the next login", kit);
                        expectRecord(when + ", the next login", kit);
                    }));
        }

        private void expectNobodyAsItThrew(String when) {
            expectItThrew(when);
            expectNobody(when);
        }
    }

    /**
     * The plugin's stop while the owner is on, and its start again: the stop writes the pack; nobody has a companion
     * until a new join, and the quit before it writes nothing. Fails on a write or a kit without a join.
     */
    private static final class PluginOffAndOn extends JoinCheck {
        PluginOffAndOn() {
            super(49);
        }

        @Override
        public String id() {
            return "plugin_off_and_on_keeps_the_pack";
        }

        @Override
        public String claim() {
            return "The demo's stop while its owner is on records the pack as it is; after a start nobody comes and"
                    + " nothing is written until the owner joins again, and then the pack is as it was";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = aPackOfItsOwn();
            return oneAfterTheOther(
                    List.of(doIt(() -> {
                                // In one call, so that only the stop can have written it.
                                packIs(own);
                                stopTheDemo.run();
                                expectRecord("the stop", own);
                                putAtWork();
                            }),
                            ticks(3),
                            doIt(() -> {
                                companion = demo.of(login.id());
                                expectNobody("on again, with no join");
                                expectRecord("on again, with no join", own);
                            })),
                    again(() -> expectPack("the next join", own)),
                    again(() -> expectPack("the join after it", own)),
                    List.of(this::whatCame));
        }
    }

    /**
     * An item this server cannot read, as with a data pack taken out, and another put in its slot meanwhile: through
     * two logins without it, and two with it again, each is there once. Fails if what was unread is carried on whole
     * once it was read: it is then there twice.
     */
    private static final class WithAnItemThatCanBeReadAgain extends JoinCheck {
        private static final int SLOT = 5;
        private boolean diamondsCanBeRead = true;

        WithAnItemThatCanBeReadAgain() {
            super(50);
        }

        @Override
        public String id() {
            return "join_with_an_item_that_can_be_read_again";
        }

        @Override
        public String claim() {
            return "An item that cannot be read for two logins, with another in its slot by then: its bytes are kept;"
                    + " once it can be read the other keeps the slot, it goes beside the pack, and both are there once,"
                    + " two logins on";
        }

        @Override
        Function<byte[], Optional<ItemStack>> decoding(Function<byte[], Optional<ItemStack>> usual) {
            return raw -> usual.apply(raw).filter(item -> diamondsCanBeRead || item.getType() != Material.DIAMOND);
        }

        @Override
        List<Step> script() {
            ItemStack diamonds = new ItemStack(Material.DIAMOND, 3);
            ItemStack bones = new ItemStack(Material.BONE, 2);
            Map<Integer, ItemStack> onlyBones = Map.of(SLOT, bones);
            Map<Material, Integer> both = ShadowRecordChecks.tally(List.of(diamonds, bones));
            return oneAfterTheOther(
                    List.of(doIt(() -> {
                        packIs(Map.of(SLOT, diamonds));
                        diamondsCanBeRead = false;
                    })),
                    again(() -> {
                        expectPack("not readable", Map.of());
                        packIs(onlyBones);
                    }),
                    again(() -> {
                        expectPack("not readable, the second login", onlyBones);
                        expect(unreadRows() == 1, "the record keeps " + unreadRows() + " unread rows, and should 1");
                        diamondsCanBeRead = true;
                    }),
                    again(() -> {
                        expect(companion != null && onlyBones.equals(carried()) && beside().equals(List.of(diamonds)),
                                "readable again: " + (companion == null ? "nobody came"
                                        : "the pack holds " + carried() + ", beside it " + beside()));
                    }),
                    List.of(() -> companion == null ? verdict("nobody came") : null,
                            until(() -> beside().isEmpty())),
                    again(() -> expectBothOnce("the login after", both)),
                    again(() -> expectBothOnce("one more login", both)),
                    List.of(this::whatCame));
        }

        private int unreadRows() {
            CompanionRecord record = reading().record();
            return record == null ? -1 : record.unread().size();
        }

        private void expectBothOnce(String when, Map<Material, Integer> both) {
            if (companion == null) {
                expect(false, when + ": nobody came");
                return;
            }
            expect(both.equals(inPack()), when + ": in the pack and beside it " + inPack() + ", and should be " + both);
            expect(unreadRows() == 0, when + ": the record still has unread rows: " + unreadRows());
        }
    }

    /** {@code /companion fresh}, then a log-out and a join. Fails on a kit, or on the old pack beside the new. */
    private static final class FreshThenJoin extends JoinCheck {
        FreshThenJoin() {
            super(51);
        }

        @Override
        public String id() {
            return "fresh_then_join_keeps_the_pack";
        }

        @Override
        public String claim() {
            return "/companion fresh, a log-out and a join: the pack once, in its slots, with no kit, and the companion"
                    + " full and fed";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = aPackOfItsOwn();
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        packIs(own);
                        isHungryAndHurt();
                        DemoCompanion old = companion;
                        demo.command().onCommand(self(), null, "companion", new String[] {"fresh"});
                        companion = demo.of(login.id());
                        expect(companion != old, "it was not made fresh");
                        expectPack("made fresh", own);
                        expectRecord("made fresh", own);
                    })),
                    again(() -> {
                        expectPack("the join", own);
                        expectState("the join", 20, FULL_HEALTH);
                    }),
                    List.of(ticks(2), () -> {
                        expectPack("the join, 2 ticks on", own);
                        return whatCame();
                    }));
        }
    }
}
