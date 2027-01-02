package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.Arrival;
import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.BodyReset;
import dev.hallonia.spike.core.BodyTrouble;
import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.DoorsOnTheWay;
import dev.hallonia.spike.core.GiveBack;
import dev.hallonia.spike.core.Ground;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Hunger;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.ItemMoves;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.NoWayNotice;
import dev.hallonia.spike.core.OpenedDoors;
import dev.hallonia.spike.core.Posture;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.PutAwayLines;
import dev.hallonia.spike.core.Restored;
import dev.hallonia.spike.core.SessionLog;
import dev.hallonia.spike.core.SessionMember;
import dev.hallonia.spike.core.Standing;
import dev.hallonia.spike.core.TickParts;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.WayRound;
import dev.hallonia.spike.core.WayTurns;
import dev.hallonia.spike.core.WorkLines;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.core.loop.LifeEvent;
import dev.hallonia.spike.core.loop.Outcome;
import dev.hallonia.spike.core.loop.OwnerLine;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.core.loop.TypedOrder;
import dev.hallonia.spike.paper.body.Appearance;
import dev.hallonia.spike.paper.body.BodyEntry;
import dev.hallonia.spike.paper.body.MannequinBody;
import dev.hallonia.spike.paper.body.MannequinMaker;
import dev.hallonia.spike.paper.companion.HealthWatch;
import dev.hallonia.spike.paper.companion.HungerUpkeep;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.companion.StartingItems;
import dev.hallonia.spike.paper.fight.CubeMobTouch;
import dev.hallonia.spike.paper.fight.Fight;
import dev.hallonia.spike.paper.fight.ShieldArm;
import dev.hallonia.spike.paper.home.Sleep;
import dev.hallonia.spike.paper.home.WorldReturn;
import dev.hallonia.spike.paper.owner.FullPackNotice;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.owner.OwnerLines;
import dev.hallonia.spike.paper.owner.RecordingOwner;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.GiveToOwner;
import dev.hallonia.spike.paper.pack.Meal;
import dev.hallonia.spike.paper.pack.PackHandOver;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.workload.CompanionVoice;
import dev.hallonia.spike.paper.workload.Escalate;
import dev.hallonia.spike.paper.workload.TableAnswers;
import dev.hallonia.spike.paper.workload.TriageLines;
import dev.hallonia.spike.paper.workload.WorkOutcome;
import dev.hallonia.spike.paper.workload.WorkView;
import dev.hallonia.spike.paper.workload.Workload;
import dev.hallonia.spike.paper.world.CompanionDoors;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.WorldGround;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Pose;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;

/**
 * One companion for the visual demo: a mannequin that follows its owner, fights back, gets hungry and eats,
 * sleeps when its owner does, and carries a pack. It can be given an {@link Errand}: work it does on its own.
 * The body is never saved with the world; it exists only while this object does. What it does is reported
 * as events, which the demo writes to the server log, so a fight can be checked without a screenshot.
 * It knows its owner only as an {@link Owner}, so the headless checks can run it with a stand-in.
 *
 * <p>Their body is put only on ground they can stand on ({@link Arrival}). Until there is some where they are aimed,
 * beside their owner or, on joining, within 16 blocks of them, a new companion has no body at all, and commands to them
 * are answered with the wait.
 *
 * @platform.paper tick-parts: Each part of a tick runs on its own (the core's TickParts): one that throws does not stop
 *     the others, and the first throw goes on at the tick's end, to be logged and told as any other; an errand that
 *     has thrown on 100 tries in a row (5 seconds) is stopped for good, its owner told once. Staged in headless
 *     checks (TickPartsChecks); the played case is SES-17.
 * @platform.paper body-reset: A tick in which a part threw, outside the errand and the meal, which have their own
 *     limits, counts one toward the core's BodyReset. At 100 in a row the companion is given a new body where it
 *     stands (BodyPresence#remakeInPlace): the same place and facing, the health it had, and its pack, hunger, orders
 *     and backlog; its owner is told once, and the log says so. Absorption, potion effects, fire and movement are not
 *     kept, as when a body goes with its chunk. Staged in headless checks (TickPartsChecks); the played case is
 *     SES-19. A throw from the presence's own tick (BodyPresence#tick) is not counted: there may be no body.
 * @platform.paper companion-replacement: After 100 more throws the companion asks to be replaced
 *     (SessionMember#asksToBeReplaced) and the session makes a new one in its place (CompanionReplacement). The new
 *     companion is handed everything the old one has that the owner owns: the whole pack, each item at the same slot,
 *     worn and held ones too; the food level, saturation, exhaustion and the hunger's timers; place, facing and health;
 *     follow or hold; the skin. It is not handed the errand or the backlog (either may be the fault), an asked pose,
 *     absorption, effects or fire. It gets no starting kit and no rations. Every open screen of the old pack and the
 *     owner's request screen for it are closed first. The new pack is filled with copies and the old one is retired;
 *     if any slot is not surely in the new pack, or items are in doubt, the new companion has the old pack itself
 *     (#takeOver). Nothing is dropped. Staged in headless checks (TickPartsChecks); the played case is SES-20.
 */
final class DemoCompanion implements CompanionVoice, SessionMember {
    /** The server's loaded worlds, where every place for a body is looked for. */
    private static final Ground GROUND = new WorldGround();
    /** The name they were given when they were made, which every line that names them carries. */
    private final String name;
    /** Every part of the companion tells its owner through this, so an order can give the lines it caused. */
    private final RecordingOwner owner;
    private final SessionLog events;
    /** Its own, but for a replacement that has the pack of the one it replaces ({@link #adoptsThePackOf}). */
    private CompanionPack pack;
    private final Hunger hunger = new Hunger();
    private final HungerUpkeep hungerUpkeep;
    private Meal meal;
    private final Sleep sleep;
    /** The turns at the search for a way, the server's one for all companions. */
    private final WayTurns wayTurns;
    /** How their body looks: the skin, the pose, the swing and the dressing. */
    private final Appearance appearance;
    private final Fight fight;
    private final HealthWatch healthWatch;
    private final Workload work;
    /** Their one body, and the one answer to their presence. */
    private final BodyPresence<MannequinBody> presence;
    /**
     * The steering and the worker are made with each body ({@link BodyChangesHere#bodyMade}): both are null until the
     * first body, and stay the last ones while the body is away.
     */
    private FollowSteering steering;
    private Worker worker;
    private final NoWayNotice noWay;
    /** Kept for the owner's visit, as this object is, so the 30 minutes of the full-pack lines end with it. */
    private final FullPackNotice fullPack;
    /** Where what their events table escalates goes: the loop they were told of, or none ({@link #tellEscalationsTo}). */
    private LoopCompanions loop = LoopCompanions.NONE;
    /** Follow or hold, and the walking that carries it out. */
    private final Stance stance;
    /** How long the tick has kept throwing outside the errand and the meal; this companion's, not a body's. */
    private final BodyReset<MannequinBody> bodyReset;
    /** The trouble of its tick: a replacement goes on with its old companion's, so that nothing loops. */
    private final BodyTrouble trouble;
    private boolean asksToBeReplaced;
    /** True if the meal's leftovers of the old companion did not come over in {@link #keepsThePackOf}. */
    private boolean mealNotTaken;
    /** The owner's request screens, closed as it leaves by itself; null until it is told of them. */
    private RequestScreens requestScreens;
    private Duration secondLoginWait = CompanionSettings.DEFAULTS.secondLoginWait();
    /** How they open the doors on their way, for as long as they are there; null if they open none. */
    private DoorsOnTheWay doors;
    /** Brought back after it left by itself, and its owner not told yet: told once a body stands there. */
    private boolean owesTheBackLine;
    /** The body whose death was told last, so that each death is told once. */
    private Mannequin toldDead;
    /** What would not stop as it left is in the log once for one leaving, however many tries it takes. */
    private boolean saidWhatWouldNotStop;

    /**
     * A companion with the name they are given, and no body until they arrive ({@link #arrive},
     * {@link #arriveBesideOwner}). Their bodies' ids go in {@code held}, the plugin's one set, which its entry rule
     * asks ({@link BodyEntry}); the beds they lie in go in {@code beds}, the plugin's one set too ({@link BedMarks}).
     */
    DemoCompanion(HeldBodies held, BedMarks beds, String name, Owner owner, SessionLog events,
                  StartingItems starting) {
        this(held, beds, name, owner, events, starting, CompanionEvents.TABLE);
    }

    /**
     * For the checks only: a companion whose events table is the one given, so that a check can show the workload acts
     * on whatever its table answers. In play every companion has the core's own table.
     */
    DemoCompanion(HeldBodies held, BedMarks beds, String name, Owner owner, SessionLog events,
                  StartingItems starting, CompanionEvents.Table table) {
        this(held, beds, name, owner, events, table, new BodyTrouble(), starting, UnaryOperator.identity());
    }

    /**
     * For the checks only: a companion whose bodies are made by what {@code making} makes of the usual maker, so that a
     * check can stage a body that does not go out of the world.
     */
    DemoCompanion(HeldBodies held, BedMarks beds, String name, Owner owner, SessionLog events,
                  StartingItems starting, UnaryOperator<BodyMaker<MannequinBody>> making) {
        this(held, beds, name, owner, events, CompanionEvents.TABLE, new BodyTrouble(), starting, making);
    }

    /**
     * A companion that takes the place of {@code old} ({@link CompanionReplacement}): it goes on with the old one's
     * trouble, has its skin, and gets no starting kit and no rations; what it has is handed over
     * ({@link #takeThePlaceOf}).
     */
    static DemoCompanion replacing(HeldBodies held, BedMarks beds, String name, Owner owner, SessionLog events,
                                   DemoCompanion old) {
        DemoCompanion next = new DemoCompanion(held, beds, name, owner, events, CompanionEvents.TABLE, old.trouble,
                StartingItems.NOTHING, UnaryOperator.identity());
        // Before its first body is made, which wears it.
        next.appearance.skinOf(old.appearance);
        return next;
    }

    /**
     * A companion made by {@code /companion fresh}: a clean slate (no trouble of the old one's, full health, a new
     * hunger) that gets no starting kit and no rations, as the kit is given once for a companion's whole life. What the
     * old one holds goes to it in {@link #keepsThePackOf}, once the old one's body is out.
     *
     * @param making what the usual body maker is made into; the checks stage a body that does not go
     */
    static DemoCompanion keepingThePack(HeldBodies held, BedMarks beds, String name, Owner owner,
                                        SessionLog events,
                                        UnaryOperator<BodyMaker<MannequinBody>> making) {
        return new DemoCompanion(held, beds, name, owner, events, CompanionEvents.TABLE, new BodyTrouble(),
                StartingItems.NOTHING, making);
    }

    private DemoCompanion(HeldBodies held, BedMarks beds, String name, Owner owner, SessionLog events,
                          CompanionEvents.Table table, BodyTrouble trouble, StartingItems starting,
                          UnaryOperator<BodyMaker<MannequinBody>> making) {
        this.name = name;
        this.trouble = trouble;
        this.pack = new CompanionPack(name);
        this.owner = new RecordingOwner(owner);
        pack.moves().whenInDoubt(this::itemsAreInDoubt);
        this.meal = new Meal(pack, hunger, this::say, name, this.owner::tell);
        this.events = errorsToldOf(events);
        this.hungerUpkeep = new HungerUpkeep(name, hunger, this::say, this.owner::tell);
        this.fight = new Fight(this.owner, hunger, this::say);
        this.healthWatch = new HealthWatch(this::say, hungerUpkeep);
        this.sleep = new Sleep(beds, this.owner::protectedPlaces, this::sleepsWithItsOwner, this::say);
        this.wayTurns = beds.wayTurns();
        this.appearance = new Appearance(this.owner, sleep, () -> pack, this::say);
        this.presence = new BodyPresence<>(name, this.owner, GROUND,
                making.apply(new MannequinMaker(held, name, appearance)), this.events,
                new BodyChangesHere(), made -> WorldReturn.fedReturn(name, this.owner, GROUND, hunger, this.events,
                        made::letGo, made::spawnBodyAsAsked, this::isBackFromDeath));
        this.bodyReset = new BodyReset<>(name, presence, this.owner, this::say, trouble, () -> asksToBeReplaced = true);
        this.noWay = new NoWayNotice(name, this.owner, this::say);
        this.stance = new Stance(this.owner);
        this.work = new Workload(new TriageLines(name), this.owner, this::say, this::escalated, tableAnswers(), table,
                () -> worker);
        this.fullPack = new FullPackNotice(name, this.owner, InstantSource.system());
        starting.give(pack, this.owner, this::say);
    }

    /**
     * True once, from the moment its tick finds that it cannot recover ({@link BodyReset}) until it is asked. While it
     * stands still that waits: no item of its moves then, from one pack to another neither.
     */
    @Override
    public boolean asksToBeReplaced() {
        if (standstill().isPresent()) {
            return false;
        }
        boolean asks = asksToBeReplaced;
        asksToBeReplaced = false;
        return asks;
    }

    /** Asked, and it could not be replaced yet, since it stands still by now: it asks again once it doesn't. */
    void goesOnAskingToBeReplaced() {
        asksToBeReplaced = true;
    }

    /**
     * Takes the place of {@code old}: this companion has no body yet, and gets the old one's place, facing and health
     * ({@link BodyPresence#takeThePlaceOf}), then what the old one has ({@link #takeOver}), then is dressed from its
     * own pack. True if it has the body now.
     *
     * @param write how the new pack's slots are written; the checks give one that refuses
     * @param look how a slot is looked at after it was written; the checks give one that throws
     */
    boolean takeThePlaceOf(DemoCompanion old, PackHandOver.PackWrite write, PackHandOver.PackLook look) {
        return presence.takeThePlaceOf(old.presence, () -> takeOver(old, write, look));
    }

    /**
     * False if the meal's leftovers of the old companion did not come over in {@code /companion fresh}: they are then
     * not known to be safe. The pack never loses an item there, as it is staged before anything is touched.
     */
    boolean keptTheMealsLeftovers() {
        return !mealNotTaken;
    }

    /**
     * Everything of the old companion's that goes to this one, each part on its own: a throw in one is logged and the
     * rest still go over. Its errand and backlog do not. The pack by the rule of {@code /companion fresh}: this pack is
     * staged with copies while the old one has the word ({@link #stagesThePackOf}), and only if every slot is surely
     * here is the old one retired, last of all. If one is not, the staged pack is thrown away and this one has the old
     * one's pack itself, so each item has one place whatever threw (TD-40). So too with items in doubt: no slot is
     * moved then, and the doubt, which may have come only as the old one's meal ended, comes with the pack.
     */
    private void takeOver(DemoCompanion old, PackHandOver.PackWrite write, PackHandOver.PackLook look) {
        TickParts parts = new TickParts();
        boolean staged = !old.pack.moves().inDoubt() && stagesThePackOf(old, write, look);
        if (!staged) {
            adoptsThePackOf(old);
        }
        parts.run(() -> {
            hunger.takeOver(old.hunger);
            hungerUpkeep.adopted(old.hungerUpkeep);
        });
        parts.run(() -> meal.takeOver(old.meal));
        parts.run(() -> stance.obeyed(old.stance.order()));
        if (staged) {
            parts.run(() -> PackHandOver.retire(old.pack, this::say, write));
        }
        try {
            parts.finish();
        } catch (RuntimeException failed) {
            say("handing over from the old companion threw; the rest was still handed over: " + failed);
        }
    }

    /**
     * From now on the old companion's pack is this one's, and nobody else's: the old one is taken out of the session.
     * Its slots are not touched, and it goes on taking clicks. What a screen put off for the old one's sake is over.
     */
    private void adoptsThePackOf(DemoCompanion old) {
        pack = old.pack;
        pack.supersedeQueued();
        pack.moves().whenInDoubt(this::itemsAreInDoubt);
        meal = new Meal(pack, hunger, this::say, name, owner::tell);
    }

    /**
     * The request screens its owner asks it through, which are closed for it as it leaves by itself, and how long it
     * waits for an owner put out by a second login, which it tells them when items are in doubt.
     */
    void askedThrough(RequestScreens requests, Duration wait) {
        requestScreens = requests;
        secondLoginWait = wait;
    }

    /** From now on they open the wooden doors and fence gates on their way, as their owner may; until then none. */
    void opensDoorsOf(CompanionDoors serverDoors) {
        doors = serverDoors.forOneOf(owner::protectedPlaces);
        if (steering != null) {
            steering.opensDoors(doors);
        }
    }

    /**
     * Where they are on their way, for the doors that are closed behind them; empty with no body in the world. They
     * count as following only while they walk after their owner, not on an errand of theirs.
     */
    Optional<OpenedDoors.Companion> onTheirWay(UUID ownerId) {
        Mannequin body = body();
        if (body == null || !body.isValid() || steering == null) {
            return Optional.empty();
        }
        WayRound.Heading heading = steering.heading();
        return Optional.of(new OpenedDoors.Companion(body.getUniqueId(), Locations.position(body.getLocation()),
                heading.from(), heading.to(), heading.ahead(),
                stance.isFollowing() && !work.hasErrand() ? Optional.of(ownerId) : Optional.empty()));
    }

    /**
     * Before a replacement moves anything, and as it leaves by itself: every screen of this companion's pack, whoever
     * has it open, and the owner's request screen for it, are closed, each on its own. A throw is logged and stops
     * nothing. A screen left open would write to a pack nobody has.
     */
    void closeScreens(RequestScreens requests) {
        TickParts parts = new TickParts();
        for (HumanEntity viewer : List.copyOf(pack.getInventory().getViewers())) {
            parts.run(viewer::closeInventory);
        }
        if (requests != null) {
            parts.run(() -> requests.closeScreensOf(this));
        }
        try {
            parts.finish();
        } catch (RuntimeException failed) {
            say("closing its screens threw; nothing is stopped: " + failed);
        }
    }

    /**
     * For an owner who has just joined: they appear at the first of {@code tries} with ground to stand on, the places
     * the join rule names (the Epic 0 design, decision 38, the owner, 2026-12-08: within 1 chunk of them;
     * {@link JoinRule}); {@code keptPlace} is where their body stood when their owner left, if that is kept. In play
     * they are as they went, by the live record ({@link RecordUse}), and have the starting kit only at an owner's first
     * join; over the shadow, which only checks ask for, they are a new companion with the kit each time.
     */
    @Override
    public void arrive(List<JoinRule.Place> tries, Optional<Standing> keptPlace) {
        presence.arrive(arrival -> arrival.aimOnJoining(tries, keptPlace));
    }

    /** As {@code /companion fresh} makes one. */
    @Override
    public void arriveBesideOwner() {
        presence.arrive(Arrival::aimBesideOwner);
    }

    /**
     * Where its body stands now, or where it stood when its chunk was unloaded, even if its own tick has not yet seen
     * it go; empty while it is dead or has not appeared. Their owner's leaving keeps this, for the join rule to weigh
     * when the owner joins again (the Epic 0 design, decision 38).
     */
    @Override
    public Optional<Standing> lastPlace() {
        return presence.lastPlace();
    }

    /** The one answer to what the companion's presence is, from their body's owner ({@link BodyPresence#presence}). */
    Presence presence() {
        return presence.presence();
    }

    /** What their owner is told when they take no typed order now; empty if they take one. */
    Optional<String> whyNoOrderIsTaken() {
        return presence.whyNoOrderIsTaken();
    }

    /** The name they were given when they were made. */
    @Override
    public String name() {
        return name;
    }

    Stance.Order order() {
        return stance.order();
    }

    CompanionPack pack() {
        return pack;
    }

    /** Why it stands still now; empty if it doesn't ({@link CompanionPack#standstill}). */
    Optional<Standstill> standstill() {
        return pack.standstill();
    }

    /** For what its owner asks of it by hand: true if it stands still and so refuses, and they have been told why. */
    boolean saysItStandsStill() {
        Optional<Standstill> why = standstill();
        why.ifPresent(still -> owner.tell(still.line()));
        return why.isPresent();
    }

    /** Its pack's window, to look into while it stands still too: they are then told why nothing in it moves. */
    void showsItsPackTo(HumanEntity who) {
        saysItStandsStill();
        who.openInventory(pack.getInventory());
    }

    /** True while a meal is in its hand: that food is outside the pack. */
    boolean isEating() {
        return meal.isEating();
    }

    /** The kit command: what the worn and held slots had goes elsewhere first ({@link CompanionPack#giveIronKit}). */
    List<CompanionPack.Moved> giveKit() {
        return pack.giveIronKit(owner, this::say);
    }

    /** A move could be neither done nor undone: logged, and its owner told also if the log throws. */
    private void itemsAreInDoubt(String whatIsWhere) {
        new TickParts().run(() -> say(whatIsWhere));
        refusesToMoveItems();
    }

    /** True, and its owner is told so, if items are in doubt ({@link ItemMoves}): asked before what would move any. */
    boolean refusesToMoveItems() {
        if (pack.moves().inDoubt()) {
            owner.tell(itemsInDoubtLine());
        }
        return pack.moves().inDoubt();
    }

    String itemsInDoubtLine() {
        return WorkLines.itemsInDoubt(name, pack.takesNothing() ? WorkLines.InDoubt.LEAVING
                : isDeadOrReturning() ? WorkLines.InDoubt.DEAD : WorkLines.InDoubt.HERE, secondLoginWait);
    }

    /** The current body's steering, or null before it has arrived. The checks read what it is doing. */
    FollowSteering steering() {
        return steering;
    }

    /**
     * Its food level, saturation and exhaustion. Work that costs a player hunger charges it here, for
     * example {@code hunger().exert(HungerExertion.MINE_BLOCK)} for each block broken.
     */
    Hunger hunger() {
        return hunger;
    }

    boolean hasBody(Mannequin candidate) {
        return candidate.equals(body());
    }

    /** The current body, or null before it has arrived. A new one replaces it each time it returns after dying. */
    Mannequin body() {
        return presence.body().map(MannequinBody::mannequin).orElse(null);
    }

    /**
     * Follow or hold, obeyed at once: the owner has said what they want now. An errand in hand is set aside on
     * the backlog as it is ({@link Workload}), and nothing waiting is taken up again until the owner says so. With a
     * crop harvested and its seed not yet back, it is obeyed once the seed is planted. Returns the outcome with what
     * it did to the work in hand, or empty if the triage table did not weigh it; its owner is told nothing here
     * ({@link CompanionOrders} says who is told what), but that the plot comes first.
     */
    Optional<WorkOutcome> order(Stance.Order newOrder) {
        endWorkInDoubt();
        return work.obey(newOrder.word(), () -> stance.obeyed(newOrder));
    }

    /**
     * Gives the companion work to do on its own, weighed against the job in hand ({@link Workload}). False if
     * it did not take the errand on; its owner has been told why.
     */
    boolean start(Errand newErrand) {
        return takeQuietly(newErrand).isPresent();
    }

    /**
     * As {@link #start}, giving the order as it was taken on, with its word, its arguments and its outcome, for the
     * decision log's {@code order_typed} line (loop contract, section 5); empty if it did not take the errand on.
     */
    Optional<TypedOrder> take(Errand newErrand) {
        if (saysItStandsStill()) {
            return Optional.empty();
        }
        // As a gather says its line: once, for the owner's order. The errand tells it when its own first checks have
        // passed, so a job refused at the start (here, or by its ingredients or its table or furnace) is heard alone.
        newErrand.tellWhenChecksPass(name(), line -> owner.tell(OwnerLines.component(line)));
        return takeQuietly(newErrand);
    }

    /**
     * Whether a new errand would be taken on, asked before the owner's items are moved for it: the companion doesn't
     * stand still, and there is room on the backlog. If not, the owner has been told why, as {@link #take} tells it. It
     * is asked and {@link #take} follows in the same call,
     * on the main thread, so nothing can end a job or open a second screen between the two.
     */
    boolean roomForAnErrand(Errand errand) {
        return !saysItStandsStill() && !refusesToMoveItems() && work.roomBeforeMovingFor(errand.orderWord());
    }

    /** {@link #take} without the taken-on line: the work given as work, not as the owner's order. */
    private Optional<TypedOrder> takeQuietly(Errand newErrand) {
        Optional<WorkOutcome> weighed = schedule(newErrand);
        if (weighed.isEmpty()) {
            escalateUnweighed(newErrand.orderWord(), this::escalated);
        }
        return weighed.filter(WorkOutcome::carriedOut)
                .map(taken -> new TypedOrder(newErrand.orderWord(), newErrand.arguments(), taken.outcome()));
    }

    /**
     * The fallback for an order the tables cannot weigh, the one rule for every way in: it is handed on as E-06 row 14,
     * since the triage table's answer is not an events-table decision. The route says who is asked, the owner or an AI.
     */
    static void escalateUnweighed(String orderWord, Escalate escalate) {
        escalate.escalated(CompanionEvents.Decision.NO_ROW, new Escalation.Raised.TypedOrder(orderWord));
    }

    /**
     * The loop they are driven by from now on: what their events table escalates goes there
     * ({@link LoopCompanions#escalated}). Until a loop is told of them, it goes where it goes with no loop; an error
     * that already keeps their body out is told now.
     */
    void tellEscalationsTo(LoopCompanions driving) {
        loop = driving;
        error().ifPresent(this::met);
    }

    /** A known error, told to the loop for the decision log. */
    void met(KnownError error) {
        loop.happened(this, LifeEvent.error(error));
    }

    private void isBackFromDeath() {
        presence.body().ifPresent(body -> loop.happened(this,
                LifeEvent.returned(CompanionSnapshot.place(body.mannequin().getLocation()))));
    }

    /** The log they were given; an error's line in it, as their making or return writes one, is told to the loop too. */
    private SessionLog errorsToldOf(SessionLog given) {
        return new SessionLog() {
            @Override
            public void line(String line) {
                given.line(line);
                KnownError.ofLine(line).ifPresent(DemoCompanion.this::met);
            }

            @Override
            public void trouble(String line, RuntimeException trouble) {
                given.trouble(line, trouble);
            }
        };
    }

    /**
     * Where their tables' answers go for the decision log: the loop they are driven by, as it is when each is given.
     */
    private TableAnswers tableAnswers() {
        return new TableAnswers() {
            @Override
            public void answered(CompanionEvents.Decision answer) {
                loop.tableAnswered(DemoCompanion.this, answer);
            }

            @Override
            public void triaged(Triage.Decision answer) {
                loop.triaged(DemoCompanion.this, answer);
            }

            @Override
            public void triagedAndRefused(Triage.Decision answer) {
                loop.triagedAndRefused(DemoCompanion.this, answer);
            }

            @Override
            public void jobEnded(EventDetail.GoalFinished how) {
                loop.happened(DemoCompanion.this, LifeEvent.jobEnded(how));
            }
        };
    }

    /** What their events table escalated, with the table's answer as it gave it, handed to the one route. */
    void escalated(CompanionEvents.Decision decision, Escalation.Raised raised) {
        loop.escalated(this, decision, raised);
    }

    /**
     * Everything they have been asked to do and have not done ({@link WorkView}): what callers that only read or tell
     * their work reach directly. An order or an errand comes through {@link #order}, {@link #start} or
     * {@link #schedule}.
     */
    WorkView workload() {
        return work;
    }

    /**
     * Schedules the errand against the job in hand ({@link Workload#schedule}) and nothing more: unlike {@link #take},
     * it does not escalate an errand the triage table cannot weigh, so its caller answers for that. Empty if the table
     * did not weigh it. With items in doubt every errand is refused, its owner told why, with the outcome
     * {@code refused_items_in_doubt}, which is true of that; a full backlog stays {@code refused_backlog_full} (loop
     * contract, section 3; the owner, 2026-12-27, issue 450).
     */
    Optional<WorkOutcome> schedule(Errand newErrand) {
        tellDeathBeforeItsWorkChanges();
        return refusesToMoveItems() ? Optional.of(WorkOutcome.of(Outcome.REFUSED_ITEMS_IN_DOUBT))
                : work.schedule(newErrand);
    }

    /** The owner's word to go back to what waits. With items in doubt nothing does, and its owner is told why. */
    WorkOutcome resume() {
        endWorkInDoubt();
        return refusesToMoveItems() ? WorkOutcome.of(Outcome.NOTHING_WAITING) : work.resume();
    }

    /**
     * With items in doubt the work is over: dropped on every tick, and by what comes before the next one, so that no
     * order is weighed against the old work and no line speaks of it. A throw is logged and stops nothing. A death
     * that no tick has seen is told first, with or without doubt: every word its owner types comes through here.
     */
    void endWorkInDoubt() {
        tellDeathBeforeItsWorkChanges();
        if (pack.moves().inDoubt()) {
            try {
                work.forgetAll();
            } catch (RuntimeException wouldNotStop) {
                new TickParts().run(() -> say("with items in doubt, its work would not stop: " + wouldNotStop));
            }
        }
    }

    /** The mob it is fighting now, or null; the loop's snapshot reads it. */
    Mob opponent() {
        return fight.opponent();
    }

    /** True while its body has gone with an unloaded chunk and waits for that chunk, even before its own tick has seen it. */
    boolean waitsUnloaded() {
        return presence.waitsUnloaded();
    }

    /** A chat line for its owner that no part of it says on its own: an order's line, or the loop's. */
    @Override
    public void tellOwner(String line) {
        owner.tell(line);
    }

    /** The known error that keeps its body out of the world now, if one does. */
    Optional<KnownError> error() {
        return presence.error();
    }

    @Override
    public String unlessRefused(String line) {
        return presence.refusedLine().orElse(line);
    }

    /** Runs the work, and gives the lines its owner was told meanwhile, in the order sent. */
    <T> RecordingOwner.Recorded<T> recordingWhatTheOwnerIsTold(Supplier<T> work) {
        return owner.recording(work);
    }

    void skin(ResolvableProfile newSkin) {
        appearance.skin(newSkin, body());
    }

    /** A pose asked for by command lasts only while the companion stands idle; see {@link Posture}. */
    void pose(Pose pose) {
        appearance.pose(pose);
    }

    void swing() {
        appearance.swing(body());
    }

    /**
     * Puts in its hands and on its body what the pack says. That would end a meal behind the meal's back, and
     * with an empty main-hand slot the meal would be taken for eaten, so a meal is stopped first. With no body (gone
     * with its chunk, or not yet put anywhere) there is nothing to dress: its next body is dressed from the pack.
     */
    void dress() {
        Mannequin body = body();
        if (body == null) {
            return;
        }
        meal.interrupt(body);
        appearance.dress(body);
    }

    /** Dead or in its return: its owner is told what {@code come} tells them then, and this is true. */
    boolean tellsItIsDead() {
        return presence.tellsItIsDeadOrReturning();
    }

    /**
     * At their owner's word: brought beside them at once, if there is ground there to stand on, as their body's owner
     * says ({@link BodyPresence#comeToOwner}); a body there is moved beside them ({@link #moveTo}). Only a companion
     * brought counts as taken on (loop contract, section 6). A door that was refused on their way may be asked about
     * again at once, brought or not (the owner, 2026-12-31).
     */
    boolean comeToOwner() {
        if (steering != null) {
            steering.askDoorsAgain();
        }
        return presence.comeToOwner(this::moveTo);
    }

    /**
     * It begins to leave by itself: its pack takes no click from now on, and whatever is put off to a later tick for
     * its screens is dropped ({@link CompanionPack#number}); then its screens are closed and the tidying that a click
     * or the closing would have put off is done now. A misplaced piece that finds no room stays in the slot it lies in,
     * and is there when it comes back. A screen that does not close stops nothing: it takes no click. While it stands
     * still nothing is tidied or given, also if closing a screen is what began that.
     */
    @Override
    public void startsToLeave() {
        pack.startsToLeave();
        saidWhatWouldNotStop = false;
        owesTheBackLine = false;
        closeScreens(requestScreens);
        pack.tidy();
    }

    /**
     * What a click in its pack put off by a tick: the worn row is put right, and what found no room is given to
     * {@code viewer}, who put it there, else to the ground at their feet, else kept beside the pack; with no viewer to
     * give to (null) it stays in its slot. Then it is dressed from the pack, also if something threw. Under another
     * number than the pack's own nothing is done: the companion was replaced or has left in between, also if it is back
     * ({@link CompanionPack#number}).
     */
    void tidyPackFor(Owner viewer, int queuedUnder) {
        if (pack.number() != queuedUnder) {
            return;
        }
        try {
            List<Integer> noRoom = pack.tidy();
            if (viewer != null) {
                noRoom.forEach(slot -> pack.handOut(slot, piece -> giveOrKeep(viewer, piece)));
            }
        } finally {
            dress();
        }
    }

    /**
     * One try at putting it away. First what its body is doing ends, as for a body going with its area but with nothing
     * said of that, each step on its own and with nothing left to do on a later try: the meal is over, eaten or not,
     * and what is left of it goes into the pack, else to its owner, who is told; it gets up, which gives back its bed
     * or its guard post, and forgets the night, so that it starts the next one afresh; it stands still, the shield
     * comes down, and the job in hand and the waiting ones are dropped. A step that throws is logged once and stops
     * nothing, as when its owner leaves. Then the body ({@link BodyPresence#putAway}), whose answer this is.
     */
    @Override
    public boolean putAway() {
        TickParts parts = new TickParts();
        settleWhatItsBodyDoes(parts);
        try {
            parts.finish();
        } catch (RuntimeException wouldNotStop) {
            if (!saidWhatWouldNotStop) {
                saidWhatWouldNotStop = true;
                new TickParts().run(() -> say("as it left, something would not stop: " + wouldNotStop));
            }
        }
        return presence.putAway();
    }

    /** The steps of {@link #putAway} that end what its body is doing, each on its own and none to be done twice. */
    private void settleWhatItsBodyDoes(TickParts parts) {
        // First, as its work is forgotten below: a death in this tick names the job it was at.
        parts.run(this::beforeItsEndIsTold);
        Mannequin body = body();
        if (body != null) {
            parts.run(() -> meal.interrupt(body, this::giveWhatIsLeftOfTheMeal));
            parts.run(() -> sleep.ownerInBed(false));
            parts.run(() -> sleep.wake(body));
            if (body.isValid()) {
                parts.run(steering::stop);
                parts.run(() -> ShieldArm.lower(body));
            }
        }
        parts.run(work::forgetAll);
    }

    /**
     * Before {@code /companion fresh} takes its body out: what its body is doing ends as for a companion that leaves by
     * itself ({@link #putAway}), so that a meal in its hand is back in the pack, or with its owner, and nothing is
     * outside the pack when it is handed over. A step that throws is logged once and stops nothing. Its screens are
     * closed by the caller first ({@link #closeScreens}).
     */
    void settlesForFresh() {
        TickParts parts = new TickParts();
        settleWhatItsBodyDoes(parts);
        try {
            parts.finish();
        } catch (RuntimeException wouldNotStop) {
            say("as it was made fresh, something would not stop: " + wouldNotStop);
        }
    }

    /**
     * {@code /companion fresh}, before the old companion is touched, and a replacement ({@link #takeOver}): this new
     * companion, whose pack nobody can see yet and which got no kit, is staged with copies of what the old one holds
     * that is the owner's: its pack, worn and held items each at the same slot ({@link PackHandOver#stage}). The old
     * pack has the word until this says yes, and nothing is dropped. False if any slot is not surely in this pack, or
     * if staging threw: this pack is then thrown away.
     *
     * @param write how the new pack's slots are written; the checks give one that refuses
     * @param look how a slot is looked at after it was written; the checks give one that throws
     */
    boolean stagesThePackOf(DemoCompanion old, PackHandOver.PackWrite write, PackHandOver.PackLook look) {
        try {
            return PackHandOver.stage(old.pack, pack, this::say, write, look);
        } catch (RuntimeException unsure) {
            say("staging the old companion's pack threw, so it is not handed over: " + unsure);
            return false;
        }
    }

    /**
     * {@code /companion fresh}, after the swap: this companion's pack has the word, what the old one's meal left beside
     * its pack goes over ({@link Meal#takeOver}), and the old pack is retired ({@link PackHandOver#retire}). In that
     * order: an Error as the old pack is cleared goes on to the caller, and the record written then is of what is here.
     * Not its health, hunger, order, errand or backlog: it starts at full health and fed, as a fresh companion always
     * did. Each part on its own, and no exception goes out. Call it once the old body is out of the world.
     */
    void keepsThePackOf(DemoCompanion old, PackHandOver.PackWrite write) {
        TickParts parts = new TickParts();
        parts.run(() -> {
            try {
                meal.takeOver(old.meal);
            } catch (RuntimeException notTaken) {
                mealNotTaken = true;
                throw notTaken;
            }
        });
        parts.run(() -> PackHandOver.retire(old.pack, this::say, write));
        try {
            parts.finish();
        } catch (RuntimeException failed) {
            say("keeping the old pack threw; the rest was still handed over: " + failed);
        }
    }

    private void giveWhatIsLeftOfTheMeal(ItemStack left) {
        owner.tell(PutAwayLines.mealWent(name, giveOrKeep(owner, left)));
    }

    /** Where it went; what nobody took is kept beside its pack, until there is room. */
    private PutAwayLines.Place giveOrKeep(Owner to, ItemStack piece) {
        GiveToOwner.Given given = pack.giveToOwner(to, piece, this::say);
        given.refused().forEach(meal::keepUntilThereIsRoom);
        return given.place();
    }

    /** What it has beside its pack: see {@link Meal#keepUntilThereIsRoom}. */
    List<ItemStack> keptForThePack() {
        return meal.keptForThePack();
    }

    /** For the checks: a piece kept beside the pack, as a meal that found no room for it leaves it. */
    void keepsBesideThePack(ItemStack piece) {
        meal.keepUntilThereIsRoom(piece);
    }

    /** The piece in its hand while a meal is under way (the stored record's {@code beside}); null: none. */
    ItemStack mealInHand() {
        return meal.inHand();
    }

    /** {@link BodyPresence#healthToStore}. */
    OptionalDouble healthToStore() {
        return presence.healthToStore();
    }

    /**
     * For a new companion with no body and no kit: it is as the stored record has it (the record's page, section 10.2,
     * step 2), its pack, what lies beside that, its food, saturation and health. Nothing is told, given or put into the
     * world, and a throw means that this companion is thrown away.
     */
    void isAsItWent(Restored<ItemStack> items, CompanionRecord record, PackHandOver.PackWrite write,
                    PackHandOver.PackLook look) {
        PackHandOver.restore(items.slots(), pack, write, look);
        pack.ownerPagesAre(record.ownerPages());
        items.beside().forEach(meal::keepUntilThereIsRoom);
        isFedAs(record.food(), record.saturation());
        record.health().ifPresent(presence::firstBodyStartsAt);
    }

    /**
     * A piece that is in no record goes to its owner at the last write of their login (the record's page, section 3):
     * taken out of the pack, or from beside it, first, then given. What nobody took is kept beside the pack, but for a
     * piece of which it is not known whether the owner has it: that one is given and kept nowhere else. It is the one
     * way to the owner that a standstill doesn't close: the record is closed by then.
     *
     * @return the part that is not surely with the owner or on the ground at their feet; empty if all of it is
     */
    List<ItemStack> givesUp(ItemStack piece) {
        if (!pack.takeOut(piece) && !meal.letsGoOf(piece)) {
            return List.of(piece);
        }
        GiveToOwner.Given given;
        try {
            given = GiveToOwner.give(owner, piece, pack.moves(), this::say);
        } catch (GiveBack.UndoFailed unknown) {
            // Whether the owner has it is not known: it is given and kept nowhere else.
            return List.of(piece);
        }
        given.refused().forEach(meal::keepUntilThereIsRoom);
        return given.refused();
    }

    /**
     * At a second login whose record has the word (the record's page, section 10.2, the second table): it has what the
     * record says and nothing of what it had. All of it is staged in a pack aside first, then put in the place of the
     * old in this same pack, so its jobs go on and look there. Its body and that one's health stay; the body is dressed
     * later ({@link #dress}). Nothing is told, given or dropped into the world, and a throw means that this companion
     * has to end.
     *
     * @platform.paper second-login-swap: The slots of the companion's own inventory are set one by one
     *     (Inventory#setItem), each looked at after; its body stands meanwhile in what it wore. Tested in
     *     a local full run at ff9f3a9c (2026-12-27): the 11 second_login_ checks pass.
     * @platform.neoforge second-login-swap: Not built.
     */
    void becomes(Restored<ItemStack> items, CompanionRecord record, PackHandOver.PackWrite write,
                 PackHandOver.PackLook look) {
        CompanionPack staged = new CompanionPack(name);
        PackHandOver.restore(items.slots(), staged, write, look);
        staged.ownerPagesAre(record.ownerPages());
        hasOnly(staged, items.beside(), write, look);
        isFedAs(record.food(), record.saturation());
    }

    /**
     * As {@link #becomes}, for a login with no record: a new companion's starting items instead of what it has (none
     * in a normal start: an empty pack), and fed. Only without a record: with one, what it holds is the record's.
     */
    void startsAnew(PackHandOver.PackWrite write, PackHandOver.PackLook look, StartingItems starting) {
        starting.replacementPack(name, owner, this::say).ifPresent(staged -> hasOnly(staged, List.of(), write, look));
        isFedAs(HungerRules.MAX_FOOD, HungerRules.START_SATURATION);
    }

    private void hasOnly(CompanionPack staged, List<ItemStack> beside, PackHandOver.PackWrite write,
                         PackHandOver.PackLook look) {
        pack.supersedeQueued();
        PackHandOver.replace(staged, pack, write, look);
        meal.hasOnly(beside);
    }

    private void isFedAs(int food, double saturation) {
        hunger.restore(food, saturation);
        hungerUpkeep.restored();
    }

    /**
     * What its owner's quit and the plugin's stop do before the record is written (section 3 of the page): the pack is
     * tidied now and what fits nowhere goes to the owner, the tidying a click queued is called off, and a meal under
     * way ends, its piece into the pack, else to the owner, else beside the pack. A step that throws is logged once by
     * the caller and stops nothing. With items in doubt nothing is moved: a misplaced piece stays in its slot, the
     * meal's is kept beside the pack.
     */
    void settlesForTheRecord() {
        TickParts parts = new TickParts();
        parts.run(() -> pack.tidy().forEach(slot ->
                parts.run(() -> pack.handOut(slot, piece -> giveOrKeep(owner, piece)))));
        endsWhatIsUnderWay(parts, this::giveWhatIsLeftOfTheMeal);
    }

    /**
     * {@link #settlesForTheRecord} for a pack whose record is not open (section 3: one more try, no tidying). The old
     * record may be what the player's file keeps, so nothing of it goes to the owner: a meal's piece stays beside the
     * pack, with a frozen record also if there is room in it.
     */
    void settlesWithNothingHandedOver() {
        endsWhatIsUnderWay(new TickParts(), meal::keepUntilThereIsRoom);
    }

    private void endsWhatIsUnderWay(TickParts parts, Consumer<ItemStack> mealsPieceWithNoRoom) {
        pack.supersedeQueued();
        Mannequin body = body();
        if (body != null) {
            parts.run(() -> meal.interrupt(body, mealsPieceWithNoRoom));
        }
        parts.finish();
    }

    /**
     * Its pack takes clicks again, and its owner is told it is back once a body stands there ({@link #tick}). One that
     * is dead comes back by its return, which has a line of its own.
     */
    @Override
    public void comesBack() {
        pack.comesBack();
        owesTheBackLine = !presence.isDeadOrReturning();
    }

    /** True while it is dead, from the tick it is killed until it is back. */
    boolean isDeadOrReturning() {
        return presence.isDeadOrReturning();
    }

    /**
     * Killed since its last tick, or while it waited for a second login: its death is told now.
     *
     * @platform.paper death-before-the-end: LivingEntity#isDead of the body it still has, asked as the session ends it.
     *     Tested on Paper in server run 199 at a0906d39 (decision_log_death_just_before_a_quit,
     *     decision_log_death_during_a_second_logins_wait).
     * @platform.neoforge death-before-the-end: Not built: the mod keeps no decision log, so no death is told.
     */
    @Override
    public void beforeItsEndIsTold() {
        if (presence.isDeadOrReturning()) {
            tellDeath(body());
        }
    }

    /**
     * Killed since its last tick, and an order comes before the next one: its death is told first, or its line would
     * name no job, or the new one. A throw is logged and does not stop the order.
     */
    private void tellDeathBeforeItsWorkChanges() {
        try {
            beforeItsEndIsTold();
        } catch (RuntimeException untold) {
            new TickParts().run(() -> say("telling its death before an order threw: " + untold));
        }
    }

    /** Before its work is put by: the line names the job in hand. */
    private void tellDeath(Mannequin dead) {
        if (dead != toldDead) {
            toldDead = dead;
            loop.happened(this, DeathNote.of(dead, this));
        }
    }

    /** The companion is gone: its owner left, it was made fresh, or the plugin stopped. Its work goes with it. */
    @Override
    public void remove() {
        // Each on its own: whatever throws, the bed is given back and the body is taken out of the world.
        TickParts parts = new TickParts();
        parts.run(work::forgetAll);
        parts.run(() -> presence.remove(gone -> {
            parts.run(() -> sleep.ownerInBed(false));
            parts.run(() -> sleep.wake(gone.mannequin()));
        }));
        parts.finish();
    }

    /**
     * The body only, once {@link #remove} threw: what ended then does not end twice (issue 447). True only once the
     * world no longer has it ({@link BodyPresence#takeOutAgain}).
     *
     * @platform.paper left-over-body: Entity#remove discards a mannequin in a chunk below full too, and Entity#isValid
     *     is false once it has gone; the proof is that, with no chunk loaded to look. Read (26.3), not run.
     * @platform.neoforge left-over-body: the mod's member is the core's SessionCompanion, which asks the same of its
     *     body's isInTheWorld after Entity#discard. Not built as a check on the mod; read, not run.
     */
    @Override
    public boolean removeBodyAgain() {
        return presence.takeOutAgain();
    }

    /**
     * The session's gate, passed to the presence that makes every body of this companion.
     *
     * @platform.paper left-over-body: no server call; the gate only asks the session. Read, not run.
     * @platform.neoforge left-over-body: the mod's member is the core's SessionCompanion, which passes it on the same.
     */
    @Override
    public void gateBodiesOn(java.util.function.BooleanSupplier earlierBodiesOut) {
        presence.gateBodiesOn(earlierBodiesOut);
    }

    /**
     * Its owner left for a second login and it waits ({@link SessionMember#pause}): nothing ticks it meanwhile, so what
     * its body is doing is ended here, once, and everything it has is kept. With a living body it stops walking and
     * jumping (in water it keeps swimming up, as {@link FollowSteering#stop} does), the meal is interrupted and the
     * food goes back into the pack, the errand is paused and kept, the shield is lowered and it wakes from sleep. With
     * no body, or a dead one, nothing. The next tick after the new login joins carries on as after any pause.
     *
     * <p>The quit's last write came before this, so nothing here may leave the companion: a piece that finds no room in
     * the pack is kept beside it. On the ground it would be there twice, as the record has it.
     */
    @Override
    public void pause() {
        Mannequin body = body();
        if (body == null || body.isDead() || !body.isValid()) {
            return;
        }
        steering.stop();
        meal.interrupt(body, meal::keepUntilThereIsRoom);
        work.pause();
        ShieldArm.lower(body);
        sleep.wake(body);
    }

    /** A blocked hit takes no health, so the shield rule reports it. */
    void noteBlocked(double damage) {
        say(String.format(Locale.ROOT, "blocked %.1f damage with its shield", damage));
    }

    /**
     * One game tick, highest priority first. First their body ({@link BodyPresence#tick}): one gone with its chunk is
     * noticed, and with no body a new one is tried; then their time away is counted; with still no body, nothing more;
     * then waiting to return while dead. Then damage taken and hunger, then a fight if something is after them or their
     * owner, otherwise sleep, their errand or following, and a meal. The pose comes last, from what they ended up
     * doing. While they stand still ({@link CompanionPack#standstill}) there is damage and hunger, and none of the
     * rest.
     *
     * <p>Each of those is a part ({@link TickParts}): one that throws does not stop the others, and the tick ends by
     * throwing the first thing a part threw, so that it is reported once. The body's presence is not a part: if it
     * throws, the tick ends there, for there may be no body. A part that throws on every tick is reported once while it
     * lasts; an errand that throws is not worked while the companion eats, so it is reported again after each meal.
     *
     * <p>A tick in which a part threw, or something threw outside the parts, counts one toward {@link BodyReset},
     * except what the errand and the meal threw, which have limits of their own; a tick with no body or a dead one
     * counts neither way, and nor does a throw from the presence's own tick, for there may be no body then. At the
     * end of the tick that reaches the limit the companion is given a new body where it stands, once for one trouble
     * ({@link BodyReset#count}); a throw from that is added to what the tick throws.
     */
    @Override
    public void tick() {
        if (!presence.tick()) {
            return;
        }
        TickParts parts = new TickParts();
        try {
            tickParts(parts);
        } catch (RuntimeException outsideTheParts) {
            // Not a finally: finish() would then hide this throw. What a part threw before it goes along with it.
            parts.suppressInto(outsideTheParts);
            TickParts end = new TickParts();
            end.run(() -> bodyReset.count(true));
            end.suppressInto(outsideTheParts);
            throw outsideTheParts;
        }
        boolean threw = parts.countedPartThrew();
        parts.run(() -> bodyReset.count(threw));
        try {
            parts.finish();
        } catch (GiveBack.UndoFailed toldAlready) {
            // Logged, and its owner told (itemsAreInDoubt); what else threw in this tick throws again if it lasts.
        }
    }

    private void tickParts(TickParts parts) {
        // Only a new body, or one lost with its chunk, changes these, and neither comes in the rest of this tick.
        Mannequin body = body();
        FollowSteering steering = this.steering;
        if (owesTheBackLine) {
            owesTheBackLine = false;
            parts.run(() -> owner.tell(OwnerLine.IS_BACK.text(name)));
        }
        parts.run(fight::coolDown);
        parts.run(() -> healthWatch.noteDamageTaken(body));
        parts.run(() -> tickHunger(body, steering));
        if (body.isDead()) {
            return;
        }
        parts.run(() -> CubeMobTouch.tick(body));
        if (body.isDead()) {
            // A slime's touch can be the last hit. A dead body does no work; the next tick starts its return.
            return;
        }
        // Before the standstill, and before any fight: their owner's night can end during either.
        parts.run(this::noteTheOwnersNight);
        if (standstill().isPresent()) {
            standStill(parts, body, steering);
            return;
        }
        if (pack.moves().inDoubt()) {
            // The meal is over, as the work is, and no more is taken on: both do nothing on the ticks after.
            parts.run(() -> meal.interrupt(body));
        }
        endWorkInDoubt();
        // Looking that throws counts as no attacker; one that was found is fought even if noting it throws.
        Threat threat = parts.ask(() -> threatNow(body), Threat.NONE);
        Mob attacker = threat.attacker();
        parts.run(() -> fight.noteOpponent(attacker, body));
        if (attacker != null) {
            boolean fought = parts.ask(() -> {
                work.carryOutWhatWaits();
                work.pause();
                meal.interrupt(body);
                sleep.wake(body);
                // Asked here: an order that waited, to hold, may just have been carried out.
                fight.engage(body, steering, attacker, stance.isFollowing() && threat.withinLeash());
                return true;
            }, false);
            if (!fought) {
                // No errand and no meal this tick: it follows or holds.
                parts.run(this::followOrHold);
            }
        } else {
            parts.run(() -> ShieldArm.lower(body));
            restOrFollow(parts, body, steering);
        }
        // No body if another plugin's listener put the companion away inside one of the parts.
        parts.run(() -> presence.body()
                .ifPresent(now -> appearance.updatePose(now, attacker != null, steering.isWalking())));
    }

    /**
     * Whatever it was doing ends or waits, each on its own and safe to do at every tick: the job is kept, and so is an
     * order that waits for it; the meal is over, its piece beside the pack; it gets up; the opponent is forgotten.
     */
    private void standStill(TickParts parts, Mannequin body, FollowSteering steering) {
        parts.run(work::pause);
        parts.run(() -> meal.interrupt(body));
        parts.run(() -> sleep.leave(body, steering));
        parts.run(() -> fight.noteOpponent(null, body));
        parts.run(() -> ShieldArm.lower(body));
        parts.run(steering::stop);
        parts.run(() -> appearance.updatePose(presence.body().orElseThrow(), false, false));
    }

    /** What one look found: the mob to fight, or null, and whether its owner is near enough for it to go after it. */
    private record Threat(Mob attacker, boolean withinLeash) {
        static final Threat NONE = new Threat(null, false);
    }

    /**
     * The mob it fights now: within the leash of its owner, the nearest that is after it or its owner; past the leash
     * on the walk to a bed at night, or in one, only one already within strike reach, with no pursuit (owner,
     * 2026-12-26: the leash yields for the walk to bed only). Afterwards it goes on to its bed. On guard it has no bed:
     * past the leash it then fights nothing, as at any other time. One decision, asked in one protected part of the
     * tick, as reading where its owner is can throw; the sleep reads that again later, in a protected part of its own.
     */
    private Threat threatNow(Mannequin body) {
        if (stance.ownerWithinLeash(body)) {
            return new Threat(fight.nearestAttacker(body), true);
        }
        return sleep.isOutForTheNight() && stance.ownerInTheWorld(body)
                ? new Threat(fight.nearestAttackerInReach(body), false) : Threat.NONE;
    }

    /**
     * What the sleep knows of the night lasts while the owner is in bed, whatever order the companion has: a bed that
     * was refused stays refused through a hold (issue 511). An order to hold ends the trip to a bed only.
     */
    private void noteTheOwnersNight() {
        sleep.ownerInBed(owner.isSleeping());
        if (!stance.isFollowing()) {
            sleep.stopTheTrip();
        }
    }

    /** It follows, and its owner is in bed: what is asked again before it lies down, and in each move onto a bed. */
    private boolean sleepsWithItsOwner() {
        return stance.isFollowing() && owner.isSleeping();
    }

    /**
     * Within the leash of its owner, or on its way to a bed at night, or in one: the leash yields to the walk to bed
     * only (owner, 2026-12-26, a free bed within 30 blocks of the owner's bed).
     */
    private boolean withinLeashOrOutForTheNight(Mannequin body) {
        return stance.ownerWithinLeash(body) || (sleep.isOutForTheNight() && stance.ownerInTheWorld(body));
    }

    /**
     * Hunger runs before anything moves this tick, so that what the body did since the last tick is charged
     * at the pace it was done. Starvation can kill on hard, which is why the caller looks at the body again.
     */
    private void tickHunger(Mannequin body, FollowSteering steering) {
        hungerUpkeep.tick(body, steering);
        healthWatch.noteHealing(body);
        pack.showHunger(hunger.foodLevel(), hunger.saturation(), body.hasPotionEffect(PotionEffectType.HUNGER));
    }

    /**
     * With nothing to fight: while its owner is in bed and it is following, it goes to bed too, or stands guard.
     * Otherwise it works on its errand if it has one, or takes up a waiting one, or follows or holds, and eats
     * if it is hungry. On hold it stays at its post, awake. Sleep that throws is as if there were nothing to sleep
     * for; an errand that throws leaves the companion to follow or hold that tick, and the meal still runs, and the
     * errand is kept for the next tick.
     */
    private void restOrFollow(TickParts parts, Mannequin body, FollowSteering steering) {
        boolean asleep = parts.ask(() -> {
            Block ownerBed = owner.location().getBlock();
            // The block is read last, and only of an owner asleep within the leash: the block they lie in, and a
            // real player's own chunk is kept loaded by the game's ticket for that player (general knowledge, not
            // tested here).
            if (stance.isFollowing() && owner.isSleeping() && withinLeashOrOutForTheNight(body)
                    && Tag.BEDS.isTagged(ownerBed.getType())) {
                work.carryOutWhatWaits();
                if (!stance.isFollowing()) {
                    return false; // The order that waited was to hold: it stays at its post, awake.
                }
                work.pause();
                // As it sets off for bed, as for a fight: a meal in hand is not carried to bed.
                meal.interrupt(body);
                sleep.tick(body, steering, ownerBed);
                return true;
            }
            return false;
        }, false);
        if (asleep) {
            return;
        }
        parts.run(() -> sleep.leave(body, steering));
        boolean follows = parts.ask(() -> {
            if (work.isOnTheWayBack()) {
                return true;
            }
            if (!work.hasErrand()) {
                work.idle();
            }
            return !work.hasErrand();
        }, true);
        if (!follows) {
            // Not counted toward a new body: the errand has its own limit. What pausing it holds is not counted either.
            follows = !parts.askUncounted(() -> {
                if (meal.isEating()) {
                    // An errand waits while the companion eats: its hands are full.
                    work.pause();
                    steering.stop();
                } else {
                    work.work();
                }
                return true;
            }, false);
        }
        if (follows) {
            parts.run(this::followOrHold);
        }
        // Not counted toward a new body: the meal has its own limit.
        parts.runUncounted(() -> meal.tick(body));
    }

    /** By its order; on the way back from a death with a job to do, to its owner first ({@link Workload}). */
    private void followOrHold() {
        if (work.walksBackToItsOwner()) {
            stance.walkToOwner(steering.rules(), noWay);
        } else {
            stance.followOrHold(steering.rules(), noWay);
        }
    }

    /**
     * Brought to a standing place beside their owner ({@link Stance#moveTo}); put there without walking, so their
     * hunger forgets where they were ({@link HungerUpkeep#forgetMovement}). True if moved.
     */
    private boolean moveTo(Standing place) {
        if (!stance.moveTo(Locations.location(place), steering)) {
            return false;
        }
        hungerUpkeep.forgetMovement();
        return true;
    }

    /** The turns at the search for a way that this companion's steerings use, for the checks. */
    WayTurns wayTurns() {
        return wayTurns;
    }

    private void say(String event) {
        events.accept(event);
    }

    /** What a body's coming and going means for the rest of this companion, as their body's owner asks. */
    private final class BodyChangesHere implements BodyPresence.BodyChanges<MannequinBody> {
        /**
         * A new steering, and the worker the errands use, made with this body and its steering; what the last body
         * moved is forgotten, the last opponent is forgotten, and the new body's health is watched. The two are set
         * together and last: a throw leaves the companion the steering and the worker it had, never one of each.
         */
        @Override
        public void bodyMade(MannequinBody made) {
            Mannequin body = made.mannequin();
            FollowSteering newSteering = new FollowSteering(body, hunger::canSprint, wayTurns);
            if (doors != null) {
                newSteering.opensDoors(doors);
            }
            Worker newWorker = new Worker(name, body, newSteering, pack, hunger, owner, DemoCompanion.this::say,
                    fullPack);
            hungerUpkeep.forgetMovement();
            fight.forgetOpponent();
            healthWatch.watch(body);
            steering = newSteering;
            worker = newWorker;
        }

        /** From the pack. After the rest, so that a dressing that throws leaves a companion that can walk and work. */
        @Override
        public void dress(MannequinBody made) {
            appearance.dress(made.mannequin());
        }

        /**
         * Not in a meal: dressing puts the sword where the food is. The meal is not stopped for it either, or a hurt
         * companion whose dressing keeps throwing would never get to eat what heals it.
         */
        @Override
        public boolean mayDressAgain(MannequinBody undressed) {
            return !meal.isEating();
        }

        @Override
        public void remaking(MannequinBody gone) {
            // Each on its own, and none of them stops the new body: something is failing, that is why it is made.
            Mannequin body = gone.mannequin();
            TickParts parts = new TickParts();
            // First, so that a wake that throws does not keep the places it found no way to into the next body's night.
            parts.run(() -> sleep.ownerInBed(false));
            parts.run(() -> sleep.wake(body));
            parts.run(() -> meal.interrupt(body));
            parts.run(work::pause);
            logWhatWouldNotStop("for its new body", parts);
        }

        private void logWhatWouldNotStop(String when, TickParts parts) {
            try {
                parts.finish();
            } catch (RuntimeException wouldNotStop) {
                new TickParts().run(() -> say(when + ", something would not stop: " + wouldNotStop));
            }
        }

        @Override
        public void leavingWithItsArea(Standing stood, MannequinBody body) {
            // Each on its own, and none of them keeps the body from being let go: it has left the world already.
            TickParts parts = new TickParts();
            parts.run(() -> {
                if (stance.isFollowing() && !work.hasErrand()) {
                    steering.whyOutOfReach(owner.location())
                            .ifPresent(why -> noWay.leftBehind(stood.at(), why));
                }
            });
            parts.run(() -> meal.interrupt(body.mannequin()));
            parts.run(work::pause);
            // Up from its sleep. The bed was given back as the chunk unloaded (BedMarkUpkeep): nothing is written now.
            parts.run(() -> sleep.ownerInBed(false));
            parts.run(() -> sleep.wake(body.mannequin()));
            logWhatWouldNotStop("as its area unloaded", parts);
        }

        @Override
        public void lettingGo(MannequinBody gone) {
            // First: a death ends the trouble also if something below throws.
            bodyReset.startOver();
            asksToBeReplaced = false;
            Mannequin body = gone.mannequin();
            TickParts parts = new TickParts();
            parts.run(() -> tellDeath(body));
            parts.run(() -> sleep.ownerInBed(false));
            parts.run(() -> sleep.wake(body));
            parts.run(() -> meal.interrupt(body));
            parts.run(work::died);
            parts.finish();
        }
    }
}
