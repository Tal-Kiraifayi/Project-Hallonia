package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Reading;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordKeeper;
import dev.hallonia.spike.paper.body.MannequinBody;
import dev.hallonia.spike.paper.companion.StartingItems;
import dev.hallonia.spike.paper.items.ItemBytes;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackHandOver;
import java.lang.management.ManagementFactory;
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
 * logs out and in again, over a demo whose records are live ({@link RecordUse#LIVE}), as the plugin's own is.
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
    static final double HURT = 11.0;
    private static final double FULL_HEALTH = 20.0;

    private JoinChecks() {
    }

    static List<Check> all() {
        return List.of(new BringsTheCompanionAsItWent(), new KitIsGivenOnce(), new AfterTheCompanionDied(),
                new AfterItWasPutAway(), new AnUnreadablePackComesEmpty(), new TheOwnerIsToldOfAnUnreadablePack(),
                new TheLogHasOneLineOfAnUnreadablePack(), new TheOldBytesAreSetAside(), new WhatIsGivenAfterIsKept(),
                new ThatIsAlteredInPlace(),
                new ThatThrowsAtEachStep(),
                new PluginOffAndOn(), new WithAnItemThatCanBeReadAgain(), new FreshThenJoin(),
                new AfterABodyThatWouldNotGo(), new IdleLooksNearTheBound());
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

    /**
     * Issue 447 with the live record: the body's removal throws at the log-out, the owner is back at once, and the
     * join waits for the body to be out. The record is not closed meanwhile: when the body is out the join is made,
     * the companion comes with its pack, each item once and each in its slot. Fails on a record closed at the first
     * join, whose delayed join then throws at the read and brings nobody that visit.
     */
    private static final class AfterABodyThatWouldNotGo extends JoinCheck {
        private boolean bodyStays;

        AfterABodyThatWouldNotGo() {
            super(89);
        }

        @Override
        public String id() {
            return "join_after_a_body_that_would_not_go_waits_and_brings_the_pack";
        }

        @Override
        public String claim() {
            return "A log-out whose body will not go out of the world, and the owner back at once: the join waits, and"
                    + " once the body is out the companion comes with their pack, each item once, the hunger and the"
                    + " hurt as they were";
        }

        @Override
        BodyMaker<MannequinBody> bodies(BodyMaker<MannequinBody> usual) {
            return at -> Optional.of(new MannequinBody(usual.make(at).orElseThrow().mannequin(),
                    RealPlayerChecks.plugin().heldBodies()) {
                @Override
                public void takeOutOfTheWorld() {
                    if (bodyStays) {
                        throw new IllegalStateException("staged by a check: a body that will not go");
                    }
                    super.takeOutOfTheWorld();
                }
            });
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = aPackOfItsOwn();
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        packIs(own);
                        isHungryAndHurt();
                        bodyStays = true;
                    })),
                    again(() -> {
                        expectNobody("the join that waits");
                        bodyStays = false;
                    }),
                    List.of(until(() -> {
                        companion = demo.of(login.id());
                        return companion != null && hasABody();
                    }), () -> {
                        expectPack("the join that waited", own);
                        expectState("the join that waited", HUNGRY, HURT);
                        return whatCame();
                    }));
        }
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
                    event -> { }, StartingItems.KIT_AND_BREAD, this::bodies, this::put, PackHandOver.PLAIN_LOOK);
            DemoMode made = new DemoMode(plugin, maker, LoopCompanions.NONE, CompanionSettings.DEFAULTS,
                    clock(), CheckRecordFolders.fresh(), use());
            if (use() == RecordUse.SHADOW) {
                made.shadowSeams(through(), bound(), lines::add);
            } else {
                made.liveSeams(new LiveRecord.Seams(this::container, this::decoding, RecordBound.BYTES, lines::add,
                        tries()), this::beforeTheWelcome);
            }
            return made;
        }

        /** How the next demo put at work uses its owners' records: live, but for a check that switches it. */
        RecordUse use() {
            return RecordUse.LIVE;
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

        final boolean recordHolds(Map<Integer, ItemStack> items) {
            Reading read = reading();
            return read.record() != null && items.equals(PlayerRecord.Items.of(read.record()).slots());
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

                @Override
                public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
                    RecordKeeper.SetAside aside = usual.buildOverWhatCannotBeRead(first);
                    return new RecordKeeper.SetAside(new RecordKeeper.Built(aside.built().written(), () -> {
                        throwsAt(Throwing.THE_FIRST_SET_BEFORE_IT_TOOK);
                        aside.built().set().run();
                        throwsAt(Throwing.THE_FIRST_SET_AFTER_IT_TOOK);
                    }), aside.oldBytes());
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
     * A pack that cannot be read never keeps the companion away (the owner's ruling of 2026-12-27, section 10.2). Each
     * of the five checks below plants, at a quit, a record of a newer format and then one not of our shape, lets the
     * owner join, and demands one thing of the join: the companion comes with an empty pack and no kit; the owner is
     * told once, in the words of the cause; the log has its one line; the old bytes are set aside under a key of
     * their own and stay; and what the owner gives from now on is there at the next login. All five share this script;
     * each reads the answer it names and nothing else.
     */
    abstract static class OfAPackThatCannotBeRead extends JoinCheck {
        /** The key of the old bytes, as the page names it. */
        static final String ASIDE = "hallonia:companion_unreadable";

        /** A cause the page names, how it is planted, and the words it has for the owner and for the log. */
        enum Cause {
            NEWER_FORMAT("it was saved by a newer version of the server", "newer-format", "99"),
            NOT_OUR_SHAPE("it is not in a form this version of the server knows", "not-our-shape", "none");

            final String whyForTheOwner;
            final String code;
            final String formatFound;

            Cause(String whyForTheOwner, String code, String formatFound) {
                this.whyForTheOwner = whyForTheOwner;
                this.code = code;
                this.formatFound = formatFound;
            }

            String ownerLine() {
                return DemoMode.COMPANION_NAME + "'s saved pack can't be read: " + whyForTheOwner
                        + ". That isn't supported, so they came with an empty pack.";
            }
        }

        static final Map<Integer, ItemStack> GIVEN = new TreeMap<>(Map.of(3, named(Material.DIAMOND_SWORD,
                "given after"), 11, new ItemStack(Material.COBBLESTONE, 12)));
        private final String id;
        private final String claim;
        PersistentDataContainer planted;
        /** How many lines the log had when this cause was planted. */
        int linesBefore;

        OfAPackThatCannotBeRead(int number, String id, String claim) {
            super(number);
            this.id = id;
            this.claim = claim;
        }

        @Override
        public final String id() {
            return id;
        }

        @Override
        public final String claim() {
            return claim;
        }

        /** In the call of the join, before any tick. */
        void atTheJoin(Cause cause) {
        }

        /** Three ticks on: the owner has been told what they are to be. */
        void afterTheTicks(Cause cause) {
        }

        /** In the call of the join after the owner gave the companion something. */
        void atTheSecondJoin(Cause cause) {
        }

        void afterTheSecondTicks(Cause cause) {
        }

        @Override
        final List<Step> script() {
            return oneAfterTheOther(forThe(Cause.NEWER_FORMAT), forThe(Cause.NOT_OUR_SHAPE), List.of(this::whatCame));
        }

        private List<Step> forThe(Cause cause) {
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> {
                        packIs(aPackOfItsOwn());
                        linesBefore = lines.size();
                        atTheQuit(container -> planted = plant(container, cause));
                    })),
                    again(() -> {
                        atTheQuit(container -> { });
                        atTheJoin(cause);
                    }),
                    List.of(ticks(3), doIt(() -> afterTheTicks(cause)), until(this::hasABody),
                            doIt(() -> packIs(GIVEN))),
                    again(() -> atTheSecondJoin(cause)),
                    List.of(ticks(3), doIt(() -> afterTheSecondTicks(cause))));
        }

        /** What a quit leaves in the container: the record the demo wrote, then this on top of it. */
        private PersistentDataContainer plant(PersistentDataContainer container, Cause cause) {
            if (cause == Cause.NEWER_FORMAT) {
                return withFormat(container, NEWER);
            }
            PersistentDataContainer junk = container.getAdapterContext().newPersistentDataContainer();
            junk.set(new NamespacedKey("hallonia", "slots"), PersistentDataType.BYTE_ARRAY, new byte[] {1, 2, 3});
            container.set(PlayerRecord.KEY, PersistentDataType.TAG_CONTAINER, junk);
            return junk;
        }

        // ---- what the checks look at ----

        final List<String> logLinesOfThePack() {
            return lines.subList(linesBefore, lines.size()).stream()
                    .filter(line -> line.contains("cannot be read")).toList();
        }

        final long toldOf(Cause cause) {
            return player.told().stream().filter(cause.ownerLine()::equals).count();
        }

        final void expectTheOldBytes(String when, PersistentDataContainer holder) {
            PersistentDataContainer aside = holder.has(stored.asideKey(), PersistentDataType.TAG_CONTAINER)
                    ? holder.get(stored.asideKey(), PersistentDataType.TAG_CONTAINER) : null;
            expect(planted.equals(aside), when + ": the old bytes are not under " + stored.asideKey() + ", but "
                    + aside);
        }

        final void expectTheHeardWelcome(String when) {
            expect(player.told().contains(JoinLines.welcome(DemoMode.COMPANION_NAME, CompanionCommand.HELP)),
                    when + ": the check does not hear what this player is told: " + player.told());
        }
    }

    /** The companion comes, with an empty pack and no kit, full food and health, and the new pack is the record. */
    private static final class AnUnreadablePackComesEmpty extends OfAPackThatCannotBeRead {
        AnUnreadablePackComesEmpty() {
            super(47, "join_with_a_pack_it_cannot_read_comes_with_nothing", "A record of a newer format, and one not of"
                    + " our shape: the companion comes all the same, with an empty pack and no kit, full food and"
                    + " health, and its record is that empty pack");
        }

        @Override
        void atTheJoin(Cause cause) {
            String when = "the join, " + cause;
            expect(companion != null, when + ": nobody came");
            expectPack(when, Map.of());
            expectState(when, 20, FULL_HEALTH);
            expectRecord(when, Map.of());
        }

        @Override
        void afterTheTicks(Cause cause) {
            expect(companion != null && hasABody(), cause + ": no companion with a body after three ticks");
            expect(!player.told().contains(JoinLines.couldNotJoin(DemoMode.COMPANION_NAME)), cause
                    + ": the owner was told that the join threw");
        }
    }

    /** The owner is told once, in one line, in the words of the cause; the next login is told nothing of it. */
    private static final class TheOwnerIsToldOfAnUnreadablePack extends OfAPackThatCannotBeRead {
        TheOwnerIsToldOfAnUnreadablePack() {
            super(83, "join_with_a_pack_it_cannot_read_tells_the_owner_once", "A record of a newer format, and one not"
                    + " of our shape: the owner is told once, in plain words that name the cause and say that it is"
                    + " not supported, and the next login is told nothing of it");
        }

        @Override
        void afterTheTicks(Cause cause) {
            expectTheHeardWelcome(cause.toString());
            expect(toldOf(cause) == 1, cause + ": the owner was told " + toldOf(cause) + " times: " + player.told());
        }

        @Override
        void afterTheSecondTicks(Cause cause) {
            expectTheHeardWelcome(cause + ", the next login");
            expect(toldOf(cause) == 0, cause + ", the next login: the owner was told again: " + player.told());
        }
    }

    /** One line in the log for each login, with the reason code, both formats, the owner and where the bytes are. */
    private static final class TheLogHasOneLineOfAnUnreadablePack extends OfAPackThatCannotBeRead {
        TheLogHasOneLineOfAnUnreadablePack() {
            super(84, "join_with_a_pack_it_cannot_read_logs_one_line", "A record of a newer format, and one not of our"
                    + " shape: the log has one line for that login, with the reason code, the format found and the"
                    + " one known, the owner's id and where the old bytes are; the next login adds none");
        }

        @Override
        void afterTheTicks(Cause cause) {
            List<String> found = logLinesOfThePack();
            expect(found.size() == 1, cause + ": the log has " + found.size() + " lines of it: " + found);
            String line = found.isEmpty() ? "" : found.getFirst();
            for (String part : List.of("owner " + login.id(), "reason " + cause.code, "format found "
                    + cause.formatFound + ",", "format known " + CompanionRecord.FORMAT + ";", ASIDE)) {
                expect(line.contains(part), cause + ": the line lacks '" + part + "': " + line);
            }
            // The second cause finds the bytes of the first set aside: the line says it replaces them.
            expect(line.contains("replacing an earlier one set aside") == (cause == Cause.NOT_OUR_SHAPE),
                    cause + ": the line " + (cause == Cause.NOT_OUR_SHAPE ? "does not say" : "says") + " that it"
                    + " replaces an earlier one: " + line);
        }

        @Override
        void afterTheSecondTicks(Cause cause) {
            expect(logLinesOfThePack().size() == 1, cause + ", the next login: the log has "
                    + logLinesOfThePack().size() + " lines of it: " + logLinesOfThePack());
        }
    }

    /**
     * Issue 478: the record is made only when something changed, so that a look at an idle pack copies nothing. This
     * is what must never go wrong: a stack altered in place, with no click and no new item, is in the record by the
     * next look.
     */
    private static final class ThatIsAlteredInPlace extends JoinCheck {
        ThatIsAlteredInPlace() {
            super(88);
        }

        @Override
        public String id() {
            return "join_a_stack_altered_in_place_is_in_the_record_by_the_next_look";
        }

        @Override
        public String claim() {
            return "A stack in the pack that is altered in place after some idle ticks, its wear and its name, with no"
                    + " click and no new item: the record has it by the next look, and again after a second change";
        }

        @Override
        List<Step> script() {
            Map<Integer, ItemStack> own = aPackOfItsOwn();
            Map<Integer, ItemStack> worn = new TreeMap<>(own);
            Map<Integer, ItemStack> renamed = new TreeMap<>(own);
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> packIs(own)), ticks(5), doIt(() -> {
                        expectRecord("idle", own);
                        ItemStack pick = packInventory().getItem(4);
                        pick.editMeta(Damageable.class, meta -> meta.setDamage(77));
                        worn.put(4, pick.clone());
                    }), ticks(2), doIt(() -> {
                        expectRecord("the wear altered in place", worn);
                        ItemStack logs = packInventory().getItem(17);
                        logs.editMeta(meta -> meta.displayName(Component.text("renamed by another plugin")));
                        renamed.putAll(worn);
                        renamed.put(17, logs.clone());
                    }), ticks(2), doIt(() -> expectRecord("the name altered in place", renamed))),
                    List.of(this::whatCame));
        }
    }

    /** The old bytes are under a key of their own, as they were, and no login after changes or reads them. */
    private static final class TheOldBytesAreSetAside extends OfAPackThatCannotBeRead {
        TheOldBytesAreSetAside() {
            super(85, "join_with_a_pack_it_cannot_read_sets_the_old_bytes_aside", "A record of a newer format, and one"
                    + " not of our shape: the old bytes are in the player's data under a key of their own, byte for"
                    + " byte, at the join and in the file after the next quit");
        }

        @Override
        void atTheJoin(Cause cause) {
            expectTheOldBytes("the join, " + cause, self().getPersistentDataContainer());
        }

        @Override
        void atTheSecondJoin(Cause cause) {
            expectTheOldBytes("the file, " + cause, fromItsFile().getPersistentDataContainer());
            expectTheOldBytes("the next login, " + cause, self().getPersistentDataContainer());
        }
    }

    /** What the owner gives from now on is not lost at each log-out: the next login has it. */
    private static final class WhatIsGivenAfterIsKept extends OfAPackThatCannotBeRead {
        WhatIsGivenAfterIsKept() {
            super(86, "join_with_a_pack_it_cannot_read_keeps_what_is_given_after", "A record of a newer format, and one"
                    + " not of our shape: what the owner gives the companion after it came is in the record at the"
                    + " next quit and is the pack at the next login");
        }

        @Override
        void atTheSecondJoin(Cause cause) {
            String when = "the next login, " + cause;
            expect(companion != null, when + ": nobody came");
            expectPack(when, GIVEN);
            expectRecord(when, GIVEN);
            PlayerRecord.Items inFile = PlayerRecord.Items.of(stored.read(fromItsFile().getPersistentDataContainer())
                    .record());
            expect(GIVEN.equals(inFile.slots()), when + ": the file's record holds " + inFile.slots());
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

    /**
     * An idle look at a pack near the bound (issue 478), for the live record: the pack is made heavy until what the
     * record counts is near {@link RecordBound#BYTES}, written, and then looked at again and again with nothing
     * changed. It reports the time and the bytes allocated by the looks, and fails on a look that writes. No limit is
     * set on the time or the bytes: none is given. The copies are not counted: the keeper's own count is not
     * reachable from the plugin's classes.
     */
    private static final class IdleLooksNearTheBound extends JoinCheck {
        private static final int LOOKS = 50;
        private static final int WARM = 5;
        private static final int ITEM_CHARACTERS = 50_000;
        private int builds;

        IdleLooksNearTheBound() {
            super(106);
        }

        @Override
        public String id() {
            return "record_idle_look_near_the_bound_time_and_bytes";
        }

        @Override
        public String claim() {
            return "With the live record of a pack near the bound and nothing changed, " + LOOKS + " looks make no"
                    + " write, and the time and the bytes of a look are reported";
        }

        @Override
        RecordKeeper.Container container(RecordKeeper.Container usual) {
            RecordKeeper.Container inner = super.container(usual);
            return new RecordKeeper.Container() {
                @Override
                public Reading read() {
                    return inner.read();
                }

                @Override
                public RecordKeeper.Built build(CompanionRecord record, OptionalInt ofTry) {
                    builds++;
                    return inner.build(record, ofTry);
                }

                @Override
                public RecordKeeper.SetAside buildOverWhatCannotBeRead(CompanionRecord first) {
                    return inner.buildOverWhatCannotBeRead(first);
                }
            };
        }

        @Override
        List<Step> script() {
            return List.of(
                    until(this::hasABody),
                    doIt(() -> {
                        long near = RecordBound.BYTES / 10 * 9;
                        for (int slot = 0; slot < 36 && demo.recordCounted(login.id()) < near; slot++) {
                            setSlot(slot, ShadowRecordChecks.ShadowCheck.heavy(Material.PAPER, ITEM_CHARACTERS,
                                    slot + 1));
                        }
                        long counted = demo.recordCounted(login.id());
                        expect(counted >= near && counted <= RecordBound.BYTES, "not staged: the pack counts "
                                + counted + " of " + RecordBound.BYTES + " bytes");
                        demo.recordNow(login.id());
                    }),
                    whenThen(this::recordHoldsThePack, this::looksIdle),
                    () -> verdict(detail));
        }

        private String detail = "";

        private boolean recordHoldsThePack() {
            Reading read = reading();
            return read.record() != null && carried().equals(PlayerRecord.Items.of(read.record()).slots());
        }

        private void looksIdle() {
            OwnerRecord record = demo.recordForTheChecks(login.id());
            for (int look = 0; look < WARM; look++) {
                expect(record.writeSettled(self(), companion) == WriteOutcome.HELD, "a warming look was not held");
            }
            int buildsBefore = builds;
            long bytesBefore = allocatedHere();
            long slowest = 0;
            int notHeld = 0;
            long begun = System.nanoTime();
            for (int look = 0; look < LOOKS; look++) {
                long lookBegun = System.nanoTime();
                if (record.writeSettled(self(), companion) != WriteOutcome.HELD) {
                    notHeld++;
                }
                slowest = Math.max(slowest, System.nanoTime() - lookBegun);
            }
            long total = System.nanoTime() - begun;
            long bytes = bytesBefore < 0 ? -1 : allocatedHere() - bytesBefore;
            int idleBuilds = builds - buildsBefore;
            expect(notHeld == 0, notHeld + " of " + LOOKS + " idle looks were not held");
            expect(idleBuilds == 0, idleBuilds + " writes in " + LOOKS + " idle looks");
            // The control: the same look, with the pack changed, does build.
            ItemStack changed = packInventory().getItem(0);
            setSlot(0, ShadowRecordChecks.ShadowCheck.heavy(Material.PAPER, ITEM_CHARACTERS, 99));
            int buildsBeforeChange = builds;
            expect(record.writeSettled(self(), companion) == WriteOutcome.HELD, "the changed pack was not held");
            expect(builds > buildsBeforeChange, "not staged: a changed pack made no write");
            setSlot(0, changed);
            detail = Checks.fmt("pack counts %d bytes of %d; %d idle looks of writeSettled, all held: %d us in all,"
                            + " the slowest %d us; %s; %d writes, copies not counted",
                    demo.recordCounted(login.id()), RecordBound.BYTES, LOOKS, total / 1_000, slowest / 1_000,
                    bytes < 0 ? "allocation not measured" : (bytes / LOOKS) + " bytes allocated a look", idleBuilds);
        }

        /** Bytes the server thread has allocated so far; -1 where the JVM cannot say. */
        private static long allocatedHere() {
            if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean sun
                    && sun.isThreadAllocatedMemorySupported()) {
                return sun.getThreadAllocatedBytes(Thread.currentThread().threadId());
            }
            return -1;
        }
    }
}
