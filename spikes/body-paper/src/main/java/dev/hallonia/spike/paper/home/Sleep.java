package dev.hallonia.spike.paper.home;

import dev.hallonia.spike.core.AskedOnce.Answer;
import dev.hallonia.spike.core.BedMark;
import dev.hallonia.spike.core.BedMarks;
import dev.hallonia.spike.core.BedReach;
import dev.hallonia.spike.core.BedSide;
import dev.hallonia.spike.core.BedVerdict;
import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.GuardPosts;
import dev.hallonia.spike.core.MonsterClearance;
import dev.hallonia.spike.core.NightBeds;
import dev.hallonia.spike.core.NightSteps;
import dev.hallonia.spike.core.TickParts;
import dev.hallonia.spike.paper.owner.ProtectedPlaces;
import dev.hallonia.spike.paper.world.BlockTerrain;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.LoadedColumn;
import dev.hallonia.spike.paper.world.Workplaces;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Going to bed while the owner sleeps: in the nearest empty bed within {@link BedReach#RANGE} blocks of the owner's, if
 * the way is safe and no monster is near; else standing guard, awake, by the owner's bed (owner, 2026-12-26;
 * docs/player-heuristics.md, section 9). On guard it looks again every {@link NightBeds#LOOK_AGAIN_AFTER} ticks, and
 * goes to bed once it is safe (the owner's later answer of that day: "A, but the companion can ONLY sleep in beds"). It
 * walks to a cell beside the bed and lies down from there; it is never put on a bed from across the room
 * (docs/lie-down-in-a-bed-design.md, D1 to D5).
 *
 * <p>What it is doing now ({@link Doing}), and what comes after it:
 *
 * <table>
 *   <caption>The night, state by state; each state has one method</caption>
 *   <tr><th>Now</th><th>Next</th></tr>
 *   <tr><td>NOTHING, a round of beds open ({@link #chooseBed})</td><td>TO_BED: a good bed. No bed: the round is over.
 *       It waits, still, on a tick on which another companion scans</td></tr>
 *   <tr><td>TO_BED ({@link #walkToBed})</td><td>ASLEEP: it got there. NOTHING: no way, a monster near, the move
 *       refused, stuck, the bed taken, broken or turned, or its owner may not use it; that bed is left out, and after
 *       four the round is over ({@link NightBeds})</td></tr>
 *   <tr><td>ASLEEP</td><td>NOTHING: its bed is gone, or it was moved</td></tr>
 *   <tr><td>NOTHING, the round over ({@link #choosePost})</td><td>TO_POST, with a post or, for want of one, where it
 *       stands</td></tr>
 *   <tr><td>TO_POST ({@link #guard})</td><td>ON_GUARD: it got there. TO_POST, the next one: no way to it, or it was
 *       built over</td></tr>
 *   <tr><td>ON_GUARD ({@link #guard})</td><td>NOTHING, with a new round: a look found a good bed. TO_POST: its post was
 *       built over, or it was pushed off and has no way back</td></tr>
 *   <tr><td>any</td><td>NOTHING: a fight, its body gone, or the owner up ({@link #wake})</td></tr>
 * </table>
 *
 * <p>What it knows of this night (the bed it set off for, the beds and posts that failed) outlives a fight and is
 * forgotten only when the owner gets up ({@link #ownerInBed}). So after a fight it goes on to the same bed, without a
 * scan while that bed is still good, and a guard goes back on guard. It looks for a bed only as it stands on guard: a
 * fight or a walk is not interrupted by a look, and the time to the next look starts anew as it is back on guard.
 *
 * <p>It is asleep, and so in the sleeping pose, only in a bed whose mark it holds: {@link #lieDown} is the one place
 * that begins it, after the mark is taken, and each tick ends it if the mark no longer stands.
 *
 * <p>It lies only in a bed its owner may use (issue 511, decision 14): the other plugins are asked in the owner's name
 * once it stands beside the bed and is about to lie down ({@link #ownerMayUseTheBed}), and at no other time. A bed that
 * is refused is left out for the night, as one with no way to it is.
 *
 * <p>"Safe": no monster ({@link Enemy}) near the bed or the companion, which is 10 blocks sideways and 5 up or down
 * ({@link MonsterClearance#keepsOutOfBed}; owner, 2026-12-26: "5 up or down, like players"), asked as it sets off, of
 * the place it lies down from too, and again as it lies down; and a way the way-finding finds: it keeps to ground that
 * is not harmful ({@link BlockTerrain}: lava, fire, cactus and the rest of its list), takes no drop over
 * {@code Steps.SAFE_DROP}, and does not go under water. A monster that turns up on the way is fought as at any time.
 *
 * <p>Known limits: a bed on the way to which it gets stuck is tried again at each look, however often that happens. And
 * with four posts closed, or none to stand at, it stands guard where it is, as the last resort. That may be beside its
 * owner's bed, in the way of the owner getting up.
 *
 * <p>A mannequin has no public "sleep" call. Lying down puts the body where the game puts a sleeping player (on the
 * bed's head block, turned along the bed), a short move from beside the bed, and only then marks the bed occupied; the
 * caller sets the lying pose. A client turns a body towards the way it looks only while its arm swings, so the arm
 * swings twice as it lies down to line the body up with the bed.
 *
 * @platform.paper sleep: No public sleep call for a mannequin. The body is teleported onto the bed's head block, its
 *     gravity is switched off, the bed's block data is marked occupied, and the caller sets the lying pose. The client
 *     is not told which way the bed points, hence the arm swings. Tested headless; not seen.
 * @platform.neoforge sleep: The game's startSleeping(BlockPos) places the body, marks the bed and tells the client
 *     which way the bed points, so none of the above should be needed. stopSleeping undoes it. Untested.
 * @platform.both sleep-night-skip: A companion, asleep or on guard, does not count towards skipping the night; the game
 *     counts players only. Read from code.
 * @platform.paper night-guard: The guard is awake and stands at its post, with no pose or bed change;
 *     World#getNearbyEntities for the monsters, which loads no chunk. Tested headless in run 52029772921 on 6108cffc
 *     (the guard line said once: run 52028689963 on 6c44d802), and in run 52035258958 on 3509c2e6 for 5 blocks up or
 *     down for a monster and a bed tried again after it got stuck; `Sleep` has changed since, as each row of the
 *     spike's README says.
 * @platform.neoforge night-guard: Not built.
 * @platform.paper bed-asked: ProtectedPlaces#mayUse on the bed's head block, so a PlayerInteractEvent in the owner's
 *     name (the note protected-places), and never a PlayerBedEnterEvent, which says that the owner goes to bed.
 *     Tested headless with a stand-in listener (BedAskChecks, server run 188 (GitHub run 53145179547 at 45427a29)).
 * @platform.neoforge bed-asked: The same question on the mod (its note protected-places), and never
 *     CanPlayerSleepEvent. Not looked up in full, not built.
 */
public final class Sleep {
    /**
     * The straight-line reach of the walk to a bed: none. The 30 blocks are where a bed is looked for, not the length
     * of the way; what bounds the walk is the way-finding's own budget ({@code WayFinder.MOST_EXPANDED} cells a search)
     * and the owner getting up.
     */
    private static final double WALK_REACH = Double.POSITIVE_INFINITY;
    /**
     * Where the walk to a cell beside the bed stops and starts again, from the cell's middle: inside its column, which
     * is 0.5 each way, so a body that stands is in that cell and never in the next, 0.6 off. Starting and stopping on
     * one distance does no harm here: it lies down on the tick it stands.
     */
    private static final double STOP_AND_START = 0.4;
    /** Room for no bed, the choice of a post and the walk to each post it tries; a step that searched ends the tick. */
    private static final int MOST_STEPS_A_TICK = 8;
    /** Posts closed, each by a search for a way, before it stands where it is. */
    private static final int MOST_POSTS_TRIED = 4;
    /** How near where it was put a body must be to be there: a plugin may send a move elsewhere. */
    private static final double PUT_WITHIN = 0.05;
    /**
     * How far from where it lay down a body still lies there: half a block, so that a nudge does not wake it. One
     * brought to its owner, or teleported or pushed off the bed, is further.
     */
    private static final double LIES_WITHIN = 0.5;
    /** A monster this far from a bed's head may still be near the cell beside it, which is 2 blocks off at most. */
    private static final double FROM_THE_BED_A_MONSTER_COUNTS = MonsterClearance.BLOCKS + 2.0;
    private static final int SECOND_SWING_AT = 7;
    /** The box of a standing body, as a player's: 0.6 wide, 1.8 high. */
    private static final double STANDING_HALF_WIDTH = 0.3;
    private static final double STANDING_HEIGHT = 1.8;
    /** How far above a bed block's base the game puts a sleeping player. */
    private static final double HEIGHT_ON_BED = 0.6875;

    /** What it is doing now; what follows what is in the class text. */
    private enum Doing {
        NOTHING, TO_BED, ASLEEP, TO_POST, ON_GUARD
    }

    /**
     * How a walk stands. No way: a search found none, or it is on the wrong floor. Stuck: it did not get there, for a
     * reason that can pass.
     */
    private enum Walk {
        ON_ITS_WAY, ARRIVED, STUCK, NO_WAY
    }

    /**
     * What came of lying down. Refused: nothing has changed. Displaced: a plugin left the body somewhere it was neither
     * put nor stood. Called off: inside a move a plugin's listener ended the sleep, the body or the wish to sleep.
     */
    private enum LyingDown {
        ASLEEP, REFUSED, DISPLACED, CALLED_OFF
    }

    /** The server's one set of marked beds, which gives a bed back also when this companion cannot. */
    private final BedMarks marks;
    /** What its owner may do, asked for at each question: a new login of the owner answers for itself. */
    private final Supplier<ProtectedPlaces> places;
    /** Whether the sleep is still asked for: a listener inside the question or a move may have changed that. */
    private final BooleanSupplier isWanted;
    private final Consumer<String> say;

    // What it knows of this night: forgotten when the owner gets up, and kept through a fight; see also stopTheTrip.
    /** The head block of the bed it set off for; null before it has, and once that bed failed it. */
    private Block bed;
    /** The beds that failed it. */
    private final NightBeds beds = new NightBeds();
    /** No bed in this round: it stands guard until a look finds one. */
    private boolean roundOver;
    /** The posts it found no way to. */
    private final Set<Cell> closedPosts = new HashSet<>();
    /** It has said that it goes to stand guard, and has not slept since: said once, however often it turns back. */
    private boolean saidItStandsGuard;

    // What it is doing now: ended by a fight too.
    private Doing doing = Doing.NOTHING;
    /** Which way the bed faced as it set off for it. */
    private BlockFace bedFacing;
    /** The cell it walks to, beside the bed or its post, and the middle of it; null for a guard who has no post. */
    private Cell goalCell;
    private Location goal;
    private Location lyingAt;
    /** Counted from the last look for a bed, or from when it went on guard. */
    private int ticksOnGuard;
    /** Looks for a bed made on guard since it was made; only the checks ask. */
    private int looks;
    /** Counted from the tick it lay down on. */
    private int ticksAsleep;
    /**
     * What lying down has changed and nothing has put back yet: the bed marked occupied, and the gravity taken away.
     * Kept apart from what it is doing, so that putting one back again is tried after a throw. The bed is given back
     * without this companion when its chunk unloads ({@link BedMarks}); this is then a mark that no longer stands.
     */
    private BedMark marked;
    private boolean weightless;

    /**
     * @param places what its owner may do, as the other plugins answer it
     * @param isWanted true while the companion follows and its owner is in bed
     */
    public Sleep(BedMarks marks, Supplier<ProtectedPlaces> places, BooleanSupplier isWanted, Consumer<String> say) {
        this.marks = marks;
        this.places = places;
        this.isWanted = isWanted;
        this.say = say;
    }

    public boolean isAsleep() {
        return doing == Doing.ASLEEP;
    }

    /**
     * True while the sleep may go on although the owner is further than the leash ({@code WorkArea.LEASH}): it is on
     * its way to a bed, or in one, or fought on the way, or choosing the next after one that failed. The leash yields
     * to the walk to bed, and only to that.
     */
    public boolean isOutForTheNight() {
        return !roundOver && (bed != null || beds.hasFailedOne());
    }

    /**
     * Told on each tick whether the owner is in bed, whatever the companion does. Once they are up, what it knew of the
     * night is forgotten: the next one starts afresh. Not done by {@link #wake}, which a fight calls too, nor by an
     * order to hold ({@link #stopTheTrip}).
     */
    public void ownerInBed(boolean inBed) {
        if (!inBed) {
            bed = null;
            beds.forget();
            roundOver = false;
            closedPosts.clear();
            saidItStandsGuard = false;
        }
    }

    /**
     * It is not to go to bed now, as it was told to hold, and the owner's night goes on: it is out for no bed any more,
     * and once it follows again it begins a new round. The beds and posts that are closed for the night stay closed.
     */
    public void stopTheTrip() {
        bed = null;
        beds.newRound();
        roundOver = false;
        saidItStandsGuard = false;
    }

    /**
     * Call every tick the owner is in bed. {@code ownerBed} is the head block of that bed. Asleep, it gets up first if
     * the bed is no longer its own, or if it was moved from where it lay, as {@code /companion come} does. Awake, it
     * takes the steps of the night until one is enough for this tick, or one has made a search for a way
     * ({@link NightSteps}).
     */
    public void tick(Mannequin body, FollowSteering steering, Block ownerBed) {
        ticksAsleep++;
        if (isAsleep() && (!marks.stands(marked) || !isWithin(body, lyingAt, LIES_WITHIN))) {
            wake(body);
        }
        if (isAsleep()) {
            stayPut(body);
            return;
        }
        // Left by a lying down or a waking that threw half way: its own mark must not read as a player's.
        undoLyingDown(body);
        if (!NightSteps.take(MOST_STEPS_A_TICK, steering::searches,
                () -> isEnoughForThisTick(body, steering, ownerBed))) {
            steering.stop();
        }
    }

    /** One step from where the night stands; true if there is nothing more to do on this tick. */
    private boolean isEnoughForThisTick(Mannequin body, FollowSteering steering, Block ownerBed) {
        boolean roundWasOver = roundOver;
        boolean enough = switch (doing) {
            case NOTHING -> roundOver ? choosePost(body, steering, ownerBed) : chooseBed(body, steering, ownerBed);
            case TO_BED -> walkToBed(body, steering);
            case TO_POST, ON_GUARD -> guard(body, steering, ownerBed);
            case ASLEEP -> true;
        };
        if (!enough && roundOver && !roundWasOver) {
            // The round ended on this step, maybe far out on the way to a bed: the leash is asked again, on the next
            // tick, before a post is chosen and walked to (issue 464).
            steering.stop();
            return true;
        }
        return enough;
    }

    /**
     * Gets up and gives back the bed it marked, if it is still that bed. Safe to call when not asleep. A step that
     * throws does not stop the others; what it did not put back is tried again on the next call.
     */
    public void wake(Mannequin body) {
        TickParts steps = new TickParts();
        steps.run(() -> standUpWhereItFits(body));
        steps.run(() -> undoLyingDown(body));
        if (isAsleep()) {
            steps.run(() -> say.accept("woke up"));
        }
        doNothing();
        steps.finish();
    }

    /**
     * The sleep is not asked for on this tick. Gets up as {@link #wake} does. A walk that was going on ends with the
     * way round forgotten, so that following does not take over the way to the bed. It closes no place.
     */
    public void leave(Mannequin body, FollowSteering steering) {
        if (doing != Doing.NOTHING && !isAsleep()) {
            steering.forgetTheWayRound();
        }
        wake(body);
    }

    private void doNothing() {
        doing = Doing.NOTHING;
        marks.posts().release(this);
        goalCell = null;
        goal = null;
        lyingAt = null;
    }

    /**
     * Issue 47: a bed may have a ceiling a block above it: lying there is fine, as for a player, but standing up on the
     * bed is not, for the body's box is then in the ceiling. Like the game, which puts a player who wakes in a cell
     * beside the bed where the body fits ({@code AbstractBedBlock.findStandUpPosition}), it is put in the nearest of
     * the cells beside the bed, at the height it stands there. Only if it still lies where it lay down and the box of a
     * standing body does not fit there. The bed is read where it lay, not from {@code bed}, which the morning, a hold
     * order or a removal has cleared before it wakes; a column that is not loaded is not read. Unlike the game, which
     * with no such cell puts the body 0.1 above the bed, inside the ceiling, it stays where it lay.
     */
    private void standUpWhereItFits(Mannequin body) {
        if (!isAsleep() || !isWithin(body, lyingAt, LIES_WITHIN) || standingBoxFits(body.getLocation())) {
            return;
        }
        Block head = lyingAt.getBlock();
        if (!LoadedColumn.isLoaded(head) || !(head.getBlockData() instanceof Bed)) {
            return;
        }
        World world = body.getWorld();
        BlockTerrain terrain = new BlockTerrain(world);
        cellBeside(terrain, head, body.getLocation()).ifPresent(cell -> body.teleport(new Location(world,
                cell.middleX(), terrain.standingHeight(cell).orElse(cell.y()), cell.middleZ(),
                lyingAt.getYaw(), 0.0F)));
    }

    /** True if no collidable block in a loaded column meets the box of a standing body at this place. */
    private static boolean standingBoxFits(Location at) {
        BoundingBox box = new BoundingBox(at.getX() - STANDING_HALF_WIDTH, at.getY(), at.getZ() - STANDING_HALF_WIDTH,
                at.getX() + STANDING_HALF_WIDTH, at.getY() + STANDING_HEIGHT, at.getZ() + STANDING_HALF_WIDTH);
        for (int x = (int) Math.floor(box.getMinX()); x <= (int) Math.floor(box.getMaxX()); x++) {
            for (int z = (int) Math.floor(box.getMinZ()); z <= (int) Math.floor(box.getMaxZ()); z++) {
                for (int y = (int) Math.floor(box.getMinY()); y <= (int) Math.floor(box.getMaxY()); y++) {
                    Block block = at.getWorld().getBlockAt(x, y, z);
                    if (LoadedColumn.isLoaded(block) && block.isCollidable() && block.getBoundingBox().overlaps(box)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Puts back what lying down changed and nothing has put back yet, each on its own. */
    private void undoLyingDown(Mannequin body) {
        TickParts steps = new TickParts();
        steps.run(this::giveTheBedBack);
        steps.run(() -> giveTheGravityBack(body));
        steps.finish();
    }

    private void giveTheGravityBack(Mannequin body) {
        if (weightless) {
            body.setGravity(true);
            weightless = false;
        }
    }

    // ---- a bed ----

    /**
     * Sets off for the bed it set off for before, if that is still good, or else for the nearest good one, which takes
     * the one scan of the beds' range that all companions have on a tick: without that turn it stands still and asks
     * again on the next tick. With no good bed the round is over.
     */
    private boolean chooseBed(Mannequin body, FollowSteering steering, Block ownerBed) {
        Location here = body.getLocation();
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        if (bed == null || isMonsterNear(here)
                || !isGood(bed, here, terrain,
                        monstersRound(Workplaces.middleOf(bed), FROM_THE_BED_A_MONSTER_COUNTS))) {
            if (!marks.scans().take()) {
                steering.stop();
                return true;
            }
            bed = goodBedFor(here, ownerBed, terrain);
        }
        if (bed == null) {
            endTheRound();
            return false;
        }
        doing = Doing.TO_BED;
        bedFacing = ((Bed) bed.getBlockData()).getFacing();
        goTo(terrain, cellBeside(terrain, bed, here).orElseThrow(), body.getWorld(), steering);
        say.accept("going to an empty bed");
        return false;
    }

    private boolean walkToBed(Mannequin body, FollowSteering steering) {
        if (!isBedAsChosen()) {
            beds.failed(cellOf(bed));
            tryAnother();
            return false;
        }
        Walk walk = walk(body, steering);
        if (walk == Walk.ON_ITS_WAY) {
            return true;
        }
        if (walk == Walk.STUCK || (walk == Walk.ARRIVED && !isClearOfMonsters(bed, body.getLocation()))) {
            // What is in the way may go; and with a monster come near since it set off, it counts as no bed, for now.
            beds.failed(cellOf(bed));
            tryAnother();
            return false;
        }
        if (walk == Walk.ARRIVED && !ownerMayUseTheBed(body, steering)) {
            // The rest waits for the next tick, which looks at the body, the orders and the leash first.
            return true;
        }
        LyingDown lay = walk == Walk.ARRIVED ? lieDown(body, steering) : LyingDown.REFUSED;
        if (lay == LyingDown.ASLEEP || lay == LyingDown.CALLED_OFF) {
            return true;
        }
        beds.closeForTheNight(cellOf(bed));
        if (lay == LyingDown.DISPLACED) {
            // It may be far off or in another world: the next tick asks first whether its owner is near.
            endTheRound();
            steering.stop();
            return true;
        }
        tryAnother();
        return false;
    }

    /**
     * Asks whether its owner may use the bed it stands beside, right before it lies down: one question for each time it
     * gets to a bed, as a yes is not kept and a bed that is refused is not walked to again tonight. Other plugins'
     * listeners run inside the question and may end this sleep, kill or move the body, or change the bed, so all that
     * is looked at again ({@link BedVerdict}). False if it does not lie down now. The bed is then left out already,
     * unless the sleep was ended inside the question without a no: then nothing is done with the answer. While the
     * owner is dead nobody is asked: it stands beside the bed, which is not left out.
     */
    private boolean ownerMayUseTheBed(Mannequin body, FollowSteering steering) {
        if (places.get().mustWaitToAskAbout(bed)) {
            steering.stop();
            return false;
        }
        Block asked = bed;
        Location stood = body.getLocation();
        Answer answer = askedOfTheOwner(asked);
        boolean stillGoingThere = isStillGoingTo(asked, body);
        boolean asItWas = stillGoingThere && isAt(body, stood) && isBedAsChosen() && isClearOfMonsters(asked, stood);
        BedVerdict verdict = BedVerdict.after(answer, stillGoingThere, asItWas);
        if (verdict == BedVerdict.CLOSED_FOR_THE_NIGHT) {
            beds.closeForTheNight(cellOf(asked));
        } else if (verdict == BedVerdict.LEFT_FOR_THE_ROUND) {
            beds.failed(cellOf(asked));
        }
        if (verdict != BedVerdict.LIE_DOWN && stillGoingThere) {
            tryAnother();
            steering.stop();
        }
        return verdict == BedVerdict.LIE_DOWN;
    }

    /**
     * Whether this is still the same going to bed after other plugins' listeners ran, inside the question or a move:
     * they can pause, remove or kill the companion, or have it told to hold. If not, {@link #bed} may be null.
     */
    private boolean isStillGoingTo(Block head, Mannequin body) {
        return body.isValid() && !body.isDead() && doing == Doing.TO_BED && head.equals(bed)
                && isWanted.getAsBoolean();
    }

    private Answer askedOfTheOwner(Block head) {
        ProtectedPlaces owners = places.get();
        if (owners.mayUse(head)) {
            return Answer.YES;
        }
        // Gone, or dead by the end of the question: no refusal of theirs, so the bed is not closed for the night.
        return owners.canBeAskedAbout(head) && !owners.ignoresClicks() ? Answer.NO : Answer.NO_ANSWER;
    }

    /** The bed it went to failed it: the next step chooses among the others, unless enough have failed. */
    private void tryAnother() {
        bed = null;
        doNothing();
        if (beds.isRoundOver()) {
            endTheRound();
        }
    }

    /** No bed for now: from here it stands guard until a look finds one, and the leash holds it again. */
    private void endTheRound() {
        bed = null;
        roundOver = true;
        doNothing();
    }

    /**
     * On guard: once a look is due and it has its turn at the scan, looks for a good bed in a new round. True if there
     * is one, and the next step sets off for it; else it stays on guard, and the next look is as long off again.
     */
    private boolean findsABedOnALook(Mannequin body, Block ownerBed) {
        ticksOnGuard++;
        if (ticksOnGuard < NightBeds.LOOK_AGAIN_AFTER || !marks.scans().take()) {
            return false;
        }
        ticksOnGuard = 0;
        looks++;
        beds.newRound();
        bed = goodBedFor(body.getLocation(), ownerBed, new BlockTerrain(body.getWorld()));
        if (bed == null) {
            return false;
        }
        roundOver = false;
        doNothing();
        return true;
    }

    /** How many looks for a bed it has made on guard, for the checks. */
    public int looks() {
        return looks;
    }

    /** Walks to the cell beside the bed or to the post, and says if it has got there, is stuck or has no way. */
    private Walk walk(Mannequin body, FollowSteering steering) {
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        boolean answered = steering.walkRoundTo(goal, STOP_AND_START, STOP_AND_START, WALK_REACH);
        Location at = body.getLocation();
        Cell feet = new Cell(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        boolean inThePlace = doing == Doing.TO_BED
                ? BedSide.isBeside(terrain, cellOf(bed), bedFacing.getModX(), bedFacing.getModZ(), feet)
                : feet.equals(goalCell);
        boolean arrived = BedSide.hasArrived(answered, steering.isWalking(), body.isOnGround(), inThePlace);
        if (arrived) {
            return Walk.ARRIVED;
        }
        if (!BedSide.hasNoWay(answered, steering.hasNoWay(), steering.isLeftBehind(),
                steering.isWaitingAtADoor(), steering.isWalking(), body.isOnGround(), arrived)) {
            return Walk.ON_ITS_WAY;
        }
        return steering.hasNoWayAtAll()
                || BedSide.isOnTheWrongFloor(answered, steering.isWalking(), body.isOnGround(), arrived)
                ? Walk.NO_WAY : Walk.STUCK;
    }

    /**
     * Lies down in the bed from beside it: the body is moved first, and only if that is done are the bed marked, the
     * gravity taken away and the sleep begun. Nothing has changed if the game or a plugin refused the move. A plugin
     * asked about the move may also take, turn or break the bed: then the body is put back where it stood. A plugin
     * that sends either move elsewhere, or refuses the one back, has displaced the body: it is left there, awake, with
     * its gravity and no bed marked. If a listener ended the sleep inside a move, nothing more is done: no bed is
     * marked or closed, and the body stays where that move left it, as one that gets up does.
     */
    private LyingDown lieDown(Mannequin body, FollowSteering steering) {
        steering.stop();
        body.setVelocity(new Vector());
        Block chosen = bed;
        Location stood = body.getLocation();
        Location onIt = onBed(chosen);
        boolean moved = steering.putAt(onIt);
        if (!isStillGoingTo(chosen, body)) {
            return LyingDown.CALLED_OFF;
        }
        if (!moved) {
            return isAt(body, stood) ? LyingDown.REFUSED : LyingDown.DISPLACED;
        }
        if (!isAt(body, onIt)) {
            return LyingDown.DISPLACED;
        }
        if (!isBedAsChosen()) {
            boolean movedBack = steering.putAt(stood);
            if (!isStillGoingTo(chosen, body)) {
                return LyingDown.CALLED_OFF;
            }
            return movedBack && isAt(body, stood) ? LyingDown.REFUSED : LyingDown.DISPLACED;
        }
        lyingAt = onIt;
        marked = WorldBeds.markOf(bed);
        marks.take(marked);
        weightless = true;
        body.setGravity(false);
        doing = Doing.ASLEEP;
        ticksAsleep = 0;
        saidItStandsGuard = false;
        stayPut(body);
        body.swingMainHand();
        say.accept("asleep in a bed");
        return LyingDown.ASLEEP;
    }

    private static boolean isAt(Mannequin body, Location place) {
        return isWithin(body, place, PUT_WITHIN);
    }

    private static boolean isWithin(Mannequin body, Location place, double reach) {
        Location at = body.getLocation();
        return at.getWorld() == place.getWorld() && at.distanceSquared(place) <= reach * reach;
    }

    private void stayPut(Mannequin body) {
        float yaw = lyingAt.getYaw();
        body.setRotation(yaw, 0.0F);
        body.setBodyYaw(yaw);
        if (ticksAsleep == SECOND_SWING_AT) {
            body.swingMainHand();
        }
    }

    /**
     * True if it may set off for this bed from here: empty, one that has not failed it, with a cell beside it to lie
     * down from, and none of these monsters near the bed or that cell. The cell is asked for too, as the companion
     * stands there when it is asked again: else a monster that stands still could turn it back at every look.
     */
    private boolean isGood(Block head, Location here, BlockTerrain terrain, List<Location> monsters) {
        return isEmptyBedHead(head) && beds.isOpen(cellOf(head)) && !isNearOneOf(monsters, Workplaces.middleOf(head))
                && cellBeside(terrain, head, here).filter(cell -> !isNearOneOf(monsters,
                        new Location(head.getWorld(), cell.middleX(), cell.y(), cell.middleZ()))).isPresent();
    }

    /**
     * The nearest good bed ({@link #isGood}) within reach of the owner's, or null; null too while a monster is near the
     * companion. The monsters round all the beds are asked for once. The scan is 2,821 columns, 5 blocks high:
     * 14,105 positions at most, and no column that is not loaded is read.
     */
    private Block goodBedFor(Location here, Block ownerBed, BlockTerrain terrain) {
        if (isMonsterNear(here)) {
            return null;
        }
        List<Location> monsters = monstersRound(Workplaces.middleOf(ownerBed),
                BedReach.RANGE + FROM_THE_BED_A_MONSTER_COUNTS);
        return nearestEmptyBed(here, ownerBed, head -> isGood(head, here, terrain, monsters));
    }

    /** "No monsters nearby" as it is about to lie down: none near the bed or the body. */
    private static boolean isClearOfMonsters(Block head, Location body) {
        return !isMonsterNear(Workplaces.middleOf(head)) && !isMonsterNear(body);
    }

    private static boolean isMonsterNear(Location at) {
        return isNearOneOf(monstersRound(at, MonsterClearance.BLOCKS), at);
    }

    /**
     * Where the living monsters round a place stand; loads no chunk. The game answers by their boxes, so it is asked
     * for a block more, and {@link #isNearOneOf} decides by where each stands: a monster that stands still never
     * changes the answer.
     */
    private static List<Location> monstersRound(Location at, double reach) {
        double asked = reach + 1.0;
        List<Location> found = new ArrayList<>();
        for (Entity near : at.getWorld().getNearbyEntities(at, asked, asked, asked)) {
            if (near instanceof Enemy && !near.isDead()) {
                found.add(near.getLocation());
            }
        }
        return found;
    }

    private static boolean isNearOneOf(List<Location> monsters, Location at) {
        return monsters.stream().anyMatch(monster -> MonsterClearance.keepsOutOfBed(monster.getX() - at.getX(),
                monster.getY() - at.getY(), monster.getZ() - at.getZ()));
    }

    // ---- standing guard ----

    private boolean choosePost(Mannequin body, FollowSteering steering, Block ownerBed) {
        if (!saidItStandsGuard) {
            saidItStandsGuard = true;
            say.accept("going to stand guard by its owner's bed");
        }
        headForAPost(body, steering, ownerBed);
        return false;
    }

    /** Sets off for the nearest open post, giving up the one it has; with none open it stands guard where it is. */
    private void headForAPost(Mannequin body, FollowSteering steering, Block ownerBed) {
        doNothing();
        doing = Doing.TO_POST;
        BlockTerrain terrain = new BlockTerrain(body.getWorld());
        postFor(body.getLocation(), ownerBed, terrain).ifPresent(post -> {
            marks.posts().claim(body.getWorld().getName(), post, this);
            goTo(terrain, post, body.getWorld(), steering);
        });
    }

    /** Walks to its post, if it has one, and stands there awake, facing its owner's bed; a look can end it. */
    private boolean guard(Mannequin body, FollowSteering steering, Block ownerBed) {
        if (goalCell != null) {
            if (new BlockTerrain(goal.getWorld()).standingHeight(goalCell).isEmpty()) {
                headForAPost(body, steering, ownerBed);
                return false;
            }
            Walk walk = walk(body, steering);
            if (walk == Walk.ON_ITS_WAY) {
                return true;
            }
            if (walk != Walk.ARRIVED) {
                closedPosts.add(goalCell);
                headForAPost(body, steering, ownerBed);
                return false;
            }
        }
        if (doing != Doing.ON_GUARD) {
            doing = Doing.ON_GUARD;
            ticksOnGuard = 0;
            say.accept("on guard");
        }
        steering.stop();
        float yaw = FollowSteering.yawTowards(body.getLocation(), Workplaces.middleOf(ownerBed));
        body.setRotation(yaw, 0.0F);
        body.setBodyYaw(yaw);
        return !findsABedOnALook(body, ownerBed);
    }

    /**
     * The post nearest {@code from}, in the nearest ring that has one: a cell it can stand at, not in water, that no
     * other companion holds and it has found no way to. None once {@link #MOST_POSTS_TRIED} are closed, so that the
     * searches for a way stay few.
     */
    private Optional<Cell> postFor(Location from, Block ownerBed, BlockTerrain terrain) {
        if (!(ownerBed.getBlockData() instanceof Bed owners) || closedPosts.size() >= MOST_POSTS_TRIED) {
            return Optional.empty();
        }
        String world = ownerBed.getWorld().getName();
        for (int out = GuardPosts.DISTANCE; out <= GuardPosts.FARTHEST; out++) {
            Cell nearest = null;
            double nearestDistance = Double.MAX_VALUE;
            for (Cell cell : GuardPosts.cellsAround(cellOf(ownerBed), owners.getFacing().getModX(),
                    owners.getFacing().getModZ(), out)) {
                double across = cell.middleX() - from.getX();
                double along = cell.middleZ() - from.getZ();
                double up = cell.y() - from.getY();
                double distance = across * across + along * along + up * up;
                if (distance < nearestDistance && !closedPosts.contains(cell)
                        && terrain.standingHeight(cell).isPresent()
                        && !terrain.isWater(cell.x(), cell.y(), cell.z())
                        && !marks.posts().isHeldByAnother(world, cell, this)) {
                    nearest = cell;
                    nearestDistance = distance;
                }
            }
            if (nearest != null) {
                return Optional.of(nearest);
            }
        }
        return Optional.empty();
    }

    /** The posts it found no way to, in no order. For the checks. */
    public Set<Cell> closedPosts() {
        return Set.copyOf(closedPosts);
    }

    /** True once this bed has failed it, this round or for the night. For the checks. */
    public boolean hasFailed(Block head) {
        return !beds.isOpen(cellOf(head));
    }

    /** The guard's post as the book of posts holds it, for the checks; null if it has none. */
    public Cell guardPost() {
        return marks.posts().postOf(this);
    }

    // ---- cells and blocks ----

    /** Each walk starts with the way round forgotten: following may have left it "no way", which it would keep. */
    private void goTo(BlockTerrain terrain, Cell cell, World world, FollowSteering steering) {
        goalCell = cell;
        goal = new Location(world, cell.middleX(), terrain.standingHeight(cell).getAsDouble(), cell.middleZ());
        steering.forgetTheWayRound();
    }

    /** The head of the empty bed nearest {@code from}, within reach of the owner's bed; null if none. Public for its check. */
    public static Block nearestEmptyBed(Location from, Block ownerBed) {
        return nearestEmptyBed(from, ownerBed, block -> true);
    }

    /** As {@link #nearestEmptyBed(Location, Block)}, among the beds {@code accepts}, asked of an empty bed's head. */
    private static Block nearestEmptyBed(Location from, Block ownerBed, Predicate<Block> accepts) {
        Block nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (int dx = -BedReach.RANGE; dx <= BedReach.RANGE; dx++) {
            for (int dz = -BedReach.RANGE; dz <= BedReach.RANGE; dz++) {
                if (!BedReach.isWithinAcross(dx, dz)
                        || !LoadedColumn.isLoaded(ownerBed.getRelative(dx, 0, dz))) {
                    continue;
                }
                for (int dy = -BedReach.HEIGHT; dy <= BedReach.HEIGHT; dy++) {
                    Block block = ownerBed.getRelative(dx, dy, dz);
                    double distance = Workplaces.middleOf(block).distanceSquared(from);
                    if (distance < nearestDistance && isEmptyBedHead(block) && !block.equals(ownerBed)
                            && accepts.test(block)) {
                        nearest = block;
                        nearestDistance = distance;
                    }
                }
            }
        }
        return nearest;
    }

    /** True for the head of a bed no one is in. A block whose column is not loaded is no bed, and is not read. */
    private static boolean isEmptyBedHead(Block block) {
        return LoadedColumn.isLoaded(block)
                && Tag.BEDS.isTagged(block.getType())
                && block.getBlockData() instanceof Bed bed && bed.getPart() == Bed.Part.HEAD && !bed.isOccupied();
    }

    private static Location onBed(Block head) {
        // The bed the guarded search found this tick, in a column it saw loaded.
        Bed bed = (Bed) head.getBlockData();
        return lying(head, HEIGHT_ON_BED, bed.getFacing());
    }

    /** The cell beside this bed's head nearest {@code from}, where a body can stand; empty if there is none. */
    private static Optional<Cell> cellBeside(BlockTerrain terrain, Block head, Location from) {
        BlockFace facing = ((Bed) head.getBlockData()).getFacing();
        return BedSide.nearest(terrain, cellOf(head), facing.getModX(), facing.getModZ(), from.getX(), from.getY(),
                from.getZ());
    }

    private static Cell cellOf(Block block) {
        return new Cell(block.getX(), block.getY(), block.getZ());
    }

    /** True while the bed it set off for is still an empty one that faces the way it did then. */
    private boolean isBedAsChosen() {
        return bed != null && isEmptyBedHead(bed) && ((Bed) bed.getBlockData()).getFacing() == bedFacing;
    }

    /** Gives back the bed it marked, if it has marked one: only its own mark, and no chunk is loaded for it. */
    private void giveTheBedBack() {
        if (marked != null) {
            marks.giveBack(marked);
            marked = null;
        }
    }

    private static Location lying(Block headBlock, double height, BlockFace towardsHead) {
        Location at = headBlock.getLocation().add(0.5, height, 0.5);
        at.setYaw(lyingYaw(towardsHead));
        at.setPitch(0.0F);
        return at;
    }

    /** The body rotation a client gives a player sleeping in a bed whose head points this way. */
    private static float lyingYaw(BlockFace towardsHead) {
        return switch (towardsHead) {
            case SOUTH -> 90.0F;
            case NORTH -> -90.0F;
            case EAST -> 180.0F;
            default -> 0.0F;
        };
    }

}
