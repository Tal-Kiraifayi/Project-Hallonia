package dev.hallonia.spike.paper;

import static dev.hallonia.spike.paper.HeldArea.UNLOAD_WITHIN;

import dev.hallonia.spike.core.BodyPresence;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.Resurrection;
import dev.hallonia.spike.core.TimeAway;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.world.FollowSteering;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.Location;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Zombie;

/**
 * What its owner hears around a companion's death and return: the owner's parts of 2026-12-07 ({@code DeathLines} in
 * the core), told in chat, with when each is told from the loop contract's row W3 (Proposed). Each check acts on ticks
 * it chooses, so the time in a line is fixed: killed at tick 5, its countdown begins on tick 6 with 100 ticks, so on tick
 * {@code t} it has {@code 106 - t} left, and it ends on tick 106. The lines are written out as the owner hears them. A
 * monster is placed by the check and held there with no AI. They prove what the server does, not what a client draws.
 */
final class DeathAndReturnChecks {
    private static final int KILLED_AT = 5;
    /** The tick its countdown ends, the return first tried. */
    private static final int COUNTDOWN_ENDS_AT = 106;
    private static final String KILLED_BESIDE_OWNER =
            "Ranger was killed. They come back at your side in 5 seconds, once no monster is within 10 blocks there.";
    private static final String RETURNED_BESIDE_OWNER = "Ranger is resurrected now at your side.";
    private static final String KILLED_AT_BED =
            "Ranger was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks there.";

    private DeathAndReturnChecks() {
    }

    static List<Check> all() {
        return List.of(
                new ComeWhileDeadTellsTheTimeLeft(),
                new ReturnHeldByAMonster(),
                new ReturnHeldForGround(),
                new ReturnHeldAsksForHomeOnlyInItsTries(),
                new ReturnBesideAnOwnerFarFromHome(),
                new ReturnAtHomeForAnOwnerExactly128Away(),
                new ReturnBesideAnOwnerWaitsForAMonsterThereNotAtHome(),
                new ReturnPlaceChangesBetweenTwoTries(),
                new ReturnTellsItsOwner(),
                new AreaUnloadedTellsTooFarAway(1),
                new OwnerLeavesInItsReturn(),
                new ComeAsItsChunkUnloads(),
                new ReturnHeldWithItsHomeWorldNotLoaded(),
                new AreaUnloadedTellsTooFarAway(2),
                new ComeInTheTickOfDeath(),
                new TooFarAwayAfterTenSeconds(false),
                new TooFarAwayAfterTenSeconds(true),
                new ComeBeforeTenSeconds(),
                new BackOnTheTenthSecond(),
                new HungerWhileDead());
    }

    /** A companion beside a stand-in owner who slept in a bed 2 blocks in front of them, killed on tick 5. */
    private abstract static class KilledBesideItsOwner extends ScriptedCompanionCheck {
        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            owner.sleptIn(arena.at(OWNER_DX + 2, 0, 0.0F));
        }

        @Override
        final Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            return afterKill(arena, tick);
        }

        abstract Outcome afterKill(Arena arena, int tick);

        Outcome toldExactly(List<String> expected) {
            return verdict(owner.told().equals(expected), Checks.fmt("owner told: %s; log: %s", owner.told(), log()));
        }
    }

    /**
     * {@code /companion come} twice while it is dead and its countdown runs, on tick 25 with 81 ticks left and on tick 66
     * with 40 left: each time its owner hears that it is dead, where it comes back and the time left, the seconds rounded
     * up. The owner's words: "ok could we append a timer var into the string making it : "$name is dead. Resurrection at
     * $location in $MM:SS"". It is still dead after each, and not moved.
     */
    private static final class ComeWhileDeadTellsTheTimeLeft extends KilledBesideItsOwner {
        private static final int FIRST_COME_AT = 25;
        private static final int SECOND_COME_AT = 66;
        private Location diedAt;
        private boolean broughtByAny;

        @Override
        public String id() {
            return "demo_come_while_dead_tells_the_time_left";
        }

        @Override
        public String claim() {
            return "Called with /companion come twice while dead in its countdown, the demo companion's owner hears each time that"
                    + " it is dead and the time left to its return at their bed, 00:05 and then 00:02, and it is not brought";
        }

        @Override
        public int timeoutTicks() {
            return SECOND_COME_AT + 10;
        }

        @Override
        Outcome afterKill(Arena arena, int tick) {
            if (tick == FIRST_COME_AT) {
                diedAt = body().getLocation();
                broughtByAny |= companion.comeToOwner();
            }
            if (tick == SECOND_COME_AT) {
                broughtByAny |= companion.comeToOwner();
            }
            if (tick <= SECOND_COME_AT) {
                return null;
            }
            boolean stayedDead = body().isDead() && body().getLocation().equals(diedAt);
            if (broughtByAny || !stayedDead) {
                return Outcome.fail(Checks.fmt("brought: %b; still dead where it died: %b; owner told: %s; log: %s", broughtByAny,
                        stayedDead, owner.told(), log()));
            }
            return toldExactly(List.of(KILLED_AT_BED,
                    "Ranger is dead. Resurrection at your bed in 00:05",
                    "Ranger is dead. Resurrection at your bed in 00:02"));
        }
    }

    /**
     * {@code /companion come} typed in the very tick it is killed, before the companion's first tick dead, when its return
     * has not begun: it counts as dead all the same, its body being in the world and dead. Its owner hears that it is dead
     * and the whole countdown, "00:05"; it is not brought, so the typed word is not taken on and raises no version (loop
     * contract, section 6); its body stays where it died. The line that it was killed follows on its next tick.
     */
    private static final class ComeInTheTickOfDeath extends KilledBesideItsOwner {
        private static final int VERDICT_AT = KILLED_AT + 5;
        private Location diedAt;
        private boolean brought;

        @Override
        public String id() {
            return "demo_come_in_the_tick_of_death_tells_the_whole_countdown";
        }

        @Override
        public String claim() {
            return "Called with /companion come in the tick it is killed, before its first tick dead, the demo companion's owner"
                    + " hears that it is dead and 00:05 to its return at their bed, and it is not brought";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        Outcome afterKill(Arena arena, int tick) {
            if (tick == KILLED_AT) {
                diedAt = body().getLocation();
                brought = companion.comeToOwner();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            boolean stayed = body().isDead() && body().getLocation().equals(diedAt);
            if (brought || !stayed) {
                return Outcome.fail(Checks.fmt("brought: %b; still dead where it died: %b; owner told: %s; log: %s", brought, stayed,
                        owner.told(), log()));
            }
            return toldExactly(List.of("Ranger is dead. Resurrection at your bed in 00:05", KILLED_AT_BED));
        }
    }

    /**
     * {@code /companion hunger} typed by a stand-in player on tick 25, while Ranger is dead and their countdown runs: the
     * line that player is sent says they are away until they return, in place of their food and health. Typed again once
     * they are back at their owner's bed, the line sent begins with them fed as a respawned player: food 20 of 20,
     * saturation 5.0 (WorldReturn). Both are read from the lines that player was sent (SES-13, lines 4 and 5, by
     * decision 9). The stand-in joins a demo of the check's own, having slept in a bed beside where they stand, so Ranger
     * is made by that join, as a player finds them, and comes back there; the kill sets their body's health to 0, on tick
     * 5 as in the other checks here. Their food is set directly to 16 before the kill: below full, but too high for them
     * to eat bread, which they eat at 15 or below. The check asserts it still reads 16 on the last tick before the return,
     * so the 20 after it is the return's feeding, not a meal.
     */
    private static final class HungerWhileDead extends DemoChecks.DemoWithStandInPlayer {
        private static final int ASKED_AT = 25;
        private static final int FOOD_BEFORE = 16;
        /**
         * Ticks allowed past the countdown's end. Nothing here holds the return (no monster near the bed, its ground clear),
         * so it comes on that tick; one second more is room for the tick it is seen on, not for a return held.
         */
        private static final int RETURN_MARGIN = 20;
        private static final String AWAY = "Ranger is away until they return.";
        private static final String FED = "Ranger: food 20 of 20, saturation 5.0, ";
        private List<String> sentWhileDead = List.of();
        private boolean deadWhenAsked;
        private int foodOnTheLastDeadTick = -1;

        @Override
        public void start(Arena arena) {
            join(arena);
            if (companion != null && companion.body() != null) {
                companion.hunger().set(FOOD_BEFORE, 0.0F);
            }
        }

        @Override
        public String id() {
            return "demo_hunger_while_dead_tells_away_until_they_return";
        }

        @Override
        public String claim() {
            return "/companion hunger typed by a player while the demo companion is dead in their countdown sends that player"
                    + " \"" + AWAY + "\" and nothing else; their food still reads 16 on the last tick before the return; typed"
                    + " again once they are back, it sends one line, beginning \"" + FED + "\"";
        }

        @Override
        public int timeoutTicks() {
            return COUNTDOWN_ENDS_AT + RETURN_MARGIN;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (companion == null || companion.body() == null) {
                demo.removeAll();
                return Outcome.fail("the join gave no companion with a body");
            }
            demo.tick();
            if (tick == KILLED_AT) {
                companion.body().setHealth(0.0);
            }
            Presence presence = companion.presence();
            if (presence == Presence.DEAD) {
                foodOnTheLastDeadTick = companion.hunger().foodLevel();
            }
            if (tick == ASKED_AT) {
                deadWhenAsked = presence == Presence.DEAD;
                sentWhileDead = typedHunger();
            }
            if (tick <= ASKED_AT || presence != Presence.HERE) {
                return null;
            }
            List<String> sentOnceBack = typedHunger();
            demo.removeAll();
            expect(deadWhenAsked, "not dead when asked on tick " + ASKED_AT);
            expect(sentWhileDead.equals(List.of(AWAY)), "while dead the stand-in was sent " + sentWhileDead);
            expect(foodOnTheLastDeadTick == FOOD_BEFORE, "food on the last tick before the return: " + foodOnTheLastDeadTick);
            expect(sentOnceBack.size() == 1 && sentOnceBack.getFirst().startsWith(FED), "once back the stand-in was sent "
                    + sentOnceBack);
            String detail = Checks.fmt("dead when asked: %b; typed hunger on tick %d, the stand-in was sent: %s; food on the last"
                    + " tick before the return: %d; back by tick %d, typed hunger, the stand-in was sent: %s", deadWhenAsked, ASKED_AT,
                    sentWhileDead, foodOnTheLastDeadTick, tick, sentOnceBack);
            return wrong.isEmpty() ? Outcome.pass(detail) : Outcome.fail("wrong: " + String.join("; ", wrong) + " / " + detail);
        }

        /** {@code /companion hunger}, through the command a player types; the lines that player was sent for it. */
        private List<String> typedHunger() {
            int from = player.heard().size();
            demo.command().onCommand(player.asPlayer(), null, "companion", new String[] {"hunger"});
            return List.copyOf(player.heard().subList(from, player.heard().size()));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            demo.removeAll();
            return Outcome.fail(Checks.fmt("not back by tick %d; while dead the stand-in was sent: %s; wrong so far: %s",
                    timeoutTicks(), sentWhileDead, wrong));
        }
    }
    /**
     * A zombie, placed by the check with no AI, 3 blocks from its owner's bed: when its countdown ends on tick 106 the
     * return is held, and its owner is told once, then; {@code /companion come} on tick 120 hears that it is dead and what
     * holds it. The zombie is taken away on tick 130, and it comes back on its next try, tick 146, its owner told so. The log
     * keeps its line for the hold.
     */
    private static final class ReturnHeldByAMonster extends KilledBesideItsOwner {
        private static final int COME_AT = 120;
        private static final int MONSTER_LEAVES_AT = 130;
        private static final int VERDICT_AT = 150;
        private Zombie monster;

        @Override
        public String id() {
            return "demo_return_held_by_a_monster_tells_its_owner";
        }

        @Override
        public String claim() {
            return "Its return held by a monster near its owner's bed, the demo companion's owner is told once when the hold begins"
                    + " that it cannot resurrect until monsters are gone, hears that it is dead and why on /companion come, and is"
                    + " told when it is back";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            super.start(arena);
            monster = arena.mob(Zombie.class, OWNER_DX + 5, 0);
            // It only has to stand near the bed; with no AI it starts no fight and stays put.
            monster.setAI(false);
        }

        @Override
        Outcome afterKill(Arena arena, int tick) {
            if (tick == COME_AT) {
                companion.comeToOwner();
            }
            if (tick == MONSTER_LEAVES_AT) {
                monster.remove();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            if (timesSaid("return delayed") != 1 || timesSaid("body spawned") != 2) {
                return Outcome.fail("held in the log " + timesSaid("return delayed") + " times, bodies " + timesSaid("body spawned")
                        + "; log: " + log());
            }
            return toldExactly(List.of(KILLED_AT_BED,
                    "Ranger cannot resurrect until monsters are gone",
                    "Ranger is dead. Ranger cannot resurrect until monsters are gone",
                    "Ranger is resurrected now at your bed."));
        }
    }

    /**
     * The owner's rulings of 2026-12-25 and 2026-12-26: more than 128 blocks from its bed, the owner has their companion
     * come back beside them. The owner's bed is 400 blocks off in a chunk that nothing holds, which the check lets go of
     * at once; the companion is killed once that chunk has unloaded. Its owner is told it comes back "at your side",
     * it comes back within 5 blocks of its owner, and the owner's respawn point is read once in each try (the one home the try measures from).
     */
    private static final class ReturnBesideAnOwnerFarFromHome extends ScriptedCompanionCheck {
        private static final double BESIDE = 5.0;
        private HeldArea area;
        private ChunkTraffic traffic;
        private int killedAt = -1;
        private int loadsAtKill;

        @Override
        public String id() {
            return "demo_return_beside_an_owner_far_from_home";
        }

        @Override
        public String claim() {
            return "Killed with its owner 400 blocks from their bed, the demo companion comes back beside its owner, who is"
                    + " told so";
        }

        @Override
        public int timeoutTicks() {
            return 1 + UNLOAD_WITHIN + 1 + Resurrection.COUNTDOWN_TICKS + 60;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.at(arena, HeldArea.FAR);
            Location home = area.place();
            traffic = ChunkTraffic.watch(home.getWorld(), home.getBlockX(), home.getBlockZ());
            startCompanion(arena, OWNER_DX, 0);
            owner.sleptIn(home);
            area.letGo();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (killedAt < 0) {
                if (traffic.unloads() > 0) {
                    killedAt = tick;
                    loadsAtKill = traffic.loads();
                    body().setHealth(0.0);
                }
                return null;
            }
            if (timesSaid("body spawned") < 2) {
                return null;
            }
            double fromOwner = body().getLocation().distance(owner.location());
            String detail = Checks.fmt("killed at tick %d once the bed's chunk had unloaded; owner told: %s; body %.1f blocks"
                    + " from its owner; respawn point read %d times; home chunk loads since the kill: %d (not judged); log: %s",
                    killedAt, owner.told(), fromOwner, owner.respawnPointReads(), traffic.loads() - loadsAtKill, log());
            boolean pass = owner.told().equals(List.of(KILLED_BESIDE_OWNER, RETURNED_BESIDE_OWNER)) && fromOwner < BESIDE;
            finish();
            return verdict(pass, detail);
        }

        private void finish() {
            traffic.stop();
            companion.remove();
            area.putBack();
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            String detail = "no return, or the chunk had not unloaded, by the limit; killed at tick " + killedAt
                    + "; owner told: " + owner.told() + "; log: " + log();
            finish();
            return Outcome.fail(detail);
        }

        @Override
        public void onThrow(Arena arena) {
            if (traffic != null) {
                traffic.stop();
            }
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * The same ruling at its edge: "128 blocks", and 128 is not more than 128. The owner's bed is on a held floor exactly
     * 128 blocks from its owner along Z, the same height (height is not asked): the companion comes back at the bed, its
     * owner told "at your bed", not beside them.
     */
    private static final class ReturnAtHomeForAnOwnerExactly128Away extends ScriptedCompanionCheck {
        private static final double AT_THE_BED = 5.0;
        private static final double LIMIT = 128.0;
        private HeldArea area;

        @Override
        public String id() {
            return "demo_return_at_home_for_an_owner_exactly_128_blocks_away";
        }

        @Override
        public String claim() {
            return "Killed with its owner exactly 128 blocks from their bed, the demo companion comes back at the bed, not"
                    + " beside its owner, who is told so";
        }

        @Override
        public int timeoutTicks() {
            return KILLED_AT + 1 + Resurrection.COUNTDOWN_TICKS + 60;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.at(arena, LIMIT);
            startCompanion(arena, 0, 0);
            owner.sleptIn(area.place());
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            if (tick <= KILLED_AT || timesSaid("body spawned") < 2) {
                return null;
            }
            double flat = FollowSteering.horizontalDistance(owner.location(), area.place());
            double fromBed = body().getLocation().distance(area.place());
            String detail = Checks.fmt("the scene: owner %.2f blocks from the bed, flat; body %.1f blocks from the bed; owner"
                    + " told: %s; log: %s", flat, fromBed, owner.told(), log());
            boolean pass = flat == LIMIT && fromBed < AT_THE_BED && owner.told().size() >= 2
                    && owner.told().subList(0, 2).equals(List.of(KILLED_AT_BED, "Ranger is resurrected now at your bed."));
            finish();
            return verdict(pass, detail);
        }

        private void finish() {
            companion.remove();
            area.putBack();
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            String detail = "no return by the limit; owner told: " + owner.told() + "; log: " + log();
            finish();
            return Outcome.fail(detail);
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * Beside its owner it is safe by the same rule as at home: no monster within 10 blocks of the place. The owner's bed is
     * 400 blocks off, in a chunk the check never holds; a zombie with no AI stands 5 blocks from the owner. The return is
     * held, told once, "cannot resurrect until monsters are gone", and stays held for two more tries (so it asks beside
     * the owner, where the zombie is, and not at the bed, where there is none); once the zombie is taken away it comes
     * back beside its owner.
     */
    private static final class ReturnBesideAnOwnerWaitsForAMonsterThereNotAtHome extends ScriptedCompanionCheck {
        private static final int TWO_MORE_TRIES = 2 * Resurrection.TRY_EVERY_TICKS + 2;
        private Zombie monster;
        private int heldSeenAt = -1;
        private int monsterGoneAt = -1;

        @Override
        public String id() {
            return "demo_return_beside_an_owner_waits_for_a_monster_beside_them";
        }

        @Override
        public String claim() {
            return "Killed with its owner 400 blocks from their bed and a monster beside the owner, the demo companion is held"
                    + " for the monster, told once, and comes back beside its owner once the monster is gone";
        }

        @Override
        public int timeoutTicks() {
            return KILLED_AT + 1 + Resurrection.COUNTDOWN_TICKS + TWO_MORE_TRIES + 3 * Resurrection.TRY_EVERY_TICKS + 40;
        }

        @Override
        public void start(Arena arena) {
            Location home = arena.at(0, HeldArea.FAR, 0.0F);
            startCompanion(arena, OWNER_DX, 0);
            owner.sleptIn(home);
            monster = arena.mob(Zombie.class, OWNER_DX + 5, 0);
            monster.setAI(false);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            if (heldSeenAt < 0 && timesSaid("return delayed") > 0) {
                heldSeenAt = tick;
            }
            if (heldSeenAt >= 0 && monsterGoneAt < 0 && tick >= heldSeenAt + TWO_MORE_TRIES) {
                boolean stillDead = timesSaid("body spawned") < 2;
                if (!stillDead) {
                    return finish(false, "it came back while the monster stood beside its owner");
                }
                monster.remove();
                monsterGoneAt = tick;
            }
            if (monsterGoneAt < 0 || timesSaid("body spawned") < 2) {
                return null;
            }
            return finish(owner.told().equals(List.of(KILLED_BESIDE_OWNER, "Ranger cannot resurrect until monsters are gone",
                    RETURNED_BESIDE_OWNER)), "held seen on tick " + heldSeenAt + ", monster taken"
                    + " away on tick " + monsterGoneAt);
        }

        private Outcome finish(boolean pass, String what) {
            String detail = Checks.fmt("%s; owner told: %s; respawn point read %d times; log: %s", what,
                    owner.told(), owner.respawnPointReads(), log());
            companion.remove();
            monster.remove();
            return verdict(pass, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(false, "no return by the limit, held seen on tick " + heldSeenAt);
        }

    }
    /**
     * The place is decided in each try, from where the owner is then. The owner's bed is on a held floor 100 blocks from
     * its owner (home), with a zombie with no AI on it: the return is held for it, told once. The owner then goes to a
     * second held floor 40 blocks the other way, 140 blocks from the bed (more than 128), with clear ground beside
     * them; the zombie stays at home. At the next try the companion comes back beside its owner, which no longer asks
     * about the bed's monster: it is told "at your side", and the zombie is still there.
     */
    private static final class ReturnPlaceChangesBetweenTwoTries extends ScriptedCompanionCheck {
        private static final double BED_DZ = 100.0;
        private static final double AWAY_DZ = -40.0;
        private static final double BESIDE = 5.0;
        private HeldArea bedFloor;
        private HeldArea awayFloor;
        private Zombie monster;
        private int heldSeenAt = -1;

        @Override
        public String id() {
            return "demo_return_place_changes_between_two_tries";
        }

        @Override
        public String claim() {
            return "Held for a monster at its owner's bed 100 blocks from them, the demo companion comes back beside its"
                    + " owner at the next try once they are 140 blocks from the bed, the monster still at the bed";
        }

        @Override
        public int timeoutTicks() {
            return KILLED_AT + 1 + Resurrection.COUNTDOWN_TICKS + 3 * Resurrection.TRY_EVERY_TICKS + 60;
        }

        @Override
        public void start(Arena arena) {
            bedFloor = HeldArea.at(arena, BED_DZ);
            awayFloor = HeldArea.at(arena, AWAY_DZ);
            startCompanion(arena, 0, 0);
            owner.sleptIn(bedFloor.place());
            monster = arena.mob(Zombie.class, 0, BED_DZ);
            monster.setAI(false);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            if (heldSeenAt < 0 && timesSaid("return delayed") > 0) {
                heldSeenAt = tick;
                owner.moveTo(awayFloor.place());
            }
            if (heldSeenAt < 0 || timesSaid("body spawned") < 2) {
                return null;
            }
            double fromOwner = body().getLocation().distance(owner.location());
            double ownerFromBed = FollowSteering.horizontalDistance(owner.location(), bedFloor.place());
            boolean pass = owner.told().equals(List.of(KILLED_AT_BED, "Ranger cannot resurrect until monsters are gone",
                    RETURNED_BESIDE_OWNER)) && fromOwner < BESIDE && ownerFromBed > 128.0 && monster.isValid()
                    && tick == heldSeenAt + Resurrection.TRY_EVERY_TICKS;
            String detail = Checks.fmt("held seen and owner moved on tick %d, %.0f blocks from the bed; body %.1f blocks from"
                    + " its owner; zombie still there: %b; back on tick %d; owner told: %s; log: %s", heldSeenAt, ownerFromBed, fromOwner,
                    monster.isValid(), tick, owner.told(), log());
            finish();
            return verdict(pass, detail);
        }

        private void finish() {
            companion.remove();
            monster.remove();
            bedFloor.putBack();
            awayFloor.putBack();
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            String detail = "no return beside its owner by the limit; held seen on tick " + heldSeenAt + "; owner told: "
                    + owner.told() + "; log: " + log();
            finish();
            return Outcome.fail(detail);
        }

        @Override
        public void onThrow(Arena arena) {
            if (bedFloor != null) {
                bedFloor.putBack();
            }
            if (awayFloor != null) {
                awayFloor.putBack();
            }
        }
    }

    /**
     * Known issue HAL-DEF-18 (#413): a waiting return asks for its home only in its tries. A companion killed beside its
     * owner, whose respawn point is a bed with no ground at it (40 blocks up in the air) in the chunk of a
     * {@link HeldArea} 400 blocks off, which the check lets go of at once; the companion is killed once that chunk has
     * unloaded. The stand-in owner counts each read of its respawn point, which is what asks for the home, and the check
     * reads that count on every tick. Since #419 a try resolves one home, once, and the monster question, the ground and
     * the line told when the hold begins all read that answer (derived from that rule, not from a run: before it the
     * figures were 3 in the first try and 2 in each later one): in the 100 ticks from the end of the countdown there is
     * 1 read in each of the tries 0, 20, 40, 60 and 80 ticks on, and none in the ticks between. The return stays held for lack of
     * ground, told once. The loads and unloads of the home chunk are in the detail and judge nothing: what the real
     * lookup of a player's bed does with a far bed is not shown here, the stand-in only returns the point. Since #419 a
     * companion comes back beside an owner more than 128 blocks from their bed, so the check moves its owner to 100 blocks
     * from the bed in the tick of the kill: the home is then asked for, as it was.
     */
    private static final class ReturnHeldAsksForHomeOnlyInItsTries extends ScriptedCompanionCheck {
        private static final int WINDOW = 100;
        /** The ticks from the end of the countdown, and the reads in each, written out. */
        private static final Map<Integer, Integer> EXPECTED_READS = Map.of(0, 1, 20, 1, 40, 1, 60, 1, 80, 1);
        private static final String NO_GROUND_LINE = "Ranger cannot manifest here";
        private HeldArea area;
        private ChunkTraffic traffic;
        private int killedAt = -1;
        private int readsBefore;
        private int loadsAtStart;
        private int unloadsAtStart;
        private final Map<Integer, Integer> reads = new TreeMap<>();

        @Override
        public String id() {
            return "demo_return_held_asks_for_home_only_in_its_tries";
        }

        @Override
        public String claim() {
            return "Killed with its owner's respawn point, with no ground at it, in a chunk that nothing holds, 400 blocks from"
                    + " where its owner stood and 100 from where its owner is, the demo companion's return is held for lack of"
                    + " ground, told once, and over the 100 ticks after its countdown its owner's respawn point is read once in"
                    + " each of the tries 0, 20, 40, 60 and 80 ticks on, and in no other tick";
        }

        @Override
        public int timeoutTicks() {
            return 1 + UNLOAD_WITHIN + 1 + Resurrection.COUNTDOWN_TICKS + WINDOW + 20;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.at(arena, HeldArea.FAR);
            Location home = area.place().add(0.0, 40.0, 0.0);
            traffic = ChunkTraffic.watch(home.getWorld(), home.getBlockX(), home.getBlockZ());
            startCompanion(arena, OWNER_DX, 0);
            owner.sleptIn(home);
            area.letGo();
        }

        @Override
        void beforeCompanionTick(int tick) {
            readsBefore = owner.respawnPointReads();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (killedAt < 0) {
                if (traffic.unloads() > 0) {
                    killedAt = tick;
                    body().setHealth(0.0);
                    // Home is far from where its owner stood; the ruling brings the companion beside a far owner, so the
                    // owner goes to 100 blocks from its home: not more than 128, so home is asked for as before.
                    owner.moveTo(arena.at(OWNER_DX, HeldArea.FAR - 100.0, Arena.FACING_PLUS_X));
                }
                return null;
            }
            int windowStart = killedAt + 1 + Resurrection.COUNTDOWN_TICKS;
            if (tick == windowStart - 1) {
                loadsAtStart = traffic.loads();
                unloadsAtStart = traffic.unloads();
            }
            int read = owner.respawnPointReads() - readsBefore;
            if (tick >= windowStart && read > 0) {
                reads.put(tick - windowStart, read);
            }
            if (tick < windowStart + WINDOW - 1) {
                return null;
            }
            boolean held = companion.presence() == Presence.DEAD;
            long holdLines = owner.told().stream().filter(NO_GROUND_LINE::equals).count();
            String detail = Checks.fmt("killed at tick %d once its chunk had unloaded; from tick %d, the ticks (counted from"
                    + " it) with reads of the respawn point and how many: %s; expected %s; hold line told %d times; still"
                    + " held at the end: %b; in the window the home chunk had %d loads and %d unloads (not judged); log: %s",
                    killedAt, windowStart, reads, new TreeMap<>(EXPECTED_READS), holdLines, held,
                    traffic.loads() - loadsAtStart, traffic.unloads() - unloadsAtStart, log());
            finish();
            return verdict(held && holdLines == 1 && reads.equals(new TreeMap<>(EXPECTED_READS)), detail);
        }

        private void finish() {
            traffic.stop();
            companion.remove();
            area.putBack();
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            String detail = "its chunk had not unloaded, or the window did not end, by the limit; killed at tick " + killedAt
                    + "; ticks with reads: " + reads;
            finish();
            return Outcome.fail(detail);
        }

        @Override
        public void onThrow(Arena arena) {
            if (traffic != null) {
                traffic.stop();
            }
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * Its owner's bed in the air (40 blocks over the arena, in the stand-in's word), so there is no ground there when its
     * countdown ends on tick 106: the wait for ground is told as before, and then, once, that it cannot manifest there,
     * "here" being the place it would come back. {@code /companion come} on tick 120 hears that it is dead and what holds
     * it.
     */
    private static final class ReturnHeldForGround extends KilledBesideItsOwner {
        private static final int COME_AT = 120;
        private static final int VERDICT_AT = 130;

        @Override
        public String id() {
            return "demo_return_held_for_ground_tells_its_owner";
        }

        @Override
        public String claim() {
            return "Its return held for lack of ground at its owner's bed, the demo companion's owner is told once when the hold"
                    + " begins that it cannot manifest here, and hears that it is dead and why on /companion come";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            super.start(arena);
            owner.sleptIn(ArrivalChecks.inTheAir(arena));
        }

        @Override
        Outcome afterKill(Arena arena, int tick) {
            if (tick == COME_AT) {
                companion.comeToOwner();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            return toldExactly(List.of(KILLED_AT_BED,
                    "Ranger is waiting: there is no ground they can stand on at your bed.",
                    "Ranger cannot manifest here",
                    "Ranger is dead. Ranger cannot manifest here"));
        }
    }

    /**
     * Its owner's bed in a world that is not loaded: held as lack of ground, with that hold's lines, and nothing thrown.
     * The stand-in's bed is a place with no world, which Location#isWorldLoaded reports as not loaded, as it does for a
     * world unloaded since; a world made and unloaded during the run was not staged, as making one holds up every other
     * check's ticks. When its countdown ends on tick 106 the wait is told naming the bed, then once that it cannot
     * manifest here; {@code /companion come} on tick 120 hears that it is dead and what holds it.
     */
    private static final class ReturnHeldWithItsHomeWorldNotLoaded extends KilledBesideItsOwner {
        private static final int COME_AT = 120;
        private static final int VERDICT_AT = 130;

        @Override
        public String id() {
            return "demo_return_held_with_its_home_world_not_loaded";
        }

        @Override
        public String claim() {
            return "Its owner's bed in a world that is not loaded, the demo companion's return is held as for lack of ground, its"
                    + " owner told so once when the hold begins and on /companion come, and nothing is thrown";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            super.start(arena);
            Location bed = arena.at(OWNER_DX + 2, 0, 0.0F);
            owner.sleptIn(new Location(null, bed.getX(), bed.getY(), bed.getZ()));
        }

        @Override
        Outcome afterKill(Arena arena, int tick) {
            if (tick == COME_AT) {
                companion.comeToOwner();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            return toldExactly(List.of(KILLED_AT_BED,
                    "Ranger is waiting: there is no ground they can stand on at your bed.",
                    "Ranger cannot manifest here",
                    "Ranger is dead. Ranger cannot manifest here"));
        }
    }

    /** Back at its owner's bed when its countdown ends on tick 106: its owner is told so once, and nothing more by tick 146. */
    private static final class ReturnTellsItsOwner extends KilledBesideItsOwner {
        private static final int VERDICT_AT = COUNTDOWN_ENDS_AT + 40;

        @Override
        public String id() {
            return "demo_return_tells_its_owner_once";
        }

        @Override
        public String claim() {
            return "Back at its owner's bed after dying, the demo companion's owner is told once that it is resurrected now at"
                    + " their bed";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        Outcome afterKill(Arena arena, int tick) {
            if (tick < VERDICT_AT) {
                return null;
            }
            if (body().isDead() || timesSaid("body spawned") != 2) {
                return Outcome.fail("not back by tick " + tick + "; log: " + log());
            }
            return toldExactly(List.of(KILLED_AT_BED, "Ranger is resurrected now at your bed."));
        }
    }

    /**
     * Its area unloaded by the scene, not by chance: the companion follows its owner on the floor of a {@link HeldArea}.
     * On tick 20 the check takes its ticket away, so nothing holds the chunk, with its owner still beside it (a stand-in,
     * who holds no chunk loaded). The check looks each tick, before the companion's tick, for its body no longer valid,
     * and on that tick reads that the area is not full, so that the body is known to have gone because the area
     * unloaded, and moves its owner 200 blocks off, as {@code follow_unloaded_as_its_owner_went_says_it_cannot_keep_up}
     * does: how many ticks the server takes to drop the chunk does not matter. The companion's tick that follows is the
     * first to find the body gone, and its owner is told what the game says today at that moment, that it cannot keep up
     * and where it waits, and, once it has been gone 200 of its ticks, that it is too far away (the owner, 2026-12-07:
     * told only once it has been gone 10 seconds; the loop contract, W3; until then that line came on the tick its body
     * went). Then, 220
     * ticks after its body went, its owner walks back and the chunk is held again: it reappears where it stood, and
     * nothing is said. With two unloads, 20 ticks after it reappears the chunk is let go again, its owner going as its
     * body goes, and the same two lines come again, once: once each time. Each line is judged with the tick it came on,
     * and its owner must have gone on the tick each body went. At the end the mannequins on its floor are counted:
     * exactly one, its own.
     */
    private static final class AreaUnloadedTellsTooFarAway extends ScriptedCompanionCheck {
        private static final int GONE_AT = 20;
        /** Longer than the 10 seconds, so that the line comes before it is back. */
        private static final int BACK_AFTER = 220;
        private static final int AGAIN_AFTER = 20;
        private static final int WATCH_AFTER_BACK = 30;
        private static final String UNLOADED = BodyPresence.UNLOADED_PREFIX + ": waits at ";
        private final int unloads;
        private final List<Integer> unloadedAt = new ArrayList<>();
        /** The tick its owner went 200 blocks off, each time: the first tick its body was seen gone. */
        private final List<Integer> ownerWentAt = new ArrayList<>();
        /** Whether the area was full on each of those ticks: it must not be, the body gone because the area unloaded. */
        private final List<Boolean> fullWhenGone = new ArrayList<>();
        private final HeardByTick heard = new HeardByTick();
        private HeldArea area;
        private FloorCount floor;
        private GoneWithItsArea watch;
        private Location place;
        private Location away;
        private int goneAt = GONE_AT;
        /** The tick by which the unload owed for the last departure must have come; -1 while none is owed. */
        private int unloadDueBy = -1;
        private int backAt = -1;
        private int verdictAt = -1;

        AreaUnloadedTellsTooFarAway(int unloads) {
            this.unloads = unloads;
        }

        @Override
        public String id() {
            return unloads == 1 ? "demo_area_unloaded_tells_its_owner_too_far_away"
                    : "demo_area_unloaded_twice_tells_its_owner_twice";
        }

        @Override
        public String claim() {
            return unloads == 1
                    ? "Its area unloaded and its owner gone 200 blocks off on the tick its body went, the demo companion's owner"
                            + " is told that it cannot keep up and where it waits, then once, 10 seconds after it went, that it is too"
                            + " far away, and nothing when it reappears"
                    : "Its area unloaded twice and its owner gone 200 blocks off on the tick its body went each time, the demo"
                            + " companion's owner is told twice, once each time, that it cannot keep up and where it waits, then, 10"
                            + " seconds after it went, that it is too far away";
        }

        @Override
        public int timeoutTicks() {
            return unloads * (GONE_AT + UNLOAD_WITHIN + BACK_AFTER + AGAIN_AFTER + WATCH_AFTER_BACK) + 40;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            floor = new FloorCount(area);
            watch = new GoneWithItsArea(area);
            place = area.place();
            away = arena.at(200, 0, 90.0F);
            startCompanion(place);
        }

        @Override
        void beforeCompanionTick(int tick) {
            watch.look(tick, body(), () -> {
                fullWhenGone.add(watch.fullWhenGone());
                owner.moveTo(away);
                ownerWentAt.add(tick);
            });
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            floor.watch(tick);
            if (tick == goneAt) {
                watch.letGo(tick);
                unloadDueBy = tick + UNLOAD_WITHIN;
            }
            heard.note(tick, owner.told());
            if (fresh.stream().anyMatch(line -> line.startsWith(UNLOADED))) {
                unloadedAt.add(tick);
                backAt = tick + BACK_AFTER;
                unloadDueBy = -1;
                if (ownerWentAt.size() < unloadedAt.size()) {
                    return finish(Outcome.fail(Checks.fmt("its body went with the area at tick %d, but the check never saw it"
                            + " gone before the companion's tick, so its owner was not moved; log: %s", tick, log())));
                }
            }
            if (unloadDueBy >= 0 && tick > unloadDueBy) {
                return finish(Outcome.fail(Checks.fmt("not unloaded %d ticks after the chunk was let go on tick %d; owner told: %s;"
                        + " log: %s", UNLOAD_WITHIN, goneAt, owner.told(), log())));
            }
            if (tick == backAt) {
                owner.moveTo(place);
                floor.holdAgain(tick);
            }
            if (!unloadedAt.isEmpty() && tick > unloadedAt.getLast() && fresh.contains("body spawned")) {
                if (unloadedAt.size() < unloads) {
                    goneAt = tick + AGAIN_AFTER;
                } else {
                    verdictAt = tick + WATCH_AFTER_BACK;
                }
            }
            if (verdictAt < 0 || tick < verdictAt) {
                return null;
            }
            if (!floor.isFull()) {
                return floor.gaveUp(tick) ? finish(Outcome.fail("its floor " + floor.detail() + "; log: " + log())) : null;
            }
            List<String> expected = new ArrayList<>();
            for (int each = 0; each < unloads; each++) {
                int went = unloadedAt.get(each);
                expected.add(Checks.fmt("tick %d: Ranger cannot keep up with you. They wait at %s.", went, waitedAt().get(each)));
                expected.add(Checks.fmt("tick %d: Ranger is too far away", went + TimeAway.TOO_FAR_AWAY_TICKS));
            }
            List<Mannequin> onTheFloor = floor.mannequins();
            String detail = Checks.fmt("bodies gone with the chunk at ticks %s; its owner went 200 blocks off at ticks %s, the"
                    + " area full then: %s; owner told: %s; its floor %s, at the end: %s; log: %s", unloadedAt, ownerWentAt,
                    fullWhenGone, heard.lines(), floor.detail(), bodiesFound(onTheFloor), log());
            boolean counted = timesSaid(BodyPresence.UNLOADED_PREFIX) == unloads && timesSaid("body spawned") == unloads + 1;
            boolean ownerWentAsItWent = ownerWentAt.equals(unloadedAt) && !fullWhenGone.contains(true);
            return finish(verdict(counted && ownerWentAsItWent && heard.lines().equals(expected) && isOnlyItsBody(onTheFloor),
                    detail));
        }

        /** Where the log says it waited each time its body went with the chunk, as whole blocks: "x y z". */
        private List<String> waitedAt() {
            return said.stream().filter(line -> line.startsWith(UNLOADED))
                    .map(line -> line.substring(UNLOADED.length(), line.indexOf(" until"))).toList();
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; owner told: " + owner.told() + "; log: " + log()));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * {@code /companion come} typed in the gap between its body going with its chunk and the companion's next tick, when
     * the body is gone from the world but the companion has not yet looked. It holds at its post on the floor of a
     * {@link HeldArea}; on tick 20 its owner is put on the arena's floor, 80 blocks off, and the check lets the chunk go.
     * On the first tick its body is no longer in the world, before the companion's tick, the owner types {@code come}. It
     * is fetched, as {@code come} fetches a body that has gone with its chunk: put beside its owner, alive. Its owner
     * hears nothing, watched for 10 seconds and more: not that it is dead, and, back before 10 seconds gone, not that it is
     * too far away (the owner, 2026-12-07: told only once it has been gone 10 seconds; the loop contract, W3; until then
     * that line came at once). At the end its area is held again and the bodies counted ({@link BodiesAtTheEnd}).
     */
    private static final class ComeAsItsChunkUnloads extends ScriptedCompanionCheck {
        private static final int HOLD_AT = 5;
        private static final int GONE_AT = 20;
        private static final int WATCH_AFTER = TimeAway.TOO_FAR_AWAY_TICKS + 10;
        private HeldArea area;
        private BodiesAtTheEnd bodies;
        private int calledAt = -1;
        private boolean brought;
        private boolean bodyGoneWhenCalled;
        private String watched;
        private boolean watchedRight;

        @Override
        public String id() {
            return "demo_come_as_its_chunk_unloads_fetches_it";
        }

        @Override
        public String claim() {
            return "Called with /companion come after its body went with its chunk and before its next tick, the demo companion is"
                    + " brought beside its owner, alive, and its owner is not told it is dead";
        }

        @Override
        public int timeoutTicks() {
            return GONE_AT + UNLOAD_WITHIN + WATCH_AFTER + FloorCount.FULL_WITHIN + 10;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            startCompanion(area.place());
            bodies = new BodiesAtTheEnd(this, area);
        }

        @Override
        void beforeCompanionTick(int tick) {
            if (calledAt < 0 && tick > GONE_AT && !body().isValid()) {
                calledAt = tick;
                // The companion still holds the body it had: gone from the world, not killed.
                bodyGoneWhenCalled = body().getHealth() > 0.0;
                brought = companion.comeToOwner();
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == HOLD_AT) {
                companion.order(Stance.Order.HOLD);
            }
            if (tick == GONE_AT) {
                owner.moveTo(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X));
                area.letGo();
            }
            if (calledAt < 0) {
                return tick > GONE_AT + UNLOAD_WITHIN ? finish(Outcome.fail("its body never went with its chunk; log: " + log()))
                        : null;
            }
            if (tick < calledAt + WATCH_AFTER) {
                return null;
            }
            if (tick == calledAt + WATCH_AFTER) {
                boolean alive = body() != null && body().isValid() && !body().isDead();
                double fromOwner = alive ? FollowSteering.horizontalDistance(body().getLocation(), owner.location()) : -1.0;
                watched = Checks.fmt("let go at tick %d; called at tick %d, its body gone from the world: %b; brought: %b; alive"
                        + " %.2f blocks from its owner: %b; owner told: %s", GONE_AT, calledAt, bodyGoneWhenCalled, brought, fromOwner,
                        alive, owner.told());
                watchedRight = bodyGoneWhenCalled && brought && alive && fromOwner <= 3.0 && owner.told().equals(List.of());
                bodies.holdItsAreaAgain(tick);
            }
            if (!bodies.counted(tick)) {
                return null;
            }
            return finish(verdict(watchedRight && bodies.oneBodyBesideItsOwner(), watched + "; " + bodies.detail() + "; log: " + log()));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; owner told: " + owner.told() + "; log: " + log()));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * When "Ranger is too far away" is told: only when the companion has been gone with its area for 10 seconds, 200 of
     * its own ticks from the tick it finds its body gone (the owner, 2026-12-07; the loop contract, W3). It follows its owner
     * on the floor of a {@link HeldArea}; on tick 20 the check lets the chunk go, with its owner still beside it, and on the
     * first tick its body is seen gone, before the companion's tick, with the area not full, moves its owner 200 blocks
     * off, as {@code follow_unloaded_as_its_owner_went_says_it_cannot_keep_up} does: how many ticks the server takes to
     * drop the chunk does not matter. What is said on the tick its body goes is as before: that it cannot keep up, and
     * where it waits.
     * <ul>
     *   <li>Left unloaded: "Ranger is too far away" exactly 200 ticks after that, and nothing more by 240.</li>
     *   <li>Held again after 140 ticks, as the area unloaded for about 7 seconds while a tester respawned in play: its
     *       owner walks back, the chunk is held again by the check's ticket, the body reappears, and "Ranger is too far
     *       away" is never told, watched to 260 ticks after its body went. At the end the mannequins on its floor are
     *       counted: exactly one, its own.</li>
     * </ul>
     * Each line is judged with the tick it came on, and its owner must have gone on the tick its body went.
     */
    private static final class TooFarAwayAfterTenSeconds extends ScriptedCompanionCheck {
        private static final int GONE_AT = 20;
        private static final int HELD_AGAIN_AFTER = 140;
        private static final String UNLOADED = BodyPresence.UNLOADED_PREFIX + ": waits at ";
        private final boolean heldAgain;
        private final HeardByTick heard = new HeardByTick();
        private HeldArea area;
        private FloorCount floor;
        private GoneWithItsArea watch;
        private Location place;
        private Location away;
        private int unloadedAt = -1;
        private int reappearedAt = -1;

        TooFarAwayAfterTenSeconds(boolean heldAgain) {
            this.heldAgain = heldAgain;
        }

        @Override
        public String id() {
            return heldAgain ? "demo_area_held_again_after_seven_seconds_tells_nothing_too_far"
                    : "demo_area_left_unloaded_tells_too_far_away_after_ten_seconds";
        }

        @Override
        public String claim() {
            return heldAgain
                    ? "Its area unloaded, its owner gone 200 blocks off on the tick its body went, and loaded again 7 seconds"
                            + " later, the demo companion reappears and its owner is never told it is too far away"
                    : "Its area unloaded, its owner gone 200 blocks off on the tick its body went, and left so, the demo"
                            + " companion's owner is told that it cannot keep up on the tick it goes, and that it is too far away"
                            + " exactly 10 seconds later, once";
        }

        @Override
        public int timeoutTicks() {
            return GONE_AT + UNLOAD_WITHIN + verdictAfter() + 20;
        }

        private int verdictAfter() {
            return heldAgain ? 260 : 240;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            floor = new FloorCount(area);
            watch = new GoneWithItsArea(area);
            place = area.place();
            away = arena.at(200, 0, 90.0F);
            startCompanion(place);
        }

        @Override
        void beforeCompanionTick(int tick) {
            watch.look(tick, body(), () -> owner.moveTo(away));
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            heard.note(tick, owner.told());
            floor.watch(tick);
            if (tick == GONE_AT) {
                watch.letGo(tick);
            }
            if (unloadedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(UNLOADED))) {
                unloadedAt = tick;
            }
            if (unloadedAt < 0) {
                return tick > GONE_AT + UNLOAD_WITHIN ? finish(Outcome.fail("its body never went with its chunk; log: " + log()))
                        : null;
            }
            if (!watch.seen()) {
                return finish(Outcome.fail(Checks.fmt("its body went with the area at tick %d, but the check never saw it gone"
                        + " before the companion's tick, so its owner was not moved; log: %s", unloadedAt, log())));
            }
            if (heldAgain && tick == unloadedAt + HELD_AGAIN_AFTER) {
                owner.moveTo(place);
                floor.holdAgain(tick);
            }
            if (reappearedAt < 0 && tick > unloadedAt && fresh.contains("body spawned")) {
                reappearedAt = tick;
            }
            if (tick < unloadedAt + verdictAfter()) {
                return null;
            }
            if (heldAgain && !floor.isFull()) {
                return floor.gaveUp(tick) ? finish(Outcome.fail("its floor " + floor.detail() + "; log: " + log())) : null;
            }
            String waits = waitedAt();
            List<String> expected = heldAgain
                    ? List.of(Checks.fmt("tick %d: Ranger cannot keep up with you. They wait at %s.", unloadedAt, waits))
                    : List.of(Checks.fmt("tick %d: Ranger cannot keep up with you. They wait at %s.", unloadedAt, waits),
                            Checks.fmt("tick %d: Ranger is too far away", unloadedAt + TimeAway.TOO_FAR_AWAY_TICKS));
            boolean backAsExpected = heldAgain ? reappearedAt > 0 && reappearedAt < unloadedAt + TimeAway.TOO_FAR_AWAY_TICKS
                    : reappearedAt < 0;
            // Left unloaded, its floor is below full at the end, where a body is not counted: only the floor held again is.
            List<Mannequin> onTheFloor = heldAgain ? floor.mannequins() : List.of();
            String detail = Checks.fmt("body gone with the chunk at tick %d; its owner went 200 blocks off at tick %d, the area"
                    + " full then: %b; reappeared at tick %d; owner told: %s;%s log: %s", unloadedAt, watch.seenAt(),
                    watch.fullWhenGone(), reappearedAt, heard.lines(),
                    heldAgain ? " its floor " + floor.detail() + ", at the end: "
                            + bodiesFound(onTheFloor) + ";" : "", log());
            boolean oneBody = !heldAgain || isOnlyItsBody(onTheFloor);
            boolean ownerWentAsItWent = watch.seenAt() == unloadedAt && !watch.fullWhenGone();
            return finish(verdict(backAsExpected && ownerWentAsItWent && heard.lines().equals(expected) && oneBody, detail));
        }

        private String waitedAt() {
            return said.stream().filter(line -> line.startsWith(UNLOADED)).findFirst()
                    .map(line -> line.substring(UNLOADED.length(), line.indexOf(" until"))).orElse("nowhere");
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; owner told: " + heard.lines() + "; log: " + log()));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * {@code /companion come} typed 100 ticks after its body went with its chunk, before the 10 seconds are up: it is
     * fetched, alive beside its owner, and "Ranger is too far away" is never told for that time away, watched to 260 ticks
     * after its body went. It holds at its post on the floor of a {@link HeldArea}; on tick 20 its owner is put on the
     * arena's floor, 80 blocks off, and the check lets the chunk go. On hold, nothing is said at the moment it goes. At the
     * end its area is held again and the bodies counted ({@link BodiesAtTheEnd}).
     */
    private static final class ComeBeforeTenSeconds extends ScriptedCompanionCheck {
        private static final int HOLD_AT = 5;
        private static final int GONE_AT = 20;
        private static final int COME_AFTER = 100;
        private static final int VERDICT_AFTER = 260;
        private final HeardByTick heard = new HeardByTick();
        private HeldArea area;
        private BodiesAtTheEnd bodies;
        private int unloadedAt = -1;
        private boolean brought;
        private boolean aliveBesideOwner;
        private String watched;
        private boolean watchedRight;

        @Override
        public String id() {
            return "demo_come_before_ten_seconds_gone_tells_nothing_too_far";
        }

        @Override
        public String claim() {
            return "Called with /companion come 5 seconds after its body went with its chunk, the demo companion is brought beside"
                    + " its owner, alive, and its owner is never told it is too far away";
        }

        @Override
        public int timeoutTicks() {
            return GONE_AT + UNLOAD_WITHIN + VERDICT_AFTER + FloorCount.FULL_WITHIN + 20;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            startCompanion(area.place());
            bodies = new BodiesAtTheEnd(this, area);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            heard.note(tick, owner.told());
            if (tick == HOLD_AT) {
                companion.order(Stance.Order.HOLD);
            }
            if (tick == GONE_AT) {
                owner.moveTo(arena.at(OWNER_DX, 0, Arena.FACING_PLUS_X));
                area.letGo();
            }
            if (unloadedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(BodyPresence.UNLOADED_PREFIX))) {
                unloadedAt = tick;
            }
            if (unloadedAt < 0) {
                return tick > GONE_AT + UNLOAD_WITHIN ? finish(Outcome.fail("its body never went with its chunk; log: " + log()))
                        : null;
            }
            if (tick == unloadedAt + COME_AFTER) {
                brought = companion.comeToOwner();
                aliveBesideOwner = body() != null && body().isValid() && !body().isDead()
                        && FollowSteering.horizontalDistance(body().getLocation(), owner.location()) <= 3.0;
            }
            if (tick < unloadedAt + VERDICT_AFTER) {
                return null;
            }
            if (tick == unloadedAt + VERDICT_AFTER) {
                watched = Checks.fmt("body gone with the chunk at tick %d; come at tick %d: brought %b, alive beside its owner %b;"
                        + " owner told: %s", unloadedAt, unloadedAt + COME_AFTER, brought, aliveBesideOwner, heard.lines());
                watchedRight = brought && aliveBesideOwner && heard.lines().equals(List.of());
                bodies.holdItsAreaAgain(tick);
            }
            if (!bodies.counted(tick)) {
                return null;
            }
            return finish(verdict(watchedRight && bodies.oneBodyBesideItsOwner(), watched + "; " + bodies.detail() + "; log: " + log()));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; owner told: " + heard.lines() + "; log: " + log()));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * A body made again on exactly the 200th tick after its body went is told nothing: the tick a body is made counts as
     * back. It holds at its post on the floor of a {@link HeldArea}, its owner standing there; on tick 20 the check lets
     * the chunk go. Its next body is tried where it stood every 20 ticks from the tick it found its body gone, so the
     * check holds the chunk again 190 ticks after that, and the try on the 200th tick makes the body. Nothing is said,
     * watched to 260 ticks after its body went. At the end the mannequins on its floor are counted: exactly one, its own.
     */
    private static final class BackOnTheTenthSecond extends ScriptedCompanionCheck {
        private static final int HOLD_AT = 5;
        private static final int GONE_AT = 20;
        private static final int HELD_AGAIN_AFTER = 190;
        private static final int VERDICT_AFTER = 260;
        private final HeardByTick heard = new HeardByTick();
        private HeldArea area;
        private FloorCount floor;
        private int unloadedAt = -1;
        private int reappearedAt = -1;

        @Override
        public String id() {
            return "demo_back_on_the_tenth_second_tells_nothing_too_far";
        }

        @Override
        public String claim() {
            return "Its area loaded again so that its body is made on exactly the 200th tick after it went, the demo companion's"
                    + " owner is never told it is too far away";
        }

        @Override
        public int timeoutTicks() {
            return GONE_AT + UNLOAD_WITHIN + VERDICT_AFTER + 20;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            floor = new FloorCount(area);
            startCompanion(area.place());
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            heard.note(tick, owner.told());
            floor.watch(tick);
            if (tick == HOLD_AT) {
                companion.order(Stance.Order.HOLD);
            }
            if (tick == GONE_AT) {
                area.letGo();
            }
            if (unloadedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(BodyPresence.UNLOADED_PREFIX))) {
                unloadedAt = tick;
            }
            if (unloadedAt < 0) {
                return tick > GONE_AT + UNLOAD_WITHIN ? finish(Outcome.fail("its body never went with its chunk; log: " + log()))
                        : null;
            }
            if (tick == unloadedAt + HELD_AGAIN_AFTER) {
                floor.holdAgain(tick);
            }
            if (reappearedAt < 0 && tick > unloadedAt && fresh.contains("body spawned")) {
                reappearedAt = tick;
            }
            if (tick < unloadedAt + VERDICT_AFTER) {
                return null;
            }
            if (!floor.isFull()) {
                return floor.gaveUp(tick) ? finish(Outcome.fail("its floor " + floor.detail() + "; log: " + log())) : null;
            }
            List<Mannequin> onTheFloor = floor.mannequins();
            String detail = Checks.fmt("body gone with the chunk at tick %d; made again at tick %d; owner told: %s; its floor %s, at"
                    + " the end: %s; log: %s", unloadedAt, reappearedAt, heard.lines(), floor.detail(), bodiesFound(onTheFloor), log());
            return finish(verdict(reappearedAt == unloadedAt + TimeAway.TOO_FAR_AWAY_TICKS && heard.lines().equals(List.of())
                    && isOnlyItsBody(onTheFloor), detail));
        }

        private Outcome finish(Outcome outcome) {
            companion.remove();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; owner told: " + heard.lines() + "; log: " + log()));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * The bodies where a {@code come} check ends: its body was brought beside its owner, so its area's floor is held again
     * by the check and, on the first tick that floor's chunk is full ({@link FloorCount}), the mannequins are counted on
     * it, none, and around its owner, one, its own. A body left in a chunk below full would be back on the floor then. A
     * floor not full within {@link FloorCount#FULL_WITHIN} ticks fails the check: an empty count there would read nothing.
     */
    private static final class BodiesAtTheEnd {
        private final ScriptedCompanionCheck check;
        private final FloorCount floor;
        private List<Mannequin> onTheFloor;
        private List<Mannequin> besideItsOwner = List.of();

        BodiesAtTheEnd(ScriptedCompanionCheck check, HeldArea area) {
            this.check = check;
            this.floor = new FloorCount(area);
        }

        void holdItsAreaAgain(int tick) {
            floor.holdAgain(tick);
        }

        /** True once counted, on the first tick the floor is full, or once it has given up waiting for that. */
        boolean counted(int tick) {
            floor.watch(tick);
            if (onTheFloor == null && floor.isFull()) {
                onTheFloor = floor.mannequins();
                besideItsOwner = ScriptedCompanionCheck.mannequinsNear(check.owner.location());
            }
            return onTheFloor != null || floor.gaveUp(tick);
        }

        boolean oneBodyBesideItsOwner() {
            return onTheFloor != null && onTheFloor.isEmpty() && check.isOnlyItsBody(besideItsOwner);
        }

        String detail() {
            return "its area " + floor.detail() + "; on its floor: " + (onTheFloor == null ? "not counted"
                    : check.bodiesFound(onTheFloor)) + "; beside its owner: " + check.bodiesFound(besideItsOwner);
        }
    }

    /** Each line its owner is told, with the check's tick it came on: "tick 221: Ranger is too far away". */
    private static final class HeardByTick {
        private final List<String> lines = new ArrayList<>();
        private int counted;

        /** Call each tick after the companion's tick: what its owner was told since the last call came on this tick. */
        void note(int tick, List<String> told) {
            for (; counted < told.size(); counted++) {
                lines.add(Checks.fmt("tick %d: %s", tick, told.get(counted)));
            }
        }

        List<String> lines() {
            return lines;
        }
    }

    /**
     * Their owner leaves while they are dead, in their return, and joins again: a companion is beside the owner, and
     * alive, then and 20 ticks later; not at their home, the respawn point the stand-in slept at, 14 blocks off.
     * Nothing is built for this: the companion ends with their owner's visit, and a dead one stood nowhere, so no place
     * is kept and the next join puts a new one near the owner (the Epic 0 design, decision 38). That fits the owner's
     * ruling of 2026-12-07, "That is fine as long as I am still logged into the server".
     */
    private static final class OwnerLeavesInItsReturn extends DemoChecks.DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int KILL_AT = 40;
        private static final int QUIT_AT = 45;
        private static final int REJOIN_AT = 50;
        private static final int VERDICT_AT = REJOIN_AT + 20;

        @Override
        public String id() {
            return "demo_owner_leaves_in_its_return_finds_them_beside_them_alive";
        }

        @Override
        public String claim() {
            return "Their owner having left while they were dead in their return, the demo companion is beside the"
                    + " owner and alive when the owner joins again, not at the owner's respawn point";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick == OWNER_WALKS_AT) {
                player.moveTo(arena.at(8, 2, Arena.FACING_PLUS_X));
            }
            if (tick == KILL_AT) {
                companion.body().setHealth(0.0);
            }
            if (tick == QUIT_AT) {
                expect(companion.body().isDead(), "it was not dead when its owner left");
                quit();
            }
            if (tick == REJOIN_AT) {
                rejoin();
                if (companion == null || companion.body() == null) {
                    expect(false, "no companion body on joining again");
                    demo.removeAll();
                    return verdict("");
                }
                Location home = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 0.0F);
                Location beside =
                        DemoChecks.DemoWithStandInPlayer.besideAnOwnerFacingPlusX(player.asPlayer().getLocation());
                double fromBeside = FollowSteering.horizontalDistance(companion.body().getLocation(), beside);
                double fromHome = FollowSteering.horizontalDistance(companion.body().getLocation(), home);
                expect(fromBeside < 0.01 && fromHome > 10.0, Checks.fmt("on joining again they appeared %.2f blocks"
                        + " from the place beside their owner and %.2f from their home", fromBeside, fromHome));
                expectAlive("on joining again");
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            expectAlive("20 ticks after joining again");
            demo.removeAll();
            return verdict("beside their owner, not at the owner's respawn point, and alive on joining again, and alive"
                    + " 20 ticks later");
        }

        private void expectAlive(String when) {
            expect(!companion.body().isDead() && companion.body().getHealth() == 20.0,
                    Checks.fmt("%s: dead %b, health %.1f", when, companion.body().isDead(), companion.body().getHealth()));
        }
    }
}
