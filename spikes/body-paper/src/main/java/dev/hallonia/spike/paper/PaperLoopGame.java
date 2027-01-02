package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionEvents;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Triage;
import dev.hallonia.spike.core.WaitingCompanions;
import dev.hallonia.spike.core.loop.AskRule;
import dev.hallonia.spike.core.loop.DecisionLines;
import dev.hallonia.spike.core.loop.DecisionLogFile;
import dev.hallonia.spike.core.loop.Escalation;
import dev.hallonia.spike.core.loop.LifeBook;
import dev.hallonia.spike.core.loop.LifeEvent;
import dev.hallonia.spike.core.loop.LogLine;
import dev.hallonia.spike.core.loop.Loop;
import dev.hallonia.spike.core.loop.LoopGame;
import dev.hallonia.spike.core.loop.LoopSettings;
import dev.hallonia.spike.core.loop.OrderResult;
import dev.hallonia.spike.core.loop.OrderWord;
import dev.hallonia.spike.core.loop.OwnerLine;
import dev.hallonia.spike.core.loop.Snapshot;
import dev.hallonia.spike.core.loop.TypedOrder;
import dev.hallonia.spike.paper.owner.Owner;
import dev.hallonia.spike.paper.workload.EscalationRoute;
import java.time.Instant;
import java.time.InstantSource;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * The Paper side of the loop's one interface ({@link LoopGame}), and the notices from the game to the loop. A companion's
 * key is its owner's player id, as the contract's decision log names it (section 5). The companions are kept in a map
 * safe across threads, written on the main server thread and read by the listener's, which touch nothing else.
 */
final class PaperLoopGame implements LoopGame, LoopCompanions {
    private record Known(String ownerName, DemoCompanion companion, Owner owner) {
    }

    private final Plugin plugin;
    private final LoopSettings settings;
    private final DecisionLogFile logFile;
    private final BookReads books;
    private final Map<String, Known> companions = new ConcurrentHashMap<>();
    /** The companions whose owner left for a second login: known, but not online, so no candidates. */
    private final WaitingCompanions waiting = new WaitingCompanions();
    private final InstantSource clock;
    /** How a companion is put away as it leaves by itself: the demo's session, told in by {@link #leavesBy}. */
    private volatile Predicate<UUID> leaver;
    /** How one put away is brought back, by owner and number of the putting away: the demo's ({@link #returnsBy}). */
    private volatile BiPredicate<UUID, Long> returner;
    private Loop loop;

    PaperLoopGame(Plugin plugin, LoopSettings settings, DecisionLogFile logFile, InstantSource clock) {
        this.plugin = plugin;
        this.settings = settings;
        this.logFile = logFile;
        this.books = new BookReads(plugin, logFile.folder());
        this.clock = clock;
    }

    /** The loop these notices go to; set once, before the endpoint opens. */
    void tell(Loop newLoop) {
        loop = newLoop;
    }

    @Override
    public void made(UUID ownerId, String ownerName, DemoCompanion companion, Owner owner, DecisionLines.Made why) {
        companions.put(ownerId.toString(), new Known(ownerName, companion, owner));
        loop.companionMade(ownerId.toString(), why);
        companion.tellEscalationsTo(this);
    }

    @Override
    public void leavesBy(Predicate<UUID> putAway) {
        leaver = putAway;
    }

    @Override
    public void returnsBy(BiPredicate<UUID, Long> bringBack) {
        returner = bringBack;
    }

    @Override
    public void ended(UUID ownerId, DecisionLines.Ended why) {
        loop.companionEnded(ownerId.toString(), why);
        books.ended(ownerId);
        companions.remove(ownerId.toString());
        waiting.ended(ownerId.toString());
    }

    /** Known still, with all it was told, but not a candidate until the owner is back. */
    @Override
    public void waits(UUID ownerId) {
        waiting.waits(ownerId.toString());
    }

    /** A candidate again first, then the loop is told, so that an open wait call finds them when it looks. */
    @Override
    public void isBack(UUID ownerId) {
        waiting.isBack(ownerId.toString());
        loop.companionIsBack();
    }

    /** Known still, with its version and what it was delivered; the loop itself keeps it off the candidates. */
    @Override
    public void isPutAway(UUID ownerId, long number) {
        loop.companionPutAway(ownerId.toString(), number);
    }

    @Override
    public void cameBack(UUID ownerId) {
        loop.companionCameBack(ownerId.toString());
    }

    /**
     * In the decision log for every owner. The AI app is told of an owner whose companion the calls could act on, as
     * {@link #candidates} says; of another, nothing.
     */
    @Override
    public void didNotCome(UUID ownerId, String ownerName, KnownError why) {
        loop.happened(ownerId.toString(), LifeEvent.error(why));
        if (settings.drives(ownerName)) {
            loop.didNotCome(ownerId.toString(), why);
        }
    }

    @Override
    public void leftWithNobody(UUID ownerId) {
        loop.leftWithNobody(ownerId.toString());
    }

    @Override
    public AskRule.Answer ask(UUID ownerId, String typedWords, Presence presence) {
        return loop.request(ownerId.toString(), typedWords, presence);
    }

    @Override
    public void typedOrderApplied(UUID ownerId, TypedOrder order) {
        loop.typedOrderRaisedVersion(ownerId.toString(), order);
    }

    @Override
    public void broughtBackBy(UUID ownerId, TypedOrder come) {
        loop.typedReturn(ownerId.toString(), come);
    }

    /**
     * Whether an AI drives the companion is the loop's to say ({@link Loop#drives}): attached, and this the one the calls
     * act on; an AI that has gone (S0.2.4) does not. A companion the loop does not know is routed as with no AI. The
     * event for the AI is queued only if the AI still drives the companion as it is queued
     * ({@link Loop#raiseIfDriven}). The owner is asked through the loop, which writes the decision log's line for it
     * ({@link Loop#askOwner}), or here directly for a companion the loop does not know.
     */
    @Override
    public void escalated(DemoCompanion companion, CompanionEvents.Decision decision, Escalation.Raised raised) {
        Optional<String> key = keyOf(companion);
        EscalationRoute.route(companion, decision, raised, key.isPresent() && loop.drives(key.get()),
                event -> loop.raiseIfDriven(key.orElseThrow(), event),
                asked -> key.ifPresentOrElse(known -> loop.askOwner(known, asked),
                        () -> EscalationRoute.askOwner(companion, asked)));
    }

    @Override
    public void tableAnswered(DemoCompanion companion, CompanionEvents.Decision answer) {
        keyOf(companion).ifPresent(key -> loop.tableAnswered(key, answer));
    }

    @Override
    public void triaged(DemoCompanion companion, Triage.Decision answer) {
        keyOf(companion).ifPresent(key -> loop.triaged(key, answer));
    }

    @Override
    public void triagedAndRefused(DemoCompanion companion, Triage.Decision answer) {
        keyOf(companion).ifPresent(key -> loop.triagedAndRefused(key, answer));
    }

    @Override
    public void happened(DemoCompanion companion, LifeEvent event) {
        keyOf(companion).ifPresent(key -> loop.happened(key, event));
    }

    @Override
    public void tellBook(UUID ownerId, String name, boolean placesAndWords, BooleanSupplier isHere,
                         Consumer<String> owner) {
        books.tell(ownerId, name, placesAndWords, isHere, owner);
    }

    @Override
    public Optional<LifeBook.FromLog> lifeBook(UUID ownerId, String name, boolean placesAndWords) {
        return books.forTheItem(ownerId, name, placesAndWords);
    }

    /**
     * Once a second, on the main server thread, before {@link #askWhetherTimeHasPassed}: whether the AI has gone
     * (contract, section 4), asked of the core with the game's time. The core carries out each change to gone, the
     * owner's line among it. Then whether the companion it drove is to leave, as the AI stayed away (N15), and the
     * returns the AI app's contacts asked for (slice 1b). An AI gone in this second is then asked about no timer, as
     * it is no longer attached.
     */
    void askWhetherTheAiHasGone() {
        loop.askWhetherGone(now());
        loop.askWhetherToLeave();
        loop.askWhetherToReturn();
    }

    /**
     * Once a second, on the main server thread: E-06 row 13's question, asked of the core with the game's time. When
     * the interval has run out, the companion the calls act on is told time has passed, and their events table
     * decides.
     */
    void askWhetherTimeHasPassed() {
        loop.nudgeDue(now()).map(companions::get).ifPresent(known -> known.companion().workload().timePassed());
    }

    private Optional<String> keyOf(DemoCompanion companion) {
        return companions.entrySet().stream()
                .filter(entry -> entry.getValue().companion() == companion)
                .map(Map.Entry::getKey)
                .findFirst();
    }

    /**
     * @platform.paper ai-loop-orders: The AI's order is applied to the demo companion through CompanionOrders, the entry
     *     point the typed /companion command reaches, on the main server thread the scheduler hands it to. Tested headless
     *     (loop_ai_order_same_as_typed and the other loop_ai_order checks).
     */
    @Override
    public OrderResult applyOrder(String companionKey, OrderWord word, Map<String, Object> arguments) {
        return CompanionOrders.apply(known(companionKey).companion(), word, arguments, CompanionOrders.WhenRefused.AI_ORDER);
    }

    @Override
    public String tellOwner(String companionKey, OwnerLine line) {
        DemoCompanion companion = known(companionKey).companion();
        String text = line.text(companion.name());
        companion.tellOwner(text);
        return text;
    }

    /** Row 14's no-AI path, through the one place it asks the owner ({@link EscalationRoute#askOwner}). */
    @Override
    public void askOwner(String companionKey, Escalation.Asked.TheOwner asked) {
        EscalationRoute.askOwner(known(companionKey).companion(), asked);
    }

    /** The loop asks only of a candidate it has just found here, on the main server thread, which alone changes the map. */
    private Known known(String companionKey) {
        Known known = companions.get(companionKey);
        if (known == null) {
            throw new IllegalStateException("the loop asked about a companion the game does not know: " + companionKey);
        }
        return known;
    }

    /**
     * The contract allows only companions of players who are online ("Which companion a call acts on"). The demo ends a
     * companion on its owner's quit, except one that waits for a second login's owner ({@link #waits}): that one is
     * known but not a candidate, until the owner is back ({@link #isBack}) or it ends.
     */
    @Override
    public List<String> candidates() {
        return companions.entrySet().stream()
                .filter(known -> !waiting.isWaiting(known.getKey()))
                .filter(known -> settings.drives(known.getValue().ownerName()))
                .map(Map.Entry::getKey)
                .toList();
    }

    /**
     * Empty for a companion that waits for a second login's owner ({@link #waits}), as for one not known: a snapshot
     * the loop asked for just before the wait began, run just after, hands an offline owner's companion to no one.
     */
    @Override
    public Optional<Snapshot> snapshot(String companionKey) {
        if (waiting.isWaiting(companionKey)) {
            return Optional.empty();
        }
        return Optional.ofNullable(companions.get(companionKey))
                .map(known -> CompanionSnapshot.of(known.companion(), known.owner()));
    }

    @Override
    public Optional<KnownError> errorOf(String companionKey) {
        return Optional.ofNullable(companions.get(companionKey)).flatMap(known -> known.companion().error());
    }

    /**
     * @platform.paper main-thread-hand-off: BukkitScheduler#callSyncMethod runs the work on the main server thread and
     *     returns a Future; the core waits on it with its 2-second limit and cancels it after. Tested headless
     *     (loop_wait_returns_queued_request calls get_status, which hands its snapshot off). The limit running out is
     *     unit-tested on a fake only.
     */
    @Override
    public <T> Future<T> onMainThread(Callable<T> work) {
        return Bukkit.getScheduler().callSyncMethod(plugin, work);
    }

    /**
     * @platform.paper main-thread-guard: Bukkit.isPrimaryThread() says whether the calling thread is the server's main
     *     thread; the core asks it before an order of the AI's reaches the entry point (S0.2.2, criterion 9). Unit-tested
     *     on a fake (LoopOrderTest); every passing give_order in the headless checks went through it.
     */
    @Override
    public boolean isMainServerThread() {
        return Bukkit.isPrimaryThread();
    }

    @Override
    public Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    /**
     * The demo's session puts the companion away, their owner still here ({@link DemoMode#leaveFor}). With no demo to
     * do it, one line says so, and the loop, told there was nobody, knows them no more.
     */
    @Override
    public boolean leave(String companionKey) {
        Predicate<UUID> putAway = leaver;
        if (putAway == null) {
            plugin.getLogger().warning("HALLONIA|ai-loop|leave|no demo to put " + companionKey + " away; nothing done");
            return false;
        }
        return putAway.test(UUID.fromString(companionKey));
    }

    /**
     * The demo's session brings the companion back, as {@code /companion come} does ({@link DemoMode#returnFor});
     * with no demo, nothing happens.
     */
    @Override
    public boolean bringBack(String companionKey, long number) {
        BiPredicate<UUID, Long> bringBack = returner;
        return bringBack != null && bringBack.test(UUID.fromString(companionKey), number);
    }

    /**
     * Each line of the decision log, written to the day's file in the plugin's data folder ({@link DecisionLogFile}).
     */
    @Override
    public void log(LogLine line) {
        logFile.append(line);
        books.heard(line);
    }
}
