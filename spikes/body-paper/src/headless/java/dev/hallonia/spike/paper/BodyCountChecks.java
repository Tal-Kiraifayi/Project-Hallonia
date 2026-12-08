package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;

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
    /** The unload checks' own bound for a body to go once its chunk is let go. */
    private static final int UNLOAD_WITHIN = 200;
    /** Longer than the 10 seconds after which its owner hears that it is too far away, as in the play that showed it. */
    private static final int ELEVEN_SECONDS = 220;
    /** About 7 seconds, as the area unloaded while a tester respawned in play. */
    private static final int SEVEN_SECONDS = 140;
    private static final int WATCH_AFTER_BACK = 30;
    private static final String UNLOADED = "unloaded with its chunk";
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
                new OneBodyAfterItDiesAsItsAreaUnloads());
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
         * check lets it go: the one scene in which the chunk is unloaded outright, not only left below full. A mannequin
         * saved with the world left on this floor would be saved with the chunk, kept in the check world and counted in
         * the next run; a companion's body is never saved with the world.
         */
        UNLOADED_FAR_FROM_EVERY_HELD_CHUNK("demo_one_body_after_its_area_unloads_far_from_every_held_chunk",
                "Its area unloaded far from every held chunk and loaded again 11 seconds later", HeldArea.FAR, false,
                ELEVEN_SECONDS, NOT_HURT),
        /**
         * As the first scene, with its body's health set to 10 on tick 10, before the area is let go: what health its next
         * body has. Each body is a new mannequin, so it has the mannequin's own full health; only its hunger, which is
         * the companion's, carries over.
         */
        HURT_BEFORE_ITS_AREA_UNLOADS("demo_new_body_after_its_area_loads_again_has_full_health",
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
        /** The health of the next body, read on the tick it was made. */
        private double newHealth = -1.0;

        OneBodyAfterItsAreaLoadsAgain(Scene scene) {
            this.scene = scene;
        }

        @Override
        public String id() {
            return scene.id;
        }

        @Override
        public String claim() {
            return scene.how + ", the demo companion has exactly one body there, its own" + (scene.hurts() ? ", at full health"
                    : "") + ": no other mannequin stands on its area's floor";
        }

        @Override
        public int timeoutTicks() {
            return LET_GO_AT + UNLOAD_WITHIN + scene.heldAgainAfter + WATCH_AFTER_BACK + 40;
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
                newHealth = body().getHealth();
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
                            + " body that went, when held again: %s; new body at tick %d, health %.1f; mannequins on the floor at tick %d:"
                            + " %d [%s]; log: %s", letGoAt, wentAt, wentHealth, floor.detail(), wentBodyWhenHeldAgain, newBodyAt,
                    newHealth, tick, found.size(), describe(found), log());
            return verdict(isOnlyItsBody(found) && healthAsJudged(), detail);
        }

        /** In the hurt scene: the body that went was hurt on that tick, and the next body is at full health. */
        private boolean healthAsJudged() {
            return !scene.hurts() || wentHealth < FULL_HEALTH && newHealth == FULL_HEALTH;
        }

        private String describe(List<Mannequin> found) {
            List<String> each = new ArrayList<>();
            for (Mannequin body : found) {
                String which = companion.hasBody(body) ? "its body" : body.equals(wentBody) ? "the body that went with the chunk"
                        : "another mannequin";
                each.add(Checks.fmt("%s: named %s, companion's mark %b, lived %d ticks, valid %b, health %.1f", which,
                        body.getName(), Companions.isCompanion(body), body.getTicksLived(), body.isValid(), body.getHealth()));
            }
            return String.join("; ", each);
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.clear();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("timed out: let go at tick %d, its body went at tick %d, held again at tick %d,"
                    + " new body at tick %d; log: %s", letGoAt, wentAt, heldAgainAt, newBodyAt, log())));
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
                companion.order(DemoCompanion.Order.HOLD);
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
                    bodiesFound(whereItDied), bodiesFound(atTheBed), log());
            return finish(verdict(whereItDied.isEmpty() && isOnlyItsBody(atTheBed), detail));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.clear();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; its floor " + floor.detail() + "; log: " + log()));
        }
    }
}
