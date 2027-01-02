package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.DragImage;
import dev.hallonia.spike.core.EachTried;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.KeptIds;
import dev.hallonia.spike.core.KeptIdsFile;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.LevelledLog;
import dev.hallonia.spike.core.MemberMaker;
import dev.hallonia.spike.core.OpenedDoors;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.Plural;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.PutAwayLines;
import dev.hallonia.spike.core.RecordShadow;
import dev.hallonia.spike.core.SecondLoginNotes;
import dev.hallonia.spike.core.SessionListener;
import dev.hallonia.spike.core.SessionLog;
import dev.hallonia.spike.core.SessionWords;
import dev.hallonia.spike.core.StartMode;
import dev.hallonia.spike.core.EarlierDataFolder;
import dev.hallonia.spike.core.LinkSafeKeptIds;
import dev.hallonia.spike.core.VisitOperatorRights;
import dev.hallonia.spike.core.loop.DecisionLines;
import dev.hallonia.spike.core.loop.OwnerLine;
import dev.hallonia.spike.paper.body.MobHunting;
import dev.hallonia.spike.paper.companion.StartingItems;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.owner.SeatedOwner;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.player.PlayerOwner;
import dev.hallonia.spike.paper.settings.CompanionSettingsFile;
import dev.hallonia.spike.paper.world.CompanionDoors;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.Configuration;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * Companions for the players of a server: everyone who joins gets one. Made for the visual demo, which its name is
 * from, and since the normal start (docs/design/normal-start.md) what an ordinary server runs too; {@link StartMode}
 * says which, and the demo alone changes the server for its testers. Constructing it changes nothing on the server;
 * {@link #start()} wires it in.
 *
 * <p>Who has which companion, and what a throw from one does, is the core's {@link CompanionSession}, the same one the
 * NeoForge mod uses. This is Paper's side of it: the handlers, the companions' maker, the server's log and the AI loop
 * told of each companion; and what is the plugin's alone, the operator rights, the settings, the command and screens.
 *
 * @platform.paper session-trouble: What a companion threw is one severe line of the server's log, with its stack trace;
 *     what the session does about it is the core's.
 * @platform.paper join-operator-rights: VisitOperatorRights gives a joining tester operator rights for the visit, only
 *     in the demo and on a server that listens on this machine only, and takes them back on quit, at the stop and at
 *     the next start.
 * @platform.paper join-settings: The plugin's settings file is read at the start (CompanionSettingsFile), the
 *     kept-place minutes among them.
 * @platform.paper second-login-cause: A leave caused by a second login of the same account is told by a
 *     PlayerKickEvent handler (onKick) at MONITOR priority, cancelled events ignored, whose cause is
 *     PlayerKickEvent.Cause.DUPLICATE_LOGIN: the player's id is noted (SecondLoginNotes) and the quit that follows is
 *     the session's leftForSecondLogin; the note goes at that quit and at the id's next join. Read: the cause is in the
 *     Paper API (26.3 build 273, PlayerKickEvent$Cause), and the game's PlayerList#disconnectAllPlayersWithProfile
 *     disconnects each earlier login of the id, then ServerLoginPacketListenerImpl#tick keeps the new login in the
 *     state WAITING_FOR_DUPE_DISCONNECT until none is in the world, so the old login's quit comes before the new join.
 *     Not confirmed: that Paper's patched disconnect fires the kick event with that cause before the quit event; its
 *     server sources were not in the Gradle cache. Not tested headless (no client); a manual case.
 * @platform.paper session-events: PlayerJoinEvent and PlayerQuitEvent handlers of this listener, a scheduler task
 *     every tick (per-tick) and the plugin's disable, which ends every companion (removeAll).
 * @platform.paper running-server: The plugin is enabled once the server exists, so the demo is made with it at hand.
 */
final class DemoMode implements Listener, CompanionRoster {
    /**
     * The name the demo gives each companion it makes, on join and on {@code /companion fresh}: defined here, where
     * companions are made, and read only by the makers. Every other part gets the name from what it holds: the
     * companion, their worker, or the name it was made with (known issue M8).
     */
    static final String COMPANION_NAME = "Ranger";
    /** The file, in the record folder, that holds the ids of the players this demo made operators. */
    static final String RIGHTS_RECORD = "operator-rights-given.txt";
    private static final SessionWords WORDS = new SessionWords(COMPANION_NAME, "HALLONIA|demo|", JoinLines::welcome);
    private final Plugin plugin;
    /** 127.0.0.0 to 127.255.255.255, written out in full: the addresses that never leave the machine. */
    private static final Pattern LOOPBACK_IPV4 = Pattern.compile("127(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}");

    /**
     * The players' companions, and where each stood when their owner left (the Epic 0 design, decision 38). In memory
     * only: a restart forgets them, and the first join after one is near the owner.
     */
    private final CompanionSession<PlayerOwner, DemoCompanion> session;
    /**
     * The players on the server now, by id, from their join to their quit. It only finds the player for an id, so that
     * a right is given and taken back through the player object the join gave. Who holds a right the demo gave is not
     * read here: {@link #operators} answers that from its record and its memory.
     */
    private final Map<UUID, Player> playersPresent = new HashMap<>();
    /** Owners whose login waits for a left-over body to be out: their record stays open until it is joined. */
    private final Set<UUID> loginsWaiting = new HashSet<>();
    /** The rule for the operator rights given for a visit, with its kept record. */
    private final VisitOperatorRights operators;
    private final RequestScreens requests;
    private final LifeBooks books;
    private final CompanionCommand command;
    private final StartMode mode;
    private final boolean testersAreOperators;
    private final boolean recordFolderIsALink;
    private final CompanionSettings settings;
    /** Who was kicked for a second login and has not quit or joined since: how their leave is told apart. */
    private final SecondLoginNotes kicked = new SecondLoginNotes();
    /** The owners' companions' records, in the one way this demo was made with ({@link RecordUse}). */
    private final OwnerRecords records;
    /** A seam of the checks: what is done before each welcome, so that one can throw. */
    private Runnable beforeWelcome = () -> { };
    /** The seat each companion sits in: the login in it is the player a record is written to, never one kept before. */
    private final Map<UUID, OwnerSeat<PlayerOwner>> seats = new HashMap<>();
    /** The doors and gates its companions open on their way, and close again. */
    private final CompanionDoors doors = new CompanionDoors();

    /**
     * A demo the AI loop is not told of: the checks' own demos, which must not become the loop's candidates. Which way
     * it uses the owners' records ({@link RecordUse}) is always said by the caller; there is no default.
     */
    DemoMode(Plugin plugin, HeldBodies held, BedMarks beds, Path recordFolder, RecordUse use) {
        this(plugin, held, beds, LoopCompanions.NONE, recordFolder, use);
    }

    /**
     * A demo that tells the AI loop of every companion it makes and ends, with the default settings and the system
     * clock. {@code recordFolder} is where it keeps the record of the operator rights it gives: the plugin's data
     * folder in play, a folder of the check's own in a check. One record serves one demo on one server: two sharing a
     * folder would take back each other's rights.
     */
    DemoMode(Plugin plugin, HeldBodies held, BedMarks beds, LoopCompanions loop, Path recordFolder, RecordUse use) {
        this(plugin, held, beds, loop, CompanionSettings.DEFAULTS, InstantSource.system(), recordFolder, use);
    }

    /**
     * As above, with the companion's settings and a clock for the time away between a quit and a join (decision 38).
     */
    DemoMode(Plugin plugin, HeldBodies held, BedMarks beds, LoopCompanions loop, CompanionSettings settings,
             InstantSource clock, Path recordFolder, RecordUse use) {
        this(plugin, companionsOf(plugin, held, beds, StartMode.DEMO), loop, settings, clock, recordFolder, use);
    }

    /**
     * As above, with the maker of its companions and the way it uses their records, chosen here and nowhere else. The
     * demo, as every constructor the checks use makes it; {@link #withSettingsFile} is told which start it is.
     */
    DemoMode(Plugin plugin, StoredPackMaker maker, LoopCompanions loop, CompanionSettings settings,
             InstantSource clock, Path recordFolder, RecordUse use) {
        this(plugin, loop, settings, clock, recordFolder, wayOf(use, plugin, maker), StartMode.DEMO);
    }

    private DemoMode(Plugin plugin, LoopCompanions loop, CompanionSettings settings, InstantSource clock,
                     Path recordFolder, Way way, StartMode mode) {
        this.mode = mode;
        this.records = way.records();
        this.settings = settings;
        this.plugin = plugin;
        this.requests = new RequestScreens(plugin, loop, this);
        this.books = new LifeBooks(plugin, this, loop, settings);
        this.session = new CompanionSession<>(
                new SessionWords(WORDS.name(), WORDS.linePrefix(), this::welcomeAfterTheSeam),
                closingScreensFirst(way.maker()), new JoinRule(settings, clock), recorded(telling(loop)),
                logOf(plugin), settings.secondLoginWait(), clock);
        this.command = new CompanionCommand(this, requests, loop, mode, COMPANION_NAME,
                settings.bookShowsPlacesAndWords());
        loop.leavesBy(this::leaveFor);
        loop.returnsBy(this::returnFor);
        // No right is given where the record that must take it back would be written through a link.
        this.recordFolderIsALink = EarlierDataFolder.isOrHoldsALink(recordFolder, RIGHTS_RECORD);
        this.testersAreOperators = mode == StartMode.DEMO && listensOnThisMachineOnly(Bukkit.getIp())
                && !recordFolderIsALink;
        this.operators = new VisitOperatorRights(testersAreOperators, rightsRecord(recordFolder),
                new OperatorRightsById(playersPresent::get), operatorLines(plugin, Level.INFO),
                operatorLines(plugin, Level.WARNING));
    }

    /** One way of using the owners' records: where they are, and the maker that goes with them. */
    private record Way(OwnerRecords records, MemberMaker<PlayerOwner, DemoCompanion> maker) {
    }

    /** The one place that asks the release toggle. */
    private static Way wayOf(RecordUse use, Plugin plugin, StoredPackMaker maker) {
        return switch (use) {
            case SHADOW -> new Way(new ShadowRecords(plugin), maker);
            case LIVE -> {
                LiveRecords live = new LiveRecords(plugin);
                yield new Way(live, live.readBefore(maker));
            }
        };
    }

    private String welcomeAfterTheSeam(String name) {
        beforeWelcome.run();
        return JoinLines.welcome(name, CompanionCommand.help(mode));
    }

    /**
     * What the plugin's start makes, in the {@code mode} it was started in: the companion's settings read from the
     * plugin's settings file ({@link CompanionSettingsFile}), each line about a refused value or an unknown key to
     * {@code log}; its record of the operator rights it gives in {@code recordFolder}; its owners' records in the way
     * {@code use} says ({@link RecordUse}): live for the plugin's own start ({@link CompanionPlugin}).
     */
    static DemoMode withSettingsFile(Plugin plugin, HeldBodies held, BedMarks beds, LoopCompanions loop,
                                     Configuration settingsFile, Consumer<String> log, InstantSource clock,
                                     Path recordFolder, RecordUse use, StartMode mode) {
        return new DemoMode(plugin, loop, CompanionSettingsFile.read(settingsFile, log), clock, recordFolder,
                wayOf(use, plugin, companionsOf(plugin, held, beds, mode)), mode);
    }

    /**
     * The maker play uses. Each companion's bodies' ids go in {@code held}, and the beds they lie in in {@code beds},
     * the plugin's one set of each; what a companion does is a line of the server's log.
     */
    static CompanionMaker companionsOf(Plugin plugin, HeldBodies held, BedMarks beds, StartMode mode) {
        return new CompanionMaker(held, beds, COMPANION_NAME, WORDS.linesTo(logOf(plugin)), StartingItems.of(mode));
    }

    /**
     * The maker, but a companion is replaced only after its screens are closed: every open screen of its pack and the
     * owner's request screen for it. That is before anything moves and before its body goes, so that a click on a
     * screen cannot put the owner's items in a pack nobody has. Each companion made is told of the request screens, to
     * close them itself as it leaves by itself ({@link DemoCompanion#startsToLeave}), and given its part in the doors.
     */
    private MemberMaker<PlayerOwner, DemoCompanion> closingScreensFirst(MemberMaker<PlayerOwner, DemoCompanion> maker) {
        return new MemberMaker<>() {
            @Override
            public DemoCompanion make(OwnerSeat<PlayerOwner> seat) {
                return toldOfTheServer(maker.make(seat));
            }

            @Override
            public GoneOn goesOn(PlayerOwner newLogin, DemoCompanion inMemory) {
                return maker.goesOn(newLogin, inMemory);
            }

            @Override
            public Optional<Replacement<DemoCompanion>> makeInPlaceOf(OwnerSeat<PlayerOwner> seat,
                                                                      DemoCompanion old) {
                old.closeScreens(requests);
                Optional<Replacement<DemoCompanion>> next = maker.makeInPlaceOf(seat, old);
                next.ifPresent(made -> toldOfTheServer(made.member()));
                return next;
            }

            @Override
            public DemoCompanion makeFresh(OwnerSeat<PlayerOwner> seat, DemoCompanion old) {
                old.closeScreens(requests);
                return toldOfTheServer(maker.makeFresh(seat, old));
            }

            @Override
            public Optional<Staged> stage(DemoCompanion next, DemoCompanion old) {
                return maker.stage(next, old);
            }
        };
    }

    private DemoCompanion toldOfTheServer(DemoCompanion made) {
        made.askedThrough(requests, settings.secondLoginWait());
        made.opensDoorsOf(doors);
        return made;
    }

    /** The AI loop, told of each companion made, ended, waiting, put away and back. */
    private static SessionListener<PlayerOwner, DemoCompanion> telling(LoopCompanions loop) {
        return new SessionListener<>() {
            @Override
            public void made(UUID ownerId, DemoCompanion companion, OwnerSeat<PlayerOwner> seat, Made how) {
                loop.made(ownerId, seat.login().player().getName(), companion, new SeatedOwner(seat), switch (how) {
                    case JOINED -> DecisionLines.Made.JOINED;
                    case FRESH -> DecisionLines.Made.FRESH;
                    case REPLACED -> DecisionLines.Made.REPLACED;
                });
            }

            @Override
            public void ended(UUID ownerId, Ended how) {
                loop.ended(ownerId, switch (how) {
                    case LEFT -> DecisionLines.Ended.LEFT;
                    case FRESH -> DecisionLines.Ended.FRESH;
                    case REPLACED -> DecisionLines.Ended.REPLACED;
                    case SERVER_STOP -> DecisionLines.Ended.SERVER_STOP;
                });
            }

            @Override
            public void waits(UUID ownerId) {
                loop.waits(ownerId);
            }

            @Override
            public void isBack(UUID ownerId) {
                loop.isBack(ownerId);
            }

            @Override
            public void isPutAway(UUID ownerId, long number) {
                loop.isPutAway(ownerId, number);
            }

            @Override
            public void cameBack(UUID ownerId) {
                loop.cameBack(ownerId);
            }

            @Override
            public void didNotCome(UUID ownerId, PlayerOwner owner, KnownError why) {
                loop.didNotCome(ownerId, owner.player().getName(), why);
            }

            @Override
            public void leftWithNobody(UUID ownerId) {
                loop.leftWithNobody(ownerId);
            }
        };
    }

    /**
     * Notes each companion's seat and attaches the door of its owner's record to its pack, then tells the listener it
     * wraps. Nothing here may throw into the session: a throw is logged, with a bound, and the listener is told all
     * the same.
     */
    private SessionListener<PlayerOwner, DemoCompanion> recorded(SessionListener<PlayerOwner, DemoCompanion> inner) {
        return new SessionListener<>() {
            @Override
            public void made(UUID ownerId, DemoCompanion companion, OwnerSeat<PlayerOwner> seat, Made how) {
                try {
                    seats.put(ownerId, seat);
                    companion.pack().attach((incoming, displaced, move) -> records.refusal(ownerId,
                            presentLogin(ownerId).filter(login -> of(ownerId) == companion), companion, incoming,
                            displaced, move));
                    companion.pack().standsStillWhile(() -> of(ownerId) == companion
                            ? records.standstill(ownerId, presentLogin(ownerId)) : Optional.empty());
                } catch (RuntimeException threw) {
                    records.log().once("seat", "the record could not note a companion: " + threw);
                }
                inner.made(ownerId, companion, seat, how);
            }

            @Override
            public void ended(UUID ownerId, Ended how) {
                seats.remove(ownerId);
                records.companionEnded(ownerId);
                books.ended(ownerId);
                inner.ended(ownerId, how);
            }

            @Override
            public void waits(UUID ownerId) {
                inner.waits(ownerId);
            }

            @Override
            public void isBack(UUID ownerId) {
                inner.isBack(ownerId);
            }

            @Override
            public void isPutAway(UUID ownerId, long number) {
                inner.isPutAway(ownerId, number);
            }

            @Override
            public void cameBack(UUID ownerId) {
                inner.cameBack(ownerId);
            }

            @Override
            public void didNotCome(UUID ownerId, PlayerOwner owner, KnownError why) {
                inner.didNotCome(ownerId, owner, why);
            }

            @Override
            public void leftWithNobody(UUID ownerId) {
                inner.leftWithNobody(ownerId);
            }
        };
    }

    /** For the checks of the shadow, whose demos have one. */
    private ShadowRecords shadows() {
        if (records instanceof ShadowRecords shadows) {
            return shadows;
        }
        throw new IllegalStateException("this demo's records are no shadows");
    }

    /** For the checks, before an owner joins: {@link ShadowRecords#seams}. */
    void shadowSeams(UnaryOperator<RecordShadow.Target> through, long bound, Consumer<String> lines) {
        shadows().seams(through, bound, lines);
    }

    /** For the checks of a live demo, before an owner joins: {@link LiveRecord.Seams}, and one before the welcome. */
    void liveSeams(LiveRecord.Seams seams, Runnable newBeforeWelcome) {
        if (!(records instanceof LiveRecords live)) {
            throw new IllegalStateException("this demo's records are not live");
        }
        live.seams(seams);
        beforeWelcome = newBeforeWelcome;
    }

    /** For the checks: what this owner's shadow has cost so far; null if it has none. */
    RecordShadow.Cost shadowCost(UUID ownerId) {
        return shadows().cost(ownerId);
    }

    /** For the checks: what this owner's pack in memory takes of the record; -1 if they have no companion. */
    long recordCounted(UUID ownerId) {
        DemoCompanion companion = session.companionOf(ownerId).orElse(null);
        return companion == null ? -1L : records.of(ownerId).orElseThrow().counted(companion);
    }

    /** For the checks: this owner's own record, open as the demo has it; throws if they have none. */
    OwnerRecord recordForTheChecks(UUID ownerId) {
        return records.of(ownerId).orElseThrow();
    }

    /** For the checks: the bound for this owner's doors from now on. */
    void recordBoundTo(UUID ownerId, long bound) {
        records.of(ownerId).orElseThrow().boundTo(bound);
    }

    /** For the checks: how many lines of refusal the jobs of this owner's companion told, once each. */
    int recordToldByJobs(UUID ownerId) {
        return records.of(ownerId).map(OwnerRecord::toldByJobs).orElse(0);
    }

    /**
     * Writes this owner's companion's record now, to the login that sits in the seat if it is the one on the server.
     * Contained: no exception of it reaches play; an Error goes on to the caller.
     */
    @Override
    public WriteOutcome recordNow(UUID ownerId) {
        return written(ownerId, OwnerRecord::write);
    }

    @Override
    public boolean letsMoveOn(WriteOutcome before) {
        return records.letsMoveOn(before);
    }

    /** One of the writes of an {@link OwnerRecord}. */
    @FunctionalInterface
    private interface RecordWrite {
        WriteOutcome of(OwnerRecord record, Player player, DemoCompanion companion);
    }

    /** Skipped if there is nobody to write to. */
    private WriteOutcome written(UUID ownerId, RecordWrite write) {
        try {
            Player player = presentLogin(ownerId).orElse(null);
            DemoCompanion companion = of(ownerId);
            if (player == null || companion == null) {
                return WriteOutcome.SKIPPED;
            }
            return records.of(ownerId).map(record -> write.of(record, player, companion))
                    .orElse(WriteOutcome.SKIPPED);
        } catch (RuntimeException threw) {
            records.log().once("record-now", "the record could not be written: " + threw);
            return WriteOutcome.FAILED;
        }
    }

    /** The login that is on the server and sits in the seat of this owner's companion; empty if it is not the same. */
    private Optional<Player> presentLogin(UUID ownerId) {
        OwnerSeat<PlayerOwner> seat = seats.get(ownerId);
        return Optional.ofNullable(playersPresent.get(ownerId))
                .filter(player -> seat != null && seat.login().player() == player);
    }

    /**
     * Whether this owner's companion's pack may take anything in and hand anything over ({@link OwnerRecords#isOpen}).
     * Always so where the records are shadows. Why a companion stands still is another question, asked of its pack
     * ({@link CompanionPack#standstill}).
     */
    boolean recordIsOpen(UUID ownerId) {
        return records.isOpen(ownerId, presentLogin(ownerId));
    }

    /** For the checks: whether a try to lift this owner's freeze still waits for its answer to be taken. */
    boolean aTryIsUnderWay(UUID ownerId) {
        return records.of(ownerId)
                .filter(record -> record instanceof LiveRecord live && live.aTryIsUnderWay()).isPresent();
    }

    @Override
    public boolean isThePresentLogin(org.bukkit.entity.HumanEntity who) {
        return playersPresent.get(who.getUniqueId()) == who;
    }

    @Override
    public boolean ownsPack(org.bukkit.entity.HumanEntity who, CompanionPack pack) {
        DemoCompanion companion = session.companionOf(who.getUniqueId()).orElse(null);
        return companion != null && companion.pack() == pack && isThePresentLogin(who)
                && presentLogin(who.getUniqueId()).isPresent();
    }

    @Override
    public WriteOutcome moveUnderWay(UUID ownerId) {
        records.of(ownerId).ifPresent(OwnerRecord::beginClick);
        return recordNow(ownerId);
    }

    @Override
    public WriteOutcome dragUnderWay(UUID ownerId, DragImage<ItemStack> image) {
        records.of(ownerId).ifPresent(record -> record.beginDrag(image));
        return recordNow(ownerId);
    }

    @Override
    public void clickEnded(UUID ownerId) {
        if (records.of(ownerId).map(OwnerRecord::endClick).orElse(false)) {
            recordNow(ownerId);
        }
    }

    @Override
    public void moveEnded(UUID ownerId) {
        if (records.of(ownerId).map(OwnerRecord::endMove).orElse(false)) {
            recordNow(ownerId);
        }
    }

    /**
     * What an owner's quit and the plugin's stop do before the leave (section 3 of the page): the pack is settled, the
     * record is written for the last time, and it is over with this login, whether or not they have a companion.
     */
    private void settleAndRecord(UUID ownerId, boolean closeScreens) {
        if (playersPresent.containsKey(ownerId)) {
            try {
                session.companionOf(ownerId).ifPresent(companion -> writeForTheLastTime(ownerId, companion,
                        closeScreens));
            } finally {
                records.ends(ownerId);
            }
        }
    }

    /**
     * Settled, the move under way ended, then written, each also if the one before it throws an Error: what the
     * settling gave the owner must leave the record, and what a move only began must not be in it.
     */
    private void writeForTheLastTime(UUID ownerId, DemoCompanion companion, boolean closeScreens) {
        EachTried.all(List.of(
                () -> settle(ownerId, companion, closeScreens),
                () -> moveEnded(ownerId),
                () -> written(ownerId, OwnerRecord::writeLast)));
    }

    /**
     * The pack is tidied now, unless its record is frozen; the tidying a click queued is called off, and a meal ends.
     * Contained.
     */
    private void settle(UUID ownerId, DemoCompanion companion, boolean closeScreens) {
        try {
            if (closeScreens) {
                companion.closeScreens(requests);
            }
            if (recordIsOpen(ownerId)) {
                companion.settlesForTheRecord();
            } else {
                companion.settlesWithNothingHandedOver();
            }
        } catch (RuntimeException threw) {
            records.log().once("settle", "settling the pack before the record's last write threw: " + threw);
        }
    }

    /** The server's log: an error's line as a warning, and what a companion threw as severe, with its stack trace. */
    private static SessionLog logOf(Plugin plugin) {
        return new LevelledLog(line -> plugin.getLogger().info(line), line -> plugin.getLogger().warning(line),
                (line, trouble) -> plugin.getLogger().log(Level.SEVERE, line, trouble));
    }

    /** The companion's settings this demo was made with. */
    CompanionSettings settings() {
        return settings;
    }

    /**
     * The line the plugin logs when the demo is ready, saying where a companion appears on joining; with the setting at
     * 0, that the place they stood is never used.
     */
    static String readyLine(CompanionSettings settings) {
        String start = "HALLONIA|demo|ready: join and a companion appears beside you";
        if (settings.keptPlaceMinutes() == 0) {
            return start + ", never where they stood when you left (companion.kept-place-minutes is 0)";
        }
        return start + ", or where they stood when you left if that is within " + JoinRule.WITHIN_BLOCKS
                + " blocks and you left less than " + Plural.of(settings.keptPlaceMinutes(), "minute") + " ago";
    }

    /**
     * The line the plugin logs after the ready line, saying what a leave caused by a second login does; with the
     * setting at 0, that it is an ordinary leave.
     */
    static String secondLoginLine(CompanionSettings settings) {
        String start = "HALLONIA|demo|second-login: a leave caused by a second login of the same account ";
        if (settings.secondLoginWaitSeconds() == 0) {
            return start + "is an ordinary leave (companion.second-login-wait-seconds is 0)";
        }
        return start + "keeps the companion for up to " + Plural.of(settings.secondLoginWaitSeconds(), "second")
                + " (companion.second-login-wait-seconds)";
    }

    /**
     * Of the pack's window, of what a dispenser brings, of a used totem and of the Book of Life, as the plugin registers
     * them; the checks register these.
     */
    List<Listener> packListeners() {
        return List.of(new PackScreens(plugin, this, requests), new PackRecordEvents(this, records.log()),
                new DispensedArmour(this), new UsedTotems(this), books);
    }

    /**
     * Registers the listeners and, in the demo alone, makes every world peaceful. The operator rights a stop left
     * behind are taken back before there is a demo: {@link #takeBackRightsLeftFromAStop}.
     */
    void start() {
        if (mode == StartMode.DEMO) {
            prepareTheServerForTesters();
        }
        Bukkit.getPluginManager().registerEvents(requests, plugin);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(doors, plugin);
        packListeners().forEach(listener -> Bukkit.getPluginManager().registerEvents(listener, plugin));
        if (SavingSetting.isDisabledNow()) {
            plugin.getLogger().warning("HALLONIA|record|saving is disabled (players.disable-saving): what a"
                    + " companion carries is written into each player, but the game does not save it");
        }
        Bukkit.getPluginManager().registerEvents(new MobHunting(), plugin);
    }

    /** What a server somebody plays on must never have done to it by a plugin's start. */
    private void prepareTheServerForTesters() {
        if (!testersAreOperators) {
            plugin.getLogger().warning(recordFolderIsALink
                    ? "HALLONIA|demo|the record's folder or file is a link, so players are not made operators"
                    : "HALLONIA|demo|server-ip is not this machine only, so players are not made operators");
        }
        // Looking needs no monsters. The mob command raises the difficulty when a fight is wanted.
        Bukkit.getWorlds().forEach(world -> world.setDifficulty(Difficulty.PEACEFUL));
    }

    /**
     * Reconciling: every id in the record is a right the demo gave and did not take back, because the server was
     * stopped without a quit or the plugin's stop. Each is taken back, whatever the server listens on now, the player
     * online or not. The plugin's start calls this before anything else, in a normal start too, so that nothing which
     * fails after it can leave a right behind: it needs the record's folder, the log and the game's operator list, and
     * no settings and no demo. The plugin is enabled while the server loads its worlds, before its first tick, and a
     * joining player is only handled in a tick (MinecraftServer#loadLevel and #tickChildren in the game's source), so
     * nobody has joined yet. The rule made here finds nobody present and may give no right, and it is gone before a
     * demo over the same folder is made: one record has one owner at a time. The headless check of a hard stop calls it
     * directly; that the start calls it, and first, is shown by demo_start_check.py, which starts a server as the demo.
     */
    static void takeBackRightsLeftFromAStop(Plugin plugin, Path recordFolder) {
        new VisitOperatorRights(false, rightsRecord(recordFolder), new OperatorRightsById(nobody -> null),
                operatorLines(plugin, Level.INFO), operatorLines(plugin, Level.WARNING)).reconcile();
    }

    private static KeptIds rightsRecord(Path recordFolder) {
        return new LinkSafeKeptIds(new KeptIdsFile(recordFolder.resolve(RIGHTS_RECORD)),
                recordFolder.resolve(RIGHTS_RECORD));
    }

    /** The executor for /companion; the plugin entry point attaches it, because only it can look the command up. */
    TabExecutor command() {
        return command;
    }

    /** The request screens' listener, which {@link #start()} registers; a check hands it a screen's events itself. */
    RequestScreens requests() {
        return requests;
    }

    /** For the checks: where this owner's companion stood when the owner last left, if that is kept. */
    Optional<Location> keptPlaceOf(UUID ownerId) {
        return session.keptPlaceOf(ownerId).map(Locations::location);
    }

    @Override
    public DemoCompanion of(UUID ownerId) {
        return session.companionOf(ownerId).orElse(null);
    }

    @Override
    public Collection<DemoCompanion> all() {
        return session.all();
    }

    @Override
    public Optional<UUID> ownerOf(Mannequin body) {
        return seats.keySet().stream()
                .filter(ownerId -> session.companionOf(ownerId).filter(its -> its.hasBody(body)).isPresent())
                .findFirst();
    }

    @Override
    public boolean isHere(UUID ownerId) {
        return presentLogin(ownerId).isPresent();
    }

    /** Each owner's record on its own: an Error out of one goes on once the others are written. */
    void tick() {
        EachTried steps = new EachTried();
        steps.run(session::tick);
        steps.run(this::tickDoors);
        steps.run(requests::closeScreensOutOfReach);
        steps.run(this::closeRecordsOfLoginsThatBroughtNobody);
        steps.run(() -> books.tick(List.copyOf(seats.keySet()).stream().flatMap(id -> presentLogin(id).stream())));
        // After the session's tick, so it sees every pick-up, craft, meal and replacement; the game saves players
        // later in the tick (page, fact P1). Apart from the companion's own tick: a frozen record is tried again
        // here while its companion is dead, put away or in an area that is not loaded.
        for (UUID ownerId : List.copyOf(seats.keySet())) {
            steps.run(() -> moveEnded(ownerId));
            steps.run(() -> written(ownerId, OwnerRecord::writeSettled));
        }
        steps.passOn();
    }

    /** After the companions have walked, and also with none: a door closes behind one that is gone. */
    private void tickDoors() {
        Map<UUID, Position> owners = new HashMap<>();
        List<OpenedDoors.Companion> companions = new ArrayList<>();
        seats.keySet().forEach(ownerId -> {
            presentLogin(ownerId).ifPresent(login -> owners.put(ownerId, Locations.position(login.getLocation())));
            session.companionOf(ownerId).flatMap(companion -> companion.onTheirWay(ownerId))
                    .ifPresent(companions::add);
        });
        doors.tick(owners, companions);
    }

    /** The login that waited for a body to be out is now joined or gone: the record is closed if nobody came. */
    private void closeRecordsOfLoginsThatBroughtNobody() {
        for (UUID ownerId : List.copyOf(loginsWaiting)) {
            if (!session.loginWaits(ownerId)) {
                loginsWaiting.remove(ownerId);
                if (session.companionOf(ownerId).isEmpty()) {
                    records.nobodyCame(ownerId);
                }
            }
        }
    }

    /**
     * True if the server listens on this machine only. {@code serverIp} is the server-ip setting; left
     * empty, a server listens on every network the machine has. Only an address written out in full counts.
     * A name is looked up by the machine before the server binds to it and can resolve to anywhere: that
     * goes for 127.0.0.1.example.org, and for localhost too, which a hosts file can point at a network card.
     *
     * <p>This cannot see a tunnel or a proxy on this machine that passes other people's connections on to
     * the server. Do not run one beside the demo.
     */
    static boolean listensOnThisMachineOnly(String serverIp) {
        return serverIp.equals("::1") || LOOPBACK_IPV4.matcher(serverIp).matches();
    }

    /** Called by the shield rule: a blocked hit takes no health, so the companion's own log would miss it. */
    void noteBlocked(Mannequin body, double damage) {
        session.all().stream()
                .filter(companion -> companion.hasBody(body))
                .forEach(companion -> companion.noteBlocked(damage));
    }

    /** Where the rule's lines go. They give counts only, never a player's name or id. */
    private static Consumer<String> operatorLines(Plugin plugin, Level level) {
        return line -> plugin.getLogger().log(level, "HALLONIA|demo|operators|" + line);
    }

    /**
     * Called when the plugin stops. A server stops its plugins before it lets its players go, so no quit
     * event comes for whoever is still online: their companions end here, and every operator right the demo gave,
     * the player online or not. Each step is tried whatever the ones before it threw: no owner's last write keeps
     * another's from being made, or a right given for a visit from being taken back.
     *
     * @platform.paper plugin-stop-writes: The server disables its plugins before it saves its players, and a disabled
     *     plugin gets no events, so the last write of the record is made here (page, fact P3). Tested, with a
     *     player of the game's own online, live record: stop_kill_check.py, a local run on 2026-12-27. A person at a
     *     client is a manual case.
     * @platform.neoforge plugin-stop-writes: Not built.
     */
    void removeAll() {
        EachTried steps = new EachTried();
        // Plugins stop before players are saved, and a disabled plugin gets no events: the last write is ours.
        for (UUID ownerId : List.copyOf(seats.keySet())) {
            steps.run(() -> settleAndRecord(ownerId, true));
        }
        steps.run(session::stopping);
        steps.run(doors::stop); // After the bodies are gone, which would keep a door open.
        steps.run(loginsWaiting::clear);
        steps.run(operators::stopping);
        steps.run(playersPresent::clear);
        steps.run(records::demoEnds);
        steps.passOn();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        kicked.joined(player.getUniqueId());
        playersPresent.put(player.getUniqueId(), player);
        // Operator rights let the tester use /time, /gamemode and /summon. Only in the demo, on a server nobody else
        // can reach, and only for the visit: they are taken back on quit, when the plugin stops, and at the next start
        // after a stop that took nothing back, so they do not outlive a changed setting (VisitOperatorRights).
        operators.joined(player.getUniqueId(), player.isOp());
        UUID ownerId = player.getUniqueId();
        if (records.begins(player)) {
            try {
                session.joined(ownerId, new PlayerOwner(player));
            } finally {
                if (session.companionOf(ownerId).isEmpty()) {
                    if (session.loginWaits(ownerId)) {
                        // Not yet: the join is made by a later tick, and needs the record open (issue 447).
                        loginsWaiting.add(ownerId);
                    } else {
                        records.nobodyCame(ownerId);
                    }
                }
            }
        }
    }

    /**
     * The owner's companion leaves while the owner is still here, because their AI stayed away (loop contract N15): it
     * is put away in memory with what it carries, its health and its hunger ({@link CompanionSession#putAway}), and
     * {@code /companion come} brings the same one back. Not the way out an owner's quit takes, which ends it.
     *
     * @return false if this owner has no companion
     * @platform.paper ai-leave: Its screens are closed by HumanEntity#closeInventory on each viewer; its body goes by
     *     Entity#remove and counts as gone once Entity#isValid is false. Tested headless on 5b9a205e by the put_away_
     *     checks and loop_ai_app_closed_companion_leaves_after_the_count; what the player's own client shows is a
     *     manual case.
     */
    boolean leaveFor(UUID ownerId) {
        // Beginning to leave tidies the pack and gives the owner an item, outside the tick.
        return recordedAfter(ownerId, () -> session.putAway(ownerId, new PutAwayLines(
                OwnerLine.STILL_LEAVING.text(COMPANION_NAME), OwnerLine.AI_NOT_BACK.text(COMPANION_NAME))));
    }

    @Override
    public boolean isLeaving(UUID ownerId) {
        return session.isLeaving(ownerId);
    }

    @Override
    public boolean isPutAway(UUID ownerId) {
        return session.isPutAway(ownerId);
    }

    @Override
    public boolean bringBack(UUID ownerId) {
        OptionalLong number = session.putAwayNumber(ownerId);
        return number.isPresent() && session.comeBack(ownerId, number.getAsLong());
    }

    /**
     * What the AI app's contact asks for (slice 1b): the same return as {@link #bringBack}, by the putting away's
     * number the loop took at the contact, and only if the owner is online. The session brings it back only if that
     * putting away still stands and its owner is not waiting for a second login; otherwise nothing is done, and the
     * request is used up all the same.
     *
     * @platform.paper ai-return: Called on the main server thread by the loop's once-a-second question (a repeating
     *     BukkitScheduler task); the player is online if the demo holds them from PlayerJoinEvent to PlayerQuitEvent.
     *     Tested in a local full run at ff9f3a9c (2026-12-27): the six back_when_ai_app_talks_ checks pass.
     */
    boolean returnFor(UUID ownerId, long number) {
        return playersPresent.containsKey(ownerId) && session.comeBack(ownerId, number);
    }

    /**
     * The old companion's errand ends early and its backlog is forgotten; the new one is made beside its owner, with
     * the old one's pack, worn and held items, and no new kit ({@link CompanionSession#fresh}).
     */
    @Override
    public DemoCompanion makeFresh(Player owner) {
        // What the pack has no room for, as of a meal cut short, goes to the owner or beside them, outside the tick.
        return recordedAfter(owner.getUniqueId(),
                () -> session.fresh(owner.getUniqueId(), new PlayerOwner(owner)));
    }

    /**
     * A call that can give the owner an item outside the tick, and then the write of their record, also if the call
     * threw: what it gave is theirs by then, and a save before the next tick would have it twice. The call's throw goes
     * on to the caller; one of the write is added to it as suppressed and does not hide it. That is so for an Error of
     * the write too: after an exception of the call it is only in that exception's suppressed ones, so the caller
     * catches an exception. With no throw of the call it goes on by itself.
     */
    private <T> T recordedAfter(UUID ownerId, Supplier<T> call) {
        List<T> answer = new ArrayList<>(1);
        EachTried.all(List.of(() -> answer.add(call.get()), () -> recordNow(ownerId)));
        return answer.getFirst();
    }

    /**
     * The last word on a kick, so a cancelled one is ignored: a kick for a second login is noted, and the quit that
     * follows is that kind of leave. Nothing else is done here. The note is by the owner's id, so where the records are
     * live a kick of a login that is over is none ({@link OwnerRecords#isOver}): it would mark the present one's quit.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKick(PlayerKickEvent event) {
        if (event.getCause() == PlayerKickEvent.Cause.DUPLICATE_LOGIN && !records.isOver(event.getPlayer())) {
            kicked.kickedForSecondLogin(event.getPlayer().getUniqueId());
        }
    }

    /**
     * The operator rights are taken back and the player forgotten first, for both kinds of leave. The last write and
     * the leave come also after an Error before them, with the records in shadow as well; their quit differs in that
     * alone from before there were live ones.
     *
     * <p>Where the records are live, a quit of a login that has no record any more ends nobody's session
     * ({@link OwnerRecords#isOver}): what is there is another login's, or waits for one. If that very player is still
     * counted as present, as after a join whose record could not be set up, only that is cleared up.
     *
     * @platform.paper quit-event-writes: PlayerQuitEvent comes before the game saves the player, with the window
     *     already closed, so the record's last write is made here (page, fact P2). Tested by record_at_a_quit in
     *     server run 188 (GitHub run 53145179547 at 45427a29), five of five passes.
     * @platform.neoforge quit-event-writes: Not built.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID ownerId = player.getUniqueId();
        if (records.isOver(player)) {
            if (isThePresentLogin(player)) {
                playersPresent.remove(ownerId);
                kicked.takeAtQuit(ownerId);
                operators.left(ownerId);
            }
            return;
        }
        operators.left(ownerId);
        if (loginsWaiting.remove(ownerId)) {
            // Its join never came: the record is closed as it would have been at the join.
            records.nobodyCame(ownerId);
        }
        try {
            // The window is closed already and the game saves after this event: the last write comes before the leave.
            settleAndRecord(ownerId, false);
        } finally {
            playersPresent.remove(ownerId);
            if (kicked.takeAtQuit(ownerId)) {
                session.leftForSecondLogin(ownerId);
            } else {
                session.left(ownerId);
            }
        }
    }
}
