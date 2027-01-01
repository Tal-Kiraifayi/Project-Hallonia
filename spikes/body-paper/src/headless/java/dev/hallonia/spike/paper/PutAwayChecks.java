package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.SleepScene.ON_GUARD;
import static dev.hallonia.spike.paper.SleepScene.SET_OFF_FOR_A_BED;
import static dev.hallonia.spike.paper.SleepScene.TO_THE_POST;
import static dev.hallonia.spike.paper.SleepScene.bed;
import static dev.hallonia.spike.paper.SleepScene.isMarked;

import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.RequestList;
import dev.hallonia.spike.core.Restored;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.body.MannequinBody;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.companion.StartingItems;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.owner.SeatedOwner;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackHandOver;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.player.PlayerOwner;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.Workplaces;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Furnace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.TradeSelectEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * A companion that leaves by itself is put away in memory, not ended, and {@code /companion come} brings the same one
 * back (issue 420; the slice's page, docs/companion-persistence-slice-1a.md, section 5; the owner, 2026-12-26: "Kept
 * for its return (Recommended)"). The expected values are that page's: what is kept, who holds each item, how many
 * bodies there are, and which line the owner hears; the lines are written out here, not read from the code.
 *
 * <p>How each set-up came to be: a stand-in player joins a demo of the check's own, whose join handler makes the
 * companion, and the check ticks that demo once each tick. The leaving is asked for as the AI loop asks for it
 * ({@link DemoMode#leaveFor}); the two checks of the loop itself count to it on the loop's clock
 * ({@link AiLeaveChecks.LeaveCheck}). Health, food and items are set directly. Words are typed through the command a
 * player types. A body that does not go is staged by the check's own body maker. Nothing a player built is touched.
 * Every check whose companion leaves counts every item before and after ({@link ItemCount}).
 *
 * <p>Tested in trial run 33 (GitHub run 52044963513) on 5b9a205e, five of five passes. Not yet run on a server,
 * so Hypothesis: {@link WhoTakesIt#NOBODY_AND_THE_LOG_THROWS}, {@link JobThatWillNotBePutDown}, and what {@link
 * OldOrderAfterCome} asks of the version and the decision log.
 */
final class PutAwayChecks {
    private static final String GONE_LINE = "Ranger's AI has gone. They keep their last order.";
    static final String LEFT_LINE = "Ranger has left with their pack: their AI has not come back. /companion come"
            + " brings them back. Their job was dropped.";
    private static final String STILL_LEAVING_LINE = "Ranger is trying to leave and does nothing meanwhile.";
    private static final String HAS_LEFT_LINE = "Ranger has left. /companion come brings them back.";
    private static final String BACK_LINE = "Ranger is back.";
    /** What the owner hears after /companion fresh (Proposed wording): the page's ruling, "keep the pack, no new kit". */
    static final String FRESH_LINE = "Ranger is as new: full health and food. Their new body appears beside you when"
            + " there is ground for it. Their pack, what they wear and what they hold are theirs still, and there is no"
            + " new kit.";
    /** What the owner hears when the new pack could not surely be given everything (Proposed wording). */
    static final String FRESH_STOPPED = "Making Ranger fresh did not work and was stopped: they keep their pack"
            + " and stay as they are. What they were doing may have ended.";
    private static final String NO_GROUND_LINE =
            "Ranger is waiting: there is no ground under you they can stand on.";
    private static final String MEAL_TO_INVENTORY =
            "Ranger's pack is full: what was left of their meal is in your inventory.";
    private static final String MEAL_TO_GROUND =
            "Ranger's pack is full: what was left of their meal is on the ground beside you.";
    private static final String MEAL_KEPT =
            "Ranger's pack is full: what was left of their meal could not be put anywhere: they keep it.";
    private static final String UNLOADED = BodyPresence.UNLOADED_PREFIX;
    private static final int START_AT = 5;
    /** A slot in the middle of the pack, for an item with a name of its own. */
    private static final int NAMED_SLOT = 17;
    private static final int HELMET_SLOT = 36;
    /** The checks' cap for a body to be made beside an owner who stands on ground: the arrival tries once a second. */
    private static final int BACK_WITHIN = 40;

    private PutAwayChecks() {
    }

    static List<Check> all() {
        return List.of(new KeepsThePackAndTakesTheBodyOut(), new ComesBackAsItWent(), new BodyThatWillNotGo(),
                new BodyGoneAsItsRemovalThrows(), new NoticeThatThrows(), new JustUnloadedWithFoodInHand(),
                new UnloadedChunkComesBack(), new InAMealWithAFullPack(WhoTakesIt.OWNER),
                new InAMealWithAFullPack(WhoTakesIt.GROUND_AT_A_DEAD_OWNER),
                new InAMealWithAFullPack(WhoTakesIt.GROUND_AS_THE_INVENTORY_THROWS),
                new InAMealWithAFullPack(WhoTakesIt.NOBODY),
                new InAMealWithAFullPack(WhoTakesIt.NOBODY_AND_THE_LOG_THROWS), new AfterAMealWithFullPacks(),
                new MisplacedPieceWithAFullPack(), new MidCraft(), new MidSmelt(),
                new JobThatWillNotBePutDown(), new ClosesItsScreens(),
                new OldTidyingAfterCome(), new LeavingBodyOpensNoScreen(),
                new RequestScreenLeftOpen(), new OldRequestCallback(Between.LEAVES_AND_COMES),
                new OldRequestCallback(Between.NOTHING), new OldRequestCallback(Between.ITEMS_IN_DOUBT),
                new WhileDead(), new WhileAReturnThatThrewIsTriedAgain(),
                new OldOrderAfterCome(), new NoGroundIsTriedAgain(), new EndsAtTheOwnersQuit(),
                new AsleepInABed(), new OnGuard(), new FreshKeepsThePack(), new FreshWhilePutAway(),
                new FreshWhileLeaving(), new FreshInAMealWithAFullPack(WhoTakesIt.OWNER, false),
                new FreshInAMealWithAFullPack(WhoTakesIt.NOBODY, false),
                new FreshInAMealWithAFullPack(WhoTakesIt.OWNER, true),
                new FreshInAMealWithAFullPack(WhoTakesIt.NOBODY, true), new FreshThatCannotBeStaged(),
                new FreshOldRequestCallback(),
                new FreshWhoseOldBodyWillNotGo(), new FreshWithNoCompanion(), new FreshClosesItsScreens(),
                new FreshWhileDead(), new FreshAfterAReturnThatThrewWhilePutAway(), new FreshEndsTheDoubt(),
                new BacklogOrDropInDoubt("backlog"), new BacklogOrDropInDoubt("drop"), new KitWhileEating(),
                new MealCutShortWithTheDropRefused());
    }

    /** Apart, for the end of the list of all checks: a check's arena is by its place there. */
    static List<Check> last() {
        return List.of(new ComeOverItsUnloadedAreaInAMeal());
    }

    static ItemStack named() {
        ItemStack item = new ItemStack(Material.DIAMOND, 3);
        item.editMeta(meta -> meta.customName(Component.text("the check's own")));
        return item;
    }

    private static int count(Iterable<ItemStack> items, Material type) {
        int count = 0;
        for (ItemStack item : items) {
            count += item != null && item.getType() == type && !CompanionPack.isMarker(item) ? item.getAmount() : 0;
        }
        return count;
    }

    // ---- the scene ----

    /** What the check's own body does when it is taken out of the world. */
    enum TakingOut {
        /** As in play. */
        GOES,
        /** It throws and the body stays. */
        STAYS,
        /** It does not throw and the body stays: nothing says that it did not go. */
        STAYS_QUIETLY,
        /** The body goes, and then it throws. */
        GOES_AND_THROWS
    }

    /**
     * One stand-in owner and their companion in a demo of the check's own, ticked once a tick until it is held. Also
     * the scene of {@link ReturnWithARefusedHealthCheck}.
     */
    abstract static class Scene implements Check {
        final List<String> wrong = new ArrayList<>();
        final List<String> seen = new ArrayList<>();
        /** Every event line of the companion. */
        final List<String> log = new ArrayList<>();
        /** What the AI loop's side was told of the companion: made, isPutAway, cameBack, ended. */
        final List<String> loopTold = new ArrayList<>();
        /** Every body made for the companion, oldest first. */
        final List<Mannequin> bodies = new ArrayList<>();
        final LoopChecks.CheckEnd ending = new LoopChecks.CheckEnd(this);
        TakingOut takingOut = TakingOut.GOES;
        /** How each slot of a fresh companion's pack is written: plain, unless a check says a slot refuses. */
        PackHandOver.PackWrite packWrite = PackHandOver.PLAIN;
        PackHandOver.PackLook packLook = PackHandOver.PLAIN_LOOK;
        int takingsOut;
        /** Which bodies, counted from 1, throw once as the rest of the companion is told of them. */
        Set<Integer> bodiesThatThrowAsTheyAreMade = Set.of();
        /** Which body, counted from 1, throws once as its health is set; 0 for none. */
        int bodyThatRefusesItsHealth;
        /** Which body, counted from 1, throws as it is taken out and stays; 0 for none. */
        int bodyThatStays;
        /** How often a body has refused its health. */
        int healthsRefused;
        /** Which body, counted from 1, throws once as it is dressed for the first time; 0 for none. */
        int bodyThatRefusesItsDressing;
        /** How often a body has refused to be dressed. */
        int dressingsRefused;
        Arena arena;
        DemoMode demo;
        StandInPlayer player;
        DemoCompanion companion;
        /** False while the demo is not ticked: what the companion's own tick would see is then not yet seen. */
        boolean ticking = true;
        /** The furnaces of the scene, whose slots count too. */
        final List<Block> furnaces = new ArrayList<>();
        private Set<UUID> itemsBefore;
        /** Every item there was as it left, or at the last {@link #countAnew}; null before that. */
        private Map<String, Integer> itemsThere;

        /** Called each tick after the demo's; the first call is on tick {@link #START_AT}. */
        abstract Outcome play(int tick);

        /** Called once the companion has joined. */
        void setUp() {
        }

        /** Each event line of the companion, as it is said. */
        void onSaid(String line) {
            log.add(line);
        }

        /** The loop's side of the demo is told a companion is put away. */
        void onPutAwayTold() {
        }

        /** Changes a count for what the game itself does to the items meanwhile. Nothing by default. */
        void allowFor(Map<String, Integer> counted) {
        }

        @Override
        public final void start(Arena arena) {
            this.arena = arena;
            ending.guardedStart(() -> {
                itemsBefore = new HashSet<>(arena.world.getEntitiesByClass(Item.class).stream()
                        .map(Entity::getUniqueId).toList());
                demo = new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), maker(), loop(),
                        CompanionSettings.DEFAULTS, InstantSource.system(), CheckRecordFolders.fresh(),
                        CheckDemoRecord.DEFAULT);
                ending.onEnd(() -> {
                    takingOut = TakingOut.GOES;
                    demo.removeAll();
                    newItems().forEach(Entity::remove);
                });
                player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
                Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
                player.sleptIn(bedSide, bedSide);
                demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
                companion = demo.of(player.id());
                setUp();
            });
        }

        @Override
        public final Outcome tick(Arena arena, int tick) {
            return ending.guarded(() -> {
                if (companion == null || bodies.isEmpty()) {
                    return Outcome.fail("cannot stage: the join gave no companion with a body");
                }
                if (ticking) {
                    demo.tick();
                }
                return tick < START_AT ? null : play(tick);
            });
        }

        @Override
        public final Outcome onTimeout(Arena arena) {
            ending.end();
            return Outcome.fail("timed out; " + state());
        }

        @Override
        public final void onThrow(Arena arena) {
            ending.end();
        }

        @Override
        public int timeoutTicks() {
            return 300;
        }

        private StoredPackMaker maker() {
            // The plugin's own maker for a fresh companion and for one the stored record has, so that a check takes the
            // road a player's fresh or join takes.
            CompanionMaker real = new CompanionMaker(arena.held, arena.beds, DemoMode.COMPANION_NAME, log::add,
                    StartingItems.KIT_AND_BREAD, Scene.this::watched, (pack, slot, item) -> packWrite.put(pack, slot, item),
                    (pack, slot) -> packLook.at(pack, slot));
            return new MakerLikePlays(real) {
                @Override
                public DemoCompanion makeAsItWent(OwnerSeat<PlayerOwner> seat, Restored<ItemStack> items,
                                                  CompanionRecord record) {
                    return real.makeAsItWent(seat, items, record);
                }

                @Override
                public DemoCompanion make(OwnerSeat<PlayerOwner> seat) {
                    return new DemoCompanion(arena.held, arena.beds, DemoMode.COMPANION_NAME, new SeatedOwner(seat),
                            Scene.this::onSaid, StartingItems.KIT_AND_BREAD, Scene.this::watched);
                }

                @Override
                public Optional<Replacement<DemoCompanion>> makeInPlaceOf(OwnerSeat<PlayerOwner> seat,
                                                                          DemoCompanion old) {
                    return Optional.empty();
                }

                @Override
                public DemoCompanion makeFresh(OwnerSeat<PlayerOwner> seat, DemoCompanion old) {
                    return real.makeFresh(seat, old);
                }

                @Override
                public Optional<Staged> stage(DemoCompanion next, DemoCompanion old) {
                    return real.stage(next, old);
                }
            };
        }

        /** The usual maker, each body noted, and taken out as the check says. */
        private BodyMaker<MannequinBody> watched(BodyMaker<MannequinBody> usual) {
            return at -> {
                Mannequin mannequin = arena.track(usual.make(at).orElseThrow().mannequin());
                bodies.add(mannequin);
                return Optional.of(new MannequinBody(mannequin, arena.held) {
                    private boolean throwsWhenAsked = bodiesThatThrowAsTheyAreMade.contains(bodies.size());
                    private boolean refusesHealth = bodies.size() == bodyThatRefusesItsHealth;
                    private final boolean staysWhenTakenOut = bodies.size() == bodyThatStays;
                    private final boolean refusesDressing = bodies.size() == bodyThatRefusesItsDressing;
                    private int asked;

                    @Override
                    public Mannequin mannequin() {
                        if (throwsWhenAsked) {
                            throwsWhenAsked = false;
                            throw new IllegalStateException(id());
                        }
                        asked++;
                        // Asked first as the companion is bound to it, and next as it is dressed.
                        if (refusesDressing && asked == 2) {
                            dressingsRefused++;
                            throw new IllegalStateException(id());
                        }
                        return super.mannequin();
                    }

                    @Override
                    public void setHealth(double health) {
                        if (refusesHealth) {
                            refusesHealth = false;
                            healthsRefused++;
                            throw new IllegalStateException(id());
                        }
                        super.setHealth(health);
                    }

                    @Override
                    public void takeOutOfTheWorld() {
                        takingsOut++;
                        if (takingOut == TakingOut.STAYS_QUIETLY) {
                            return;
                        }
                        if (takingOut == TakingOut.STAYS || staysWhenTakenOut && bodyThatStays > 0) {
                            throw new IllegalStateException(id());
                        }
                        super.takeOutOfTheWorld();
                        if (takingOut == TakingOut.GOES_AND_THROWS) {
                            throw new IllegalStateException(id());
                        }
                    }
                });
            };
        }

        private LoopCompanions loop() {
            return (LoopCompanions) Proxy.newProxyInstance(LoopCompanions.class.getClassLoader(),
                    new Class<?>[] {LoopCompanions.class}, (proxy, method, args) -> {
                        if (Set.of("made", "isPutAway", "cameBack", "ended").contains(method.getName())) {
                            loopTold.add(method.getName());
                        }
                        if (method.getName().equals("isPutAway")) {
                            onPutAwayTold();
                        }
                        try {
                            return method.invoke(LoopCompanions.NONE, args);
                        } catch (InvocationTargetException thrown) {
                            throw thrown.getCause();
                        }
                    });
        }

        final void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }

        final void expectEqual(Object expected, Object found, String what) {
            expect(expected.equals(found), what + ": " + found + ", not " + expected);
        }

        /** As the AI loop asks for it when the AI app has stayed away. */
        final void leave() {
            countAnew();
            expect(demo.leaveFor(player.id()), "there was nobody to put away");
            expectTheRecordIsThePack("as it was asked to leave");
        }

        /**
         * To be asked right after a call of the demo that writes the record at its end, before the check changes the
         * pack: what the game would save for the owner in that moment is the pack as it is (the stored-record page,
         * section 3, the write moments). Where the call changed nothing in the pack this says only that the record is
         * not wrong; that such a call writes is shown by the checks whose meal ends in it.
         */
        final void expectTheRecordIsThePack(String when) {
            StoredPack.differenceFrom(companion, player).ifPresent(difference -> wrong.add(when + ": " + difference));
        }

        final void expectPutAway() {
            expect(demo.isPutAway(player.id()) && !demo.isLeaving(player.id()), "not put away");
            expect(demo.of(player.id()) == companion, "the companion is not the player's any more, or another one");
            expect(companion.body() == null, "it still has a body");
            expectEqual(0L, livingBodies(), "bodies of theirs alive once put away");
            expectNoItemLostOrDoubled("once put away");
        }

        /** Every item the companion and its owner have, on the ground round where either is or was, or in a furnace. */
        private Map<String, Integer> everyItem() {
            List<Location> places = new ArrayList<>(bodies.stream().map(Entity::getLocation).toList());
            places.add(arena.at(0, 0, 0.0F));
            places.add(player.asPlayer().getLocation());
            ItemCount count = new ItemCount().with(companion).with(player.asPlayer()).lyingRound(places, itemsBefore);
            furnaces.forEach(count::in);
            allowFor(count.amounts());
            return count.amounts();
        }

        /** Call after the check itself has put an item anywhere, or taken one away. */
        final void countAnew() {
            itemsThere = everyItem();
        }

        final void expectNoItemLostOrDoubled(String when) {
            expectEqual(itemsThere, everyItem(), "every item there is, " + when);
        }

        /** Bodies made for the companion that are neither dead nor taken out, in a full chunk or not. */
        final long livingBodies() {
            return bodies.stream().filter(body -> !body.isDead()).count();
        }

        final boolean standsThere() {
            return companion.body() != null && companion.body().isValid();
        }

        final void expectOneBodyBeside(Location place) {
            expectEqual(1L, livingBodies(), "bodies of theirs alive");
            double away = companion.body().getLocation().distance(place);
            expect(away <= 16.0, Checks.fmt("it stands %.1f blocks from its owner", away));
        }

        final void type(String... words) {
            demo.command().onCommand(player.asPlayer(), null, "companion", words);
        }

        final int heard() {
            return player.heard().size();
        }

        final List<String> heardSince(int from) {
            return List.copyOf(player.heard().subList(from, player.heard().size()));
        }

        final Inventory pack() {
            return companion.pack().getInventory();
        }

        final int inPack(Material type) {
            return count(pack(), type);
        }

        final void quit() {
            demo.onQuit(new PlayerQuitEvent(player.asPlayer(), Component.empty()));
        }

        private List<Item> itemsOnTheGround() {
            return List.copyOf(arena.world.getNearbyEntitiesByType(Item.class, arena.at(0, 0, 0.0F), 20.0));
        }

        /** The items on the arena's ground that were not there as the check began. */
        final List<Item> newItems() {
            return itemsOnTheGround().stream().filter(item -> !itemsBefore.contains(item.getUniqueId())).toList();
        }

        final Outcome finish() {
            if (itemsThere != null && demo.of(player.id()) == companion) {
                expectNoItemLostOrDoubled("at the end");
            }
            String detail = String.join("; ", seen) + "; " + state();
            return wrong.isEmpty() ? Outcome.pass(detail) : Outcome.fail("wrong: " + String.join("; ", wrong) + " / "
                    + detail);
        }

        private String state() {
            return Checks.fmt("%d bodies made, %d alive; the loop told %s; owner heard %s; log: %s", bodies.size(),
                    livingBodies(), loopTold, player == null ? "nothing" : player.heard().stream().skip(1).toList(),
                    String.join(" / ", log));
        }
    }

    // ---- /companion fresh keeps the pack and gives no new kit (issue 426, slice 1c) ----

    /**
     * What the owner's ruling of 2026-12-26 ("Keep the pack, no new kit (Recommended)") and the design page's section 7
     * demand of {@code /companion fresh}; the expected values are the page's, not read off the code: the pack, what is
     * worn and what is held come along each at its slot, nothing is given again, health and food are full as a fresh
     * companion always had, one body is left, and every item is counted before and after ({@link ItemCount}).
     */
    private abstract static class FreshScene extends ScreenScene {
        static final int CHESTPLATE_SLOT = 37;
        static final double HURT = 8.0;
        static final int HUNGRY = 5;
        DemoCompanion old;
        int heard;

        /** An operator types {@code /companion fresh}; what the owner has now is the companion the session holds. */
        final void typeFresh() {
            player.asPlayer().setOp(true);
            old = companion;
            type("fresh");
            companion = demo.of(player.id());
            expectTheRecordIsThePack("as fresh was typed");
        }

        /** The pack as the owner left it: a named item, no helmet (they took it), a diamond chestplate. */
        final void stageThePack() {
            pack().setItem(NAMED_SLOT, named());
            pack().setItem(HELMET_SLOT, null);
            pack().setItem(CHESTPLATE_SLOT, new ItemStack(Material.DIAMOND_CHESTPLATE));
        }

        /** The carried slots, empty ones and markers left out, each by its number. */
        final Map<Integer, ItemStack> slotsOf(DemoCompanion whose) {
            return StoredPack.carried(whose);
        }

        /** One of each kit piece but the helmet and the chestplate, which the owner took out; and the diamond one. */
        final void expectNoSecondKit(String when) {
            expectEqual(0, inPack(Material.IRON_HELMET), "iron helmets in the pack " + when);
            expectEqual(0, inPack(Material.IRON_CHESTPLATE), "iron chestplates in the pack " + when);
            expectEqual(1, inPack(Material.DIAMOND_CHESTPLATE), "diamond chestplates in the pack " + when);
            for (Material piece : List.of(Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.IRON_SWORD,
                    Material.SHIELD)) {
                expectEqual(1, inPack(piece), piece + " in the pack " + when);
            }
            expectEqual(8, inPack(Material.BREAD), "bread in the pack " + when);
        }

        final void expectFullHealthAndFood(String when) {
            double most = companion.body().getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
            expectEqual(most, companion.body().getHealth(), "its health " + when);
            expectEqual(HungerRules.MAX_FOOD, companion.hunger().foodLevel(), "its food " + when);
        }

        final void expectWearsWhatThePackShows(String when) {
            org.bukkit.inventory.EntityEquipment worn = companion.body().getEquipment();
            expect(Items.isNothing(worn.getHelmet()), "it wears a helmet " + when + ": " + worn.getHelmet());
            expectEqual(Material.DIAMOND_CHESTPLATE, worn.getChestplate().getType(), "its chestplate " + when);
            expectEqual(Material.IRON_BOOTS, worn.getBoots().getType(), "its boots " + when);
            expectEqual(Material.IRON_SWORD, worn.getItemInMainHand().getType(), "what it holds " + when);
            expectEqual(Material.SHIELD, worn.getItemInOffHand().getType(), "what it holds in the off hand " + when);
        }
    }

    private static final class FreshKeepsThePack extends FreshScene {
        private Map<Integer, ItemStack> before;
        private int round;

        @Override
        public String id() {
            return "fresh_keeps_the_pack_worn_and_held_and_gives_no_second_kit";
        }

        @Override
        public String claim() {
            return "/companion fresh, typed twice by an operator, hurt and hungry companion whose owner took its helmet"
                    + " out: every slot of the pack, worn and held ones too, is as it was, the helmet is not given"
                    + " back and no kit piece or bread comes twice; full health and food; the old body is gone, one body"
                    + " beside the owner; every item counted before and after; the owner hears the page's line";
        }

        @Override
        Outcome play(int tick) {
            if (round == 0) {
                stageThePack();
                companion.body().setHealth(HURT);
                companion.hunger().set(HUNGRY, 0.0F);
                before = slotsOf(companion);
                expect(before.size() >= 7, "cannot stage: " + before.keySet());
                countAnew();
                heard = heard();
                typeFresh();
                round = 1;
                expect(companion != old && demo.of(player.id()) == companion, "fresh kept the old companion");
                expect(old.body() == null || !old.body().isValid(), "the old body is still in the world");
                return null;
            }
            if (!standsThere()) {
                return null;
            }
            if (round == 1) {
                expectEqual(before, slotsOf(companion), "the carried slots after the first fresh");
                expectNoSecondKit("after the first fresh");
                expectFullHealthAndFood("after the first fresh");
                expectWearsWhatThePackShows("after the first fresh");
                expectOneBodyBeside(player.asPlayer().getLocation());
                expectNoItemLostOrDoubled("after the first fresh");
                typeFresh();
                round = 2;
                return null;
            }
            if (!standsThere() || old.body() != null && old.body().isValid()) {
                return null;
            }
            expectEqual(before, slotsOf(companion), "the carried slots after the second fresh");
            expectNoSecondKit("after the second fresh");
            expectWearsWhatThePackShows("after the second fresh");
            expectOneBodyBeside(player.asPlayer().getLocation());
            expectEqual(List.of(FRESH_LINE, FRESH_LINE), heardSince(heard), "the lines");
            expectEqual(3, bodies.size(), "bodies made in all");
            seen.add("two fresh, carried slots " + before.keySet() + " as they were");
            return finish();
        }
    }

    /** Issue 450: a move that could be neither done nor undone stops every other until the companion is made fresh. */
    private static final class FreshEndsTheDoubt extends FreshScene {
        private Map<Integer, ItemStack> before;

        @Override
        public String id() {
            return "fresh_ends_items_in_doubt_and_keeps_the_pack";
        }

        @Override
        public String claim() {
            return "A companion with items in doubt, whose owner asks for the request screen and the kit and is told"
                    + " both times that they move no items, no screen opening and no slot changing; then /companion"
                    + " fresh: the slots are as they were and the fresh one takes a job";
        }

        @Override
        Outcome play(int tick) {
            if (before == null) {
                stageThePack();
                before = slotsOf(companion);
                heard = heard();
                OneMoveChecks.putInDoubt(companion.pack());
                player.asPlayer().setOp(true);
                type("trade");
                type("kit");
                expectEqual(0, player.tradeScreensOpened(), "request screens opened");
                expectEqual(before, slotsOf(companion), "the carried slots after the kit was asked for");
                typeFresh();
                return null;
            }
            if (!standsThere()) {
                return null;
            }
            String line = OneMoveChecks.IN_DOUBT_LINE;
            expectEqual(List.of(line, line, line, FRESH_LINE), heardSince(heard), "the lines");
            expectEqual(before, slotsOf(companion), "the carried slots after fresh");
            expect(companion != old && companion.start(new LoopChecks.Chores("chores")), "the fresh one takes no job");
            return finish();
        }
    }

    private static final class BacklogOrDropInDoubt extends Scene {
        private static final String NOTHING_WAITS = "Nothing waits: Ranger has no jobs set aside.";
        private final String word;

        BacklogOrDropInDoubt(String word) {
            this.word = word;
        }

        @Override
        public String id() {
            return word + "_typed_as_items_get_in_doubt_tells_of_no_old_work";
        }

        @Override
        public String claim() {
            return "A job set aside by a hold, items in doubt, and /companion " + word + " before the next tick: the"
                    + " owner hears that nothing waits, and no word of the old job, and none waits";
        }

        @Override
        Outcome play(int tick) {
            expect(companion.start(new LoopChecks.Chores("chores")), "cannot stage: the job was not taken on");
            companion.order(Stance.Order.HOLD);
            expectEqual(1, companion.workload().waitingJobs(), "cannot stage: jobs set aside");
            OneMoveChecks.putInDoubt(companion.pack());
            int heard = heard();
            type(word);
            expectEqual(List.of(NOTHING_WAITS), heardSince(heard), "the lines after the word");
            expectEqual(0, companion.workload().waitingJobs(), "jobs that wait after the word");
            seen.add("one job set aside, none told of");
            return finish();
        }
    }

    private static final class FreshWhilePutAway extends FreshScene {
        private static final double HEALTH = 7.0;
        private static final int FOOD = 13;
        private boolean typed;

        @Override
        public String id() {
            return "fresh_while_put_away_brings_a_fresh_one_with_the_kept_pack";
        }

        @Override
        public String claim() {
            return "Put away hurt and hungry with a named item and no helmet, then /companion fresh: another companion"
                    + " stands beside its owner at full health and food, carrying the same slots, no kit again, no"
                    + " longer put away, one body; every item counted; the owner hears that it left and then the"
                    + " fresh line, never that it has left; the loop is told made, put away, ended, made";
        }

        @Override
        Outcome play(int tick) {
            if (!typed) {
                stageThePack();
                companion.body().setHealth(HEALTH);
                companion.hunger().set(FOOD, 0.0F);
                heard = heard();
                Map<Integer, ItemStack> before = slotsOf(companion);
                leave();
                expectPutAway();
                typeFresh();
                typed = true;
                expect(companion != old, "fresh kept the put-away companion");
                expect(!demo.isPutAway(player.id()) && !demo.isLeaving(player.id()), "still put away or leaving");
                expectEqual(before, slotsOf(companion), "the carried slots");
                return null;
            }
            if (!standsThere()) {
                return null;
            }
            expectOneBodyBeside(player.asPlayer().getLocation());
            expectEqual(2, bodies.size(), "bodies made");
            expectNoSecondKit("once it stands");
            expectFullHealthAndFood("once it stands");
            expectWearsWhatThePackShows("once it stands");
            expectEqual(List.of(LEFT_LINE, FRESH_LINE), heardSince(heard), "the lines");
            expectEqual(List.of("made", "isPutAway", "ended", "made"), loopTold, "the loop's side was told");
            seen.add("put away at " + HEALTH + " health and food " + FOOD + ", fresh at tick " + tick);
            return finish();
        }
    }

    private static final class FreshWhileLeaving extends FreshScene {
        private static final int GOES_AT = START_AT + 6;
        private boolean typed;

        @Override
        public String id() {
            return "fresh_while_leaving_is_refused_and_nothing_moves";
        }

        @Override
        public String claim() {
            return "While its body cannot be taken out and it is leaving, /companion fresh from an operator answers the"
                    + " one line of one who is leaving, makes nothing and moves no item: the same companion, one body;"
                    + " once the body goes it is put away with every item counted";
        }

        @Override
        Outcome play(int tick) {
            if (!typed) {
                typed = true;
                stageThePack();
                heard = heard();
                takingOut = TakingOut.STAYS;
                leave();
                expect(demo.isLeaving(player.id()), "not leaving");
                typeFresh();
                expect(companion == old, "fresh replaced a companion that is leaving");
                expectEqual(List.of(STILL_LEAVING_LINE, STILL_LEAVING_LINE), heardSince(heard), "the lines");
                expectEqual(1, bodies.size(), "bodies made");
                expectNoItemLostOrDoubled("after fresh while leaving");
                return null;
            }
            if (tick < GOES_AT) {
                expect(demo.isLeaving(player.id()) && companion == demo.of(player.id()), "not leaving at " + tick);
                return null;
            }
            if (takingOut != TakingOut.GOES) {
                takingOut = TakingOut.GOES;
                return null;
            }
            expectPutAway();
            expectEqual(1, bodies.size(), "bodies made in all");
            seen.add("refused while leaving, then put away");
            return finish();
        }
    }

    /** Fresh in the middle of a stew with a full pack: what is left of the meal goes along, one stew in all. */
    private static final class FreshInAMealWithAFullPack extends MealWithAFullPack {
        private final WhoTakesIt who;
        /** True: the new pack takes the first slot and throws, and cannot be read back, so the fresh is stopped. */
        private final boolean stageFails;
        private RefusesStews refusal;
        private int freshAt = -1;
        private int heard;
        private DemoCompanion old;

        FreshInAMealWithAFullPack(WhoTakesIt who, boolean stageFails) {
            this.who = who;
            this.stageFails = stageFails;
        }

        @Override
        public String id() {
            if (stageFails) {
                return who == WhoTakesIt.OWNER ? "fresh_in_a_meal_when_the_stage_fails_the_owner_has_the_stew_once"
                        : "fresh_in_a_meal_when_the_stage_fails_the_companion_keeps_the_stew";
            }
            return who == WhoTakesIt.OWNER ? "fresh_in_a_meal_with_a_full_pack_gives_the_owner_the_stew"
                    : "fresh_in_a_meal_nobody_takes_the_stew_keeps_it_with_the_companion";
        }

        @Override
        public String claim() {
            if (stageFails) {
                return "/companion fresh in the middle of a stew, the pack full of cobblestone, the new pack taking a"
                        + " slot and throwing with a read-back that throws: the fresh is stopped, the old companion"
                        + " stays with every cobblestone, " + (who == WhoTakesIt.OWNER
                        ? "the stew is in the owner's inventory once" : "the stew is kept beside its pack once, as the"
                        + " owner's inventory is full and another plugin refuses the drop") + "; one body; every item"
                        + " counted; the owner hears the meal's line and that it did not work";
            }
            return "/companion fresh in the middle of a stew, the pack full of cobblestone: every cobblestone stays, one"
                    + " stew and no bowl in all, " + (who == WhoTakesIt.OWNER ? "in the owner's inventory"
                    : "kept beside the pack by the new companion, as the owner's inventory is full and another plugin"
                    + " refuses the drop") + "; one body; every item counted; the owner told once where the stew is";
        }

        @Override
        void setUp() {
            if (who == WhoTakesIt.NOBODY) {
                refusal = new RefusesStews(arena.at(0, 0, 0.0F));
                Checks.listen(refusal);
                ending.onEnd(() -> HandlerList.unregisterAll(refusal));
            }
        }

        @Override
        Outcome play(int tick) {
            if (freshAt < 0) {
                if (isEatingWithAFullPack()) {
                    freshAt = tick;
                    heard = heard();
                    player.moveTo(arena.at(8, 0, Arena.FACING_PLUS_X));
                    if (who == WhoTakesIt.NOBODY) {
                        player.fillUp();
                    }
                    countAnew();
                    player.asPlayer().setOp(true);
                    if (stageFails) {
                        packWrite = (pack, slot, item) -> {
                            PackHandOver.PLAIN.put(pack, slot, item);
                            if (slot == 0) {
                                throw new IllegalStateException(id());
                            }
                        };
                        packLook = (pack, slot) -> {
                            if (slot == 0) {
                                throw new IllegalStateException(id() + " look");
                            }
                            return PackHandOver.PLAIN_LOOK.at(pack, slot);
                        };
                    }
                    old = companion;
                    type("fresh");
                    companion = demo.of(player.id());
                    expect(stageFails ? companion == old : companion != old,
                            stageFails ? "fresh replaced a companion whose pack could not be staged"
                                    : "fresh kept the old companion");
                    expectTheRecordIsThePack("as fresh was typed");
                }
                return null;
            }
            if (!standsThere()) {
                return null;
            }
            if (stageFails) {
                expectEqual(1, bodies.size(), "bodies made");
            } else {
                expectOneBodyBeside(player.asPlayer().getLocation());
            }
            expectEqual(CompanionPack.STORAGE_SLOTS * 64, inPack(Material.COBBLESTONE), "cobblestone in the pack");
            expectEqual(who == WhoTakesIt.OWNER ? 1 : 0, carriedByTheOwner(Material.MUSHROOM_STEW),
                    "stews with the owner");
            expectEqual(who == WhoTakesIt.NOBODY ? 1 : 0, count(companion.keptForThePack(), Material.MUSHROOM_STEW),
                    "stews kept by the new companion");
            expectEqual(0, inPack(Material.MUSHROOM_STEW) + onTheGround(Material.MUSHROOM_STEW), "stews elsewhere");
            expectEqual(0, carriedByTheOwner(Material.BOWL) + inPack(Material.BOWL) + onTheGround(Material.BOWL),
                    "bowls");
            expectEqual(List.of(who.line, stageFails ? FRESH_STOPPED : FRESH_LINE), heardSince(heard), "the lines");
            if (who == WhoTakesIt.NOBODY) {
                expectEqual(1, refusal.refused, "drops refused");
            }
            expectNoItemLostOrDoubled("once the fresh one stands");
            seen.add("fresh at tick " + freshAt + " in a meal, the fresh one standing at tick " + tick);
            return finish();
        }
    }

    /**
     * The new pack cannot surely be given a slot: the staging says no, the old companion stays with its pack, nothing
     * is dropped and the owner is told. Each fault at each kind of slot, then a fresh with no fault that works. The two
     * faults of the review together are among them: a write that lands and throws, with a look that throws.
     */
    private static final class FreshThatCannotBeStaged extends FreshScene {
        private static final int HELD_SLOT = 40;

        private enum Fault {
            /** The write throws and nothing landed. */
            REFUSED,
            /** The write lands and throws, and the look throws too: held in the stage and unseen. */
            LANDED_AND_UNREADABLE,
            /** The write returns and nothing landed. */
            NEVER_LANDS
        }

        private boolean typed;

        @Override
        public String id() {
            return "fresh_that_cannot_be_staged_stops_and_loses_nothing";
        }

        @Override
        public String claim() {
            return "/companion fresh while the new pack refuses a slot, takes it and throws with a look that throws, or"
                    + " takes nothing and says nothing, each at a carried, a worn and a held slot: the old companion"
                    + " stays with every slot as it was, nothing lies on the ground, no body is made, the AI loop is"
                    + " told nothing, the owner hears that it did not work and every item is counted once; then a"
                    + " fresh with no fault gives the new companion every slot";
        }

        @Override
        Outcome play(int tick) {
            if (!typed) {
                typed = true;
                stageThePack();
                countAnew();
                Map<Integer, ItemStack> before = slotsOf(companion);
                expect(before.containsKey(NAMED_SLOT) && before.containsKey(CHESTPLATE_SLOT)
                        && before.containsKey(HELD_SLOT), "cannot stage: " + before.keySet());
                for (Fault fault : Fault.values()) {
                    for (int slot : List.of(NAMED_SLOT, CHESTPLATE_SLOT, HELD_SLOT)) {
                        failAt(fault, slot);
                        String when = fault + " at " + slot;
                        heard = heard();
                        typeFresh();
                        expect(companion == old, "fresh replaced the companion: " + when);
                        expectEqual(List.of(FRESH_STOPPED), heardSince(heard), "the lines: " + when);
                        expectEqual(before, slotsOf(companion), "the carried slots: " + when);
                        expectEqual(0, newItems().size(), "stacks on the ground: " + when);
                        expectEqual(1, bodies.size(), "bodies made: " + when);
                        expectEqual(List.of("made"), loopTold, "the loop's side was told: " + when);
                        expectNoItemLostOrDoubled("after " + when);
                    }
                }
                packWrite = PackHandOver.PLAIN;
                packLook = PackHandOver.PLAIN_LOOK;
                heard = heard();
                typeFresh();
                expect(companion != old, "the fresh with no fault did not replace the companion");
                expectEqual(before, slotsOf(companion), "the carried slots after the fresh with no fault");
                return null;
            }
            if (!standsThere()) {
                return null;
            }
            expectOneBodyBeside(player.asPlayer().getLocation());
            expectEqual(List.of(FRESH_LINE), heardSince(heard), "the lines");
            expectNoItemLostOrDoubled("once the fresh one stands");
            seen.add("nine faults stopped it with nothing moved, then it worked");
            return finish();
        }

        private void failAt(Fault fault, int bad) {
            packWrite = (pack, slot, item) -> {
                if (slot != bad) {
                    PackHandOver.PLAIN.put(pack, slot, item);
                    return;
                }
                switch (fault) {
                    case NEVER_LANDS -> { }
                    case REFUSED -> throw new IllegalStateException(id() + " " + fault);
                    case LANDED_AND_UNREADABLE -> {
                        PackHandOver.PLAIN.put(pack, slot, item);
                        throw new IllegalStateException(id() + " " + fault);
                    }
                }
            };
            packLook = (pack, slot) -> {
                if (fault == Fault.LANDED_AND_UNREADABLE && slot == bad) {
                    throw new IllegalStateException(id() + " look");
                }
                return PackHandOver.PLAIN_LOOK.at(pack, slot);
            };
        }
    }

    private static final class FreshWhoseOldBodyWillNotGo extends FreshScene {
        private boolean typed;

        @Override
        public String id() {
            return "fresh_whose_old_body_will_not_go_moves_nothing";
        }

        @Override
        public String claim() {
            return "/companion fresh while the old body cannot be taken out: the throw reaches the caller as it always"
                    + " did, nothing is handed over, the old companion has every item and its one body, no second body"
                    + " is made; every item counted; the AI loop is not told that the old one ended";
        }

        @Override
        Outcome play(int tick) {
            if (!typed) {
                typed = true;
                stageThePack();
                countAnew();
                Map<Integer, ItemStack> before = slotsOf(companion);
                heard = heard();
                takingOut = TakingOut.STAYS;
                boolean threw = false;
                try {
                    typeFresh();
                } catch (IllegalStateException thrown) {
                    threw = true;
                    companion = demo.of(player.id());
                }
                expect(threw, "the throw did not reach the caller");
                expect(companion == old, "the old companion is not the owner's any more");
                expectEqual(before, slotsOf(companion), "the carried slots");
                expectEqual(1, bodies.size(), "bodies made");
                expectEqual(1L, livingBodies(), "bodies alive");
                expectNoItemLostOrDoubled("after the fresh that threw");
                expectEqual(List.of(), heardSince(heard), "the lines");
                // The end is told after the removal worked (CompanionSessionPortsTest, the removal that throws).
                expectEqual(List.of("made"), loopTold, "the loop's side was told");
                takingOut = TakingOut.GOES;
                seen.add("old body would not go: nothing moved, the loop told of nothing");
                return null;
            }
            return finish();
        }
    }

    /**
     * {@code /companion fresh} with its pack window and its request screen open: both are closed before anything
     * moves, as at a replacement ({@link DemoMode}: {@code old.closeScreens}). That a real client's screen goes, and
     * that the game gives back what lay in the price slots, only a real player can show (manual case PCK-14).
     */
    private static final class FreshClosesItsScreens extends FreshScene {
        private static final int RESULT_SLOT = 2;
        private Inventory priceSlots;
        private boolean typed;

        @Override
        public String id() {
            return "fresh_closes_its_screens_and_nothing_goes_into_the_old_pack";
        }

        @Override
        public String claim() {
            return "/companion fresh with its pack window (open for a viewer) and its request screen (open for the"
                    + " owner) and the owner's coal and stick in the price slots: both are closed, once each, and no"
                    + " request screen is held for the owner; a click on the old pack and a hand-over on the old"
                    + " request screen move nothing, the coal and stick are with the owner once and in no pack, it takes"
                    + " on no job, and the new companion has the pack as it was; every item counted";
        }

        @Override
        void setUp() {
            super.setUp();
            PackStore.of(companion.pack()).add(Material.OAK_LOG, 2);
            player.carry(new ItemStack(Material.COAL, 1), new ItemStack(Material.STICK, 1));
            priceSlots = Bukkit.createInventory(null, 9);
            priceSlots.setItem(0, new ItemStack(Material.COAL, 1));
            priceSlots.setItem(1, new ItemStack(Material.STICK, 1));
        }

        @Override
        Outcome play(int tick) {
            if (!typed) {
                typed = true;
                type("trade");
                expectEqual(1, player.tradeScreensOpened(), "cannot stage: request screens opened");
                // A player has one view at a time: the pack is open for a viewer of its own.
                StandInPlayer viewer = new StandInPlayer(arena.at(-6, 6, Arena.FACING_PLUS_X), "pack-viewer");
                List<HumanEntity> viewers = pack().getViewers();
                viewers.add(viewer.asPlayer());
                ending.onEnd(() -> viewers.remove(viewer.asPlayer()));
                expect(pack().getViewers().contains(viewer.asPlayer()), "cannot stage: not a viewer of the pack");
                countAnew();
                heard = heard();
                typeFresh();
                expect(companion != old, "fresh kept the old companion");
                expectEqual(1, player.screensClosed(), "request screens closed for its owner");
                expectEqual(1, viewer.screensClosed(), "pack windows closed for the viewer");
                expect(demo.requests().merchantOf(player.asPlayer()) == null,
                        "a request screen is still held for the owner");
                InventoryClickEvent onThePack = new InventoryClickEvent(packScreen(player, old.pack().getInventory()),
                        InventoryType.SlotType.CONTAINER, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL);
                screens.onPackClick(onThePack);
                expect(onThePack.isCancelled(), "a click on the old pack was taken");
                InventoryClickEvent handOver = new InventoryClickEvent(AiOrderChecks.screenWith(player, priceSlots,
                        new MerchantRecipe(new ItemStack(Material.TORCH, 4), 1)), InventoryType.SlotType.RESULT,
                        RESULT_SLOT, ClickType.LEFT, InventoryAction.PICKUP_ALL);
                demo.requests().onResultClicked(handOver);
                expectEqual("1 coal, 1 stick", CompanionPack.stockOf(priceSlots.getContents()).toString(),
                        "price slots after the hand-over click");
                expect(!old.pack().getInventory().contains(Material.COAL)
                        && !old.pack().getInventory().contains(Material.STICK), "coal or stick in the old pack");
                List<ItemStack> owns = Arrays.asList(player.asPlayer().getInventory().getStorageContents());
                expectEqual(1, count(owns, Material.COAL), "coal with the owner");
                expectEqual(1, count(owns, Material.STICK), "sticks with the owner");
                expectEqual(0, inPack(Material.COAL) + inPack(Material.STICK), "coal and sticks in the new pack");
                expect(!companion.workload().hasErrand() && companion.workload().waitingJobs() == 0,
                        "a job after fresh");
                return null;
            }
            if (!standsThere()) {
                return null;
            }
            expectOneBodyBeside(player.asPlayer().getLocation());
            expectEqual(2, inPack(Material.OAK_LOG), "oak logs in the new pack");
            expectEqual(List.of(FRESH_LINE), heardSince(heard), "the lines");
            expectNoItemLostOrDoubled("once the fresh one stands");
            seen.add("both screens closed, nothing into the old pack");
            return finish();
        }
    }

    /**
     * {@code /companion fresh} while it is dead and its return counts down: the fresh one stands at once, with the
     * pack, and when the old countdown would have ended nobody comes and nothing more is said.
     */
    private static final class FreshWhileDead extends FreshScene {
        private static final int FRESH_AT = START_AT + 20;
        /** The old companion's own ticks from the kill to its return: 101 ({@link WhileDead}). */
        private static final int OLD_RETURN_AT = START_AT + 101;
        private static final int LOOKS_AT = OLD_RETURN_AT + 30;
        private Map<Integer, ItemStack> before;
        private boolean typed;

        @Override
        public String id() {
            return "fresh_while_dead_brings_a_fresh_one_at_once_and_the_old_return_brings_nobody";
        }

        @Override
        public String claim() {
            return "/companion fresh from an operator while the companion is dead with its return counting down:"
                    + " another companion stands beside its owner, alive, at full health and food, with the same slots"
                    + " and no kit again; 30 ticks after the old countdown would have ended there are two bodies made"
                    + " in all, one alive, and the owner has heard only the fresh line since; every item counted";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                stageThePack();
                before = slotsOf(companion);
                companion.body().setHealth(0.0);
                return null;
            }
            if (tick < FRESH_AT) {
                return null;
            }
            if (!typed) {
                typed = true;
                expect(companion.presence() == Presence.DEAD, "cannot stage: not dead");
                countAnew();
                heard = heard();
                typeFresh();
                expect(companion != old, "fresh kept the dead companion");
                return null;
            }
            if (tick < LOOKS_AT) {
                return null;
            }
            if (!standsThere()) {
                expect(false, "no body stands beside the owner");
                return finish();
            }
            expect(companion.presence() == Presence.HERE, "the fresh one is not here");
            expectEqual(before, slotsOf(companion), "the carried slots");
            expectNoSecondKit("after the old countdown would have ended");
            expectFullHealthAndFood("after the old countdown would have ended");
            expectWearsWhatThePackShows("after the old countdown would have ended");
            expectOneBodyBeside(player.asPlayer().getLocation());
            expectEqual(2, bodies.size(), "bodies made in all");
            expectEqual(List.of(FRESH_LINE), heardSince(heard), "the lines since fresh");
            expectNoItemLostOrDoubled("after the old countdown would have ended");
            seen.add("fresh at tick " + FRESH_AT + " while dead, looked at tick " + tick);
            return finish();
        }
    }

    /**
     * The whole sequence of issue 447's review: dead, the return's first body cannot be bound and does not go out (a
     * body left over), put away, a contact queued, {@code /companion fresh} before it is answered, then the late
     * contact and the return's old retry: one body, the pack once, nobody of the old companion comes back.
     */
    private static final class FreshAfterAReturnThatThrewWhilePutAway extends FreshScene {
        private static final int AFTER_FRESH = 140;
        /** The return counts 101 own ticks from the kill ({@link WhileDead}); then the second body is made. */
        private static final int STAGING_TICKS = 150;
        private Map<Integer, ItemStack> before;
        private int leftAt = -1;
        private int freshAt = -1;

        @Override
        public String id() {
            return "fresh_after_a_return_that_threw_while_put_away_brings_one_body_and_the_pack_once";
        }

        @Override
        public String claim() {
            return "Dead, its return's first body cannot be bound and does not go out, it is put away, and"
                    + " /companion fresh comes before the AI app's contact is answered: the contact that comes late"
                    + " brings nobody, the old return makes no more bodies, one body stands, alive, and the carried"
                    + " slots are the pack as it was, once; every item counted";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                stageThePack();
                before = slotsOf(companion);
                bodiesThatThrowAsTheyAreMade = Set.of(2);
                // Only the return's new body stays; the dead one goes out as in play, or the return makes none.
                bodyThatStays = 2;
                companion.body().setHealth(0.0);
                return null;
            }
            if (leftAt < 0) {
                if (bodies.size() < 2) {
                    if (tick > START_AT + STAGING_TICKS) {
                        expect(false, "cannot stage: the return made no second body within " + STAGING_TICKS
                                + " ticks; bodies made " + bodies.size());
                        return finish();
                    }
                    return null;
                }
                expect(bodies.get(1).isValid(), "cannot stage: the body that could not be bound went out");
                bodyThatStays = 0;
                takingOut = PutAwayChecks.TakingOut.GOES;
                leftAt = tick;
                leave();
                expect(demo.isPutAway(player.id()), "not put away");
                return null;
            }
            if (freshAt < 0) {
                freshAt = tick;
                countAnew();
                heard = heard();
                typeFresh();
                expect(companion != old, "fresh kept the old companion");
                expect(!demo.bringBack(player.id()), "the late contact brought somebody back");
                return null;
            }
            if (tick < freshAt + AFTER_FRESH) {
                return null;
            }
            expect(standsThere() && companion.presence() == Presence.HERE, "no body stands beside the owner");
            expectEqual(3, bodies.size(), "bodies made in all: the first, the one not bound, the fresh one's");
            expectEqual(1L, livingBodies(), "bodies of theirs alive");
            expect(demo.of(player.id()) == companion && companion != old, "the owner's companion is not the fresh one");
            expectEqual(before, slotsOf(companion), "the carried slots");
            expectNoSecondKit("after the old return would have tried again");
            expectEqual(List.of(FRESH_LINE), heardSince(heard), "the lines since fresh");
            expectNoItemLostOrDoubled("after the old return would have tried again");
            seen.add("fresh at tick " + freshAt + " after a put away with a body left over: one body, the pack once");
            return finish();
        }
    }

    private static final class FreshWithNoCompanion extends Scene {
        private boolean typed;

        @Override
        public String id() {
            return "fresh_with_no_companion_answers_the_help_and_gives_no_kit";
        }

        @Override
        public String claim() {
            return "An operator whose companion is gone (its owner left and joined again is not staged: the session has"
                    + " none) types /companion fresh: the help text answers, as for every word with no companion, and"
                    + " no companion or body is made, so no kit is given";
        }

        @Override
        Outcome play(int tick) {
            if (!typed) {
                typed = true;
                quit();
                expect(demo.of(player.id()) == null, "cannot stage: the owner still has a companion");
                player.asPlayer().setOp(true);
                int heard = heard();
                type("fresh");
                expectEqual(List.of(CompanionCommand.HELP), heardSince(heard), "the lines");
                expect(demo.of(player.id()) == null, "fresh made a companion from nothing");
                expectEqual(1, bodies.size(), "bodies made");
                expectEqual(0L, livingBodies(), "bodies alive");
                seen.add("help answered, no companion made");
            }
            return finish();
        }
    }

    // ---- the loop's own count ----

    /** At the count's end it is put away: the ruling of #424, "leaves", with the owner's "Kept for its return". */
    private static final class KeepsThePackAndTakesTheBodyOut extends AiLeaveChecks.LeaveCheck {
        @Override
        public String id() {
            return "put_away_keeps_the_pack_and_takes_the_body_out";
        }

        @Override
        public String claim() {
            return "200 seconds after an AI app's last contact its companion's body is gone and no item lies on the"
                    + " ground; the owner still has the same companion, a named item in its slot; the owner hears once"
                    + " \"" + LEFT_LINE + "\"";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            int heard = heardCount(owner);
            DemoCompanion companion = onMain(() -> owner.companion());
            Mannequin body = onMain(companion::body);
            ItemStack kept = named();
            onMain(() -> companion.pack().getInventory().setItem(NAMED_SLOT, kept));
            Map<String, Integer> items = onMain(() -> itemsOf(companion, body));
            call("wait_for_event", Map.of());
            clock.advance(120);
            within(() -> goneLineHeard(heard), "no gone line within 15 seconds of 120");
            clock.advance(80);
            within(this::companionAbsent, "the companion was not put away within 15 seconds of 200");
            quietly();
            onMain(() -> {
                expect(owner.companion() == companion, "the owner has no companion, or another one");
                expect(companion.body() == null && body.isDead(), "its body is still there");
                expectEqual(items, itemsOf(companion, body), "every item there is");
                expectEqual(kept, companion.pack().getInventory().getItem(NAMED_SLOT), "the named item's slot");
            });
            expectEqual(List.of(GONE_LINE, LEFT_LINE), lines(heard), "the lines");
            seen.add("put away with 3 named diamonds in slot " + NAMED_SLOT + "; no body, no item dropped; told "
                    + lines(heard));
        }

        private Map<String, Integer> itemsOf(DemoCompanion companion, Mannequin stoodThere) {
            Player player = owner.player.asPlayer();
            return new ItemCount().with(companion).with(player)
                    .lyingRound(List.of(stoodThere.getLocation(), player.getLocation()), Set.of()).amounts();
        }
    }

    /** What the AI was told before the leave is out of date after the return, whatever it answers. */
    private static final class OldOrderAfterCome extends AiLeaveChecks.LeaveCheck {
        @Override
        public String id() {
            return "put_away_old_order_is_refused_after_come";
        }

        @Override
        public String claim() {
            return "An event the AI was given and had not answered when its companion was put away: answered after the"
                    + " owner's /companion come, the order is refused_stale and nothing is done; that one come has"
                    + " raised the version by 1 and has one order_typed line, done, with that version";
        }

        @Override
        void everyTick(int tick) {
            own.demo.tick();
        }

        @Override
        void play() throws Exception {
            holdTyped();
            Map<String, Object> event = askedWhileWaiting(owner, "fetch", "wood");
            int heard = heardCount(owner);
            clock.advance(120);
            within(() -> goneLineHeard(heard), "no gone line within 15 seconds of 120");
            clock.advance(80);
            within(this::companionAbsent, "the companion was not put away within 15 seconds of 200");
            onMain(() -> owner.type("come"));
            within(() -> heardBack(heard), "the companion was not back within 15 seconds of the come");
            Map<String, Object> late = order((String) event.get("event_id"), "gather", "kind", "wood");
            expectEqual("refused_stale", late.get("outcome"), "the late order's outcome");
            long raised = (Long) event.get("version") + 1L;
            expectEqual(raised, late.get("version"), "the version after one come, the event's being "
                    + event.get("version"));
            expectEqual(List.of(Map.of("outcome", "done", "version", raised)), comesLogged(),
                    "the order_typed lines of come in the decision log");
            expect(!onMain(() -> owner.companion().workload().hasErrand()), "the late order was carried out");
            expectEqual(Stance.Order.HOLD, onMain(() -> owner.companion().order()), "the companion's order");
            seen.add("event at version " + event.get("version") + "; after the return the order was "
                    + late.get("outcome") + " at version " + late.get("version"));
        }

        private List<Map<String, Object>> comesLogged() {
            return DecisionLogChecks.linesIn(own.loop().logFile().folder()).stream()
                    .filter(line -> "order_typed".equals(line.get("line")) && "come".equals(line.get("word")))
                    .map(line -> Map.of("outcome", line.get("outcome"), "version", line.get("version"))).toList();
        }

        private boolean heardBack(int from) {
            try {
                return lines(from).contains(BACK_LINE);
            } catch (Exception unreadable) {
                return false;
            }
        }
    }

    // ---- the return ----

    private static final class ComesBackAsItWent extends Scene {
        private static final double HEALTH = 7.0;
        private static final int FOOD = 13;
        private static final int CALLED_AT = 20;
        private ItemStack kept;
        private HeldArea area;
        private int heard;

        @Override
        public String id() {
            return "put_away_companion_comes_back_as_it_went";
        }

        @Override
        public String claim() {
            return "Put away hurt and hungry, its owner 80 blocks on when they type /companion come: the same companion"
                    + " stands within 16 blocks of them at the same health and food, the named item in its slot, one of"
                    + " each kit piece; its owner hears that it left and that it is back, nothing of too far away";
        }

        @Override
        void setUp() {
            area = HeldArea.besideArena(arena);
            ending.onEnd(area::putBack);
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                kept = named();
                pack().setItem(NAMED_SLOT, kept);
                companion.body().setHealth(HEALTH);
                companion.hunger().set(FOOD, 0.0F);
                heard = heard();
                leave();
                expectPutAway();
                player.moveTo(area.place());
                return null;
            }
            if (tick == CALLED_AT - 1) {
                expectEqual(1, bodies.size(), "bodies made before the come");
                type("follow");
            }
            if (tick == CALLED_AT) {
                type("come");
                type("come");
            }
            if (tick <= CALLED_AT || !standsThere()) {
                return null;
            }
            expect(tick <= CALLED_AT + BACK_WITHIN, "back only at tick " + tick);
            expect(demo.of(player.id()) == companion, "another companion came");
            expectOneBodyBeside(area.place());
            expectEqual(HEALTH, companion.body().getHealth(), "its health");
            expectEqual(FOOD, companion.hunger().foodLevel(), "its food");
            expectEqual(kept, pack().getItem(NAMED_SLOT), "the named item's slot");
            for (Material piece : List.of(Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS,
                    Material.IRON_BOOTS, Material.IRON_SWORD, Material.SHIELD)) {
                expectEqual(1, inPack(piece), piece + " in the pack");
            }
            expect(log.stream().noneMatch(line -> line.contains(UNLOADED)), "the log says it unloaded");
            // The second come reaches a companion that is back in the session and has no body yet: its own answer.
            List<String> told = heardSince(heard);
            expect(told.size() >= 3 && told.subList(0, 2).equals(List.of(LEFT_LINE, HAS_LEFT_LINE))
                    && told.getLast().equals(BACK_LINE) && told.stream().filter(BACK_LINE::equals).count() == 1
                    && told.stream().noneMatch(line -> line.contains("too far away")), "the owner heard " + told);
            expectEqual(List.of("made", "isPutAway", "cameBack"), loopTold, "the loop's side was told");
            seen.add(Checks.fmt("called at tick %d, there at tick %d, health %.1f, food %d", CALLED_AT, tick,
                    companion.body().getHealth(), companion.hunger().foodLevel()));
            return finish();
        }
    }

    private static final class NoGroundIsTriedAgain extends Scene {
        private static final int GROUND_AT = 45;
        private final List<Block> built = new ArrayList<>();
        private int heard;

        @Override
        public String id() {
            return "put_away_with_no_ground_is_tried_again";
        }

        @Override
        public String claim() {
            return "Called back by an owner over a pit of lava: no body, the same companion, the owner told once that"
                    + " it waits for ground and not that it is back; with the pit turned to stone, one body within two"
                    + " seconds and then \"" + BACK_LINE + "\"";
        }

        @Override
        void setUp() {
            built.addAll(ArrivalChecks.WaitsForGround.lavaPit(arena));
            ending.onEnd(() -> built.forEach(block -> block.setType(Material.AIR)));
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                heard = heard();
                leave();
                expectPutAway();
                player.moveTo(ArrivalChecks.WaitsForGround.overThePit(arena));
                type("come");
            }
            if (tick < GROUND_AT) {
                expect(companion.body() == null, "a body at tick " + tick + " with no ground");
                return null;
            }
            if (tick == GROUND_AT) {
                expect(demo.of(player.id()) == companion, "another companion");
                expectEqual(List.of(LEFT_LINE, NO_GROUND_LINE), heardSince(heard), "the lines with no ground");
                built.stream().filter(block -> block.getType() == Material.LAVA)
                        .forEach(block -> block.setType(Material.STONE));
            }
            if (!standsThere()) {
                return null;
            }
            expect(tick <= GROUND_AT + BACK_WITHIN, "back only at tick " + tick);
            expectOneBodyBeside(player.asPlayer().getLocation());
            expectEqual(2, bodies.size(), "bodies made");
            expectEqual(List.of(LEFT_LINE, NO_GROUND_LINE, BACK_LINE), heardSince(heard), "the lines");
            seen.add("ground at tick " + GROUND_AT + ", there at tick " + tick);
            return finish();
        }
    }

    // ---- a body that does not go as asked ----

    private static final class BodyThatWillNotGo extends Scene {
        private static final double HEALTH_AT_FIRST = 12.0;
        private static final double HEALTH_AS_IT_WENT = 6.0;
        private static final int GOES_AT = 15;
        private int heard;
        private int calledAt = -1;

        @Override
        public String id() {
            return "put_away_body_that_will_not_go_stays_one_body";
        }

        @Override
        public String claim() {
            return "Its body cannot be taken out: it is leaving, its owner told so once, /companion come three times"
                    + " answers the same line and makes nothing, one body; once the body goes, the owner's line comes"
                    + " once, and after come there is one body, at the health the old one had as it went";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                companion.body().setHealth(HEALTH_AT_FIRST);
                heard = heard();
                takingOut = TakingOut.STAYS;
                leave();
                expect(demo.isLeaving(player.id()) && !demo.isPutAway(player.id()), "not leaving");
                expectEqual(List.of(STILL_LEAVING_LINE), heardSince(heard), "the lines at the first try");
                for (int times = 0; times < 3; times++) {
                    type("come");
                }
                expectEqual(Collections.nCopies(4, STILL_LEAVING_LINE), heardSince(heard),
                        "the lines after three times come");
                companion.body().setHealth(HEALTH_AS_IT_WENT);
                return null;
            }
            if (tick < GOES_AT) {
                expect(bodies.size() == 1 && livingBodies() == 1 && companion.body() == bodies.getFirst(),
                        "not the one body at tick " + tick);
                expect(demo.isLeaving(player.id()), "not leaving at tick " + tick);
                return null;
            }
            if (tick == GOES_AT) {
                expect(takingsOut >= GOES_AT - START_AT, "tried only " + takingsOut + " times in ten ticks");
                expectEqual(4, heardSince(heard).size(), "lines before the body goes");
                takingOut = TakingOut.GOES;
                return null;
            }
            if (calledAt < 0) {
                expectPutAway();
                expectEqual(LEFT_LINE, player.heard().getLast(), "the last line");
                expectEqual(5, heardSince(heard).size(), "lines once put away");
                type("come");
                calledAt = tick;
                return null;
            }
            if (!standsThere()) {
                return null;
            }
            expectOneBodyBeside(player.asPlayer().getLocation());
            expectEqual(2, bodies.size(), "bodies made");
            expectEqual(HEALTH_AS_IT_WENT, companion.body().getHealth(), "its health");
            seen.add("would not go for " + (GOES_AT - START_AT) + " ticks, taken out at try " + takingsOut
                    + ", back at tick " + tick + " at health " + companion.body().getHealth());
            return finish();
        }
    }

    private static final class BodyGoneAsItsRemovalThrows extends Scene {
        private static final int VERDICT_AT = START_AT + 5;
        private int heard;

        @Override
        public String id() {
            return "put_away_body_gone_as_its_removal_throws_counts_as_out";
        }

        @Override
        public String claim() {
            return "Taking its body out throws right after the world let the body go: it is put away at that first try,"
                    + " the throw in the log once, no second try, and the body's id is held no more, also when the"
                    + " game's own removal is what threw; when that threw and the body stayed, its id stays held";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                heard = heard();
                takingOut = TakingOut.GOES_AND_THROWS;
                leave();
                expectPutAway();
                expect(!arena.held.holds(bodies.getFirst().getUniqueId()), "the body's id is still held");
                idHeldAfterAThrow(true);
                idHeldAfterAThrow(false);
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            expectEqual(1, takingsOut, "times it was taken out");
            expectEqual(List.of(LEFT_LINE), heardSince(heard), "the lines");
            expectEqual(1L, log.stream().filter(line -> line.startsWith("taking its body out threw after")).count(),
                    "log lines of the throw");
            seen.add("put away at the first try, taken out once");
            return finish();
        }

        /** On a body of the check's own, whose game's removal throws, after it went or before. */
        private void idHeldAfterAThrow(boolean goesFirst) {
            Mannequin real = arena.mannequin(4, goesFirst ? 3 : -3);
            Mannequin throwing = (Mannequin) Proxy.newProxyInstance(Mannequin.class.getClassLoader(),
                    new Class<?>[] {Mannequin.class}, (proxy, method, args) -> {
                        if (method.getName().equals("remove")) {
                            if (goesFirst) {
                                real.remove();
                            }
                            throw new IllegalStateException(id());
                        }
                        return method.invoke(real, args);
                    });
            boolean threw = false;
            try {
                new MannequinBody(throwing, arena.held).takeOutOfTheWorld();
            } catch (IllegalStateException staged) {
                threw = id().equals(staged.getMessage());
            }
            boolean held = arena.held.holds(real.getUniqueId());
            expect(threw && held != goesFirst, "a removal that threw with the body " + (goesFirst ? "gone" : "there")
                    + ": thrown on " + threw + ", id held " + held);
        }
    }

    private static final class NoticeThatThrows extends Scene {
        private static final int VERDICT_AT = START_AT + 5;
        /** The plugin's log lines that carry the throw staged here. */
        private final List<String> logged = new ArrayList<>();
        private int heard;

        @Override
        public String id() {
            return "put_away_notice_that_throws_is_not_told_again";
        }

        @Override
        public String claim() {
            return "The AI loop's side throws as it is told a companion is put away: the companion is put away all the"
                    + " same, its owner hears the line once, the throw is in the log once, nothing is told again, and"
                    + " /companion come brings it back";
        }

        @Override
        void setUp() {
            Handler capture = new Handler() {
                @Override
                public void publish(LogRecord entry) {
                    if (entry.getThrown() != null && id().equals(entry.getThrown().getMessage())) {
                        logged.add(entry.getLevel() + " " + entry.getMessage());
                    }
                }

                @Override
                public void flush() {
                }

                @Override
                public void close() {
                }
            };
            JavaPlugin.getPlugin(SpikePlugin.class).getLogger().addHandler(capture);
            ending.onEnd(() -> JavaPlugin.getPlugin(SpikePlugin.class).getLogger().removeHandler(capture));
        }

        @Override
        void onPutAwayTold() {
            throw new IllegalStateException(id());
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                heard = heard();
                leave();
                expectPutAway();
            }
            if (tick == VERDICT_AT) {
                expectEqual(List.of("made", "isPutAway"), loopTold, "the loop's side was told");
                expectEqual(List.of(LEFT_LINE), heardSince(heard), "the lines");
                expectEqual(1, logged.size(), "log lines with the throw");
                type("come");
            }
            if (tick <= VERDICT_AT || !standsThere()) {
                return null;
            }
            expectOneBodyBeside(player.asPlayer().getLocation());
            seen.add("logged " + logged + "; back at tick " + tick);
            return finish();
        }
    }

    // ---- a body whose area has unloaded ----

    /**
     * The companion on a floor the check holds loaded and then lets go, its own tick held from then on, so that it is
     * put away on the first tick its body reads as not valid and before it has seen that.
     */
    private abstract static class AreaJustUnloaded extends Scene {
        HeldArea area;
        private GoneWithItsArea watch;
        private int letGoAt = -1;
        private int heard;
        private boolean away;

        /** Called each tick until it answers true: then the area is let go. */
        abstract boolean isReady();

        /** Called in the tick it is put away, right before and right after. */
        abstract void beforeItLeaves();

        abstract void onceAway();

        /** Called each tick after that. */
        abstract Outcome afterwards(int tick);

        @Override
        public final int timeoutTicks() {
            return HeldArea.UNLOAD_WITHIN + 400;
        }

        @Override
        final void setUp() {
            area = HeldArea.besideArena(arena);
            ending.onEnd(area::putBack);
            watch = new GoneWithItsArea(area);
            Location home = player.asPlayer().getLocation();
            player.moveTo(area.place());
            type("come");
            type("hold");
            player.moveTo(home);
            expect(companion.body().getLocation().distance(area.place()) < 3.0, "cannot stage: not on the held floor");
        }

        @Override
        final Outcome play(int tick) {
            if (away) {
                return afterwards(tick);
            }
            if (letGoAt < 0) {
                if (isReady()) {
                    ticking = false;
                    letGoAt = tick;
                    watch.letGo(tick);
                }
                return null;
            }
            watch.look(tick, companion.body());
            if (!watch.seen()) {
                return null;
            }
            expect(!watch.fullWhenGone() && !companion.body().isDead(), "cannot stage: the body did not go with its"
                    + " area");
            beforeItLeaves();
            heard = heard();
            leave();
            expectPutAway();
            onceAway();
            expectEqual(List.of(LEFT_LINE), heardSince(heard), "the lines as it was put away");
            expect(log.stream().noneMatch(line -> line.contains(UNLOADED)), "the log says it unloaded");
            seen.add("let go at tick " + letGoAt + ", put away at tick " + tick);
            away = true;
            ticking = true;
            type("come");
            return null;
        }
    }

    private static final class JustUnloadedWithFoodInHand extends AreaJustUnloaded {
        private static final double HEALTH = 8.0;
        private static final int FOOD = 10;
        private static final int BREAD_GIVES = 5;
        private int bread;
        private boolean hungry;
        private boolean eaten;
        private boolean stoodAtTheHurtHealth;

        @Override
        public String id() {
            return "put_away_just_unloaded_with_food_in_hand";
        }

        @Override
        public String claim() {
            return "Hurt and eating as its area unloads, put away before its own tick has seen that: the bread is back"
                    + " in the pack or eaten and counted once, none of the unload's lines is told or logged, and after"
                    + " come it stands beside its owner at the hurt health";
        }

        @Override
        boolean isReady() {
            if (!hungry) {
                hungry = true;
                bread = inPack(Material.BREAD);
                companion.body().setHealth(HEALTH);
                companion.hunger().set(FOOD, 0.0F);
            }
            return companion.body().hasActiveItem() && inPack(Material.BREAD) == bread - 1;
        }

        @Override
        void beforeItLeaves() {
            expectEqual(bread - 1, inPack(Material.BREAD), "cannot stage: bread in the pack while eating");
        }

        @Override
        void allowFor(Map<String, Integer> counted) {
            if (eaten || companion.hunger().foodLevel() == FOOD + BREAD_GIVES) {
                counted.merge("bread", 1, Integer::sum);
            }
        }

        @Override
        void onceAway() {
            int left = inPack(Material.BREAD);
            int food = companion.hunger().foodLevel();
            boolean givenBack = left == bread && food == FOOD;
            eaten = left == bread - 1 && food == FOOD + BREAD_GIVES;
            expect(givenBack || eaten, "bread " + left + " of " + bread + " and food " + food + " after " + FOOD);
            seen.add("bread " + left + " of " + bread + ", food " + food + " after " + FOOD);
            // Not hungry from here on: another bread eaten once it is back would be counted as lost.
            companion.hunger().set(HungerRules.MAX_FOOD, 5.0F);
        }

        @Override
        Outcome afterwards(int tick) {
            if (!standsThere()) {
                return null;
            }
            if (!stoodAtTheHurtHealth) {
                stoodAtTheHurtHealth = true;
                expectOneBodyBeside(player.asPlayer().getLocation());
                expectEqual(HEALTH, companion.body().getHealth(), "its health");
                area.hold();
                return null;
            }
            // Only in a full chunk is an item on the ground found: a bread left where it stood counts from now on.
            return area.isFull() ? finish() : null;
        }
    }

    /** Codex's case on the page: confirmed by a real removal, not by a body that reads as not valid. */
    private static final class UnloadedChunkComesBack extends AreaJustUnloaded {
        private static final int WATCHED_FOR = 40;
        private int fullAt = -1;

        @Override
        public String id() {
            return "put_away_while_unloaded_leaves_no_body_in_the_chunk";
        }

        @Override
        public String claim() {
            return "Put away while its body's chunk is below full, called back, and then that chunk full again: for 40"
                    + " ticks no mannequin stands there, and there is one body in all, beside its owner";
        }

        @Override
        boolean isReady() {
            return true;
        }

        @Override
        void beforeItLeaves() {
        }

        @Override
        void onceAway() {
            expect(bodies.getFirst().isDead(), "the old body was not taken out");
        }

        @Override
        Outcome afterwards(int tick) {
            if (!standsThere()) {
                return null;
            }
            if (fullAt < 0) {
                area.hold();
                fullAt = area.isFull() ? tick : -1;
                return null;
            }
            expect(area.isFull(), "the area is not full at tick " + tick);
            int there = ScriptedCompanionCheck.mannequinsNear(area.place()).size();
            expect(there == 0, there + " mannequins on the floor at tick " + tick);
            if (tick < fullAt + WATCHED_FOR) {
                return null;
            }
            expectOneBodyBeside(player.asPlayer().getLocation());
            seen.add("the area full again at tick " + fullAt + ", nobody there for " + WATCHED_FOR + " ticks");
            return finish();
        }
    }

    // ---- a meal ----

    /** A stew in hand and every slot of the pack full, so that what is left of the meal finds no room there. */
    private abstract static class MealWithAFullPack extends Scene {
        static final int FOOD = 10;
        static final int STEW_GIVES = 6;
        private boolean staged;

        /** True once the companion is eating and its pack is full. */
        final boolean isEatingWithAFullPack() {
            if (!staged) {
                staged = true;
                for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
                    pack().setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
                }
                pack().setItem(0, new ItemStack(Material.MUSHROOM_STEW, 1));
                companion.hunger().set(FOOD, 0.0F);
                return false;
            }
            if (!companion.body().hasActiveItem()) {
                return false;
            }
            expectEqual(0, inPack(Material.MUSHROOM_STEW), "cannot stage: stews in the pack while it eats");
            pack().setItem(0, new ItemStack(Material.COBBLESTONE, 64));
            return true;
        }

        final int carriedByTheOwner(Material type) {
            return count(Arrays.asList(player.asPlayer().getInventory().getStorageContents()), type);
        }

        final int onTheGround(Material type) {
            return count(newItems().stream().map(Item::getItemStack).toList(), type);
        }
    }

    /** Who takes what is left of the meal, the pack being full. */
    private enum WhoTakesIt {
        OWNER("put_away_in_a_meal_with_a_full_pack", MEAL_TO_INVENTORY, "in its owner's inventory"),
        GROUND_AT_A_DEAD_OWNER("put_away_in_a_meal_with_a_dead_owner", MEAL_TO_GROUND,
                "at the feet of its owner, who is dead and takes nothing in"),
        GROUND_AS_THE_INVENTORY_THROWS("put_away_in_a_meal_with_an_inventory_that_throws", MEAL_TO_GROUND,
                "at the feet of its owner, whose inventory throws just after it took the stew in, and not in the"
                        + " inventory as well"),
        /** The owner's inventory is full, and another plugin refuses every item dropped. */
        NOBODY("put_away_in_a_meal_with_the_drop_refused", MEAL_KEPT,
                "kept by the companion, as its owner's inventory is full and another plugin refuses the drop; back"
                        + " again, it goes into the pack once there is room"),
        /** As above, and the log throws as it is told that the drop was refused. */
        NOBODY_AND_THE_LOG_THROWS("put_away_in_a_meal_with_the_drop_refused_and_a_log_that_throws", MEAL_KEPT,
                "kept by the companion, as its owner's inventory is full and another plugin refuses the drop, also"
                        + " when the log throws as it is told so; back again, it goes into the pack once there is"
                        + " room");

        private final String id;
        private final String line;
        private final String where;

        WhoTakesIt(String id, String line, String where) {
            this.id = id;
            this.line = line;
            this.where = where;
        }

        boolean isTheGround() {
            return this == GROUND_AT_A_DEAD_OWNER || this == GROUND_AS_THE_INVENTORY_THROWS;
        }

        boolean isNobody() {
            return this == NOBODY || this == NOBODY_AND_THE_LOG_THROWS;
        }
    }

    /** Refuses every stew dropped near the arena, as another plugin may: the drop throws nothing in the game. */
    private static final class RefusesStews implements Listener {
        private final Location near;
        private int refused;

        RefusesStews(Location near) {
            this.near = near;
        }

        @EventHandler
        public void onItemSpawn(ItemSpawnEvent event) {
            Location at = event.getLocation();
            if (event.getEntity().getItemStack().getType() == Material.MUSHROOM_STEW
                    && at.getWorld().equals(near.getWorld()) && at.distance(near) < 20.0) {
                event.setCancelled(true);
                refused++;
            }
        }
    }

    private static final class InAMealWithAFullPack extends MealWithAFullPack {
        private static final int FREED_SLOT = 5;
        private static final String REFUSED_LINE = "could not drop ";
        private final WhoTakesIt who;
        private int refusalsSaid;
        private RefusesStews refusal;
        private int leftAt = -1;
        private int calledAt = -1;
        private int heard;

        InAMealWithAFullPack(WhoTakesIt who) {
            this.who = who;
        }

        @Override
        public String id() {
            return who.id;
        }

        @Override
        public String claim() {
            return "Put away in the middle of a stew, its pack full and its body taken out only at a later try: one"
                    + " stew and no bowl, " + who.where + "; no food points, the owner told once where it is";
        }

        @Override
        void setUp() {
            if (who.isNobody()) {
                refusal = new RefusesStews(arena.at(0, 0, 0.0F));
                Checks.listen(refusal);
                ending.onEnd(() -> HandlerList.unregisterAll(refusal));
            }
        }

        @Override
        void onSaid(String line) {
            if (line.startsWith(REFUSED_LINE)) {
                refusalsSaid++;
                if (who == WhoTakesIt.NOBODY_AND_THE_LOG_THROWS) {
                    throw new IllegalStateException(id());
                }
            }
            super.onSaid(line);
        }

        private void stageTheOwner() {
            // Away from the companion, so that what lies at the owner's feet is told from what lies at its own.
            player.moveTo(arena.at(8, 0, Arena.FACING_PLUS_X));
            if (who == WhoTakesIt.GROUND_AT_A_DEAD_OWNER) {
                player.die();
            } else if (who == WhoTakesIt.GROUND_AS_THE_INVENTORY_THROWS) {
                player.throwOnceItHasTakenIn();
            } else if (who.isNobody()) {
                player.fillUp();
            }
        }

        @Override
        Outcome play(int tick) {
            if (leftAt < 0) {
                if (isEatingWithAFullPack()) {
                    leftAt = tick;
                    heard = heard();
                    takingOut = TakingOut.STAYS;
                    stageTheOwner();
                    leave();
                }
                return null;
            }
            if (calledAt >= 0) {
                return onceCalledBack(tick);
            }
            if (tick == leftAt + 2) {
                takingOut = TakingOut.GOES;
            }
            if (tick < leftAt + 5) {
                return null;
            }
            expectPutAway();
            expectEqual(who == WhoTakesIt.OWNER ? 1 : 0, carriedByTheOwner(Material.MUSHROOM_STEW),
                    "stews with the owner");
            expectEqual(who.isTheGround() ? 1 : 0, onTheGround(Material.MUSHROOM_STEW),
                    "stews on the ground");
            newItems().forEach(item -> expect(item.getLocation().distance(player.asPlayer().getLocation()) < 2.0,
                    "it lies at " + item.getLocation()));
            expectEqual(who.isNobody() ? 1 : 0, count(companion.keptForThePack(), Material.MUSHROOM_STEW),
                    "stews kept by the companion");
            expectEqual(0, inPack(Material.MUSHROOM_STEW), "stews in the pack");
            expectEqual(0, carriedByTheOwner(Material.BOWL) + inPack(Material.BOWL) + onTheGround(Material.BOWL),
                    "bowls");
            expectEqual(FOOD, companion.hunger().foodLevel(), "its food");
            expectEqual(List.of(who.line, STILL_LEAVING_LINE, LEFT_LINE), heardSince(heard), "the lines");
            seen.add("cut short at tick " + leftAt + ", taken out at try " + takingsOut);
            if (!who.isNobody()) {
                return finish();
            }
            expectEqual(1, refusal.refused, "drops refused");
            expectEqual(1, refusalsSaid, "times the log was told of the refused drop");
            expectNoItemLostOrDoubled("before it is called back");
            pack().setItem(FREED_SLOT, null);
            // Not hungry, so that the stew is not eaten on the tick it is back in the pack.
            companion.hunger().set(HungerRules.MAX_FOOD, 5.0F);
            countAnew();
            type("come");
            calledAt = tick;
            return null;
        }

        private Outcome onceCalledBack(int tick) {
            if (inPack(Material.MUSHROOM_STEW) == 0 && tick < calledAt + BACK_WITHIN) {
                return null;
            }
            expectEqual(1, inPack(Material.MUSHROOM_STEW), "stews in the pack once it is back");
            expectEqual(List.of(), companion.keptForThePack(), "what it still keeps beside the pack");
            seen.add("called back at tick " + calledAt + ", the stew in the pack at tick " + tick);
            return finish();
        }
    }

    /**
     * The one meal {@code /companion come} ends: its area has just unloaded, and its own tick has not seen that. The
     * piece finds no room in the pack. At the companion's feet the world does not take it: an item that comes into a
     * chunk below full is not valid ({@link PackHandOver#drop} asks that), so it is kept beside the pack and the
     * record from before the call still holds it once.
     */
    private static final class ComeOverItsUnloadedAreaInAMeal extends MealWithAFullPack {
        private HeldArea area;
        private GoneWithItsArea watch;
        private int letGoAt = -1;
        private int calledAt = -1;

        @Override
        public String id() {
            return "come_over_an_unloaded_area_in_a_meal_keeps_the_piece_beside_the_pack";
        }

        @Override
        public String claim() {
            return "/companion come in the middle of a stew, the pack full, as the companion's area has just unloaded"
                    + " and before its own tick: what is left of the meal is kept beside the pack, none of it lies on"
                    + " the ground or is with the owner, the record still has the stew once in that call, and the next"
                    + " tick writes what changed in the pack since";
        }

        @Override
        public int timeoutTicks() {
            return HeldArea.UNLOAD_WITHIN + 400;
        }

        @Override
        void setUp() {
            area = HeldArea.besideArena(arena);
            ending.onEnd(area::putBack);
            watch = new GoneWithItsArea(area);
            Location home = player.asPlayer().getLocation();
            player.moveTo(area.place());
            type("come");
            type("hold");
            player.moveTo(home);
            expect(companion.body().getLocation().distance(area.place()) < 3.0, "cannot stage: not on the held floor");
        }

        @Override
        Outcome play(int tick) {
            if (calledAt >= 0) {
                expectTheRecordIsThePack("after the next tick");
                expectEqual(5, StoredPack.count(player, Material.EMERALD), "emeralds in the record");
                seen.add("let go at tick " + letGoAt + ", called at tick " + calledAt);
                return finish();
            }
            if (letGoAt < 0) {
                if (isEatingWithAFullPack()) {
                    demo.recordNow(player.id());
                    expectEqual(1, StoredPack.count(player, Material.MUSHROOM_STEW),
                            "cannot stage: stews in the record");
                    ticking = false;
                    letGoAt = tick;
                    watch.letGo(tick);
                }
                return null;
            }
            watch.look(tick, companion.body());
            if (!watch.seen()) {
                return null;
            }
            expect(!watch.fullWhenGone() && !companion.body().isDead(), "cannot stage: the body did not go with its"
                    + " area");
            type("come");
            // The game may have ended the meal by the clock before the area went: then it is the bowl that is left.
            expectEqual(1, left(companion.keptForThePack()), "what is kept beside the pack");
            expectEqual(0, onTheGround(Material.MUSHROOM_STEW) + onTheGround(Material.BOWL), "on the ground");
            expectEqual(0, carriedByTheOwner(Material.MUSHROOM_STEW) + carriedByTheOwner(Material.BOWL),
                    "with the owner");
            expectEqual(1, StoredPack.count(player, Material.MUSHROOM_STEW) + StoredPack.count(player, Material.BOWL),
                    "in the record as come returns");
            // Come writes nothing, so the record above is the one of before. This is what the next tick has to write.
            pack().setItem(1, new ItemStack(Material.EMERALD, 5));
            calledAt = tick;
            ticking = true;
            return null;
        }

        private static int left(List<ItemStack> kept) {
            return count(kept, Material.MUSHROOM_STEW) + count(kept, Material.BOWL);
        }
    }

    private static final class AfterAMealWithFullPacks extends MealWithAFullPack {
        private int eatingAt = -1;

        @Override
        public String id() {
            return "put_away_as_a_meal_ends_with_full_packs";
        }

        @Override
        public String claim() {
            return "Put away when the game has finished its stew and its own tick has not seen that, its pack and its"
                    + " owner's inventory full: the food is counted once, one bowl lies at the owner's feet and none"
                    + " where the companion stood, and the owner is told";
        }

        @Override
        Outcome play(int tick) {
            if (eatingAt < 0) {
                if (isEatingWithAFullPack()) {
                    eatingAt = tick;
                    ticking = false;
                }
                return null;
            }
            if (companion.body().hasActiveItem()) {
                return null;
            }
            player.moveTo(arena.at(8, 0, Arena.FACING_PLUS_X));
            player.fillUp();
            int heard = heard();
            leave();
            expectPutAway();
            expectEqual(FOOD + STEW_GIVES, companion.hunger().foodLevel(), "its food");
            expectEqual(1, onTheGround(Material.BOWL), "bowls on the ground");
            expectEqual(0, carriedByTheOwner(Material.BOWL) + inPack(Material.BOWL), "bowls carried");
            expectEqual(0, onTheGround(Material.MUSHROOM_STEW) + inPack(Material.MUSHROOM_STEW), "stews");
            newItems().forEach(item -> expect(item.getLocation().distance(player.asPlayer().getLocation()) < 2.0,
                    "it lies at " + item.getLocation()));
            expectEqual(List.of(MEAL_TO_GROUND, LEFT_LINE), heardSince(heard), "the lines");
            seen.add("eating at tick " + eatingAt + ", eaten and put away at tick " + tick);
            return finish();
        }
    }

    /** As a player leaves it who closes the pack with the wrong thing in the helmet slot, before that is tidied. */
    private static final class MisplacedPieceWithAFullPack extends Scene {
        private static final int DIRT = 3;
        private int heard;
        private boolean left;

        @Override
        public String id() {
            return "put_away_misplaced_piece_with_a_full_pack_stays_in_the_pack";
        }

        @Override
        public String claim() {
            return "Three dirt in its helmet slot as it leaves, not tidied yet, and no room in the pack: they lie in"
                    + " that slot once it is put away and once it is back, none with its owner and none on the ground";
        }

        @Override
        Outcome play(int tick) {
            if (!left) {
                left = true;
                for (int slot = 0; slot < CompanionPack.STORAGE_SLOTS; slot++) {
                    pack().setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
                }
                pack().setItem(HELMET_SLOT, new ItemStack(Material.DIRT, DIRT));
                heard = heard();
                leave();
                expectPutAway();
                expectDirtInTheSlot("once put away");
                expectEqual(List.of(LEFT_LINE), heardSince(heard), "the lines");
                type("come");
            }
            if (!standsThere()) {
                return null;
            }
            expectDirtInTheSlot("once it is back");
            seen.add("back at tick " + tick);
            return finish();
        }

        private void expectDirtInTheSlot(String when) {
            expectEqual(new ItemStack(Material.DIRT, DIRT), pack().getItem(HELMET_SLOT), "the helmet slot " + when);
        }
    }

    // ---- work ----

    /**
     * A typed job that is going on as the companion leaves: dropped, and not taken up again in the {@link #WATCHED_FOR}
     * ticks after it is back.
     */
    private abstract static class MidJob extends Scene {
        private static final int WATCHED_FOR = 60;
        private int backAt = -1;
        private boolean away;
        private int saidAsItLeft;

        /** The words typed. */
        abstract String[] job();

        /** True on the tick it is to leave: the job goes on and is not done. */
        abstract boolean isMidJob();

        /** What must hold once it is put away and, again, at the end. */
        abstract void expectNotGoneOn(String when);

        /** The start of the log line that says a step of the job was done. */
        abstract String stepDone();

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                type(job());
                expect(companion.workload().hasErrand(), "cannot stage: the job was not taken on");
                return null;
            }
            if (!away) {
                if (isMidJob()) {
                    away = true;
                    expect(companion.workload().hasErrand(), "cannot stage: no job in hand as it leaves");
                    leave();
                    expectPutAway();
                    expectNoJob("once put away");
                    saidAsItLeft = log.size();
                    type("come");
                    seen.add("left at tick " + tick);
                }
                return null;
            }
            if (!standsThere()) {
                return null;
            }
            backAt = backAt < 0 ? tick : backAt;
            if (tick < backAt + WATCHED_FOR) {
                return null;
            }
            expectNoJob("at the end");
            expect(log.subList(saidAsItLeft, log.size()).stream().noneMatch(line -> line.startsWith(stepDone())),
                    "it went on with the job after its return");
            seen.add("back at tick " + backAt);
            return finish();
        }

        private void expectNoJob(String when) {
            expect(!companion.workload().hasErrand() && companion.workload().waitingJobs() == 0, "a job " + when);
            expectNotGoneOn(when);
        }

        final boolean said(String start) {
            return log.stream().anyMatch(line -> line.startsWith(start));
        }
    }

    private static final class MidCraft extends MidJob {
        @Override
        public String id() {
            return "put_away_mid_craft_drops_the_job_and_keeps_the_items";
        }

        @Override
        public String claim() {
            return "Put away on its way to a crafting table with 3 planks and 2 sticks for a pickaxe: planks and sticks"
                    + " are all there, no pickaxe, no job; back again, it makes none in 60 ticks";
        }

        @Override
        void setUp() {
            CraftChecks.give(companion, Map.of(Material.OAK_PLANKS, 3, Material.STICK, 2));
            arena.block(0, 1, 3, Material.CRAFTING_TABLE);
            ending.onEnd(() -> arena.block(0, 1, 3, Material.AIR));
        }

        @Override
        String[] job() {
            return new String[] {"craft", "wooden_pickaxe"};
        }

        @Override
        boolean isMidJob() {
            return said("going to a crafting table");
        }

        @Override
        String stepDone() {
            return "crafted";
        }

        @Override
        void expectNotGoneOn(String when) {
            expectEqual(3, inPack(Material.OAK_PLANKS), "planks " + when);
            expectEqual(2, inPack(Material.STICK), "sticks " + when);
            expectEqual(0, inPack(Material.WOODEN_PICKAXE), "pickaxes " + when);
        }
    }

    private static final class MidSmelt extends MidJob {
        private static final int ORE = 3;
        private static final int FUEL = 4;
        private Block furnace;

        @Override
        public String id() {
            return "put_away_mid_smelt_leaves_the_furnace_as_it_is";
        }

        @Override
        public String claim() {
            return "Put away with 3 raw iron in the furnace and one piece of charcoal of 4: the ore is in the furnace,"
                    + " once, 3 charcoal in the pack, no job; back again, it takes nothing out and puts nothing in for"
                    + " 60 ticks";
        }

        @Override
        void setUp() {
            CraftChecks.give(companion, Map.of(Material.RAW_IRON, ORE, Material.CHARCOAL, FUEL));
            arena.block(0, 1, 2, Material.FURNACE);
            furnace = arena.at(0, 2, 0.0F).getBlock();
            furnaces.add(furnace);
            ending.onEnd(() -> {
                slots().clear();
                furnace.setType(Material.AIR);
            });
        }

        private FurnaceInventory slots() {
            return ((Furnace) furnace.getState(false)).getInventory();
        }

        @Override
        String[] job() {
            return new String[] {"smelt", "iron_ingot"};
        }

        @Override
        boolean isMidJob() {
            return said("put " + ORE + " raw_iron in the furnace");
        }

        @Override
        String stepDone() {
            return "fuel:";
        }

        /** The game burns the one piece of charcoal, and may finish an ingot: an ingot is the ore it was. */
        @Override
        void allowFor(Map<String, Integer> counted) {
            Integer ingots = counted.remove("iron_ingot");
            if (ingots != null) {
                counted.merge("raw_iron", ingots, Integer::sum);
            }
            if (Items.isNothing(slots().getFuel())) {
                counted.merge("charcoal", 1, Integer::sum);
            }
        }

        @Override
        void expectNotGoneOn(String when) {
            expectEqual(0, inPack(Material.RAW_IRON) + inPack(Material.IRON_INGOT),
                    "ore and ingots in the pack " + when);
            expectEqual(FUEL - 1, inPack(Material.CHARCOAL), "charcoal in the pack " + when);
        }
    }

    /** A job with nothing to do that throws whenever it is put down, once told to, and counts its ticks. */
    private static final class StubbornJob implements Errand {
        private boolean throwsWhenPutDown;
        private int ticks;
        private int putDown;

        @Override
        public String name() {
            return "stubborn chores";
        }

        @Override
        public String orderWord() {
            return "gather";
        }

        @Override
        public boolean tick(Worker worker) {
            ticks++;
            return true;
        }

        @Override
        public ErrandEnding ending() {
            return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
        }

        @Override
        public void pause(Worker worker) {
            putDown++;
            if (throwsWhenPutDown) {
                throw new IllegalStateException("staged: it will not be put down");
            }
        }
    }

    /** What the owner is told was dropped is dropped, also when the job in hand throws as it is put down. */
    private static final class JobThatWillNotBePutDown extends Scene {
        private static final int WATCHED_FOR = 60;
        private static final String WOULD_NOT_STOP = "as it left, something would not stop: ";
        private final StubbornJob inHand = new StubbornJob();
        private final StubbornJob waiting = new StubbornJob();
        private int backAt = -1;
        private int ticksAsItLeft;
        private int waitingTicksAsItLeft;
        private int heard;

        @Override
        public String id() {
            return "put_away_job_that_will_not_be_put_down_is_dropped_too";
        }

        @Override
        public String claim() {
            return "Put away with a job in hand that throws as it is put down, and another waiting: put away at the"
                    + " first try, the throw logged once, no job in hand and none waiting; back again, neither is"
                    + " worked in 60 ticks";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                expect(companion.start(waiting) && companion.start(inHand), "cannot stage: a job was not taken on");
                return null;
            }
            if (tick == START_AT + 5) {
                expect(companion.workload().hasErrand() && companion.workload().waitingJobs() == 1,
                        "cannot stage: not one job in hand and one waiting");
                expect(inHand.ticks > 0, "cannot stage: the job in hand was not worked");
                inHand.throwsWhenPutDown = true;
                heard = heard();
                leave();
                expectPutAway();
                expectEqual(1, takingsOut, "tries to take the body out");
                expectEqual(1, inHand.putDown, "times the job in hand was put down");
                expectEqual(1L, log.stream().filter(line -> line.startsWith(WOULD_NOT_STOP)).count(),
                        "lines that something would not stop");
                expectNoJob("once put away");
                ticksAsItLeft = inHand.ticks;
                waitingTicksAsItLeft = waiting.ticks;
                type("come");
                return null;
            }
            if (tick < START_AT + 5 || !standsThere()) {
                return null;
            }
            backAt = backAt < 0 ? tick : backAt;
            if (tick < backAt + WATCHED_FOR) {
                return null;
            }
            expectNoJob("at the end");
            expectEqual(ticksAsItLeft, inHand.ticks, "ticks of the job in hand");
            expectEqual(waitingTicksAsItLeft, waiting.ticks, "ticks of the job that waited");
            expectEqual(List.of(LEFT_LINE, BACK_LINE), heardSince(heard), "the lines");
            seen.add("back at tick " + backAt);
            return finish();
        }

        private void expectNoJob(String when) {
            expect(!companion.workload().hasErrand() && companion.workload().waitingJobs() == 0, "a job " + when);
        }
    }

    // ---- screens ----

    /** The open pack screen of a stand-in: whose it is and the pack. */
    private static InventoryView packScreen(StandInPlayer player, Inventory pack) {
        return screenOf(player.asPlayer(), pack);
    }

    /** A screen whose upper part is this inventory, as an event tells whose it is. */
    static InventoryView screenOf(HumanEntity who, Inventory pack) {
        return (InventoryView) Proxy.newProxyInstance(InventoryView.class.getClassLoader(),
                new Class<?>[] {InventoryView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getPlayer" -> who;
                    case "getTopInventory", "getInventory" -> pack;
                    case "convertSlot" -> args[0];
                    case "getItem" -> pack.getItem((Integer) args[0]);
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "a stand-in pack screen";
                    default -> method.getReturnType() == boolean.class ? Boolean.FALSE
                            : method.getReturnType() == int.class ? Integer.valueOf(0) : null;
                });
    }

    /** A scene with the listener of the pack screen, handed a player's events directly. */
    private abstract static class ScreenScene extends Scene {
        PackScreens screens;

        @Override
        void setUp() {
            screens = new PackScreens(JavaPlugin.getPlugin(SpikePlugin.class), demo, demo.requests());
        }

        /** A plain click on the first slot; true if it was cancelled. */
        final boolean click() {
            InventoryClickEvent click = new InventoryClickEvent(packScreen(player, pack()),
                    InventoryType.SlotType.CONTAINER, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL);
            screens.onPackClick(click);
            return click.isCancelled();
        }

        final boolean drag() {
            ItemStack dirt = new ItemStack(Material.DIRT);
            InventoryDragEvent drag = new InventoryDragEvent(packScreen(player, pack()), null, dirt, false,
                    Map.of(1, dirt));
            screens.onPackDrag(drag);
            return drag.isCancelled();
        }

        final void close() {
            screens.onPackClose(new InventoryCloseEvent(packScreen(player, pack())));
        }

        /** A right-click on this body; true if the game was not left to answer it. */
        final boolean rightClick(Mannequin body, boolean sneaking) {
            player.sneak(sneaking);
            PlayerInteractEntityEvent click = new PlayerInteractEntityEvent(player.asPlayer(), body,
                    EquipmentSlot.HAND);
            screens.onRightClick(click);
            player.sneak(false);
            return click.isCancelled();
        }

        final Material helmetSlot() {
            ItemStack there = pack().getItem(HELMET_SLOT);
            return there == null || CompanionPack.isMarker(there) ? Material.AIR : there.getType();
        }
    }

    /**
     * Both screens of the companion open, each for the stand-in, who notes a closing. The game's own list of who has
     * the pack open takes the stand-in as a check puts it there. That a real client's screen goes, and where the item
     * on the pointer and those in the trade slots go then, only a real player can show (manual cases AG-04 and AG-06).
     */
    private static final class ClosesItsScreens extends ScreenScene {
        @Override
        public String id() {
            return "put_away_closes_its_screens";
        }

        @Override
        public String claim() {
            return "Its pack window, open for a viewer, and its request screen, open for its owner, as it leaves:"
                    + " each is told to close, once, and no request screen is held for the owner any more; no click"
                    + " on the pack is taken after that; a second player's request screen of another companion stays";
        }

        @Override
        Outcome play(int tick) {
            PackStore.of(companion.pack()).add(Material.OAK_LOG, 2);
            // A player has one view at a time: the pack is open for a viewer of its own, the screen for the owner.
            StandInPlayer viewer = new StandInPlayer(arena.at(-6, 6, Arena.FACING_PLUS_X), "pack-viewer");
            List<HumanEntity> viewers = pack().getViewers();
            viewers.add(viewer.asPlayer());
            ending.onEnd(() -> viewers.remove(viewer.asPlayer()));
            expect(pack().getViewers().contains(viewer.asPlayer()), "cannot stage: not a viewer of the pack");
            type("trade");
            expectEqual(1, player.tradeScreensOpened(), "cannot stage: request screens opened");
            expect(demo.requests().merchantOf(player.asPlayer()) != null, "cannot stage: no request screen held");
            StandInPlayer other = new StandInPlayer(arena.at(-6, 3, Arena.FACING_PLUS_X), "another-stand-in");
            other.sleptIn(arena.at(-4, 3, 90.0F), arena.at(-4, 3, 90.0F));
            demo.onJoin(new PlayerJoinEvent(other.asPlayer(), Component.empty()));
            PackStore.of(demo.of(other.id()).pack()).add(Material.OAK_LOG, 2);
            demo.requests().open(other.asPlayer(), demo.of(other.id()));
            expectEqual(1, other.tradeScreensOpened(), "cannot stage: the other's request screens opened");
            leave();
            expect(demo.isPutAway(player.id()), "not put away");
            expectEqual(1, player.screensClosed(), "request screens closed for its owner");
            expectEqual(1, viewer.screensClosed(), "pack windows closed for the viewer");
            expect(demo.requests().merchantOf(player.asPlayer()) == null, "a request screen is still held");
            expectEqual(0, other.screensClosed(), "screens closed for the other player");
            expect(demo.requests().merchantOf(other.asPlayer()) != null, "the other's request screen is not held");
            expect(click(), "a click on the pack was taken");
            seen.add("closed " + player.screensClosed() + " request screen and " + viewer.screensClosed()
                    + " pack window, and " + other.screensClosed() + " of the other's");
            return finish();
        }
    }

    private static final class OldTidyingAfterCome extends ScreenScene {
        private static final int NEW_CLICK_AT = START_AT + 3;
        private static final int VERDICT_AT = NEW_CLICK_AT + 3;

        @Override
        public String id() {
            return "put_away_old_tidying_does_not_run_after_come";
        }

        @Override
        public String claim() {
            return "A click's tidying waits for the next tick; in this tick the companion is put away and called back,"
                    + " and dirt is put in its helmet slot: the old tidying leaves the dirt there, and a new click's"
                    + " tidying moves it into the pack";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                expect(!click(), "cannot stage: the click was cancelled");
                leave();
                expectPutAway();
                type("come");
                pack().setItem(HELMET_SLOT, new ItemStack(Material.DIRT));
                countAnew();
            }
            if (tick == NEW_CLICK_AT) {
                expectEqual(Material.DIRT, helmetSlot(), "the helmet slot after the old tidying's tick");
                expect(!click(), "a click after the return was cancelled");
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            expectEqual(Material.AIR, helmetSlot(), "the helmet slot after the new click's tidying");
            expectEqual(1, inPack(Material.DIRT), "dirt in the pack");
            seen.add("the old tidying moved nothing, the new one the dirt");
            return finish();
        }
    }

    /** Codex's case on the page: what a player does to a body that has not gone yet. */
    private static final class LeavingBodyOpensNoScreen extends ScreenScene {
        private static final int GOES_AT = START_AT + 5;
        private int calledAt = -1;

        @Override
        public String id() {
            return "put_away_leaving_body_opens_no_screen";
        }

        @Override
        public String claim() {
            return "While it leaves and its body still stands there, a right-click and a sneaking one open nothing and"
                    + " are not left to the game, a click and a drag on its pack are cancelled and closing it tidies"
                    + " nothing; before that, and once it is back, both screens open and a click is taken";
        }

        @Override
        void setUp() {
            super.setUp();
            PackStore.of(companion.pack()).add(Material.OAK_LOG, 2);
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                expectBothOpen("before it leaves");
                takingOut = TakingOut.STAYS;
                leave();
                expect(demo.isLeaving(player.id()), "cannot stage: not leaving");
                int packs = player.opened().size();
                int trades = player.tradeScreensOpened();
                boolean plain = rightClick(companion.body(), false);
                boolean sneaking = rightClick(companion.body(), true);
                expect(plain && sneaking, "a right-click was left to the game: plain " + !plain + ", sneaking "
                        + !sneaking);
                expectEqual(packs, player.opened().size(), "pack screens opened while it leaves");
                expectEqual(trades, player.tradeScreensOpened(), "request screens opened while it leaves");
                expect(click(), "a click was taken while it leaves");
                expect(drag(), "a drag was taken while it leaves");
                pack().setItem(HELMET_SLOT, new ItemStack(Material.DIRT));
                countAnew();
                close();
            }
            if (tick == GOES_AT) {
                expectEqual(Material.DIRT, helmetSlot(), "the helmet slot after closing the screen");
                takingOut = TakingOut.GOES;
            }
            if (tick <= GOES_AT + 1) {
                return null;
            }
            if (calledAt < 0) {
                expectPutAway();
                calledAt = tick;
                type("come");
            }
            if (!standsThere()) {
                return null;
            }
            expectBothOpen("once it is back");
            expect(!click() && !drag(), "a click or a drag was cancelled once it is back");
            seen.add("nothing opened or taken while it left; both screens open again at tick " + tick);
            return finish();
        }

        private void expectBothOpen(String when) {
            int packs = player.opened().size();
            int trades = player.tradeScreensOpened();
            rightClick(companion.body(), false);
            rightClick(companion.body(), true);
            expectEqual(packs + 1, player.opened().size(), "pack screens opened " + when);
            expectEqual(trades + 1, player.tradeScreensOpened(), "request screens opened " + when);
        }
    }

    /**
     * A request screen that would not close as its companion left: the game still has it open, with the owner's coal
     * and stick in its price slots, which the check's own slots stand in for.
     */
    private static final class RequestScreenLeftOpen extends ScreenScene {
        private static final int RESULT_SLOT = 2;
        private Inventory priceSlots;

        @Override
        public String id() {
            return "put_away_request_screen_left_open_takes_nothing";
        }

        @Override
        public String claim() {
            return "Its request screen does not close as it leaves: while its body still stands there, and once it is"
                    + " put away, a line picked and a hand-over clicked are refused, the owner's coal and stick stay in"
                    + " the price slots, and it takes on no job";
        }

        @Override
        void setUp() {
            super.setUp();
            PackStore.of(companion.pack()).add(Material.OAK_LOG, 2);
            player.carry(new ItemStack(Material.COAL, 1), new ItemStack(Material.STICK, 1));
            priceSlots = Bukkit.createInventory(null, 9);
            priceSlots.setItem(0, new ItemStack(Material.COAL, 1));
            priceSlots.setItem(1, new ItemStack(Material.STICK, 1));
        }

        @Override
        Outcome play(int tick) {
            type("trade");
            expectEqual(1, player.tradeScreensOpened(), "cannot stage: request screens opened");
            player.refuseToClose(true);
            takingOut = TakingOut.STAYS;
            leave();
            expect(demo.isLeaving(player.id()), "cannot stage: not leaving");
            expect(log.stream().anyMatch(line -> line.startsWith("closing its screens threw")),
                    "cannot stage: the screen closed");
            expectNothingTaken("while it leaves");
            takingOut = TakingOut.GOES;
            demo.tick();
            expectPutAway();
            expectNothingTaken("once it is put away");
            // Each tick since has tried to close the screen out of reach and logged the failure once: the tick itself
            // did not throw, and the entry was kept (issue 115). Closing works again: the next tick closes it, once.
            expectEqual(0, player.screensClosed(), "screens closed while closing is refused");
            player.refuseToClose(false);
            demo.tick();
            expectEqual(1, player.screensClosed(), "screens closed once closing works again");
            seen.add("a line and a hand-over refused, twice; closed once, by the tick, when it could be");
            return finish();
        }

        private void expectNothingTaken(String when) {
            int heard = heard();
            TradeSelectEvent line = new TradeSelectEvent(AiOrderChecks.screenOf(player), 0);
            demo.requests().onLineChosen(line);
            InventoryClickEvent handOver = new InventoryClickEvent(AiOrderChecks.screenWith(player, priceSlots,
                    new MerchantRecipe(new ItemStack(Material.TORCH, 4), 1)), InventoryType.SlotType.RESULT,
                    RESULT_SLOT, ClickType.LEFT, InventoryAction.PICKUP_ALL);
            demo.requests().onResultClicked(handOver);
            expect(line.isCancelled() && handOver.isCancelled(), "a click was left to the game " + when);
            expect(!companion.workload().hasErrand() && companion.workload().waitingJobs() == 0, "a job " + when);
            expectEqual("1 coal, 1 stick", CompanionPack.stockOf(priceSlots.getContents()).toString(), "price slots " + when);
            expectEqual(List.of(), heardSince(heard), "the lines for the clicks " + when);
        }
    }

    /** What comes between a smelt picked on the request screen and what it put off to the next tick. */
    private enum Between {
        NOTHING("put_away_request_callback_runs_with_no_leaving",
                "The same smelt with no leaving in between: on the next tick the request screen is closed once and the"
                        + " furnace's opened", 0, 1),
        LEAVES_AND_COMES("put_away_old_request_callback_does_nothing_after_come",
                "A smelt picked on the request screen, and before its next tick the companion put away, called back"
                        + " with a new body and asked for a new request screen: the leaving closes the first screen,"
                        + " and after that none is closed, no furnace opened and nothing smelted", 1, 0),
        ITEMS_IN_DOUBT("request_callback_does_nothing_once_items_are_in_doubt",
                "A smelt picked on the request screen, and before its next tick a move that could be neither done nor"
                        + " undone: no screen is closed, no furnace opened, and the smelt is over", 0, 0);

        private final String id;
        private final String claim;
        private final int closedAtOnce;
        private final int byTheCallback;

        Between(String id, String claim, int closedAtOnce, int byTheCallback) {
            this.id = id;
            this.claim = claim;
            this.closedAtOnce = closedAtOnce;
            this.byTheCallback = byTheCallback;
        }
    }

    /**
     * Codex's case on the page. A smelt picked on the request screen closes that screen and opens the furnace's on the
     * next tick. Put away, called back and asked again in between, that callback belongs to a job that was dropped, and
     * so it does with items in doubt; with nothing in between it does both, which is the control.
     */
    private static final class OldRequestCallback extends Scene {
        private static final int VERDICT_AT = START_AT + 4;
        private final Between between;
        private int closed;
        private int opened;

        OldRequestCallback(Between between) {
            this.between = between;
        }

        @Override
        public String id() {
            return between.id;
        }

        @Override
        public String claim() {
            return between.claim;
        }

        @Override
        void setUp() {
            PackStore.of(companion.pack()).add(Material.OAK_LOG, 2);
            arena.block((int) ScriptedCompanionCheck.OWNER_DX + 2, 1, 2, Material.FURNACE);
            ending.onEnd(() -> arena.block((int) ScriptedCompanionCheck.OWNER_DX + 2, 1, 2, Material.AIR));
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                type("trade");
                int line = firstSmelt();
                expect(line >= 0 && Workplaces.nearest(companion.body().getLocation(), Material.FURNACE) != null,
                        "cannot stage: smelt line " + line + ", or no furnace in reach");
                int closedBefore = player.screensClosed();
                demo.requests().onLineChosen(new TradeSelectEvent(AiOrderChecks.screenOf(player), line));
                expect(companion.workload().hasErrand(), "cannot stage: the smelt was not taken on");
                switch (between) {
                    case NOTHING -> { }
                    case LEAVES_AND_COMES -> leaveComeAndAskAgain();
                    case ITEMS_IN_DOUBT -> OneMoveChecks.putInDoubt(companion.pack());
                }
                // Leaving closes the request screen itself; the old callback comes on the next tick, and must not.
                expectEqual(between.closedAtOnce, player.screensClosed() - closedBefore,
                        "request screens closed before the next tick");
                closed = player.screensClosed();
                opened = player.opened().size();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            expectEqual(between.byTheCallback, player.screensClosed() - closed, "screens closed by the callback");
            expectEqual(between.byTheCallback, player.opened().size() - opened, "furnace screens opened");
            expect(between == Between.NOTHING || !companion.workload().hasErrand(), "the smelt goes on");
            seen.add("screens closed " + (player.screensClosed() - closed) + ", furnaces opened "
                    + (player.opened().size() - opened));
            return finish();
        }

        private void leaveComeAndAskAgain() {
            leave();
            expectPutAway();
            type("come");
            demo.tick();
            expect(standsThere() && bodies.size() == 2, "cannot stage: no new body in the same tick");
            int trades = player.tradeScreensOpened();
            type("trade");
            expectEqual(trades + 1, player.tradeScreensOpened(), "cannot stage: request screens opened again");
        }

        private int firstSmelt() {
            Player owner = player.asPlayer();
            List<RequestList.Offer> offers = RequestMenu.of(companion.name(), companion.pack(),
                    CompanionPack.stockOf(owner.getInventory().getStorageContents()), RecipeBook.ofServer()).offers();
            for (int line = 0; line < offers.size(); line++) {
                if (!offers.get(line).needsOwnersItems() && offers.get(line).smelted()) {
                    return line;
                }
            }
            return -1;
        }
    }

    /**
     * A smelt picked on the request screen, and before the next tick a fresh companion: the callback the smelt put off
     * belongs to the old pack, whose number is raised as its items go over, so it closes nothing of the new stay and
     * opens no furnace.
     */
    private static final class FreshOldRequestCallback extends FreshScene {
        private static final int VERDICT_AT = START_AT + 4;
        private int closed;
        private int opened;

        @Override
        public String id() {
            return "fresh_old_request_callback_does_nothing_after_fresh";
        }

        @Override
        public String claim() {
            return "A smelt picked on the request screen, and in the same tick /companion fresh: the screen is closed"
                    + " once by the fresh, and when the callback the smelt put off comes on the next tick no screen is"
                    + " closed, no furnace opened, and the new companion has no errand";
        }

        @Override
        void setUp() {
            super.setUp();
            PackStore.of(companion.pack()).add(Material.OAK_LOG, 2);
            arena.block((int) ScriptedCompanionCheck.OWNER_DX + 2, 1, 2, Material.FURNACE);
            ending.onEnd(() -> arena.block((int) ScriptedCompanionCheck.OWNER_DX + 2, 1, 2, Material.AIR));
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                type("trade");
                int line = firstSmelt();
                expect(line >= 0 && Workplaces.nearest(companion.body().getLocation(), Material.FURNACE) != null,
                        "cannot stage: smelt line " + line + ", or no furnace in reach");
                int closedBefore = player.screensClosed();
                demo.requests().onLineChosen(new TradeSelectEvent(AiOrderChecks.screenOf(player), line));
                expect(companion.workload().hasErrand(), "cannot stage: the smelt was not taken on");
                typeFresh();
                expect(companion != old, "fresh kept the old companion");
                expectEqual(1, player.screensClosed() - closedBefore, "request screens closed by the fresh");
                closed = player.screensClosed();
                opened = player.opened().size();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            expectEqual(0, player.screensClosed() - closed, "screens closed by the callback");
            expectEqual(0, player.opened().size() - opened, "furnace screens opened");
            expect(!companion.workload().hasErrand(), "the new companion has the smelt");
            seen.add("screens closed " + (player.screensClosed() - closed) + ", furnaces opened "
                    + (player.opened().size() - opened));
            return finish();
        }

        private int firstSmelt() {
            Player owner = player.asPlayer();
            List<RequestList.Offer> offers = RequestMenu.of(companion.name(), companion.pack(),
                    CompanionPack.stockOf(owner.getInventory().getStorageContents()), RecipeBook.ofServer()).offers();
            for (int line = 0; line < offers.size(); line++) {
                if (!offers.get(line).needsOwnersItems() && offers.get(line).smelted()) {
                    return line;
                }
            }
            return -1;
        }
    }

    // ---- dead ----

    private static final class WhileDead extends Scene {
        /** The companion's own ticks from the kill to its return: the first starts a count of 100. */
        private static final int RETURNS_ON_OWN_TICK = 101;
        private static final int PUT_AWAY_AFTER = 41;
        private static final int AWAY_FOR = 80;
        private static final String DEAD_LINE = "Ranger is dead. Resurrection at your respawn point in 00:03";
        private int ownTicks;
        private int calledAt = -1;
        private int heard;

        @Override
        public String id() {
            return "put_away_while_dead_keeps_the_count";
        }

        @Override
        public String claim() {
            return "Killed, put away with 60 of the 100 ticks to its return left, and called back 80 ticks later: the"
                    + " owner hears that it is dead with 3 seconds left and there is no body; it stands there on the"
                    + " tick the 60 are over, with the return's own line and not \"" + BACK_LINE + "\"";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                companion.body().setHealth(0.0);
                return null;
            }
            if (calledAt < 0) {
                if (tick < START_AT + PUT_AWAY_AFTER) {
                    return null;
                }
                if (tick == START_AT + PUT_AWAY_AFTER) {
                    ownTicks = PUT_AWAY_AFTER;
                    expect(companion.presence() == Presence.DEAD, "cannot stage: not dead");
                    leave();
                    expect(demo.isPutAway(player.id()), "not put away");
                }
                expectEqual(1, bodies.size(), "bodies made while it is away");
                if (tick == START_AT + PUT_AWAY_AFTER + AWAY_FOR) {
                    heard = heard();
                    type("come");
                    expectEqual(List.of(DEAD_LINE), heardSince(heard), "the lines for the come");
                    calledAt = tick;
                }
                return null;
            }
            ownTicks++;
            if (!standsThere() || companion.body() == bodies.getFirst()) {
                expect(ownTicks < RETURNS_ON_OWN_TICK, "not back on its tick " + ownTicks);
                return null;
            }
            expectEqual(RETURNS_ON_OWN_TICK, ownTicks, "its own ticks from the kill to its return");
            expectEqual(1L, livingBodies(), "bodies of theirs alive");
            List<String> told = heardSince(heard);
            expect(told.stream().noneMatch(BACK_LINE::equals) && told.size() == 2
                    && told.getLast().startsWith("Ranger is resurrected now"), "the owner heard " + told);
            seen.add("called back at tick " + calledAt + ", stands on own tick " + ownTicks);
            return finish();
        }
    }

    /**
     * The return after a death makes a body that the companion cannot be bound to, twice, and it is put away between
     * the two (issue 432): each time that body is out of the world again and the companion as dead as before.
     */
    private static final class WhileAReturnThatThrewIsTriedAgain extends Scene {
        private static final int AWAY_FOR = 40;
        /** The companion's own ticks from the come to its return: the second try, and the third, 20 ticks apart. */
        private static final int RETURNS_ON_OWN_TICK = 40;
        private static final String DEAD_LINE = "Ranger is dead. Resurrection at your respawn point in 00:01";
        private static final String RETURNED_LINE = "Ranger is resurrected now at your respawn point.";
        private static final String TROUBLE_LINE = "Ranger has run into a problem and may not respond.";
        private int heardAtTheKill;
        private int heardAtTheCome;
        private int leftAt = -1;
        private int ownTicks;

        @Override
        public String id() {
            return "put_away_while_a_return_that_threw_is_tried_again";
        }

        @Override
        public String claim() {
            return "Killed, and its return cannot bind it to the new body, twice: that body is out of the world and it"
                    + " is dead as before; put away after the first and called back 40 ticks later, its owner hears"
                    + " that it is dead, and it returns by its own third try, one body; its owner is told of the"
                    + " trouble once";
        }

        @Override
        Outcome play(int tick) {
            if (tick == START_AT) {
                bodiesThatThrowAsTheyAreMade = Set.of(2, 3);
                heardAtTheKill = heard();
                companion.body().setHealth(0.0);
                return null;
            }
            if (leftAt < 0) {
                if (bodies.size() < 2) {
                    return null;
                }
                leftAt = tick;
                expectDeadWithNoLivingBody("after the first try");
                leave();
                expect(demo.isPutAway(player.id()), "not put away");
                expectDeadWithNoLivingBody("once put away");
                return null;
            }
            if (tick < leftAt + AWAY_FOR) {
                return null;
            }
            if (tick == leftAt + AWAY_FOR) {
                expectEqual(2, bodies.size(), "bodies made by the time it is called back");
                heardAtTheCome = heard();
                type("come");
                return null;
            }
            ownTicks++;
            if (ownTicks < RETURNS_ON_OWN_TICK) {
                expectDeadWithNoLivingBody("on its own tick " + ownTicks + " after the come");
                return wrong.isEmpty() ? null : finish();
            }
            expect(standsThere(), "not back on its own tick " + ownTicks + " after the come");
            expectEqual(4, bodies.size(), "bodies made");
            expectEqual(1L, livingBodies(), "bodies of theirs alive");
            expectEqual(List.of(DEAD_LINE, RETURNED_LINE), heardSince(heardAtTheCome), "the lines from the come on");
            expectEqual(1L, heardSince(heardAtTheKill).stream().filter(TROUBLE_LINE::equals).count(),
                    "times its owner was told of the trouble");
            seen.add("its second body made and out again at tick " + leftAt + ", back at tick " + tick);
            return finish();
        }

        private void expectDeadWithNoLivingBody(String when) {
            expectEqual(Presence.DEAD, companion.presence(), "its presence " + when);
            expectEqual(0L, livingBodies(), "bodies of theirs alive " + when);
        }
    }

    // ---- the owner's quit ----

    private static final class EndsAtTheOwnersQuit extends Scene {
        @Override
        public String id() {
            return "put_away_ends_at_the_owners_quit";
        }

        @Override
        public String claim() {
            return "Its owner quits while it is put away: nobody is left in the session, the AI loop's side is told it"
                    + " ended, and there is no body; joining again gives another companion with one body, no longer put"
                    + " away, with the pack as it was and no kit";
        }

        @Override
        Outcome play(int tick) {
            // Not a new companion's pack: a kit given at the join would show.
            pack().setItem(NAMED_SLOT, named());
            pack().setItem(HELMET_SLOT, null);
            Map<Integer, ItemStack> before = StoredPack.carried(companion);
            leave();
            expectPutAway();
            quit();
            expect(demo.of(player.id()) == null && demo.all().isEmpty() && !demo.isPutAway(player.id()),
                    "somebody is left in the session");
            expectEqual(List.of("made", "isPutAway", "ended"), loopTold, "the loop's side was told");
            expectEqual(0L, livingBodies(), "bodies of theirs alive");
            demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            DemoCompanion next = demo.of(player.id());
            expect(next != null && next != companion, "joining gave no other companion");
            expect(!demo.isPutAway(player.id()), "still put away after joining again");
            expectEqual(1L, livingBodies(), "bodies alive after joining again");
            if (next != null) {
                expectEqual(before, StoredPack.carried(next), "the carried slots after joining again");
            }
            seen.add("ended at the quit; another one with the same pack at the next join");
            return finish();
        }
    }

    // ---- the night ----

    /**
     * Its owner in bed, the companion where the night takes it, put away and brought back in one tick, as the session
     * does it. What it held of the night must be free in that same tick, and it must begin the night again: its line
     * said once a night comes a second time.
     */
    private abstract static class AtNight extends ScriptedCompanionCheck {
        private static final int OWNER_TO_BED_AT = 5;
        private Block ownerBed;
        private int leftAt = -1;
        private int saidAsItLeft;
        private Location stoodAt;
        private Map<String, Integer> items;
        String asItLeft = "never there";
        boolean givenBack;

        /** The line said once a night as it sets off. */
        abstract String setsOff();

        /** True once it is where the night takes it. */
        abstract boolean isThere();

        /** What it said since it was brought back; before that, all it said. */
        final List<String> saidSince() {
            return said.subList(saidAsItLeft, said.size());
        }

        /** How many of what it holds there are held, by it or by anybody. */
        abstract int held();

        @Override
        public int timeoutTicks() {
            return 600;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = bed(arena, 0, 1, 0, true);
            startCompanion(arena, OWNER_DX, 1);
        }

        @Override
        final Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            if (body() == null || !isThere()) {
                return null;
            }
            if (leftAt < 0) {
                leftAt = tick;
                int before = held();
                stoodAt = body().getLocation();
                items = everyItem();
                companion.startsToLeave();
                boolean away = companion.putAway();
                // Nobody else is ticked between the two, so the one given back is its own.
                givenBack = away && companion.body() == null && held() == before - 1 && everyItem().equals(items);
                asItLeft = Checks.fmt("there at tick %d; held %d, put away %b, held after %d; items %s, then %s", tick,
                        before, away, held(), items, everyItem());
                saidAsItLeft = said.size();
                companion.comesBack();
                return null;
            }
            boolean afresh = timesSaid(setsOff()) == 2;
            int looseBeds = looseBeds();
            Map<String, Integer> atTheEnd = everyItem();
            String detail = Checks.fmt("%s; there again at tick %d, \"%s\" said %d times, items %s; loose beds"
                    + " %d, 0 asked; owner told %s; log: %s", asItLeft, tick, setsOff(), timesSaid(setsOff()), atTheEnd,
                    looseBeds, owner.told(), log());
            companion.remove();
            return verdict(givenBack && afresh && looseBeds == 0 && atTheEnd.equals(items)
                    && owner.told().equals(List.of(BACK_LINE)), detail);
        }

        /** The beds of the scene stand as blocks, so one in the pack or on the ground is one too many. */
        private int looseBeds() {
            return everyItem().getOrDefault(Items.id(Material.RED_BED), 0);
        }

        private Map<String, Integer> everyItem() {
            return new ItemCount().with(companion).lyingRound(List.of(stoodAt), Set.of()).amounts();
        }

        @Override
        public final Outcome onTimeout(Arena arena) {
            companion.remove();
            return Outcome.fail("timed out; " + asItLeft + "; log: " + log());
        }
    }

    private static final class AsleepInABed extends AtNight {
        private Block emptyBed;

        @Override
        public String id() {
            return "put_away_asleep_gives_the_bed_back";
        }

        @Override
        public String claim() {
            return "Put away asleep in a bed, that bed is not marked any more in the same tick; brought back, it sets"
                    + " off for a bed and sleeps again, the owner told only that it is back, and no bed lies loose";
        }

        @Override
        public void start(Arena arena) {
            emptyBed = bed(arena, 0, 1, 4, false);
            super.start(arena);
        }

        @Override
        String setsOff() {
            return SET_OFF_FOR_A_BED;
        }

        @Override
        boolean isThere() {
            return has(Pose.SLEEPING);
        }

        @Override
        int held() {
            return isMarked(emptyBed) ? 1 : 0;
        }
    }

    private static final class OnGuard extends AtNight {
        private Arena arena;

        @Override
        public String id() {
            return "put_away_on_guard_gives_the_post_back";
        }

        @Override
        public String claim() {
            return "Put away on guard by its owner's bed, its post is free for another in the same tick; brought back,"
                    + " it goes to stand guard again, the owner told only that it is back, and no bed lies loose";
        }

        @Override
        public void start(Arena arena) {
            this.arena = arena;
            super.start(arena);
        }

        @Override
        String setsOff() {
            return TO_THE_POST;
        }

        @Override
        boolean isThere() {
            return saidSince().contains(ON_GUARD);
        }

        @Override
        int held() {
            return arena.beds.posts().count();
        }
    }

    /**
     * /companion kit while the companion eats its only stew (a named one, the last of 36 slots), the pack full of stone
     * and all six worn or held slots filled, with another plugin refusing every dropped stew: the command says no
     * before it touches anything, the six slots, the stone and the meal in hand are as they were, the named stew exists
     * exactly once, and the owner hears the refusal. Once the meal is over the same command works. The command is typed
     * as a player types it (Scene#type), so its refusal and its order of steps are the ones asked about.
     */
    private static final class KitWhileEating extends Scene {
        private static final int STEW_SLOT = 35;
        private static final String REFUSAL =
                "Ranger is eating; try again when they have finished.";
        private static final String NAMED = "Keepsake stew";
        private final List<Material> worn = List.of(Material.LEATHER_HELMET, Material.DIAMOND_CHESTPLATE,
                Material.CHAINMAIL_LEGGINGS, Material.GOLDEN_BOOTS, Material.DIAMOND_SWORD, Material.SHIELD);
        private RefusesStews refusal;
        private int stage;
        private int heard;
        private Map<Integer, ItemStack> wornBefore;

        @Override
        public String id() {
            return "kit_while_the_companion_eats_is_refused_before_anything_moves_and_works_after";
        }

        @Override
        public String claim() {
            return "/companion kit while the companion eats its only stew, a named one, with 35 slots of stone, all six"
                    + " worn or held slots filled and every dropped stew refused: the owner is told it is eating, the"
                    + " six slots, the stone and the meal are as they were and the stew exists once; after the meal"
                    + " the same command puts the kit on and every item is counted once";
        }

        @Override
        void setUp() {
            refusal = new RefusesStews(arena.at(0, 0, 0.0F));
            Checks.listen(refusal);
            ending.onEnd(() -> HandlerList.unregisterAll(refusal));
        }

        @Override
        Outcome play(int tick) {
            switch (stage) {
                case 0 -> {
                    for (int slot = 0; slot < STEW_SLOT; slot++) {
                        pack().setItem(slot, new ItemStack(Material.COBBLESTONE, 64));
                    }
                    ItemStack stew = new ItemStack(Material.MUSHROOM_STEW);
                    stew.editMeta(meta -> meta.customName(Component.text(NAMED)));
                    pack().setItem(STEW_SLOT, stew);
                    for (int index = 0; index < worn.size(); index++) {
                        pack().setItem(36 + index, new ItemStack(worn.get(index)));
                    }
                    companion.hunger().set(MealWithAFullPack.FOOD, 0.0F);
                    player.asPlayer().setOp(true);
                    stage = 1;
                }
                case 1 -> {
                    if (companion.body().hasActiveItem()) {
                        expectEqual(0, inPack(Material.MUSHROOM_STEW), "stews in the pack while it eats");
                        expect(companion.isEating(), "the companion does not say it is eating");
                        wornBefore = wornRow();
                        countAnew();
                        heard = heard();
                        type("kit");
                        expectEqual(List.of(REFUSAL), heardSince(heard), "the lines after kit in the meal");
                        expectEqual(wornBefore, wornRow(), "the six slots after kit in the meal");
                        expectEqual(STEW_SLOT * 64, inPack(Material.COBBLESTONE), "stone after kit in the meal");
                        expect(companion.body().hasActiveItem(), "the meal was interrupted");
                        List<ItemStack> onTheGround = newItems().stream().map(Item::getItemStack).toList();
                        List<ItemStack> withTheOwner =
                                Arrays.asList(player.asPlayer().getInventory().getStorageContents());
                        expectEqual(0, count(onTheGround, Material.MUSHROOM_STEW)
                                + count(withTheOwner, Material.MUSHROOM_STEW), "stews on the ground or with the owner");
                        expectNoItemLostOrDoubled("after kit in the meal");
                        stage = 2;
                    }
                }
                default -> {
                    if (companion.isEating()) {
                        return null;
                    }
                    countAnew();
                    Map<String, Integer> beforeTheKit = new java.util.TreeMap<>(((Scene) this).everyItem());
                    // The rule (CompanionPack#giveRations): 8 bread if the pack has none, and only where it fits. Both
                    // are read before the command: a pack with a free slot and no bread gets 8, any other none.
                    boolean roomForBread = Arrays.stream(pack().getContents()).anyMatch(Objects::isNull);
                    int rations = inPack(Material.BREAD) == 0 && roomForBread ? 8 : 0;
                    heard = heard();
                    type("kit");
                    List<String> told = heardSince(heard);
                    expect(told.size() == 1
                            && told.getFirst().startsWith("Ranger has the kit on. What was in those slots:"),
                            "the line after the meal: " + told);
                    expectEqual(Material.IRON_HELMET, pack().getItem(36).getType(), "the helmet after the meal");
                    expectEqual(Material.IRON_SWORD, pack().getItem(40).getType(), "the sword after the meal");
                    // The kit adds exactly its six pieces and any bread; the old ones are only moved.
                    Map<String, Integer> expected = new java.util.TreeMap<>(beforeTheKit);
                    for (Material piece : List.of(Material.IRON_HELMET, Material.IRON_CHESTPLATE,
                            Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.IRON_SWORD, Material.SHIELD)) {
                        expected.merge(Items.id(piece), 1, Integer::sum);
                    }
                    if (rations > 0) {
                        expected.merge(Items.id(Material.BREAD), rations, Integer::sum);
                    }
                    expectEqual(expected, ((Scene) this).everyItem(), "every item there is after kit once the meal is"
                            + " over: the old ones and the kit's six pieces");
                    // The kit's pieces are now part of what there is, for the check at the end.
                    countAnew();
                    seen.add("refused in the meal, worked after it at tick " + tick);
                    return finish();
                }
            }
            return null;
        }

        private Map<Integer, ItemStack> wornRow() {
            Map<Integer, ItemStack> row = new java.util.TreeMap<>();
            for (int slot = 36; slot <= 41; slot++) {
                row.put(slot, pack().getItem(slot).clone());
            }
            return row;
        }
    }

    /**
     * A meal cut short (the companion is dressed from the pack, as when it is hit or called away) with the pack full
     * and another plugin refusing every dropped stew: the stew is not lost, the companion keeps it beside its pack,
     * nothing lies on the ground, and the pack is as it was (issue 450, Meal).
     */
    private static final class MealCutShortWithTheDropRefused extends MealWithAFullPack {
        private RefusesStews refusal;
        private boolean cut;

        @Override
        public String id() {
            return "meal_cut_short_with_the_drop_refused_keeps_the_food";
        }

        @Override
        public String claim() {
            return "A meal cut short with the pack full and every dropped stew refused by another plugin: the stew is"
                    + " kept beside the pack, none lies on the ground, the pack's stone is as it was and the stew"
                    + " exists once";
        }

        @Override
        void setUp() {
            refusal = new RefusesStews(arena.at(0, 0, 0.0F));
            Checks.listen(refusal);
            ending.onEnd(() -> HandlerList.unregisterAll(refusal));
        }

        @Override
        Outcome play(int tick) {
            if (cut || !isEatingWithAFullPack()) {
                return null;
            }
            cut = true;
            companion.dress();
            expectEqual(1, count(companion.keptForThePack(), Material.MUSHROOM_STEW), "stews kept beside the pack");
            expectEqual(0, onTheGround(Material.MUSHROOM_STEW), "stews on the ground");
            expectEqual(0, inPack(Material.MUSHROOM_STEW), "stews in the pack");
            expectEqual(CompanionPack.STORAGE_SLOTS * 64, inPack(Material.COBBLESTONE), "stone in the pack");
            expectEqual(1, refusal.refused, "drops refused");
            seen.add("cut short at tick " + tick);
            return finish();
        }
    }
}
