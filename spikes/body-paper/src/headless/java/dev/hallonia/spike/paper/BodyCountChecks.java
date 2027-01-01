package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.HeldArea.UNLOAD_WITHIN;

import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.FuelRule;
import dev.hallonia.spike.core.HealthWatch;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.paper.body.CompanionBody;
import dev.hallonia.spike.paper.body.Skins;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.errand.Approach;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.errand.SmeltErrand;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * How many bodies a companion has once its area has unloaded and loaded again: one, its own. Every mannequin on the
 * area's floor is counted, the companion's and any other. Each scene unloads the area by the check's own chunk ticket,
 * never by chance: the companion follows its owner on the floor of a {@link HeldArea}; its owner goes 200 blocks off and
 * the check takes the ticket away; once the companion has found its body gone with the chunk, the owner walks back after
 * the scene's time and the ticket is put back; 30 ticks after its next body is made, the bodies on the floor are counted.
 * Each line of the detail says which body is which, how many ticks it has lived and whether the game holds it valid.
 */
final class BodyCountChecks {
    private static final int LET_GO_AT = 20;
    /** Longer than the 10 seconds after which its owner hears that it is too far away, as in the play that showed it. */
    private static final int ELEVEN_SECONDS = 220;
    /** About 7 seconds, as the area unloaded while a tester respawned in play. */
    private static final int SEVEN_SECONDS = 140;
    private static final int WATCH_AFTER_BACK = 30;
    private static final String UNLOADED = BodyPresence.UNLOADED_PREFIX;
    /** The tick the hurt scene sets its body's health, before its area is let go. */
    private static final int HURT_AT = 10;
    /** Half of a mannequin's 20, set by the check as damage would leave it. */
    private static final double HURT_TO = 10.0;
    private static final double NOT_HURT = 0.0;
    /** A mannequin's own maximum health, the game's 20 for a player-sized body. */
    private static final double FULL_HEALTH = 20.0;

    private BodyCountChecks() {
    }

    static List<Check> all() {
        return List.of(
                new OneBodyAfterItsAreaLoadsAgain(Scene.HELD_AGAIN_AFTER_ELEVEN_SECONDS),
                new OneBodyAfterItsAreaLoadsAgain(Scene.HELD_AGAIN_AFTER_SEVEN_SECONDS),
                new OneBodyAfterItsAreaLoadsAgain(Scene.LET_GO_AS_ITS_FIRST_BODY_IS_MADE),
                new OneBodyAfterItsAreaLoadsAgain(Scene.UNLOADED_FAR_FROM_EVERY_HELD_CHUNK),
                new OneBodyAfterItsAreaLoadsAgain(Scene.HURT_BEFORE_ITS_AREA_UNLOADS),
                new OneBodyAfterItDiesAsItsAreaUnloads(),
                new ErrandStopsWhileItsBodyIsAway(),
                new ComeKeepsItsHealth(),
                new ReturnAfterDeathAtFullHealth(),
                new StrangerOnTheFloorStays(),
                new NewCompanionAtFullHealth(false, RecordUse.SHADOW),
                new NewCompanionAtFullHealth(true, RecordUse.SHADOW));
    }

    /**
     * The two over the checks' default record ({@link CheckDemoRecord}), which is the live one. The join's rule is
     * another there; the demo is not asked for the live record by name, so that this check also catches a default
     * gone back to the shadow. They have an arena, so they come last of all checks.
     */
    static List<Check> live() {
        return List.of(new NewCompanionAtFullHealth(true, RecordUse.LIVE),
                new NewCompanionAtFullHealth(false, RecordUse.LIVE));
    }

    /** How the area is unloaded, and how long it stays so. */
    enum Scene {
        /** Let go on tick 20, held again 11 seconds after its body went: as a long walk away and back in play. */
        HELD_AGAIN_AFTER_ELEVEN_SECONDS("demo_one_body_after_its_area_loads_again",
                "Its area unloaded behind its owner and loaded again 11 seconds later", HeldArea.NEAR, false, ELEVEN_SECONDS,
                NOT_HURT),
        /** Let go on tick 20, held again within 140 ticks of its body going: as the short unload seen in play. */
        HELD_AGAIN_AFTER_SEVEN_SECONDS("demo_one_body_after_its_area_loads_again_within_seven_seconds",
                "Its area unloaded behind its owner and loaded again 7 seconds later", HeldArea.NEAR, false, SEVEN_SECONDS,
                NOT_HURT),
        /**
         * Let go in the tick its first body is made, before the companion's first tick: as its area unloading at once
         * after its owner joined, in play. Held again 11 seconds after its body went.
         */
        LET_GO_AS_ITS_FIRST_BODY_IS_MADE("demo_one_body_after_its_area_unloads_as_its_first_body_is_made",
                "Its area unloaded in the tick its first body was made and loaded again 11 seconds later", HeldArea.NEAR, true,
                ELEVEN_SECONDS, NOT_HURT),
        /**
         * As the first scene, with the area so far from every other held chunk that nothing keeps it loaded once the
         * check lets it go: the one scene in which the chunk is unloaded outright, not only left below full. Two things can
         * take the body out: the companion, on the tick it finds the body not valid, and the game, when it unloads the
         * chunk outright; whichever comes first, the scene guards that one body stands there after a complete unload. A
         * mannequin saved with the world left on this floor would be saved with the chunk, kept in the check world and
         * counted in the next run; a companion's body is never saved with the world.
         */
        UNLOADED_FAR_FROM_EVERY_HELD_CHUNK("demo_one_body_after_its_area_unloads_far_from_every_held_chunk",
                "Its area unloaded far from every held chunk and loaded again 11 seconds later", HeldArea.FAR, false,
                ELEVEN_SECONDS, NOT_HURT),
        /**
         * As the first scene, with its body's health set to 10 on tick 10, before the area is let go: its next body has
         * the health the body that went had on the tick the companion found it gone (the owner, 2026-12-08: a hurt
         * companion stays hurt when its area unloads and loads again), and nothing "took" is logged from the moment it is
         * made: the kept health is not taken for damage.
         */
        HURT_BEFORE_ITS_AREA_UNLOADS("demo_new_body_after_its_area_loads_again_keeps_its_health",
                "Its body hurt to 10 health and its area unloaded behind its owner and loaded again 11 seconds later",
                HeldArea.NEAR, false, ELEVEN_SECONDS, HURT_TO);

        final String id;
        final String how;
        final double placeDz;
        final boolean letGoAsMade;
        final int heldAgainAfter;
        final double hurtTo;

        Scene(String id, String how, double placeDz, boolean letGoAsMade, int heldAgainAfter, double hurtTo) {
            this.id = id;
            this.how = how;
            this.placeDz = placeDz;
            this.letGoAsMade = letGoAsMade;
            this.heldAgainAfter = heldAgainAfter;
            this.hurtTo = hurtTo;
        }

        boolean hurts() {
            return hurtTo > NOT_HURT;
        }
    }

    /** One scene: unload, load again, and count the bodies on the floor. */
    private static final class OneBodyAfterItsAreaLoadsAgain extends ScriptedCompanionCheck {
        private final Scene scene;
        private HeldArea area;
        private FloorCount floor;
        private Location place;
        /** Where its owner goes when the area is let go: 200 blocks off on the arena's own line, as in the unload checks. */
        private Location away;
        /** The body the companion had on its last tick with one: the body that went with the chunk. */
        private Mannequin lastBody;
        private Mannequin wentBody;
        private int letGoAt = -1;
        private int wentAt = -1;
        private int heldAgainAt = -1;
        private int newBodyAt = -1;
        private String wentBodyWhenHeldAgain = "not held again";
        /** The health of the body that went, read on the tick the companion found it gone. */
        private double wentHealth = -1.0;
        /** The health of the next body, read as it is made. */
        private double newHealth = -1.0;
        /** How many lines the companion had reported when its next body was made. */
        private int saidWhenMade = -1;

        OneBodyAfterItsAreaLoadsAgain(Scene scene) {
            this.scene = scene;
        }

        @Override
        public String id() {
            return scene.id;
        }

        @Override
        public String claim() {
            return scene.how + ", the demo companion has exactly one body there, its own" + (scene.hurts()
                    ? ", with the health its body had when it went, and no damage is taken for it" : "")
                    + ": no other mannequin stands on its area's floor";
        }

        @Override
        public int timeoutTicks() {
            return LET_GO_AT + UNLOAD_WITHIN + scene.heldAgainAfter + FloorCount.FULL_WITHIN + WATCH_AFTER_BACK + 40;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.at(arena, scene.placeDz);
            floor = new FloorCount(area);
            place = area.place();
            away = arena.at(200, 0, 90.0F);
            startCompanion(place);
            lastBody = body();
            if (scene.letGoAsMade) {
                letGo(0);
            }
        }

        private void letGo(int tick) {
            owner.moveTo(away);
            area.letGo();
            letGoAt = tick;
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            floor.watch(tick);
            if (scene.hurts() && tick == HURT_AT) {
                body().setHealth(scene.hurtTo);
            }
            if (!scene.letGoAsMade && tick == LET_GO_AT) {
                letGo(tick);
            }
            if (wentAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(UNLOADED))) {
                wentAt = tick;
                wentBody = lastBody;
                wentHealth = wentBody.getHealth();
            }
            if (body() != null) {
                lastBody = body();
            }
            if (wentAt < 0) {
                return letGoAt >= 0 && tick > letGoAt + UNLOAD_WITHIN
                        ? finish(Outcome.fail(Checks.fmt("its body never went with its chunk, let go at tick %d; log: %s", letGoAt,
                                log())))
                        : null;
            }
            if (tick == wentAt + scene.heldAgainAfter) {
                wentBodyWhenHeldAgain = Checks.fmt("valid %b, dead %b, health %.1f", wentBody.isValid(), wentBody.isDead(),
                        wentBody.getHealth());
                owner.moveTo(place);
                floor.holdAgain(tick);
                heldAgainAt = tick;
            }
            if (heldAgainAt >= 0 && newBodyAt < 0 && fresh.contains("body spawned")) {
                newBodyAt = tick;
            }
            if (newBodyAt < 0 || tick < newBodyAt + WATCH_AFTER_BACK) {
                return null;
            }
            if (!floor.isFull()) {
                return floor.gaveUp(tick) ? finish(Outcome.fail("its floor " + floor.detail() + "; log: " + log())) : null;
            }
            return finish(count(tick));
        }

        /** Every mannequin on the area's floor now: the companion's own body, and any other. */
        private Outcome count(int tick) {
            List<Mannequin> found = floor.mannequins();
            String detail = Checks.fmt("let go at tick %d; its body went with the chunk at tick %d, health %.1f; its floor %s; the"
                            + " body that went, when held again: %s; new body at tick %d, health %.1f; on the floor at tick %d: %s;"
                            + " \"took\" lines since it was made: %d; log: %s", letGoAt, wentAt, wentHealth, floor.detail(),
                    wentBodyWhenHeldAgain, newBodyAt, newHealth, tick, bodiesFound(found, wentBody), tookSinceMade(), log());
            return verdict(isOnlyItsBody(found) && healthAsJudged(), detail);
        }

        @Override
        void onSaid(String line) {
            if (wentAt >= 0 && saidWhenMade < 0 && line.equals("body spawned")) {
                newHealth = body().getHealth();
                saidWhenMade = said.size();
            }
        }

        /**
         * In the hurt scene: the body that went was hurt on the tick it went, the next body is made with that health, and
         * nothing "took" is logged from the moment it is made.
         */
        private boolean healthAsJudged() {
            return !scene.hurts() || wentHealth < FULL_HEALTH && newHealth == wentHealth && tookSinceMade() == 0;
        }

        private long tookSinceMade() {
            return saidWhenMade < 0 ? 0 : said.subList(saidWhenMade, said.size()).stream().filter(l -> l.startsWith(HealthWatch.TOOK_PREFIX)).count();
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("timed out: let go at tick %d, its body went at tick %d, held again at tick %d,"
                    + " new body at tick %d; log: %s", letGoAt, wentAt, heldAgainAt, newBodyAt, log())));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * An errand in hand does not go on while its companion's body is away. The scene is that of {@code smelt_charcoal}
     * (3 oak logs, a furnace in reach, asked for all the charcoal it can make) on the floor of a {@link HeldArea} 400
     * blocks off, with its owner standing on it, so that the chunk is unloaded outright when it is let go. The area is
     * let go on the tick the errand has put its logs in the furnace, so the errand has made headway. Once the
     * companion's own tick has found its body gone with the chunk, the check reads on each of the next
     * {@link #AWAY_TICKS} ticks what a worked errand would move: the lines the companion says, the lines its owner is
     * told, what its pack carries (bread apart), the errand in hand, and whether the floor's chunk is full (a read of
     * the furnace or of any block there would load it). Nothing may differ from the tick its body was found gone. Then
     * the area is held again;
     * once its body is back, the same errand, the object the check gave it, is still in hand and finishes as
     * {@code smelt_charcoal} does, with the lines of its finish coming after the body went.
     */
    private static final class ErrandStopsWhileItsBodyIsAway extends ScriptedCompanionCheck {
        private static final int ASK_AT = 5;
        /** 5 seconds: the first worked tick of an errand shows in what is read, and 100 are read all the same. */
        private static final int AWAY_TICKS = 100;
        private static final int FURNACE_DZ = 2;
        private static final int LOGS = 3;
        /** The furnace's own time to cook one item, as {@code CraftChecks} allows. */
        private static final int COOK_TICKS = 200;
        private static final String WHAT_IT_MADE = "smelted 2 charcoal";
        private static final String PACK_AFTER = "1 charcoal, 3 oak_planks";
        private HeldArea area;
        private FloorCount floor;
        private SmeltErrand errand;
        private String headway = "";
        private int letGoAt = -1;
        private int wentAt = -1;
        private int heldAgainAt = -1;
        private int backAt = -1;
        private int awayTicksRead;
        private int saidWhenGone;
        private int toldWhenGone;
        private String packWhenGone = "";
        private boolean inHandWhenGone;
        private boolean inHandWhenBack;

        @Override
        public String id() {
            return "demo_errand_stops_while_its_body_is_away_and_goes_on_when_it_is_back";
        }

        @Override
        public String claim() {
            return "An errand in hand does not go on while the demo companion's body is away: with its area unloaded,"
                    + " for " + AWAY_TICKS + " ticks it says nothing, its owner is told nothing, its pack"
                    + " (bread apart) stays"
                    + " as it was, the same errand stays in hand and its floor's chunk stays below full; once its body is"
                    + " back that errand goes on to its end";
        }

        /**
         * The walk to the furnace and the cooking of every log, as {@code smelt_charcoal} allows them; a furnace cooks
         * only while its chunk is loaded, so the time the area takes to unload, the ticks away and the time it takes to
         * load again are added, each at its own cap.
         */
        @Override
        public int timeoutTicks() {
            return ASK_AT + Approach.MOST_WALKING_TICKS + COOK_TICKS * LOGS + UNLOAD_WITHIN + AWAY_TICKS
                    + FloorCount.FULL_WITHIN + 20;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.at(arena, HeldArea.FAR);
            floor = new FloorCount(area);
            area.place().getBlock().getRelative(0, 0, FURNACE_DZ).setType(Material.FURNACE);
            startCompanion(area.place());
            CraftChecks.give(companion, Map.of(Material.OAK_LOG, LOGS));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            floor.watch(tick);
            if (tick == ASK_AT) {
                errand = new SmeltErrand("charcoal", SmeltErrand.ALL, RecipeBook.ofServer(),
                        FuelRule.withPlanksBeforeLogs());
                companion.start(errand);
            }
            if (letGoAt < 0) {
                headway = fresh.stream().filter(line -> line.startsWith(SmeltErrand.PUT_PREFIX) && line.endsWith(SmeltErrand.IN_THE_FURNACE))
                        .findFirst().orElse("");
                if (!headway.isEmpty()) {
                    area.letGo();
                    letGoAt = tick;
                }
                return null;
            }
            if (wentAt < 0) {
                if (fresh.stream().noneMatch(line -> line.startsWith(UNLOADED))) {
                    return tick > letGoAt + UNLOAD_WITHIN ? finish(Outcome.fail(Checks.fmt("its body never went with its"
                            + " chunk, let go at tick %d; log: %s", letGoAt, log()))) : null;
                }
                wentAt = tick;
                saidWhenGone = said.size();
                toldWhenGone = owner.told().size();
                packWhenGone = CraftChecks.carried(companion);
                inHandWhenGone = hasTheErrand();
                return null;
            }
            if (tick <= wentAt + AWAY_TICKS) {
                String moved = whatMoved();
                awayTicksRead++;
                if (!moved.isEmpty()) {
                    return finish(Outcome.fail(Checks.fmt("%d ticks after its body went: %s; log: %s",
                            tick - wentAt, moved, log())));
                }
                if (tick == wentAt + AWAY_TICKS) {
                    floor.holdAgain(tick);
                    heldAgainAt = tick;
                }
                return null;
            }
            if (backAt < 0) {
                if (!fresh.contains("body spawned")) {
                    return floor.gaveUp(tick)
                            ? finish(Outcome.fail("its floor " + floor.detail() + "; log: " + log())) : null;
                }
                backAt = tick;
                inHandWhenBack = hasTheErrand();
            }
            if (!fresh.contains("errand finished: " + errand.name())) {
                return null;
            }
            return finish(judged(tick));
        }

        private boolean hasTheErrand() {
            return companion.workload().inHand().orElse(null) == errand;
        }

        /** What differs from the tick the body was found gone, empty if nothing does. */
        private String whatMoved() {
            List<String> moved = new ArrayList<>();
            if (body() != null || !companion.waitsUnloaded()) {
                moved.add("its body is not away");
            }
            if (area.isFull()) {
                moved.add("the floor's chunk is full");
            }
            if (said.size() != saidWhenGone) {
                moved.add("it said " + said.subList(saidWhenGone, said.size()));
            }
            if (owner.told().size() != toldWhenGone) {
                moved.add("its owner was told " + owner.told().subList(toldWhenGone, owner.told().size()));
            }
            if (!CraftChecks.carried(companion).equals(packWhenGone)) {
                moved.add("its pack changed from " + packWhenGone + " to " + CraftChecks.carried(companion));
            }
            if (!hasTheErrand()) {
                moved.add("the errand is not in hand");
            }
            return String.join("; ", moved);
        }

        private Outcome judged(int tick) {
            boolean wentOn = said.subList(saidWhenGone, said.size()).stream()
                    .anyMatch(line -> line.startsWith(WHAT_IT_MADE));
            String pack = CraftChecks.carried(companion);
            String detail = Checks.fmt("headway at tick %d (\"%s\"), area let go then; its body went at tick %d with %s in the"
                            + " pack, the errand in hand: %b; %d ticks read away, nothing moved; held again at tick %d, body back"
                            + " at tick %d, the same errand in hand: %b; finished at tick %d with %s in the pack, finish said after"
                            + " the body went: %b; log: %s", letGoAt, headway, wentAt, packWhenGone, inHandWhenGone,
                    awayTicksRead, heldAgainAt, backAt, inHandWhenBack, tick, pack, wentOn, log());
            return verdict(inHandWhenGone && awayTicksRead == AWAY_TICKS && inHandWhenBack && wentOn
                    && pack.equals(PACK_AFTER), detail);
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("timed out: headway at tick %d, its body went at tick %d, held again at"
                    + " tick %d, body back at tick %d; log: %s", letGoAt, wentAt, heldAgainAt, backAt, log())));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * Killed on its floor in the tick the check lets the area go, so its dead body is left in a chunk below full, where it
     * does not tick and so is not cleared away by the game's own end of a death, which runs on the body's ticks. It comes
     * back at its owner's bed when its countdown ends; 10 ticks after that the area is held again, and on the first tick
     * its floor is full the bodies are counted: none where it died, and one, its own, at the bed. The companion still
     * refers to the dead body when the return makes its next one, so this is the scene in which the return takes an
     * earlier body out of the world.
     */
    private static final class OneBodyAfterItDiesAsItsAreaUnloads extends ScriptedCompanionCheck {
        private static final int HOLD_AT = 2;
        private static final int KILLED_AT = 5;
        /** Its return comes 100 ticks after its first tick dead; this leaves room for it. */
        private static final int RETURN_WITHIN = 140;
        private static final int HOLD_AGAIN_AFTER_RETURN = 10;
        private HeldArea area;
        private FloorCount floor;
        private Location bed;
        private Mannequin dead;
        private int returnedAt = -1;
        private String deadWhenHeldAgain = "not held again";

        @Override
        public String id() {
            return "demo_one_body_after_it_dies_as_its_area_unloads";
        }

        @Override
        public String claim() {
            return "Killed as its area unloads, the demo companion has exactly one body after its return: none where it died once"
                    + " that area is full again, and its own at its owner's bed";
        }

        @Override
        public int timeoutTicks() {
            return KILLED_AT + RETURN_WITHIN + HOLD_AGAIN_AFTER_RETURN + FloorCount.FULL_WITHIN + 20;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            floor = new FloorCount(area);
            startCompanion(area.place());
            bed = arena.at(OWNER_DX + 2, 0, 0.0F);
            owner.sleptIn(bed);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            floor.watch(tick);
            if (tick == HOLD_AT) {
                companion.order(Stance.Order.HOLD);
            }
            if (tick == KILLED_AT) {
                dead = body();
                dead.setHealth(0.0);
                owner.moveTo(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X));
                area.letGo();
            }
            if (dead == null) {
                return null;
            }
            if (returnedAt < 0 && fresh.contains("body spawned")) {
                returnedAt = tick;
            }
            if (returnedAt < 0) {
                return tick > KILLED_AT + RETURN_WITHIN ? finish(Outcome.fail("it never came back; log: " + log())) : null;
            }
            if (tick == returnedAt + HOLD_AGAIN_AFTER_RETURN) {
                deadWhenHeldAgain = Checks.fmt("dead %b, valid %b, lived %d ticks", dead.isDead(), dead.isValid(),
                        dead.getTicksLived());
                floor.holdAgain(tick);
            }
            if (!floor.isFull()) {
                return floor.gaveUp(tick) ? finish(Outcome.fail("its floor " + floor.detail() + "; log: " + log())) : null;
            }
            List<Mannequin> whereItDied = floor.mannequins();
            List<Mannequin> atTheBed = mannequinsNear(bed);
            String detail = Checks.fmt("killed and let go at tick %d; back at tick %d; the dead body when held again: %s; its floor"
                            + " %s; where it died: %s; at the bed: %s; log: %s", KILLED_AT, returnedAt, deadWhenHeldAgain, floor.detail(),
                    bodiesFound(whereItDied, dead), bodiesFound(atTheBed, dead), log());
            return finish(verdict(whereItDied.isEmpty() && isOnlyItsBody(atTheBed), detail));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; its floor " + floor.detail() + "; log: " + log()));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }
    /**
     * {@code /companion come} to a hurt companion whose body has gone with its area: the body brought beside its owner has
     * the health the body that went had on the tick the companion found it gone (the owner, 2026-12-08: a hurt companion
     * stays hurt when its area unloads and loads again), and nothing "took" is logged from the moment it is made. It holds
     * at its post on the floor of a {@link HeldArea}; its health is set to 10 on tick 10; on tick 20 its owner is put on
     * the arena's floor, 80 blocks off, and the check lets the chunk go; 20 ticks after its body went, {@code come}.
     */
    private static final class ComeKeepsItsHealth extends ScriptedCompanionCheck {
        private static final int HOLD_AT = 5;
        private static final int GONE_AT = 20;
        private static final int COME_AFTER = 20;
        private static final int WATCH_AFTER_COME = 20;
        private HeldArea area;
        private Mannequin lastBody;
        private int wentAt = -1;
        private double wentHealth = -1.0;
        private int cameAt = -1;
        private boolean brought;
        private double newHealth = -1.0;
        private int saidWhenMade = -1;

        @Override
        public String id() {
            return "demo_come_to_a_hurt_companion_gone_with_its_area_keeps_its_health";
        }

        @Override
        public String claim() {
            return "Called with /companion come after its hurt body went with its area, the demo companion is brought beside its"
                    + " owner with the health its body had when it went, and no damage is taken for it";
        }

        @Override
        public int timeoutTicks() {
            return GONE_AT + UNLOAD_WITHIN + COME_AFTER + WATCH_AFTER_COME + 20;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            startCompanion(area.place());
            lastBody = body();
        }

        @Override
        void onSaid(String line) {
            if (cameAt >= 0 && saidWhenMade < 0 && line.equals("body spawned")) {
                newHealth = body().getHealth();
                saidWhenMade = said.size();
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == HOLD_AT) {
                companion.order(Stance.Order.HOLD);
            }
            if (tick == HURT_AT) {
                body().setHealth(HURT_TO);
            }
            if (tick == GONE_AT) {
                owner.moveTo(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X));
                area.letGo();
            }
            if (wentAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(UNLOADED))) {
                wentAt = tick;
                wentHealth = lastBody.getHealth();
            }
            if (body() != null) {
                lastBody = body();
            }
            if (wentAt < 0) {
                return tick > GONE_AT + UNLOAD_WITHIN ? finish(Outcome.fail("its body never went with its chunk; log: " + log()))
                        : null;
            }
            if (tick == wentAt + COME_AFTER) {
                cameAt = tick;
                brought = companion.comeToOwner();
            }
            if (cameAt < 0 || tick < cameAt + WATCH_AFTER_COME) {
                return null;
            }
            long took = saidWhenMade < 0 ? 0 : said.subList(saidWhenMade, said.size()).stream().filter(l -> l.startsWith(HealthWatch.TOOK_PREFIX)).count();
            String detail = Checks.fmt("let go at tick %d; its body went with the chunk at tick %d, health %.1f; come at tick %d:"
                    + " brought %b, new body's health as it was made %.1f; \"took\" lines since it was made: %d; log: %s", GONE_AT,
                    wentAt, wentHealth, cameAt, brought, newHealth, took, log());
            return finish(verdict(brought && wentHealth < FULL_HEALTH && newHealth == wentHealth && took == 0, detail));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; log: " + log()));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * The return after death is at full health, though the body before it came back hurt from its area loading again: the
     * kept health is used once and then forgotten. Its health is set to 10 on tick 10, its area let go on tick 20 and held
     * again 40 ticks after its body went; its next body comes back on the floor with the health it went with. 5 ticks
     * later it is killed; when its countdown ends it comes back at its owner's bed with 20, full health, as a respawned
     * player (the owner, 2026-12-08: the return after death is unchanged, full health and fed). Each health and place is
     * read as that body is made; the return must be at the bed itself, not where it died.
     */
    private static final class ReturnAfterDeathAtFullHealth extends ScriptedCompanionCheck {
        private static final int HOLD_AT = 5;
        private static final int GONE_AT = 20;
        private static final int HELD_AGAIN_AFTER = 40;
        private static final int KILL_AFTER_BACK = 5;
        /** Its return comes 100 ticks after its first tick dead; this leaves room for it. */
        private static final int RETURN_WITHIN = 140;
        private HeldArea area;
        private FloorCount floor;
        private Mannequin lastBody;
        private int wentAt = -1;
        private double wentHealth = -1.0;
        private final List<Double> madeWith = new ArrayList<>();
        /** Where each body was made, read as it was made. */
        private final List<Location> madeAtPlace = new ArrayList<>();
        private Location bed;
        private int backAt = -1;
        private int killedAt = -1;
        private int returnedAt = -1;

        @Override
        public String id() {
            return "demo_return_after_death_at_full_health_after_coming_back_hurt";
        }

        @Override
        public String claim() {
            return "Back hurt after its area loaded again and then killed, the demo companion returns at its owner's bed with full"
                    + " health, 20";
        }

        @Override
        public int timeoutTicks() {
            return GONE_AT + UNLOAD_WITHIN + HELD_AGAIN_AFTER + FloorCount.FULL_WITHIN + KILL_AFTER_BACK + RETURN_WITHIN + 20;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            floor = new FloorCount(area);
            startCompanion(area.place());
            bed = arena.at(OWNER_DX + 2, 0, 0.0F);
            owner.sleptIn(bed);
            lastBody = body();
        }

        @Override
        void onSaid(String line) {
            if (companion != null && line.equals("body spawned")) {
                madeWith.add(body().getHealth());
                madeAtPlace.add(body().getLocation());
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            floor.watch(tick);
            if (tick == HOLD_AT) {
                companion.order(Stance.Order.HOLD);
            }
            if (tick == HURT_AT) {
                body().setHealth(HURT_TO);
            }
            if (tick == GONE_AT) {
                owner.moveTo(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X));
                area.letGo();
            }
            if (wentAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(UNLOADED))) {
                wentAt = tick;
                wentHealth = lastBody.getHealth();
            }
            if (body() != null) {
                lastBody = body();
            }
            if (wentAt < 0) {
                return tick > GONE_AT + UNLOAD_WITHIN ? finish(Outcome.fail("its body never went with its chunk; log: " + log()))
                        : null;
            }
            if (tick == wentAt + HELD_AGAIN_AFTER) {
                floor.holdAgain(tick);
            }
            if (backAt < 0 && madeWith.size() == 1) {
                backAt = tick;
            }
            if (backAt >= 0 && tick == backAt + KILL_AFTER_BACK) {
                killedAt = tick;
                body().setHealth(0.0);
            }
            if (killedAt >= 0 && returnedAt < 0 && madeWith.size() == 2) {
                returnedAt = tick;
            }
            if (floor.gaveUp(tick)) {
                return finish(Outcome.fail("its floor " + floor.detail() + "; log: " + log()));
            }
            if (killedAt >= 0 && returnedAt < 0 && tick > killedAt + RETURN_WITHIN) {
                return finish(Outcome.fail("it never came back after dying; log: " + log()));
            }
            if (returnedAt < 0) {
                return null;
            }
            double back = madeWith.get(0);
            double returned = madeWith.get(1);
            double fromBed = madeAtPlace.get(1).distance(bed);
            String detail = Checks.fmt("its body went with the chunk at tick %d, health %.1f; its floor %s; back at tick %d with"
                    + " health %.1f; killed at tick %d; returned at tick %d with health %.1f, %.2f blocks from the bed; log: %s",
                    wentAt, wentHealth, floor.detail(), backAt, back, killedAt, returnedAt, returned, fromBed, log());
            return finish(verdict(wentHealth < FULL_HEALTH && back == wentHealth && returned == FULL_HEALTH && fromBed < 0.01,
                    detail));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; its floor " + floor.detail() + "; log: " + log()));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }
    /**
     * A second mannequin named Ranger, a bare body the check made that belongs to no companion, stands on the held floor
     * 3 blocks from the companion's post. The companion follows its owner there; on tick 20 its owner goes 200 blocks off
     * and the check lets the area go; 220 ticks after its body went the owner walks back and the area is held again. Once
     * the floor is full and 30 ticks after its next body is made, the stranger is still there and valid, the companion
     * has one body, and the floor counts 2: the companion takes out only the body it had, never another by its name or
     * by where it stands.
     */
    private static final class StrangerOnTheFloorStays extends ScriptedCompanionCheck {
        private static final double STRANGER_DZ = 3.0;
        /** The name the check gives its companion, and the stranger the same one: that is the point of the check. */
        private static final String NAME = "Ranger";
        private HeldArea area;
        private FloorCount floor;
        private Location place;
        private Location away;
        private Mannequin stranger;
        private int wentAt = -1;
        private int newBodyAt = -1;

        @Override
        public String id() {
            return "demo_stranger_named_ranger_on_its_floor_stays";
        }

        @Override
        public String claim() {
            return "Another mannequin named Ranger standing on its area's floor, the demo companion's area unloaded and loaded"
                    + " again leaves that mannequin there and valid, and the companion with one body: 2 on the floor";
        }

        @Override
        public int timeoutTicks() {
            return LET_GO_AT + UNLOAD_WITHIN + ELEVEN_SECONDS + FloorCount.FULL_WITHIN + WATCH_AFTER_BACK + 20;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            floor = new FloorCount(area);
            place = area.place();
            away = arena.at(200, 0, 90.0F);
            stranger = arena.track(CompanionBody.spawn(arena.held, NAME, place.clone().add(0.0, 0.0, STRANGER_DZ),
                    Skins.builtIn(Skins.DEFAULT_BUILT_IN)));
            startCompanion(place, NAME);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            floor.watch(tick);
            if (tick == LET_GO_AT) {
                owner.moveTo(away);
                area.letGo();
            }
            if (wentAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(UNLOADED))) {
                wentAt = tick;
            }
            if (wentAt < 0) {
                return tick > LET_GO_AT + UNLOAD_WITHIN
                        ? finish(Outcome.fail("its body never went with its chunk; log: " + log())) : null;
            }
            if (tick == wentAt + ELEVEN_SECONDS) {
                owner.moveTo(place);
                floor.holdAgain(tick);
            }
            if (tick > wentAt + ELEVEN_SECONDS && newBodyAt < 0 && fresh.contains("body spawned")) {
                newBodyAt = tick;
            }
            if (newBodyAt < 0 || tick < newBodyAt + WATCH_AFTER_BACK) {
                return null;
            }
            if (!floor.isFull()) {
                return floor.gaveUp(tick) ? finish(Outcome.fail("its floor " + floor.detail() + "; log: " + log())) : null;
            }
            List<Mannequin> found = floor.mannequins();
            boolean strangerStays = stranger.isValid() && found.contains(stranger);
            boolean oneOwnBody = found.stream().filter(companion::hasBody).count() == 1;
            String detail = Checks.fmt("let go at tick %d; its body went with the chunk at tick %d; its floor %s; new body at tick"
                            + " %d; the stranger valid %b, on the floor %b; on the floor at tick %d: %s; log: %s", LET_GO_AT, wentAt,
                    floor.detail(), newBodyAt, stranger.isValid(), found.contains(stranger), tick, bodiesFound(found), log());
            return finish(verdict(strangerStays && oneOwnBody && found.size() == 2, detail));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; its floor " + floor.detail() + "; log: " + log()));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }
    /**
     * Full health where nothing is kept: a new companion's first body. Through the demo's own handlers, with a stand-in
     * player: {@code /companion come} brings the companion onto the held floor, its health is set to 10 on tick 10, and on
     * tick 20 its owner goes back to the arena's floor and the check lets the area go, so its hurt body goes with the
     * chunk and the companion keeps that health. 20 ticks after it went, either {@code /companion fresh} makes a new
     * companion beside its owner, or its owner leaves and joins again where they left, 80 blocks off, so by the Epic 0
     * design's decision 38 the companion appears beside them at once, more than 16 blocks from where the last body
     * stood and within 16 blocks of their owner. Either way that first body has 20, full health: what one
     * companion kept is not given to another (the owner, 2026-12-08: a hurt companion stays hurt when its area unloads
     * and loads again; a new companion is as a join makes it).
     *
     * <p>Over the live record a join brings the companion as they went, with the same health (the stored-record page,
     * sections 1, 2 and 10.3): that first body has what the last one had as it went, which the companion kept.
     * {@code /companion fresh} reads no record (10.3), so over the live record too its first body has full health.
     * The shadow's two run over the shadow, which they ask for by name; the live ones take the checks' default demo.
     */
    private static final class NewCompanionAtFullHealth extends DemoChecks.DemoWithStandInPlayer {
        private static final int COME_AT = 5;
        private static final int GONE_AT = 20;
        private static final int AFTER_GONE = 20;
        private static final int REJOIN_AFTER_QUIT = 5;
        private final boolean byJoining;
        private final RecordUse on;
        private HeldArea area;
        private FloorCount floor;
        private Mannequin lastBody;
        private int wentAt = -1;
        private double wentHealth = -1.0;
        private int newCompanionAt = -1;
        private DemoCompanion before;
        private int madeAt = -1;
        private double madeWith = -1.0;
        private double madeFromWhereItStood = -1.0;
        private double madeFromTheOwner = -1.0;
        private boolean madeWithinTheOwnersChunk;
        private Location wentFrom;

        NewCompanionAtFullHealth(boolean byJoining, RecordUse on) {
            this.byJoining = byJoining;
            this.on = on;
        }

        @Override
        DemoMode demoOver(Path recordFolder) {
            return on == RecordUse.LIVE ? super.demoOver(recordFolder)
                    : new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds, recordFolder,
                    RecordUse.SHADOW);
        }

        @Override
        public String id() {
            String rule = byJoining ? "join_after_a_hurt_body_went_has_" : "fresh_after_a_hurt_body_went_has_";
            if (on == RecordUse.LIVE) {
                return "live_demo_" + rule + (byJoining ? "the_health_it_went_with" : "full_health");
            }
            return "shadow_demo_" + rule + "full_health";
        }

        @Override
        public String claim() {
            return (byJoining ? "Its owner leaving and joining again" : "/companion fresh") + " after the demo companion's hurt"
                    + " body went with its area, the new companion's first body has "
                    + (on == RecordUse.SHADOW ? "full health, 20, over the shadow"
                    : byJoining ? "the health that body went with, over the live record"
                    : "full health, 20, over the live record");
        }

        @Override
        public int timeoutTicks() {
            return GONE_AT + UNLOAD_WITHIN + AFTER_GONE + REJOIN_AFTER_QUIT + FloorCount.FULL_WITHIN + 40;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            floor = new FloorCount(area);
            join(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (companion == null) {
                return finish(Outcome.fail("no companion on joining"));
            }
            demo.tick();
            floor.watch(tick);
            if (tick == COME_AT) {
                player.moveTo(area.place());
                companion.comeToOwner();
                arena.track(companion.body());
            }
            if (tick == HURT_AT) {
                companion.body().setHealth(HURT_TO);
            }
            if (tick == GONE_AT) {
                player.moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
                area.letGo();
            }
            if (wentAt < 0 && tick > GONE_AT && companion.waitsUnloaded()) {
                wentAt = tick;
                wentHealth = lastBody.getHealth();
                wentFrom = lastBody.getLocation();
            }
            if (companion.body() != null) {
                lastBody = companion.body();
            }
            if (wentAt < 0) {
                return tick > GONE_AT + UNLOAD_WITHIN ? finish(Outcome.fail("its body never went with its chunk")) : null;
            }
            if (tick == wentAt + AFTER_GONE) {
                before = companion;
                if (byJoining) {
                    quit();
                } else {
                    demo.makeFresh(player.asPlayer());
                    newCompanion(tick);
                }
            }
            if (byJoining && tick == wentAt + AFTER_GONE + REJOIN_AFTER_QUIT) {
                demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
                newCompanion(tick);
            }
            if (newCompanionAt >= 0 && madeAt < 0 && companion.body() != null) {
                madeAt = tick;
                madeWith = companion.body().getHealth();
                madeFromWhereItStood = FollowSteering.horizontalDistance(companion.body().getLocation(), wentFrom);
                Location owner = player.asPlayer().getLocation();
                madeFromTheOwner = FollowSteering.horizontalDistance(companion.body().getLocation(), owner);
                madeWithinTheOwnersChunk = JoinRule.withinAChunk(
                        JoinRule.Spot.of(Locations.position(companion.body().getLocation())),
                        JoinRule.Spot.of(Locations.position(owner)));
                arena.track(companion.body());
            }
            if (floor.gaveUp(tick)) {
                return finish(Outcome.fail("its floor " + floor.detail()));
            }
            if (madeAt < 0) {
                return null;
            }
            String done = Checks.fmt("its body went with the chunk at tick %d, health %.1f; %s at tick %d; the new companion's"
                            + " first body made at tick %d with health %.1f, %.1f blocks from where the last body"
                            + " stood, %.1f from their owner%s", wentAt, wentHealth, byJoining ? "left and joined again"
                            : "made fresh", wentAt + AFTER_GONE, madeAt, madeWith,
                    madeFromWhereItStood, madeFromTheOwner,
                    floor.wasHeldAgain() ? "; its floor " + floor.detail() : "");
            expect(companion != before, "the companion was not replaced");
            expect(wentHealth > 0.0 && wentHealth < FULL_HEALTH, Checks.fmt("its body went with health %.1f, not hurt", wentHealth));
            double due = on == RecordUse.LIVE && byJoining ? wentHealth : FULL_HEALTH;
            expect(madeWith == due, Checks.fmt("the new companion's first body has %.1f, and should have %.1f",
                    madeWith, due));
            expect(!byJoining || madeFromWhereItStood > 16.0, Checks.fmt("joining again, their first body was made %.1f"
                    + " blocks from where the last body stood, not more than 16 (beside their owner)",
                    madeFromWhereItStood));
            expect(!byJoining || madeWithinTheOwnersChunk, Checks.fmt("joining again, their first body was made %.1f"
                    + " blocks from their owner, not within 16 of them", madeFromTheOwner));
            return finish(wrong.isEmpty() ? Outcome.pass(done) : Outcome.fail(done + "; wrong: " + String.join("; ", wrong)));
        }

        private void newCompanion(int tick) {
            companion = demo.of(player.id());
            newCompanionAt = tick;
        }

        private Outcome finish(Outcome outcome) {
            demo.removeAll();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; its floor " + floor.detail() + "; wrong so far: " + wrong));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }
}
