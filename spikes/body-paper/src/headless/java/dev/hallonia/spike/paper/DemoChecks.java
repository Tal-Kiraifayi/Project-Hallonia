package dev.hallonia.spike.paper;

import static dev.hallonia.spike.core.Fight.NO_OPPONENT;
import static dev.hallonia.spike.core.Fight.OPPONENT_PREFIX;
import static dev.hallonia.spike.core.Fight.STRUCK_PREFIX;
import static dev.hallonia.spike.paper.HeldArea.UNLOAD_WITHIN;

import dev.hallonia.spike.core.Cell;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.HungerRules;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.StandingPlace;
import dev.hallonia.spike.core.StartMode;
import dev.hallonia.spike.core.TickGuard;
import dev.hallonia.spike.core.loop.EventDetail;
import dev.hallonia.spike.paper.body.HuntCompanionGoal;
import dev.hallonia.spike.paper.body.MannequinBody;
import dev.hallonia.spike.paper.companion.Stance;
import dev.hallonia.spike.paper.fight.ShieldArm;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.owner.Locations;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.PackStore;
import dev.hallonia.spike.paper.settings.CompanionSettingsFile;
import dev.hallonia.spike.paper.work.Errand;
import dev.hallonia.spike.paper.work.ErrandEnding;
import dev.hallonia.spike.paper.work.Worker;
import dev.hallonia.spike.paper.world.BlockTerrain;
import dev.hallonia.spike.paper.world.FollowSteering;
import dev.hallonia.spike.paper.world.WorldGround;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Pose;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The demo companion run whole, with a stand-in for its owner. These cover the rules that otherwise run
 * only when a player has joined: what it does in a fight, when its owner sleeps, sneaks or walks off, and
 * when it comes back after dying, and how it runs an errand. They prove what the server does, not what a
 * client draws.
 */
final class DemoChecks {
    private DemoChecks() {
    }

    static List<Check> all() {
        return List.of(
                new Fight(),
                new WalksToAMobThatWalksIn(),
                new SleepsWithOwner(),
                new HoldStaysAwake(),
                new MobWakesIt(),
                new SafeReturn(),
                new PoseFollowsOwner(),
                new ErrandRuns(),
                new OneThrowsOthersTick(),
                new OperatorsOnLocalServerOnly(),
                new JoinCommandsQuit(),
                new RightClickOpensScreens(),
                new MadeFresh(),
                new DeadBodyDoesNoWork(),
                new JoinsWhereItStood(),
                new FirstJoinBesideTheOwnerNotAtTheBed(),
                new FirstJoinBesideTheOwnerNotAtTheWorldSpawn(),
                new JoinsBesideTheOwnerAfterItsAreaUnloadedAsTheyLeft(),
                new JoinsBesideTheOwnerAfterLeavingWhileDead(),
                new JoinsFarFromWhereItStood(),
                new JoinsAfterTheKeptPlaceExpired(),
                new JoinsWithNoGroundWithinAChunk(),
                new KeptPlaceMinutesFromTheFile(),
                new JoinsBesideTheOwnerWhenTheKeptGroundIsFar(),
                new SearchTakesNoPlaceBeyond16BlocksOfTheOwner(),
                new SearchFindsTheOnlyPlace16ColumnsAheadAnd1Across(),
                new KeptPlaceMinutesZeroFromTheFileReachesTheJoin(),
                new KeptPlaceMinutesOneAt59And60Seconds(),
                new SearchReadsNoUnloadedChunkAndLoadsNone(),
                new RightTakenBackAfterAHardStop(),
                new JoinsWhereItStoodFacingAsItDid(),
                new JoinTellsTheWelcomeLine());
    }

    /**
     * As {@link JoinsWhereItStood}, with the body held still and turned: on hold from the join, it stays where it first
     * appeared while its owner walks 12 blocks on; on the tick its owner leaves, the check turns it to yaw 37 and pitch
     * 20, a facing nothing of the companion's gives it, and its owner joins again at once. The companion appears where
     * they stood, facing as they did then, yaw and pitch, not as a body beside its owner would face.
     */
    private static final class JoinsWhereItStoodFacingAsItDid extends DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int QUIT_AT = 25;
        private static final int REJOIN_AT = 30;
        private static final float TURNED_YAW = 37.0F;
        private static final float TURNED_PITCH = 20.0F;
        private Location stood;

        @Override
        public String id() {
            return "demo_join_where_it_stood_faces_as_it_did";
        }

        @Override
        public String claim() {
            return "Their owner having left and joined again within 16 blocks of where they stood, less than 30 minutes"
                    + " later, the demo companion appears where they stood facing as they did, yaw and pitch";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
            companion.order(Stance.Order.HOLD);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick == OWNER_WALKS_AT) {
                player.moveTo(arena.at(6, 2, Arena.FACING_PLUS_X));
            }
            if (tick == QUIT_AT) {
                companion.body().setRotation(TURNED_YAW, TURNED_PITCH);
                stood = companion.body().getLocation();
                quit();
            }
            if (tick < REJOIN_AT) {
                return null;
            }
            rejoin();
            Location owner = player.asPlayer().getLocation();
            Location at = companion.body().getLocation();
            double stoodFromOwner = FollowSteering.horizontalDistance(stood, owner);
            double fromWhereItStood = FollowSteering.horizontalDistance(at, stood);
            float turnedFromStood = Location.normalizeYaw(at.getYaw() - stood.getYaw());
            expect(stoodFromOwner <= 16.0, Checks.fmt("the scene: they stood %.1f blocks from where their owner joined"
                    + " again, not within 16", stoodFromOwner));
            expect(Math.abs(stood.getYaw() - TURNED_YAW) < 0.01F && Math.abs(stood.getPitch() - TURNED_PITCH) < 0.01F,
                    Checks.fmt("the scene: turned, they faced yaw %.3f, pitch %.3f", stood.getYaw(), stood.getPitch()));
            expect(fromWhereItStood < 0.75, Checks.fmt("they appeared %.2f blocks from where they stood",
                    fromWhereItStood));
            expect(Math.abs(turnedFromStood) < 0.01F && Math.abs(at.getPitch() - stood.getPitch()) < 0.01F,
                    Checks.fmt("they appeared facing yaw %.3f, pitch %.3f, where they stood facing yaw %.3f, pitch %.3f",
                            at.getYaw(), at.getPitch(), stood.getYaw(), stood.getPitch()));
            String done = Checks.fmt("stood %.1f blocks from where their owner joined again, facing yaw %.3f, pitch %.3f;"
                    + " they appeared %.2f blocks from there, facing yaw %.3f, pitch %.3f", stoodFromOwner, stood.getYaw(),
                    stood.getPitch(), fromWhereItStood, at.getYaw(), at.getPitch());
            demo.removeAll();
            return verdict(done);
        }
    }

    /**
     * Joining through the demo's own join handler, the stand-in player is told the welcome line in full, once: the
     * companion's name, then the help for the companion's commands. The line is written out here in full, not read from
     * the code that says it.
     */
    private static final class JoinTellsTheWelcomeLine extends DemoWithStandInPlayer {
        private static final String WELCOME = "Ranger is your companion. /companion follow | hold | come | swing | pose <pose>"
                + " | skin <own, built-in or player name> | kit | pack | trade | mob <type> | backlog | resume | drop"
                + " | ask <words> | book | fresh. Right-click the companion for their pack, sneak and right-click to ask them to make"
                + " something. They follow on foot; come fetches them when they cannot keep up. A new order is weighed against"
                + " the job in hand: follow and hold set the job aside, backlog lists what waits, resume sends them back, drop"
                + " forgets it. The world starts peaceful; mob <type> switches it to easy. fresh makes them as new beside you:"
                + " full health and food; their pack and what they wear stay theirs, and no new kit is given. kit and"
                + " fresh are test commands for operators. Also: craft <item> [count] | gather <wood|crops> [count]"
                + " | hunger [<food 0-20> [saturation] | give <food item> [count]] | smelt <item> [count].";

        @Override
        public String id() {
            return "demo_join_tells_the_welcome_line";
        }

        @Override
        public String claim() {
            return "Joining through the demo's join handler, the player is told once, in full, that the companion is theirs,"
                    + " with the help for its commands";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            long times = player.heard().stream().filter(WELCOME::equals).count();
            expect(times == 1, Checks.fmt("the welcome line was heard %d times; heard: %s", times, player.heard()));
            demo.removeAll();
            return verdict(Checks.fmt("heard the welcome line in full, once, among %d lines", player.heard().size()));
        }
    }

    /**
     * Where a companion appears when their owner joins, by the rule of the Epic 0 design's decision 38 (the owner,
     * 2026-12-08: "A, but companions tbh should be at this minion level and cohort level just appearing at login if you
     * are using the mod, within 1 chunk"; "For number 1, I'm okay with 30 minutes."). The place they stood when their
     * owner left is used only when it is within 16 blocks of where the owner joins, in the same world, and the owner
     * was away for less than 30 minutes; otherwise they appear near the owner: beside them, as {@code /companion fresh}
     * puts a companion, or failing that at the nearest standing place within 16 blocks.
     */
    private static final class JoinsWhereItStood extends DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int QUIT_AT = 80;
        private static final int REJOIN_AT = 85;
        /**
         * How far back along the arena their owner is when they join again: where they stood is then about 11 blocks
         * off.
         */
        private static final int OWNER_BACK = 14;
        private Location stood;

        @Override
        public String id() {
            return "demo_join_where_it_stood";
        }

        @Override
        public String claim() {
            return "Their owner having left and joined again within 16 blocks of where they stood, less than 30 minutes"
                    + " later, the demo companion appears where they stood, not beside them";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_AT + 5;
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
            if (tick == QUIT_AT) {
                stood = companion.body().getLocation();
                quit();
                player.moveTo(arena.at(8 - OWNER_BACK, 2, Arena.FACING_PLUS_X));
            }
            if (tick < REJOIN_AT) {
                return null;
            }
            rejoin();
            Location owner = player.asPlayer().getLocation();
            Location at = companion.body().getLocation();
            double stoodFromOwner = FollowSteering.horizontalDistance(stood, owner);
            double fromWhereItStood = FollowSteering.horizontalDistance(at, stood);
            double fromBeside = FollowSteering.horizontalDistance(at, besideAnOwnerFacingPlusX(owner));
            expect(stoodFromOwner <= 16.0, Checks.fmt("the scene: they stood %.1f blocks from where their owner joined"
                    + " again, not within 16", stoodFromOwner));
            expect(fromWhereItStood < 0.75, Checks.fmt("they appeared %.2f blocks from where they stood",
                    fromWhereItStood));
            expect(fromBeside > 3.0, Checks.fmt("they appeared %.2f blocks from the place beside their owner",
                    fromBeside));
            String done = Checks.fmt("stood %.1f blocks from where their owner joined again; they appeared %.2f blocks"
                    + " from where they stood and %.1f from the place beside their owner", stoodFromOwner,
                    fromWhereItStood, fromBeside);
            demo.removeAll();
            return verdict(done);
        }
    }

    /**
     * As {@link JoinsWhereItStood}, their owner joining again more than 16 blocks from where they stood: beside them.
     */
    private static final class JoinsFarFromWhereItStood extends DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int QUIT_AT = 80;
        private static final int REJOIN_AT = 85;
        private Location stood;

        @Override
        public String id() {
            return "demo_join_more_than_16_blocks_from_where_it_stood_appears_beside_them";
        }

        @Override
        public String claim() {
            return "Their owner having left and joined again more than 16 blocks from where they stood, the demo"
                    + " companion appears beside them, not where they stood";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_AT + 5;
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
            if (tick == QUIT_AT) {
                stood = companion.body().getLocation();
                quit();
                player.moveTo(arena.at(-15, 2, Arena.FACING_PLUS_X));
            }
            if (tick < REJOIN_AT) {
                return null;
            }
            rejoin();
            Location owner = player.asPlayer().getLocation();
            Location at = companion.body().getLocation();
            double stoodFromOwner = FollowSteering.horizontalDistance(stood, owner);
            double fromBeside = FollowSteering.horizontalDistance(at, besideAnOwnerFacingPlusX(owner));
            double fromWhereItStood = FollowSteering.horizontalDistance(at, stood);
            expect(stoodFromOwner > 16.0, Checks.fmt("the scene: they stood %.1f blocks from where their owner joined"
                    + " again, not more than 16", stoodFromOwner));
            expect(fromBeside < 0.01, Checks.fmt("they appeared %.2f blocks from the place beside their owner and %.1f"
                    + " from where they stood", fromBeside, fromWhereItStood));
            String done = Checks.fmt("stood %.1f blocks from where their owner joined again; they appeared %.2f blocks"
                    + " from the place beside them, %.1f from where they stood", stoodFromOwner, fromBeside,
                    fromWhereItStood);
            demo.removeAll();
            return verdict(done);
        }
    }

    /**
     * As {@link JoinsWhereItStood}, with the demo's clock passed in and moved on by exactly 30 minutes, the default
     * time after which a kept place is not used, between the quit and the join: exactly the expiry counts as expired
     * (decision 38's row), so they appear beside their owner.
     */
    private static final class JoinsAfterTheKeptPlaceExpired extends DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int QUIT_AT = 80;
        private static final int REJOIN_AT = 85;
        private static final int OWNER_BACK = 14;
        private static final Instant LEFT = Instant.parse("2026-12-08T20:00:00Z");
        private Instant now = LEFT;
        private Location stood;

        @Override
        public String id() {
            return "demo_join_after_the_kept_place_expired_appears_beside_them";
        }

        @Override
        public String claim() {
            return "Their owner having left and joined again within 16 blocks of where they stood, exactly 30 minutes"
                    + " later by the clock the demo is given, the demo companion appears beside them, not where they"
                    + " stood";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_AT + 5;
        }

        @Override
        DemoMode demoOver(Path recordFolder) {
            return new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds, LoopCompanions.NONE,
                    CompanionSettings.DEFAULTS, () -> now, recordFolder, CheckDemoRecord.DEFAULT);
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
            if (tick == QUIT_AT) {
                stood = companion.body().getLocation();
                quit();
                player.moveTo(arena.at(8 - OWNER_BACK, 2, Arena.FACING_PLUS_X));
            }
            if (tick < REJOIN_AT) {
                return null;
            }
            now = LEFT.plus(Duration.ofMinutes(30));
            rejoin();
            Location owner = player.asPlayer().getLocation();
            Location at = companion.body().getLocation();
            double stoodFromOwner = FollowSteering.horizontalDistance(stood, owner);
            double fromBeside = FollowSteering.horizontalDistance(at, besideAnOwnerFacingPlusX(owner));
            double fromWhereItStood = FollowSteering.horizontalDistance(at, stood);
            expect(stoodFromOwner <= 16.0, Checks.fmt("the scene: they stood %.1f blocks from where their owner joined"
                    + " again, not within 16", stoodFromOwner));
            expect(fromBeside < 0.01, Checks.fmt("they appeared %.2f blocks from the place beside their owner and %.2f"
                    + " from where they stood", fromBeside, fromWhereItStood));
            String done = Checks.fmt("stood %.1f blocks from where their owner joined again, 30 minutes after they"
                    + " left; the companion appeared %.2f blocks from the place beside them, %.1f from where they"
                    + " stood", stoodFromOwner, fromBeside, fromWhereItStood);
            demo.removeAll();
            return verdict(done);
        }
    }

    /**
     * A first join by an owner who has slept in a bed: a red bed set down by command, its side 12 blocks from the place
     * beside the owner. The companion appears beside them, not at the bed; killed, their owner hears they come back at
     * their bed, as before (the return after death is not changed by decision 38).
     */
    private static final class FirstJoinBesideTheOwnerNotAtTheBed extends DemoWithStandInPlayer {
        private static final int BED_DZ = 4;
        private static final int OWNER_AT_DX = -14;
        private static final int KILLED_AT = 5;
        private Location bedSide;
        private double fromBeside = -1.0;
        private double fromBed = -1.0;

        @Override
        public String id() {
            return "demo_first_join_beside_the_owner_not_at_their_bed";
        }

        @Override
        public String claim() {
            return "On their owner's first join, the demo companion appears beside them, not at the bed they slept in"
                    + " 12 blocks away, and killed, their owner is told they come back at their bed";
        }

        @Override
        public int timeoutTicks() {
            return KILLED_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            this.arena = arena;
            Block head = Checks.placeBed(arena, BED_DZ, false);
            bedSide = arena.at(0, BED_DZ - 1, 0.0F);
            demo = newDemo();
            player = new StandInPlayer(arena.at(OWNER_AT_DX, 0, Arena.FACING_PLUS_X));
            player.sleptIn(head.getLocation(), bedSide);
            rejoin();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick == 1) {
                Location at = companion.body().getLocation();
                fromBeside = FollowSteering.horizontalDistance(at,
                        besideAnOwnerFacingPlusX(player.asPlayer().getLocation()));
                fromBed = FollowSteering.horizontalDistance(at, bedSide);
                expect(fromBeside < 0.01 && fromBed > 10.0, Checks.fmt("they appeared %.2f blocks from the place beside"
                        + " their owner and %.2f from the bed's side", fromBeside, fromBed));
                companion.body().setHealth(0.0);
            }
            if (tick < KILLED_AT) {
                return null;
            }
            String told = "Ranger was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks there.";
            expect(player.heard().contains(told), "their owner did not hear where they come back: " + player.heard());
            demo.removeAll();
            return verdict(Checks.fmt("appeared %.2f blocks from the place beside their owner, %.1f from the bed's"
                    + " side; killed, their owner heard: %s", fromBeside, fromBed, told));
        }
    }

    /**
     * A first join by an owner with no bed: the companion appears beside them, not at the world's spawn, far below and
     * away, and so their owner is not told that they cannot keep up. The chunk at the world's spawn is kept loaded by
     * the check while it runs, as a player near it would keep it, so that a companion put there would stay to be seen.
     */
    private static final class FirstJoinBesideTheOwnerNotAtTheWorldSpawn extends DemoWithStandInPlayer {
        private static final int VERDICT_AT = 10;
        private Location spawn;
        private boolean held;

        @Override
        public String id() {
            return "demo_first_join_with_no_bed_beside_the_owner_not_at_the_world_spawn";
        }

        @Override
        public String claim() {
            return "On their owner's first join with no bed, the demo companion appears beside them, not at the world's"
                    + " spawn, and their owner is not told that they cannot keep up";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            this.arena = arena;
            spawn = Bukkit.getWorlds().getFirst().getSpawnLocation();
            held = spawn.getWorld().addPluginChunkTicket(spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4,
                    org.bukkit.plugin.java.JavaPlugin.getPlugin(SpikePlugin.class));
            demo = newDemo();
            player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            rejoin();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick < VERDICT_AT) {
                return null;
            }
            Location owner = player.asPlayer().getLocation();
            Location at = companion.body().getLocation();
            double fromBeside = FollowSteering.horizontalDistance(at, besideAnOwnerFacingPlusX(owner));
            double fromSpawn = at.distance(spawn);
            double spawnFromOwner = owner.distance(spawn);
            expect(spawnFromOwner > 16.0, Checks.fmt("the scene: the world's spawn is %.1f blocks from their owner",
                    spawnFromOwner));
            expect(fromBeside < 0.01, Checks.fmt("they appeared %.2f blocks from the place beside their owner and %.1f"
                    + " from the world's spawn", fromBeside, fromSpawn));
            expect(!player.heardLineStarting("Ranger cannot keep up"), "their owner was told they cannot keep up: "
                    + player.heard());
            demo.removeAll();
            letChunkGo();
            return verdict(Checks.fmt("appeared %.2f blocks from the place beside their owner, %.1f from the world's"
                    + " spawn; their owner heard: %s", fromBeside, fromSpawn, player.heard()));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            letChunkGo();
            return super.onTimeout(arena);
        }

        /** A throw after the ticket was taken: let it go, only if this check added it. */
        @Override
        public void onThrow(Arena arena) {
            letChunkGo();
        }

        /**
         * The spawn's chunk is held by a ticket of this check's own, not by the arena's forced chunk: an arena lets its
         * forced chunks go when its check ends, and a ticket is not undone by that.
         */
        private void letChunkGo() {
            if (held) {
                held = false;
                spawn.getWorld().removePluginChunkTicket(spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4,
                        org.bukkit.plugin.java.JavaPlugin.getPlugin(SpikePlugin.class));
            }
        }
    }

    /**
     * Their body goes with their area in the very tick their owner leaves, before the companion's own tick has seen it
     * go: the place they stood is kept all the same, and by the rule of decision 38 it is not used when their owner
     * joins again where
     * they left, 80 blocks off, so they appear beside them. A real unload: on the held floor beside the arena, their
     * owner walks back to the arena and the floor's chunk is let go; the check watches each tick, before the
     * companion's tick, for their body to be taken out of the game's tracking, reads that the area is not full then,
     * so that the body is known to have gone because the area unloaded, and their owner leaves in that tick.
     */
    private static final class JoinsBesideTheOwnerAfterItsAreaUnloadedAsTheyLeft extends DemoWithStandInPlayer {
        private static final int COME_AT = 5;
        private static final int GONE_AT = 20;
        private static final int REJOIN_AFTER_QUIT = 5;
        private HeldArea area;
        private GoneWithItsArea watch;
        private Location stood;
        private double keptFromWhereItStood = -1.0;

        @Override
        public String id() {
            return "demo_join_after_its_area_unloaded_as_its_owner_left";
        }

        @Override
        public String claim() {
            return "Their area unloaded in the tick their owner left, the place the demo companion stood is kept, and"
                    + " when they join again where they left, more than 16 blocks off, they appear beside them";
        }

        @Override
        public int timeoutTicks() {
            return GONE_AT + UNLOAD_WITHIN + REJOIN_AFTER_QUIT + 10;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.besideArena(arena);
            watch = new GoneWithItsArea(area);
            join(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            watch.look(tick, companion.body(), () -> {
                stood = companion.body().getLocation();
                quit();
                keptFromWhereItStood = demo.keptPlaceOf(player.id())
                        .map(kept -> FollowSteering.horizontalDistance(kept, stood)).orElse(-1.0);
            });
            if (!watch.seen()) {
                demo.tick();
            }
            if (tick == COME_AT) {
                player.moveTo(area.place());
                companion.comeToOwner();
                arena.track(companion.body());
            }
            if (tick == GONE_AT) {
                player.moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
                watch.letGo(tick);
            }
            if (!watch.seen()) {
                return tick > GONE_AT + UNLOAD_WITHIN ? finish(Outcome.fail(Checks.fmt("their body never"
                        + " went with their area, let go at tick %d, %d ticks before; the area still full: %b", GONE_AT,
                        tick - GONE_AT, area.isFull()))) : null;
            }
            if (tick < watch.seenAt() + REJOIN_AFTER_QUIT) {
                return null;
            }
            rejoin();
            Location owner = player.asPlayer().getLocation();
            Location at = companion.body().getLocation();
            double stoodFromOwner = FollowSteering.horizontalDistance(stood, owner);
            double fromBeside = FollowSteering.horizontalDistance(at, besideAnOwnerFacingPlusX(owner));
            double fromWhereItStood = FollowSteering.horizontalDistance(at, stood);
            expect(!watch.fullWhenGone(), "the area was still full on the tick their body was first seen gone, so it"
                    + " did not go because the area unloaded");
            expect(keptFromWhereItStood >= 0.0 && keptFromWhereItStood < 0.01, Checks.fmt("the place kept when their"
                    + " owner left was %.2f blocks from where they stood (-1: none kept)", keptFromWhereItStood));
            expect(stoodFromOwner > 16.0, Checks.fmt("the scene: they stood %.1f blocks from where their owner joined"
                    + " again, not more than 16", stoodFromOwner));
            expect(fromBeside < 0.01, Checks.fmt("they appeared %.2f blocks from the place beside their owner and %.1f"
                    + " from where they stood", fromBeside, fromWhereItStood));
            return finish(verdict(Checks.fmt("their body went with their area %d ticks after the area was let go, the"
                    + " area not full then, and their owner left in that tick; the place kept was %.2f blocks from"
                    + " where they stood, %.1f from where their owner joined again; they appeared %.2f blocks from the"
                    + " place beside them",
                    watch.seenAt() - GONE_AT, keptFromWhereItStood, stoodFromOwner, fromBeside)));
        }

        private Outcome finish(Outcome outcome) {
            demo.removeAll();
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; wrong so far: " + wrong));
        }

        @Override
        public void onThrow(Arena arena) {
            if (area != null) {
                area.putBack();
            }
        }
    }

    /**
     * Joining again where they stood, so that they appear there; then killed, and their owner leaves while they are
     * dead, which keeps no place. On the next join they appear beside their owner, not at their bed 22 blocks off,
     * where they would have come back after dying, nor where they stood the visit before.
     */
    private static final class JoinsBesideTheOwnerAfterLeavingWhileDead extends DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int QUIT_AT = 80;
        private static final int REJOIN_AT = 85;
        private static final int KILLED_AT = 86;
        private static final int QUIT_DEAD_AT = 90;
        private static final int REJOIN_AGAIN_AT = 95;
        private Location bedSide;
        private Location stood;
        private double firstBackFromWhereItStood = -1.0;

        @Override
        public String id() {
            return "demo_join_after_leaving_while_dead_beside_the_owner_not_at_their_bed";
        }

        @Override
        public String claim() {
            return "Their owner having left while they were dead, the demo companion appears beside them on the next"
                    + " join, not at their bed nor where they stood when they left the time before";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_AGAIN_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            this.arena = arena;
            demo = newDemo();
            player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            bedSide = arena.at(-14, 0, 90.0F);
            player.sleptIn(bedSide, bedSide);
            rejoin();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick == OWNER_WALKS_AT) {
                player.moveTo(arena.at(8, 2, Arena.FACING_PLUS_X));
            }
            if (tick == QUIT_AT) {
                stood = companion.body().getLocation();
                quit();
            }
            if (tick == REJOIN_AT) {
                rejoin();
                firstBackFromWhereItStood = FollowSteering.horizontalDistance(companion.body().getLocation(), stood);
            }
            if (tick == KILLED_AT) {
                companion.body().setHealth(0.0);
            }
            if (tick == QUIT_DEAD_AT) {
                quit();
            }
            if (tick < REJOIN_AGAIN_AT) {
                return null;
            }
            rejoin();
            Location at = companion.body().getLocation();
            double fromBeside = FollowSteering.horizontalDistance(at,
                    besideAnOwnerFacingPlusX(player.asPlayer().getLocation()));
            double fromBed = FollowSteering.horizontalDistance(at, bedSide);
            double fromWhereItStood = FollowSteering.horizontalDistance(at, stood);
            expect(firstBackFromWhereItStood >= 0.0 && firstBackFromWhereItStood < 0.75,
                    Checks.fmt("on the first join again they appeared %.2f blocks from where they stood",
                            firstBackFromWhereItStood));
            expect(fromBeside < 0.01, Checks.fmt("after leaving while they were dead, they appeared %.2f blocks from"
                    + " the place beside their owner, %.1f from the bed and %.1f from where they stood", fromBeside,
                    fromBed, fromWhereItStood));
            String done = Checks.fmt("appeared where they stood (%.2f blocks off) on joining again; after leaving while"
                    + " they were dead, beside their owner (%.2f blocks off), %.1f from the bed and %.1f from where"
                    + " they stood", firstBackFromWhereItStood, fromBeside, fromBed, fromWhereItStood);
            demo.removeAll();
            return verdict(done);
        }
    }

    /**
     * Their owner joins 30 blocks up over a pit of lava beyond the arena's edge (the pit and the stone round it
     * conjured by command): no standing place beside them, under them or within 16 blocks across and 2 up or down. The
     * companion is not put anywhere, and their owner is told once, with the line for no ground beside them; a stone
     * block conjured 10 blocks across from them, under the level of their feet, they appear on it within a second. The
     * companion's present body, read in the tick they appear, is in the world (Paper's valid body, as
     * {@link MannequinBody#isInTheWorld} reads it) and on the stone. The pit, the stone round it and the stone conjured
     * are put back to what was there on the finish, a timeout and a throw in its start or its tick. Seen: a second run
     * in a kept world passes after a finish and after a timeout. By reading, not seen: a block other than air put back
     * (the scene stands in open air), a throw.
     */
    private static final class JoinsWithNoGroundWithinAChunk extends DemoWithStandInPlayer {
        private static final int GROUND_DX = 10;
        private static final int GROUND_AT = 60;
        private static final int ONE_SECOND = 20;
        private static final String WAITING = "Ranger is waiting: there is no ground under you they can stand on.";
        private final PutBack putBack = new PutBack();
        private Block ground;
        private boolean placedBeforeGround;

        @Override
        public String id() {
            return "demo_join_with_no_ground_within_16_blocks_waits_then_appears";
        }

        @Override
        public String claim() {
            return "Their owner joining with no standing place within 16 blocks, the demo companion is not put"
                    + " anywhere, their owner is told once that they are waiting, and their body appears in the world"
                    + " within a second of there being one 10 blocks off, on it";
        }

        @Override
        public int timeoutTicks() {
            return GROUND_AT + ONE_SECOND + 10;
        }

        @Override
        public void start(Arena arena) {
            this.arena = arena;
            try {
                ArrivalChecks.WaitsForGround.lavaPit(arena, putBack);
                Location owner = ArrivalChecks.WaitsForGround.highOverThePit(arena);
                demo = newDemo();
                player = new StandInPlayer(owner);
                rejoin();
            } catch (RuntimeException | Error thrown) {
                leaveNothing();
                throw thrown;
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            try {
                return look(tick);
            } catch (RuntimeException | Error thrown) {
                leaveNothing();
                throw thrown;
            }
        }

        private Outcome look(int tick) {
            demo.tick();
            if (tick < GROUND_AT) {
                placedBeforeGround |= companion.presence() != Presence.NOT_ARRIVED;
                return null;
            }
            if (tick == GROUND_AT) {
                ground = putBack.record(player.asPlayer().getLocation().getBlock().getRelative(GROUND_DX, -1, 0));
                ground.setType(Material.STONE);
            }
            if (companion.presence() == Presence.NOT_ARRIVED) {
                return null;
            }
            if (companion.body() == null) {
                return finish(Outcome.fail("they were put somewhere and went with their area: "
                        + companion.presence()));
            }
            boolean inTheWorld = new MannequinBody(companion.body(), arena.held).isInTheWorld();
            Location at = companion.body().getLocation();
            Location onTheStone = ground.getLocation().add(0.5, 1.0, 0.5);
            double fromTheStone = FollowSteering.horizontalDistance(at, onTheStone);
            long toldWaiting = player.heard().stream().filter(WAITING::equals).count();
            expect(!placedBeforeGround, "they were put somewhere before there was ground within 16 blocks");
            expect(inTheWorld, "their body in the tick they appeared is not in the world (not valid)");
            expect(tick <= GROUND_AT + ONE_SECOND, Checks.fmt("they appeared %d ticks after the stone was set",
                    tick - GROUND_AT));
            expect(fromTheStone < 0.01 && at.getY() == onTheStone.getY(), Checks.fmt("they appeared %.2f blocks across"
                    + " from the stone's top and %.2f above it", fromTheStone, at.getY() - onTheStone.getY()));
            expect(toldWaiting == 1, "their owner was not told once that they are waiting: " + player.heard());
            return finish(verdict(Checks.fmt("not put anywhere before the stone; their body appeared in the world: %s,"
                    + " on the stone %d ticks after it was set, %.2f blocks across from its middle; their owner was"
                    + " told \"%s\" %d time(s)", inTheWorld ? "yes" : "no", tick - GROUND_AT, fromTheStone, WAITING,
                    toldWaiting)));
        }

        private Outcome finish(Outcome outcome) {
            leaveNothing();
            return outcome;
        }

        /** Takes the demo's bodies out and puts back every block it set, whatever taking the bodies out throws. */
        private void leaveNothing() {
            try {
                if (demo != null) {
                    demo.removeAll();
                }
            } finally {
                putBack.putBack();
            }
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out: placed before the stone: " + placedBeforeGround + "; heard: "
                    + player.heard() + "; wrong so far: " + wrong));
        }
    }

    /**
     * The setting of decision 38 read through the one method the plugin's start-up calls ({@link
     * CompanionSettingsFile}), from settings files the check writes as text: a value in range is used with no line; out
     * of range and a mapping under the key each give the default, 30, and one line; no {@code companion} section at all
     * gives 30 and no line; a {@code companion} that is no mapping gives 30 and one line; an unknown key under it is
     * ignored with one line (decision 38, as ruled for its build on 2026-12-08).
     */
    private static final class KeptPlaceMinutesFromTheFile implements Check {
        private static final String LINE = "HALLONIA|demo|setting|companion.kept-place-minutes|";
        private static final String ACCEPTED = " is not accepted (a whole number from 0 to 1440; 0 never uses a kept"
                + " place); using 30";
        private Outcome outcome;

        @Override
        public String id() {
            return "demo_kept_place_minutes_read_from_the_settings_file";
        }

        @Override
        public String claim() {
            return "companion.kept-place-minutes is read from the plugin's settings file: 5 gives 5 minutes and no"
                    + " line; 2000 and a mapping each give 30 minutes and one line, the mapping shown as a mapping; no"
                    + " companion section gives 30 and no line; companion: 5 gives 30 and one line; an unknown key one"
                    + " line";
        }

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
            List<String> wrong = new ArrayList<>();
            List<String> seen = new ArrayList<>();
            read("companion:\n  kept-place-minutes: 5\n", 5, List.of(), wrong, seen);
            read("companion:\n  kept-place-minutes: 2000\n", 30, List.of(LINE + "2000" + ACCEPTED), wrong, seen);
            read("companion:\n  kept-place-minutes:\n    minutes: 5\n", 30, List.of(LINE + "a mapping" + ACCEPTED),
                    wrong, seen);
            read("ai-loop:\n  port: 25581\n", 30, List.of(), wrong, seen);
            read("companion: 5\n", 30, List.of("HALLONIA|demo|setting|companion|5 is not accepted (a mapping of settings);"
                    + " using every default"), wrong, seen);
            read("companion:\n  kept-place-minutes: 5\n  colour: red\n", 5,
                    List.of("HALLONIA|demo|setting|companion.colour|unknown key, ignored"), wrong, seen);
            outcome = wrong.isEmpty() ? Outcome.pass(String.join("; ", seen)) : Outcome.fail("wrong: " + wrong);
        }

        private static void read(String text, int minutes, List<String> lines, List<String> wrong, List<String> seen) {
            List<String> logged = new ArrayList<>();
            CompanionSettings settings = CompanionSettingsFile.read(yaml(text), logged::add);
            String shown = text.replace("\n", " ").trim();
            seen.add(Checks.fmt("%s: %d minutes, lines %s", shown, settings.keptPlaceMinutes(), logged));
            if (settings.keptPlaceMinutes() != minutes || !logged.equals(lines)) {
                wrong.add(Checks.fmt("%s gave %d minutes and lines %s", shown, settings.keptPlaceMinutes(), logged));
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return outcome;
        }
    }

    /**
     * The kept place is within 16 blocks of where their owner joins again, 15.5 off, but the place they stood is built
     * over: a wall of stone conjured by command fills every column round it on the owner's side, so the nearest
     * standing place to it is one block further off, 16.5 from the owner. A companion appears within 16 blocks of their
     * owner whatever place is tried (decision 38, as ruled for its build on 2026-12-08), so they appear beside the
     * owner instead.
     */
    private static final class JoinsBesideTheOwnerWhenTheKeptGroundIsFar extends DemoWithStandInPlayer {
        private static final int COME_AT = 5;
        private static final int QUIT_AT = 8;
        private static final int REJOIN_AT = 10;
        private final List<Block> built = new ArrayList<>();
        private Location stood;
        private Location groundNearIt;

        @Override
        public String id() {
            return "demo_join_kept_place_whose_ground_is_beyond_16_blocks_appears_beside_them";
        }

        @Override
        public String claim() {
            return "The place they stood 15.5 blocks from where their owner joins again, but its nearest standing"
                    + " place 16.5 off, the demo companion appears beside their owner, not there";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick == COME_AT) {
                player.moveTo(arena.at(8, 0, Arena.FACING_PLUS_X));
                companion.comeToOwner();
                arena.track(companion.body());
            }
            if (tick == QUIT_AT) {
                stood = companion.body().getLocation();
                quit();
                Block foot = stood.getBlock();
                for (int dx = -3; dx <= 0; dx++) {
                    for (int dz = -3; dz <= 3; dz++) {
                        for (int dy = 0; dy <= 3; dy++) {
                            Block wall = foot.getRelative(dx, dy, dz);
                            wall.setType(Material.STONE);
                            built.add(wall);
                        }
                    }
                }
                player.moveTo(new Location(stood.getWorld(), stood.getX() - 15.5, stood.getY(), stood.getZ(),
                        Arena.FACING_PLUS_X, 0.0F));
                groundNearIt = StandingPlace.nearest(new WorldGround(), Locations.standing(stood))
                        .map(Locations::location).orElse(null);
            }
            if (tick < REJOIN_AT) {
                return null;
            }
            rejoin();
            Location owner = player.asPlayer().getLocation();
            Location usual = besideAnOwnerFacingPlusX(owner);
            Location beside = new Location(owner.getWorld(), usual.getBlockX() + 0.5, owner.getY(),
                    usual.getBlockZ() + 0.5);
            double stoodFromOwner = FollowSteering.horizontalDistance(stood, owner);
            double groundFromOwner = groundNearIt == null ? -1.0 : FollowSteering.horizontalDistance(groundNearIt,
                    owner);
            Location at = companion.body() == null ? null : companion.body().getLocation();
            double fromBeside = at == null ? -1.0 : FollowSteering.horizontalDistance(at, beside);
            double fromOwner = at == null ? -1.0 : FollowSteering.horizontalDistance(at, owner);
            expect(stoodFromOwner <= 16.0 && groundFromOwner > 16.0, Checks.fmt("the scene: they stood %.2f blocks from"
                    + " their owner and the nearest standing place to it is %.2f off", stoodFromOwner,
                    groundFromOwner));
            expect(at != null && fromBeside < 0.01, Checks.fmt("they appeared %.2f blocks from the place beside their"
                    + " owner and %.2f from their owner (-1: no body)", fromBeside, fromOwner));
            return finish(verdict(Checks.fmt("they stood %.2f blocks from their owner, the nearest standing place to"
                    + " that %.2f off; they appeared %.2f blocks from the place beside their owner, %.2f from them",
                    stoodFromOwner, groundFromOwner, fromBeside, fromOwner)));
        }

        private Outcome finish(Outcome outcome) {
            demo.removeAll();
            built.forEach(block -> block.setType(Material.AIR));
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; wrong so far: " + wrong));
        }
    }

    /**
     * Their owner joins 30 blocks up over the pit of lava, off the middle of their block, where the only ground the
     * search can reach is what the check conjures: single stone blocks under the level of their feet. The pit and the
     * stones are put back to what was there ({@link PutBack}) on the finish, a timeout and a throw ({@link #onThrow}):
     * the stones are above the height the arena clears, so nothing else would take them away.
     */
    private abstract static class JoinsHighOverThePit extends DemoWithStandInPlayer {
        private static final String WAITING = "Ranger is waiting: there is no ground under you they can stand on.";
        private final PutBack putBack = new PutBack();

        /**
         * Builds the pit and gives the place over it where their owner is to join: so far off the middle of their
         * block, ahead and across.
         */
        final Location highOverThePit(Arena arena, double ahead, double across) {
            this.arena = arena;
            ArrivalChecks.WaitsForGround.lavaPit(arena, putBack);
            return ArrivalChecks.WaitsForGround.highOverThePit(arena).add(ahead, 0.0, across);
        }

        final void joinAt(Location owner) {
            demo = newDemo();
            player = new StandInPlayer(owner);
            rejoin();
        }

        /** A stone block so many columns ahead of their owner and across, its top at the level of their feet. */
        final Block conjureStone(Location owner, int ahead, int across) {
            Block stone = putBack.record(owner.getBlock().getRelative(ahead, -1, across));
            stone.setType(Material.STONE);
            return stone;
        }

        /** Where a body stands on the stone: the middle of its top. */
        static Location onTopOf(Block stone) {
            return stone.getLocation().add(0.5, 1.0, 0.5);
        }

        final long timesToldWaiting() {
            return player.heard().stream().filter(WAITING::equals).count();
        }

        final Outcome finish(Outcome outcome) {
            leaveNothing();
            return outcome;
        }

        /** A throw in the start or the tick: the harness has the check put back what it set, as a finish does. */
        @Override
        public final void onThrow(Arena arena) {
            leaveNothing();
        }

        /** Takes the demo's bodies out and puts back every block set, whatever taking the bodies out throws. */
        private void leaveNothing() {
            try {
                if (demo != null) {
                    demo.removeAll();
                }
            } finally {
                putBack.putBack();
            }
        }
    }

    /**
     * How far the wider search reaches. Their owner joins 30 blocks up over the pit of lava, at x and .99 of a block,
     * so that the middle of a block 16 columns behind them is 16.49 blocks off, and of one 16 columns ahead 15.51. A
     * single stone block conjured behind them gives no place, and their owner is told once that they wait; one conjured
     * ahead, they appear on it within a second (decision 38, as ruled for its build: a companion appears within 16
     * blocks of their owner, by the rule's own measure).
     */
    private static final class SearchTakesNoPlaceBeyond16BlocksOfTheOwner extends JoinsHighOverThePit {
        private static final int AHEAD_AT = 40;
        private static final int ONE_SECOND = 20;
        private Block behind;
        private Block ahead;
        private boolean placedBeforeAhead;

        @Override
        public String id() {
            return "demo_join_search_takes_no_place_beyond_16_blocks_of_the_owner";
        }

        @Override
        public String claim() {
            return "With their owner at x.99 and the only ground 16 columns behind them, 16.49 blocks off, the demo"
                    + " companion is not put there; with ground 16 columns ahead, 15.51 off, they appear on it";
        }

        @Override
        public int timeoutTicks() {
            return AHEAD_AT + ONE_SECOND + 10;
        }

        @Override
        public void start(Arena arena) {
            Location owner = highOverThePit(arena, 0.49, 0.0);
            behind = conjureStone(owner, -16, 0);
            joinAt(owner);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (tick < AHEAD_AT) {
                placedBeforeAhead |= companion.presence() != Presence.NOT_ARRIVED;
                return null;
            }
            if (tick == AHEAD_AT) {
                ahead = conjureStone(player.asPlayer().getLocation(), 16, 0);
            }
            if (companion.presence() == Presence.NOT_ARRIVED || companion.body() == null) {
                return null;
            }
            Location owner = player.asPlayer().getLocation();
            Location at = companion.body().getLocation();
            double behindFromOwner = FollowSteering.horizontalDistance(onTopOf(behind), owner);
            double aheadFromOwner = FollowSteering.horizontalDistance(onTopOf(ahead), owner);
            double fromAhead = FollowSteering.horizontalDistance(at, onTopOf(ahead));
            long toldWaiting = timesToldWaiting();
            expect(behindFromOwner > 16.0 && aheadFromOwner <= 16.0, Checks.fmt("the scene: the stone behind is %.2f"
                    + " blocks from their owner, the one ahead %.2f", behindFromOwner, aheadFromOwner));
            expect(!placedBeforeAhead, "they were put somewhere while the only ground was 16 columns behind");
            expect(tick <= AHEAD_AT + ONE_SECOND, Checks.fmt("they appeared %d ticks after the stone ahead was set",
                    tick - AHEAD_AT));
            expect(fromAhead < 0.01, Checks.fmt("they appeared %.2f blocks from the stone ahead", fromAhead));
            expect(toldWaiting == 1, "their owner was not told once that they are waiting: " + player.heard());
            return finish(verdict(Checks.fmt("the stone behind %.2f blocks off: not put there for %d ticks; the stone"
                    + " ahead %.2f off: they appeared on it %d ticks after it was set; told waiting %d time(s)",
                    behindFromOwner, AHEAD_AT, aheadFromOwner, tick - AHEAD_AT, toldWaiting)));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out: placed before the stone ahead: " + placedBeforeAhead + "; heard: "
                    + player.heard() + "; wrong so far: " + wrong));
        }
    }

    /**
     * The search measures from where their owner stands, not from their block. Their owner joins at .99 and .99 of a
     * block, where a column 16 ahead and 1 across is 16.03 columns from their own and its middle 15.52 blocks from
     * them: one stone block conjured there before they join is the only ground the search can reach, which the check
     * counts for itself over 17 columns each way. The companion appears on it, and their owner is not told that there
     * is no ground (decision 38: within 16 blocks of their owner, by the rule's own measure).
     */
    private static final class SearchFindsTheOnlyPlace16ColumnsAheadAnd1Across extends JoinsHighOverThePit {
        private static final int COLUMNS_COUNTED = 17;
        private static final int UP_OR_DOWN = 2;
        private static final int TWO_SECONDS = 40;
        private Block stone;
        private int standingPlaces;

        @Override
        public String id() {
            return "demo_join_search_finds_the_only_place_16_columns_ahead_and_1_across";
        }

        @Override
        public String claim() {
            return "With their owner joining at x.99, z.99 and the only ground one stone 16 columns ahead of them and 1"
                    + " across, 15.52 blocks off, the demo companion appears on it";
        }

        @Override
        public int timeoutTicks() {
            return TWO_SECONDS;
        }

        @Override
        public void start(Arena arena) {
            Location owner = highOverThePit(arena, 0.49, 0.49);
            stone = conjureStone(owner, 16, 1);
            standingPlaces = standingPlacesRound(owner.getBlock());
            joinAt(owner);
        }

        /** Counted block by block, not by the search: more columns than can be within 16 blocks of their owner. */
        private static int standingPlacesRound(Block feet) {
            BlockTerrain terrain = new BlockTerrain(feet.getWorld());
            int count = 0;
            for (int dx = -COLUMNS_COUNTED; dx <= COLUMNS_COUNTED; dx++) {
                for (int dz = -COLUMNS_COUNTED; dz <= COLUMNS_COUNTED; dz++) {
                    for (int dy = -UP_OR_DOWN; dy <= UP_OR_DOWN; dy++) {
                        Cell cell = new Cell(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
                        if (terrain.standingHeight(cell).isPresent()) {
                            count++;
                        }
                    }
                }
            }
            return count;
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            if (companion.body() == null) {
                return null;
            }
            Location at = companion.body().getLocation();
            Location onTheStone = onTopOf(stone);
            double fromTheStone = FollowSteering.horizontalDistance(at, onTheStone);
            double aboveTheStone = at.getY() - onTheStone.getY();
            expect(standingPlaces == 1, "the scene: " + theScene());
            expect(fromTheStone < 0.01 && aboveTheStone == 0.0, Checks.fmt("they appeared %.2f blocks across from the"
                    + " middle of the stone's top and %.2f above it", fromTheStone, aboveTheStone));
            expect(timesToldWaiting() == 0, "their owner was told that there is no ground: " + player.heard());
            return finish(verdict(Checks.fmt("%s; they were on it on tick %d, %.2f blocks from the middle of its top;"
                    + " their owner was told %d time(s) that there is no ground", theScene(), tick, fromTheStone,
                    timesToldWaiting())));
        }

        private String theScene() {
            return Checks.fmt("the stone %.2f blocks from their owner, %d standing place(s) within %d columns",
                    FollowSteering.horizontalDistance(onTopOf(stone), player.asPlayer().getLocation()),
                    standingPlaces, COLUMNS_COUNTED);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail(Checks.fmt("no companion in %d ticks: %s; their owner heard %s", TWO_SECONDS,
                    theScene(), player.heard())));
        }
    }

    /**
     * The setting reaches a join through the plugin's own start: a demo made as the plugin's start makes it, from a
     * settings file the check writes with {@code kept-place-minutes: 0}, and a clock of the check's own. Their owner
     * leaves and joins again one second later within 16 blocks of where they stood: 0 never uses a kept place, so they
     * appear beside their owner. The plugin's ready line for that setting says never, not "less than 0 minutes".
     */
    private static final class KeptPlaceMinutesZeroFromTheFileReachesTheJoin extends DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int QUIT_AT = 80;
        private static final int REJOIN_AT = 85;
        private static final int OWNER_BACK = 14;
        private static final Instant LEFT = Instant.parse("2026-12-08T20:00:00Z");
        private final List<String> logged = new ArrayList<>();
        private Instant now = LEFT;
        private Location stood;

        @Override
        public String id() {
            return "demo_kept_place_minutes_zero_from_the_settings_file_reaches_the_join";
        }

        @Override
        public String claim() {
            return "With kept-place-minutes: 0 in the settings file the plugin's start reads, their owner joining again"
                    + " a second later within 16 blocks of where they stood, the demo companion appears beside them;"
                    + " the ready line says a kept place is never used";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_AT + 5;
        }

        @Override
        DemoMode demoOver(Path recordFolder) {
            return DemoMode.withSettingsFile(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds,
                    LoopCompanions.NONE,
                    yaml("companion:\n  kept-place-minutes: 0\n"), logged::add, () -> now, recordFolder,
                    CheckDemoRecord.DEFAULT, StartMode.DEMO);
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
            if (tick == QUIT_AT) {
                stood = companion.body().getLocation();
                quit();
                player.moveTo(arena.at(8 - OWNER_BACK, 2, Arena.FACING_PLUS_X));
            }
            if (tick < REJOIN_AT) {
                return null;
            }
            now = LEFT.plusSeconds(1);
            rejoin();
            Location owner = player.asPlayer().getLocation();
            Location at = companion.body().getLocation();
            double stoodFromOwner = FollowSteering.horizontalDistance(stood, owner);
            double fromBeside = FollowSteering.horizontalDistance(at, besideAnOwnerFacingPlusX(owner));
            String ready = DemoMode.readyLine(demo.settings());
            expect(demo.settings().keptPlaceMinutes() == 0 && logged.isEmpty(), Checks.fmt("the demo has %d minutes,"
                    + " lines %s", demo.settings().keptPlaceMinutes(), logged));
            expect(stoodFromOwner <= 16.0, Checks.fmt("the scene: they stood %.1f blocks from where their owner joined"
                    + " again, not within 16", stoodFromOwner));
            expect(fromBeside < 0.01, Checks.fmt("they appeared %.2f blocks from the place beside their owner",
                    fromBeside));
            expect(ready.contains("never") && !ready.contains("less than 0"), "the ready line: " + ready);
            demo.removeAll();
            return verdict(Checks.fmt("the demo read 0 minutes; they stood %.1f blocks from where their owner joined"
                    + " again a second later; they appeared %.2f blocks from the place beside them; ready line: %s",
                    stoodFromOwner, fromBeside, ready));
        }
    }

    /**
     * The setting passed in reaches the join: 1 minute, by the demo's clock. Their owner leaves and joins again 59
     * seconds later within 16 blocks: they appear where they stood. Their owner leaves again at once and joins 59
     * seconds after that second leaving, 118 after the first: they appear where they stood, so the time kept is the
     * last leaving's. Their owner leaves a third time and joins 60 seconds later: exactly the expiry counts as expired,
     * so they appear beside them.
     */
    private static final class KeptPlaceMinutesOneAt59And60Seconds extends DemoWithStandInPlayer {
        private static final int OWNER_WALKS_AT = 5;
        private static final int QUIT_AT = 80;
        private static final int REJOIN_AT = 85;
        private static final int QUIT_AGAIN_AT = 86;
        private static final int REJOIN_AGAIN_AT = 87;
        private static final int QUIT_LAST_AT = 88;
        private static final int REJOIN_LAST_AT = 89;
        private static final int OWNER_BACK = 14;
        private static final Instant LEFT = Instant.parse("2026-12-08T20:00:00Z");
        private static final Instant LEFT_AGAIN = LEFT.plusSeconds(59);
        private static final Instant LEFT_LAST = LEFT_AGAIN.plusSeconds(59);
        private Instant now = LEFT;
        private Location stood;
        private double at59FromWhereTheyStood = -1.0;
        private Location stoodAgain;
        private double at59AgainFromWhereTheyStood = -1.0;
        private Location stoodLast;

        @Override
        public String id() {
            return "demo_kept_place_minutes_one_used_at_59_seconds_not_at_60";
        }

        @Override
        public String claim() {
            return "With 1 minute passed in, their owner joining again within 16 blocks 59 seconds after leaving finds"
                    + " the demo companion where they stood, again 59 seconds after leaving a second time (118 after"
                    + " the first), and 60 seconds after leaving a third time, beside them";
        }

        @Override
        public int timeoutTicks() {
            return REJOIN_LAST_AT + 5;
        }

        @Override
        DemoMode demoOver(Path recordFolder) {
            return new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds, LoopCompanions.NONE,
                    new CompanionSettings(1), () -> now, recordFolder, CheckDemoRecord.DEFAULT);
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
            if (tick == QUIT_AT) {
                stood = companion.body().getLocation();
                quit();
                player.moveTo(arena.at(8 - OWNER_BACK, 2, Arena.FACING_PLUS_X));
            }
            if (tick == REJOIN_AT) {
                now = LEFT_AGAIN;
                rejoin();
                at59FromWhereTheyStood = FollowSteering.horizontalDistance(companion.body().getLocation(), stood);
            }
            if (tick == QUIT_AGAIN_AT) {
                stoodAgain = companion.body().getLocation();
                quit();
            }
            if (tick == REJOIN_AGAIN_AT) {
                now = LEFT_LAST;
                rejoin();
                at59AgainFromWhereTheyStood = FollowSteering.horizontalDistance(companion.body().getLocation(),
                        stoodAgain);
            }
            if (tick == QUIT_LAST_AT) {
                stoodLast = companion.body().getLocation();
                quit();
            }
            if (tick < REJOIN_LAST_AT) {
                return null;
            }
            now = LEFT_LAST.plusSeconds(60);
            rejoin();
            Location owner = player.asPlayer().getLocation();
            Location at = companion.body().getLocation();
            double fromBeside = FollowSteering.horizontalDistance(at, besideAnOwnerFacingPlusX(owner));
            double againFromOwner = FollowSteering.horizontalDistance(stoodAgain, owner);
            double lastFromOwner = FollowSteering.horizontalDistance(stoodLast, owner);
            expect(at59FromWhereTheyStood >= 0.0 && at59FromWhereTheyStood < 0.75, Checks.fmt("59 seconds after"
                    + " leaving they appeared %.2f blocks from where they stood", at59FromWhereTheyStood));
            expect(at59AgainFromWhereTheyStood >= 0.0 && at59AgainFromWhereTheyStood < 0.75, Checks.fmt("59 seconds"
                    + " after leaving a second time (118 after the first) they appeared %.2f blocks from where they"
                    + " stood, not at the kept place", at59AgainFromWhereTheyStood));
            expect(againFromOwner <= 16.0, Checks.fmt("the scene: the second time they stood %.1f blocks from their"
                    + " owner", againFromOwner));
            expect(lastFromOwner <= 16.0, Checks.fmt("the scene: the third time they stood %.1f blocks from their"
                    + " owner", lastFromOwner));
            expect(fromBeside < 0.01, Checks.fmt("60 seconds after leaving a third time they appeared %.2f blocks from"
                    + " the place beside their owner", fromBeside));
            demo.removeAll();
            return verdict(Checks.fmt("59 seconds: %.2f blocks from where they stood; 59 seconds after leaving again"
                    + " (118 after the first): %.2f from where they stood; 60 seconds: %.2f from the place beside their"
                    + " owner, %.1f from where they stood", at59FromWhereTheyStood, at59AgainFromWhereTheyStood,
                    fromBeside, lastFromOwner));
        }
    }

    /**
     * The wider search reads no chunk that is not loaded and loads none: called directly, as the join calls it, for a
     * place 12 blocks off a held floor 400 blocks from the arena (conjured by command), once the floor's chunk has been
     * let go and has unloaded. The floor is the only ground within 16 blocks. The search is given Paper's own ground,
     * each call passed through, with the cells the search asked the terrain about and the loads asked of the ground
     * counted ({@link CountingGround}). Judged, at that first search: no place found; the cells the search asked the
     * terrain about against the number written here, {@code CELLS_IN_REACH}, so an empty answer is one the search
     * looked for; the loads asked of the ground, none; and no chunk of the nine round the owner loaded after. The floor
     * held again and its chunk loaded, the place is the floor's nearest column. Every block it set is put back as it
     * was, on the finish, a timeout and a throw. Seen: a second run in a kept world passes after a finish. By reading,
     * not seen: a block other than air put back (the scene stands in open air), a timeout, a throw.
     */
    private static final class SearchReadsNoUnloadedChunkAndLoadsNone implements Check {
        private static final int OWNER_OFF = 12;
        /**
         * The cells the search holds round this owner, who stands at a block's middle: the 797 columns whose middle is
         * within 16 blocks of them straight across, 5 cells each (their feet's block, 2 up and 2 down), from the rule,
         * not from running the search. The core's search names 4,060 at most for other standings.
         */
        private static final int CELLS_IN_REACH = 3985;
        private final List<String> wrong = new ArrayList<>();
        private HeldArea area;
        private Location owner;
        private int letGoAt = -1;
        private int searchedAt = -1;
        private int heldAgainAt = -1;
        private String firstSearch = "";

        @Override
        public String id() {
            return "demo_join_search_reads_no_unloaded_chunk_and_loads_none";
        }

        @Override
        public String claim() {
            return "The 16 blocks' search, its only ground in a chunk not loaded, asks every cell of its reach, finds"
                    + " no place, asks the ground for no load and leaves no chunk round the owner loaded; the chunk"
                    + " loaded again, it finds the place there";
        }

        @Override
        public int timeoutTicks() {
            return UNLOAD_WITHIN + FloorCount.FULL_WITHIN + 20;
        }

        @Override
        public void start(Arena arena) {
            area = HeldArea.at(arena, HeldArea.FAR);
            try {
                owner = area.place().add(-OWNER_OFF, 0.0, 0.0);
                area.letGo();
                letGoAt = 0;
            } catch (RuntimeException | Error thrown) {
                area.putBack();
                throw thrown;
            }
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            try {
                return look(tick);
            } catch (RuntimeException | Error thrown) {
                area.putBack();
                throw thrown;
            }
        }

        private Outcome look(int tick) {
            if (searchedAt < 0) {
                if (anyLoaded()) {
                    return tick > UNLOAD_WITHIN ? finish(Outcome.fail("the floor's chunk never unloaded")) : null;
                }
                CountingGround ground = new CountingGround(new WorldGround());
                Location found = StandingPlace.withinAChunkOf(ground, Locations.standing(owner))
                    .map(Locations::location).orElse(null);
                boolean loadedAfter = anyLoaded();
                firstSearch = Checks.fmt("unloaded %d ticks after it was let go; found %s (none); cells the search"
                        + " asked the terrain about %d (%d, the reach's); loads asked of the ground %d (0); a chunk"
                        + " loaded after: %b (false)",
                        tick - letGoAt, found, ground.cellsAsked(), CELLS_IN_REACH, ground.loads(), loadedAfter);
                if (found != null || loadedAfter || ground.cellsAsked() != CELLS_IN_REACH || ground.loads() != 0) {
                    wrong.add(firstSearch);
                }
                searchedAt = tick;
                area.hold();
                heldAgainAt = tick;
                return null;
            }
            if (!area.place().getWorld().isChunkLoaded(area.place().getBlockX() >> 4, area.place().getBlockZ() >> 4)) {
                return tick > heldAgainAt + FloorCount.FULL_WITHIN
                        ? finish(Outcome.fail("the floor never loaded again")) : null;
            }
            Location found = StandingPlace.withinAChunkOf(new WorldGround(), Locations.standing(owner))
                    .map(Locations::location).orElse(null);
            Block nearestColumn = area.place().getBlock().getRelative(-4, 0, 0);
            boolean onIt = found != null && found.getBlockX() == nearestColumn.getX()
                    && found.getBlockZ() == nearestColumn.getZ() && found.getY() == area.place().getY();
            if (!onIt) {
                wrong.add("held again, it found " + found + ", not the floor's nearest column " + nearestColumn);
            }
            String done = Checks.fmt("%s; held again, loaded %d ticks later, it found the floor's nearest column: %b",
                    firstSearch, tick - heldAgainAt, onIt);
            return finish(wrong.isEmpty() ? Outcome.pass(done) : Outcome.fail("wrong: " + String.join("; ", wrong)));
        }

        /** True if any chunk the search's 16 blocks reach round the owner is loaded. */
        private boolean anyLoaded() {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int x = (owner.getBlockX() + dx * 16) >> 4;
                    int z = (owner.getBlockZ() + dz * 16) >> 4;
                    if (owner.getWorld().isChunkLoaded(x, z)) {
                        return true;
                    }
                }
            }
            return false;
        }

        private Outcome finish(Outcome outcome) {
            area.putBack();
            return outcome;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return finish(Outcome.fail("timed out; wrong so far: " + wrong + "; " + firstSearch));
        }
    }

    /**
     * A whole fight: it stands up, closes in facing the mob, keeps its shield up except to swing, and kills it. Asserted,
     * besides the fight's own terms: two clauses of the body test plan, each in the plan's words, and two terms that keep
     * the scene as staged (the hold and the target, below). CMB-04, "the log shows "struck ZOMBIE for 7.0"": every
     * strike line names ZOMBIE and 7.0, both written here. CMB-03, "Ranger walks to the mob": from where it stood when
     * the zombie was put to where it made its first strike, it walked to that held target at least the start distance (from it to the zombie,
     * measured then) less the fight rule's reach, less one and a half blocks. Its zombie is given the hunt by this check,
     * not by the demo's own listener, which a checks run never registers: that the demo wires the listener is not proven
     * here.
     *
     * <p>The zombie takes the companion's body as its target through the hunt goal the check gives it, but is held
     * where it was put until the first strike: its movement speed is made 0 as it is spawned, and given back on the
     * tick of the first strike. Asserted: that target, read before any strike, and the hold. Why: that walk bound
     * assumes a mob that holds still, and a mob that walks in shortens the walk by its own share. Measured: 2.98 blocks
     * when the zombie walked from the start, against 3.50 asked; without the hold it stood still only because of the
     * game's own timing (its attack goal waits 20 ticks once it has no path on its spawn tick), except when a random
     * stroll moved it first (3.62 in one run of ten; the one failure seen before, 3.41, is thought to be the same, not
     * shown). If the zombie moved more than 0.01 blocks before the first strike, the check fails as "cannot stage".
     * That a zombie comes for a companion's body and hits it is proven by
     * {@code fight_spawned_zombie_goes_for_it_and_hits}. Not proven here (known issue HAL-CHK-21): how far the companion walks to a mob that
     * walks in. Only the "at least 1.0 block walked over the fight" term would catch a companion that does not walk at
     * all.
     */
    private static final class Fight extends ScriptedCompanionCheck implements Listener {
        private static final int MOB_ARRIVES_AT = 10;
        /** The zombie is held while it has moved no more than this from where it was put (written here). */
        private static final double HELD_WITHIN = 0.01;
        /** The modifier that holds the zombie: movement speed times (1 + -1.0), so 0, until the first strike. */
        private static final NamespacedKey HOLD = new NamespacedKey("hallonia", "demo_fight_hold");
        /** "the log shows "struck ZOMBIE for 7.0"" (CMB-04); the comma ends the amount. */
        private static final String STRIKE_LINE = STRUCK_PREFIX + "ZOMBIE for 7.0,";
        /**
         * The reach the fight rule strikes from, read once from {@code Fight.STRIKE_REACH} in the plugin's source (3.0, by
         * which the body's box is grown to meet the mob's) and written here, so that a retuned reach fails this check.
         */
        private static final double STRIKE_REACH = 3.0;
        /**
         * Slack under the walk the scene's geometry asks for (CMB-03): one block, and half a block more for the about 0.6
         * by which striking starts beyond the reach (the reach grows the body's box, and the two boxes are 0.3 each way
         * from their centres). So the 1.5 leaves 0.5 of that measured 0.6; the bound stays as it is. Written here.
         */
        private static final double WALK_SLACK = 1.5;
        private final List<String> otherStrikeLines = new ArrayList<>();
        private Zombie zombie;
        private Location startedAt;
        private double startDistance = Double.NaN;
        private double walkedToFirstStrike = Double.NaN;
        private Location zombiePutAt;
        private double zombieCovered = Double.NaN;
        private double gapAtFirstStrike = Double.NaN;
        private int firstStrikeAt = -1;
        private int targetedAtAge = -1;
        private boolean crouchedBefore;
        private boolean inFight;
        private boolean stoodThroughout = true;
        private boolean shieldUpOnAStrike;
        private int fightTicks;
        private int shieldTicks;
        private int blockedHits;
        private double walked;
        private double worstAim;
        private int deadAt = -1;

        @Override
        public String id() {
            return "demo_fight";
        }

        @Override
        public String claim() {
            return "The demo companion, crouched beside its owner, stands up when a zombie takes the companion as its target "
                    + "through the hunt goal the check gives it, the zombie held where it was put until the first strike, "
                    + "walks to that held target facing it, "
                    + "at least the start distance less its reach of 3.0 less 1.5 blocks before its first strike, keeps its "
                    + "shield up except on the ticks it strikes, each strike logged as \"struck ZOMBIE for 7.0\", kills it, "
                    + "then lowers the shield";
        }

        @Override
        public int timeoutTicks() {
            return 500;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            owner.sneak(true);
            Checks.listen(this);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDamage(EntityDamageEvent event) {
            if (event.getEntity().equals(body()) && event.getFinalDamage() == 0.0) {
                blockedHits++;
            }
        }

        /**
         * The zombie's target is read only before the companion's tick and while no strike has been made, so a target it
         * took in reply to a strike cannot count.
         */
        @Override
        void beforeCompanionTick(int tick) {
            if (zombie != null && firstStrikeAt < 0 && targetedAtAge < 0 && body() != null
                    && body().equals(zombie.getTarget())) {
                targetedAtAge = zombie.getTicksLived();
            }
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < MOB_ARRIVES_AT) {
                crouchedBefore |= has(Pose.SNEAKING);
                return null;
            }
            if (tick == MOB_ARRIVES_AT) {
                startedAt = body().getLocation();
                zombie = arena.mob(Zombie.class, OWNER_DX + 10, 0);
                HuntCompanionGoal.attachTo(zombie);
                zombie.getAttribute(Attribute.MOVEMENT_SPEED).addModifier(
                        new AttributeModifier(HOLD, -1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
                zombiePutAt = zombie.getLocation();
                startDistance = FollowSteering.horizontalDistance(startedAt, zombiePutAt);
                return null;
            }
            boolean struck = false;
            for (String line : fresh) {
                inFight = line.startsWith(OPPONENT_PREFIX) || (inFight && !line.startsWith(NO_OPPONENT));
                struck |= line.startsWith(STRUCK_PREFIX);
                if (line.startsWith(STRUCK_PREFIX) && !line.startsWith(STRIKE_LINE)) {
                    otherStrikeLines.add(line);
                }
            }
            if (struck && Double.isNaN(walkedToFirstStrike)) {
                walkedToFirstStrike = FollowSteering.horizontalDistance(startedAt, body().getLocation());
                releaseHoldAtFirstStrike(tick);
            }
            if (inFight && !zombie.isDead()) {
                noteFightTick(struck);
            }
            if (!zombie.isDead()) {
                return null;
            }
            deadAt = deadAt < 0 ? tick : deadAt;
            return tick < deadAt + 2 ? null : finish();
        }

        /** Where the held zombie is on the tick of the first strike; then it is let go. */
        private void releaseHoldAtFirstStrike(int tick) {
            firstStrikeAt = tick;
            zombieCovered = FollowSteering.horizontalDistance(zombiePutAt, zombie.getLocation());
            gapAtFirstStrike = FollowSteering.horizontalDistance(body().getLocation(), zombie.getLocation());
            zombie.getAttribute(Attribute.MOVEMENT_SPEED).removeModifier(HOLD);
        }

        private void noteFightTick(boolean struck) {
            boolean shieldUp = ShieldArm.isRaised(body());
            fightTicks++;
            shieldTicks += shieldUp ? 1 : 0;
            shieldUpOnAStrike |= struck && shieldUp;
            stoodThroughout &= has(Pose.STANDING);
            walked = Math.max(walked, FollowSteering.horizontalDistance(startedAt, body().getLocation()));
            float wanted = FollowSteering.yawTowards(body().getLocation(), zombie.getLocation());
            worstAim = Math.max(worstAim, Math.abs(Location.normalizeYaw(body().getLocation().getYaw() - wanted)));
        }

        private Outcome finish() {
            HandlerList.unregisterAll(this);
            int strikes = timesSaid("struck");
            boolean shieldDownAfter = !ShieldArm.isRaised(body());
            double walkAsked = startDistance - STRIKE_REACH - WALK_SLACK;
            boolean walkedToReach = walkedToFirstStrike >= walkAsked;
            boolean strikeLinesRight = otherStrikeLines.isEmpty();
            boolean heldFailed = zombieCovered > HELD_WITHIN;
            boolean targetedBefore = targetedAtAge >= 0;
            String detail = Checks.fmt("crouched before: %b; stood through the fight: %b; fight lasted %d ticks, shield up for %d of them; "
                            + "%d strikes, shield up on a strike tick: %b; every strike line starts \"%s\": %b, lines not so: %s;"
                            + " %d hits blocked, health %.1f; zombie %.2f blocks off when it was put; walked %.2f blocks to its first"
                            + " strike, at least %.2f asked (that distance less the reach %.1f less %.1f): %b; walked at most %.1f"
                            + " blocks to the mob, worst aim %.1f degrees off it; after the kill: shield down %b, in a fight %b;"
                            + " the zombie had the body as its target before the first strike: %b (seen at its age %d);"
                            + " first strike at tick %d, the zombie %.2f blocks from where it was put (at most %.2f asked), %.2f"
                            + " from the body",
                    crouchedBefore, stoodThroughout, fightTicks, shieldTicks, strikes, shieldUpOnAStrike, STRIKE_LINE,
                    strikeLinesRight, otherStrikeLines, blockedHits, body().getHealth(), startDistance, walkedToFirstStrike,
                    walkAsked, STRIKE_REACH, WALK_SLACK, walkedToReach, walked, worstAim, shieldDownAfter, inFight,
                    targetedBefore, targetedAtAge, firstStrikeAt, zombieCovered, HELD_WITHIN, gapAtFirstStrike);
            if (heldFailed) {
                return Outcome.fail(Checks.fmt("cannot stage: the zombie moved %.2f blocks from where it was put before the"
                        + " first strike, more than %.2f; ", zombieCovered, HELD_WITHIN) + detail);
            }
            return verdict(crouchedBefore && stoodThroughout && strikes >= 3 && strikeLinesRight && shieldTicks > 0
                    && !shieldUpOnAStrike && walked >= 1.0 && walkedToReach && worstAim <= 1.0 && shieldDownAfter
                    && !inFight && targetedBefore, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            HandlerList.unregisterAll(this);
            return Outcome.fail("the zombie was still alive after " + timeoutTicks() + " ticks; log: " + log());
        }
    }

    /**
     * Known issue HAL-CHK-21, CMB-03's "Ranger walks to the mob" for a mob that walks in. The zombie is put 13 blocks
     * off, beyond the 10 at which the companion notices a mob, and takes the companion's body as its target through
     * the hunt goal the check gives it. It stands for about 20 ticks first, as a zombie just put down does (known issue
     * HAL-CHK-20), so the measure begins on the tick the companion notices it: it has walked in to there by then.
     *
     * <p>The rule: the body strikes once its box grown by the reach 3.0 meets the zombie's, 3.6 between their middles.
     * The companion walks 0.216 blocks a tick (speed 0.1, input damping 0.98, over the ground's drag of 1 less 0.546)
     * and the zombie 0.117 (speed 0.23 as a mob is moved: its square, over the same drag). So of what the two close
     * from the notice to the first strike, about 7 blocks in about 21 ticks, the companion's share is 0.216 over 0.333;
     * one that stands leaves all of it to the zombie, about 60 ticks. Asserted: each has at least 0.7 of its share, and
     * the strike comes within 35 ticks of the notice.
     */
    private static final class WalksToAMobThatWalksIn extends ScriptedCompanionCheck {
        private static final int MOB_ARRIVES_AT = 10;
        /** From the owner; the companion stands 2 blocks beside the owner, so 13 from the companion. */
        private static final int ZOMBIE_FROM_OWNER = 15;
        /**
         * Between their middles at the notice, along x and along z each: 10 ({@code Fight.NOTICE_RANGE}) between their
         * boxes and half of each body's width, 10.6, and 0.1 of slack. The sight range is a box, not a circle, so a
         * zombie that strolled sideways first is rightly noticed from further off in a straight line.
         */
        private static final double NOTICED_WITHIN = 10.7;
        /** The reach the fight rule strikes from ({@code Fight.STRIKE_REACH}), and half of each body's width. */
        private static final double STRIKES_FROM = 3.0 + 0.6;
        /** A walking body's blocks a tick: 0.1 times 0.98, over 1 less 0.546, the drag of stone (0.6) times 0.91. */
        private static final double COMPANION_PER_TICK = 0.216;
        /** A zombie's blocks a tick: its speed 0.23 squared, over the same drag. */
        private static final double ZOMBIE_PER_TICK = 0.117;
        private static final double COMPANION_SHARE = COMPANION_PER_TICK / (COMPANION_PER_TICK + ZOMBIE_PER_TICK);
        /** Slack under each share, for the start-up ticks and the strike's tick. Written here. */
        private static final double LEAST_OF_THE_RULE = 0.7;
        /** Between the rule's 21 ticks and the 60 of a companion that stands. Written here. */
        private static final int STRIKE_BY = 35;
        private Zombie zombie;
        private int noticedAt = -1;
        private Location bodyAtNotice;
        private Location zombieAtNotice;
        private boolean targetedAtNotice;

        @Override
        public String id() {
            return "demo_fight_walks_to_a_mob_that_walks_in";
        }

        @Override
        public String claim() {
            return "The demo companion walks toward a zombie that walks toward it: from the tick it notices it to"
                    + " its first strike, within 35 ticks, it covers at least 0.7 of the part of the way that the two"
                    + " walking speeds give it, and the zombie at least 0.7 of its own";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == MOB_ARRIVES_AT) {
                zombie = arena.mob(Zombie.class, OWNER_DX + ZOMBIE_FROM_OWNER, 0);
                HuntCompanionGoal.attachTo(zombie);
            }
            if (noticedAt < 0 && fresh.stream().anyMatch(line -> line.startsWith(OPPONENT_PREFIX))) {
                noticedAt = tick;
                bodyAtNotice = body().getLocation();
                zombieAtNotice = zombie.getLocation();
                targetedAtNotice = body().equals(zombie.getTarget());
            }
            return fresh.stream().anyMatch(line -> line.startsWith(STRUCK_PREFIX)) ? verdictAtFirstStrike(tick) : null;
        }

        private Outcome verdictAtFirstStrike(int tick) {
            double gap = FollowSteering.horizontalDistance(bodyAtNotice, zombieAtNotice);
            double companionNearer = gap - FollowSteering.horizontalDistance(body().getLocation(), zombieAtNotice);
            double zombieNearer = gap - FollowSteering.horizontalDistance(zombie.getLocation(), bodyAtNotice);
            double toClose = gap - STRIKES_FROM;
            double companionAsked = LEAST_OF_THE_RULE * toClose * COMPANION_SHARE;
            double zombieAsked = LEAST_OF_THE_RULE * toClose * (1.0 - COMPANION_SHARE);
            int ticks = tick - noticedAt;
            double alongOneAxis = Math.max(Math.abs(bodyAtNotice.getX() - zombieAtNotice.getX()),
                    Math.abs(bodyAtNotice.getZ() - zombieAtNotice.getZ()));
            boolean staged = targetedAtNotice && alongOneAxis <= NOTICED_WITHIN && gap > STRIKES_FROM * 2;
            boolean companionWalked = companionNearer >= companionAsked;
            boolean zombieWalked = zombieNearer >= zombieAsked;
            boolean soon = ticks <= STRIKE_BY;
            String detail = Checks.fmt("noticed %d ticks after it was put, with the body as its target: %b, %.2f blocks"
                            + " off (over %.2f asked), %.2f along x or z (at most %.2f asked): %b; the companion %.2f"
                            + " blocks nearer by its first strike, at least %.2f asked: %b; the zombie %.2f blocks"
                            + " nearer, at least %.2f asked: %b; %d ticks from the notice to the"
                            + " strike, at most %d asked: %b",
                    noticedAt - MOB_ARRIVES_AT, targetedAtNotice, gap, STRIKES_FROM * 2, alongOneAxis,
                    NOTICED_WITHIN, staged, companionNearer, companionAsked, companionWalked, zombieNearer,
                    zombieAsked, zombieWalked, ticks, STRIKE_BY, soon);
            return verdict(staged && companionWalked && zombieWalked && soon, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("no strike within " + timeoutTicks() + " ticks; log: " + log());
        }
    }

    /** With an empty bed near, it lies down when its owner goes to bed and gets up when its owner does. */
    private static final class SleepsWithOwner extends ScriptedCompanionCheck {
        private static final int OWNER_TO_BED_AT = 20;
        private static final int ASLEEP_FOR = 20;
        private Block ownerBed;
        private Location standingAt;
        private boolean sleptWhileOwnerWasUp;
        private boolean weightlessAsleep;
        private int asleepAt = -1;

        @Override
        public String id() {
            return "demo_sleep_with_owner";
        }

        @Override
        public String claim() {
            return "The demo companion stays up while its owner is up, lies down in an empty bed when its owner goes "
                    + "to bed, "
                    + "and stands up with gravity back on when its owner gets up";
        }

        @Override
        public int timeoutTicks() {
            return 200;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = Checks.placeBed(arena, 0, true);
            // It lies down in a bed only (issue 417).
            Checks.placeBed(arena, 3, false);
            startCompanion(arena, OWNER_DX, 1);
            standingAt = owner.location();
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick < OWNER_TO_BED_AT) {
                sleptWhileOwnerWasUp |= has(Pose.SLEEPING);
                return null;
            }
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
                return null;
            }
            if (asleepAt < 0) {
                asleepAt = has(Pose.SLEEPING) ? tick : -1;
                return null;
            }
            if (tick == asleepAt + ASLEEP_FOR) {
                weightlessAsleep = !body().hasGravity() && has(Pose.SLEEPING);
                owner.moveTo(standingAt);
                return null;
            }
            if (tick < asleepAt + ASLEEP_FOR + 2) {
                return null;
            }
            boolean up = has(Pose.STANDING) && body().hasGravity() && timesSaid("woke up") == 1;
            String detail = Checks.fmt("asleep before its owner: %b; lay down %d ticks after its owner; still lying %d ticks later: %b; "
                            + "up two ticks after its owner: %b; log: %s",
                    sleptWhileOwnerWasUp, asleepAt - OWNER_TO_BED_AT, ASLEEP_FOR, weightlessAsleep, up, log());
            return verdict(!sleptWhileOwnerWasUp && weightlessAsleep && up, detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("never lay down; log: " + log());
        }
    }

    /** Told to hold, it stays at its post and awake while its owner sleeps. */
    private static final class HoldStaysAwake extends ScriptedCompanionCheck {
        private static final int HOLD_AT = 5;
        private static final int OWNER_TO_BED_AT = 10;
        private static final int VERDICT_AT = 90;
        private Block ownerBed;
        private Location post;
        private boolean everLay;

        @Override
        public String id() {
            return "demo_hold_stays_awake";
        }

        @Override
        public String claim() {
            return "Told to hold, the demo companion stays standing where it is while its owner sleeps";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = Checks.placeBed(arena, 0, true);
            startCompanion(arena, OWNER_DX, 1);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == HOLD_AT) {
                companion.order(Stance.Order.HOLD);
                post = body().getLocation();
            }
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            everLay |= has(Pose.SLEEPING);
            if (tick < VERDICT_AT) {
                return null;
            }
            double moved = FollowSteering.horizontalDistance(post, body().getLocation());
            String detail = Checks.fmt("owner in bed for %d ticks; lay down: %b; moved %.2f blocks from its post; log: %s",
                    VERDICT_AT - OWNER_TO_BED_AT, everLay, moved, log());
            return verdict(!everLay && moved < 0.5 && timesSaid("going to") == 0, detail);
        }
    }

    /** Asleep, it gets up to fight a mob that comes for it, and lies down again once the mob is dead. */
    private static final class MobWakesIt extends ScriptedCompanionCheck {
        private static final int OWNER_TO_BED_AT = 5;
        private static final int MOB_AFTER = 10;
        private Block ownerBed;
        private Zombie zombie;
        private int firstAsleepAt = -1;

        @Override
        public String id() {
            return "demo_mob_wakes_it";
        }

        @Override
        public String claim() {
            return "Asleep in a bed near its sleeping owner, the demo companion gets up when a zombie comes for it, "
                    + "kills it, and lies down again";
        }

        @Override
        public int timeoutTicks() {
            return 700;
        }

        @Override
        public void start(Arena arena) {
            ownerBed = Checks.placeBed(arena, 0, true);
            // It lies down in a bed only (issue 417).
            Checks.placeBed(arena, 3, false);
            startCompanion(arena, OWNER_DX, 1);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == OWNER_TO_BED_AT) {
                owner.lieIn(ownerBed);
            }
            if (firstAsleepAt < 0) {
                firstAsleepAt = has(Pose.SLEEPING) ? tick : -1;
                return null;
            }
            if (tick == firstAsleepAt + MOB_AFTER) {
                zombie = arena.mob(Zombie.class, 9, 0);
                HuntCompanionGoal.attachTo(zombie);
            }
            if (zombie == null || !zombie.isDead() || timesSaid("asleep") < 2) {
                return null;
            }
            boolean wokeToFight = said.indexOf("woke up") < firstIndexOf("struck") && said.indexOf("woke up") >= 0;
            String detail = Checks.fmt("first asleep at tick %d, zombie at tick %d; woke before its first strike: %b; "
                            + "%d strikes; lying down again at tick %d, health %.1f; log: %s",
                    firstAsleepAt, firstAsleepAt + MOB_AFTER, wokeToFight, timesSaid("struck"), tick, body().getHealth(), log());
            return verdict(wokeToFight && has(Pose.SLEEPING), detail);
        }

        private int firstIndexOf(String start) {
            for (int i = 0; i < said.size(); i++) {
                if (said.get(i).startsWith(start)) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail(Checks.fmt("first asleep at tick %d; zombie dead: %b; times asleep: %d; log: %s",
                    firstAsleepAt, zombie != null && zombie.isDead(), timesSaid("asleep"), log()));
        }
    }

    /**
     * After dying it stays away while a monster is near where it comes back (its owner's bed, 2 blocks in front of
     * them), then comes back there, though its owner is dead by then: the owner, 2026-12-07, "So why not resurrect the
     * companions while I am dead? That is fine as long as I am still logged into the server". Until that ruling it also
     * stayed away while its owner was dead. Until it came back at its owner's respawn point, the monster was near its
     * owner and it came back beside them. Since the owner's parts of 2026-12-07 its owner hears the hold when it begins
     * and the return.
     */
    private static final class SafeReturn extends ScriptedCompanionCheck {
        private static final int KILLED_AT = 5;
        private static final int MONSTER_LEAVES_AT = 150;
        private static final int VERDICT_AT = 170;
        private Zombie monster;
        private boolean awayWhileMonsterNear;
        private boolean saidDelayed;

        @Override
        public String id() {
            return "demo_safe_return";
        }

        @Override
        public String claim() {
            return "After dying, the demo companion does not come back while a monster is within 10 blocks of its owner's bed, "
                    + "and appears at the bed once none is, though its owner is dead then";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            owner.sleptIn(arena.at(OWNER_DX + 2, 0, 0.0F));
            monster = arena.mob(Zombie.class, OWNER_DX + 5, 3);
            // It only has to stand near the owner; with no AI it starts no fight and stays put.
            monster.setAI(false);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == KILLED_AT) {
                body().setHealth(0.0);
            }
            if (tick == MONSTER_LEAVES_AT) {
                awayWhileMonsterNear = body().isDead();
                saidDelayed = timesSaid("return delayed") == 1;
                monster.remove();
                owner.die();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            boolean back = !body().isDead();
            double fromBed = FollowSteering.horizontalDistance(body().getLocation(), arena.at(OWNER_DX + 2, 0, 0.0F));
            String detail = Checks.fmt("killed at tick %d; still away at tick %d with a monster near: %b, and said so: %b; "
                            + "its owner dead from then on: %b; back at tick %d: %b, %.1f blocks from its owner's bed; "
                            + "owner was told: %s; log: %s",
                    KILLED_AT, MONSTER_LEAVES_AT, awayWhileMonsterNear, saidDelayed, owner.isDead(), VERDICT_AT, back, fromBed,
                    owner.told(), log());
            return verdict(awayWhileMonsterNear && saidDelayed && owner.isDead() && back && fromBed <= 0.5
                    && timesSaid("body spawned") == 2 && owner.told().equals(List.of(
                            "Ranger was killed. They come back at your bed in 5 seconds, once no monster is within 10 blocks there.",
                            "Ranger cannot resurrect until monsters are gone", "Ranger is resurrected now at your bed.")), detail);
        }
    }

    /** Its pose follows its owner, and a pose asked for by command lasts only until it has to walk. */
    private static final class PoseFollowsOwner extends ScriptedCompanionCheck {
        private boolean crouchedWithOwner;
        private boolean stoodWithOwner;
        private boolean heldAskedPose;
        private Location idleAt;

        @Override
        public String id() {
            return "demo_pose_follows_owner";
        }

        @Override
        public String claim() {
            return "The demo companion crouches while its owner sneaks and stands when they stop; a pose asked for by command "
                    + "holds while it stands idle and ends when it walks after its owner";
        }

        @Override
        public int timeoutTicks() {
            return 60;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            switch (tick) {
                case 5 -> owner.sneak(true);
                case 8 -> {
                    crouchedWithOwner = has(Pose.SNEAKING);
                    owner.sneak(false);
                }
                case 11 -> {
                    stoodWithOwner = has(Pose.STANDING);
                    companion.pose(Pose.SNEAKING);
                }
                case 20 -> {
                    heldAskedPose = has(Pose.SNEAKING);
                    idleAt = body().getLocation();
                    owner.moveTo(arena.at(OWNER_DX + 14, 0, Arena.FACING_PLUS_X));
                }
                default -> {
                }
            }
            if (tick < 40) {
                return null;
            }
            double walked = FollowSteering.horizontalDistance(idleAt, body().getLocation());
            boolean stoodToWalk = has(Pose.STANDING);
            String detail = Checks.fmt("crouched while its owner sneaked: %b; stood when they stopped: %b; asked pose held for 9 idle ticks: %b; "
                            + "20 ticks after its owner walked off: standing %b, walked %.1f blocks; log: %s",
                    crouchedWithOwner, stoodWithOwner, heldAskedPose, stoodToWalk, walked, log());
            return verdict(crouchedWithOwner && stoodWithOwner && heldAskedPose && stoodToWalk && walked > 1.0, detail);
        }
    }

    /** The guard the demo ticks its companions through, by itself: it needs no server. */
    private static final class OneThrowsOthersTick implements Check {
        private static final int TICKS = 3;

        @Override
        public String id() {
            return "demo_tick_guard";
        }

        @Override
        public String claim() {
            return "A companion whose tick throws does not stop the next one's tick, and its trouble is reported when it"
                    + " starts and again only after it has ticked cleanly in between";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            List<String> reports = new ArrayList<>();
            TickGuard<String> guard = new TickGuard<>((key, trouble) -> reports.add(key + ": " + trouble.getMessage()));
            int[] secondTicked = new int[1];
            for (int i = 0; i < TICKS; i++) {
                guard.tick("first", () -> {
                    throw new IllegalStateException("broken");
                });
                guard.tick("second", () -> secondTicked[0]++);
            }
            List<String> whileBroken = List.copyOf(reports);
            guard.tick("first", () -> { });
            guard.tick("first", () -> {
                throw new IllegalStateException("broken again");
            });
            String detail = Checks.fmt("the first threw on %d ticks in a row: the second ticked %d times, reports: %s; after one"
                    + " clean tick and another throw, reports: %s", TICKS, secondTicked[0], whileBroken, reports);
            boolean pass = secondTicked[0] == TICKS && whileBroken.equals(List.of("first: broken"))
                    && reports.equals(List.of("first: broken", "first: broken again"));
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /**
     * The demo with a stand-in for the player: its own join handler makes the companion, as it does for a real
     * player. The demo is constructed and never started, so it registers no listener and leaves the world's
     * difficulty alone; a check calls the handler it wants to prove.
     */
    /** A settings file with the text given, loaded as the plugin loads its own. */
    static YamlConfiguration yaml(String text) {
        YamlConfiguration file = new YamlConfiguration();
        try {
            file.loadFromString(text);
        } catch (InvalidConfigurationException unreadable) {
            throw new IllegalStateException("the YAML text did not load", unreadable);
        }
        return file;
    }

    abstract static class DemoWithStandInPlayer implements Check {
        final List<String> wrong = new ArrayList<>();
        DemoMode demo;
        StandInPlayer player;
        DemoCompanion companion;
        Arena arena;
        /** Where the check's demo keeps its record of the operator rights it gave: a folder of the check's own. */
        Path recordFolder;

        /**
         * A demo of the check's own, its record of operator rights in a folder of its own, empty when it is made. Final,
         * so that no check's demo keeps its record anywhere else; a check with its own settings or clock gives them in
         * {@link #demoOver(Path)}.
         */
        final DemoMode newDemo() {
            recordFolder = CheckRecordFolders.fresh();
            return demoOver(recordFolder);
        }

        /**
         * The stand-in has slept in a bed whose side is 2 blocks in front of where it stands, beside them, where a
         * companion appears on their owner's first join (the Epic 0 design, decision 38): so a companion killed comes
         * back where they first appeared.
         */
        void join(Arena arena) {
            this.arena = arena;
            demo = newDemo();
            player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
            player.sleptIn(bedSide, bedSide);
            rejoin();
        }

        /**
         * The demo the check runs, over the record folder {@link #newDemo()} made for it: the plugin's settings'
         * defaults and the system clock, unless the check has its own.
         */
        DemoMode demoOver(Path recordFolder) {
            return new DemoMode(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds, recordFolder,
                    CheckDemoRecord.DEFAULT);
        }

        /**
         * Where a companion appears beside an owner standing on an arena's floor and facing +X, as {@code /companion
         * fresh} puts one: 2 blocks in front of them.
         */
        static Location besideAnOwnerFacingPlusX(Location owner) {
            return owner.clone().add(2.0, 0.0, 0.0);
        }

        /** The join handler again, for the same stand-in, wherever it is now. */
        void rejoin() {
            demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
            companion = demo.of(player.id());
            if (companion != null && companion.body() != null) {
                arena.track(companion.body());
            }
        }

        void quit() {
            demo.onQuit(new PlayerQuitEvent(player.asPlayer(), Component.empty()));
        }

        void expect(boolean holds, String otherwise) {
            if (!holds) {
                wrong.add(otherwise);
            }
        }

        String lastHeard() {
            return player.heard().isEmpty() ? "" : player.heard().getLast();
        }

        Outcome verdict(String whatWasDone) {
            return wrong.isEmpty() ? Outcome.pass(whatWasDone) : Outcome.fail("wrong: " + String.join("; ", wrong));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            demo.removeAll();
            return Outcome.fail("timed out; wrong so far: " + wrong);
        }
    }

    /** Joining, every word of the /companion command that needs no client, and quitting. */
    private static final class JoinCommandsQuit extends DemoWithStandInPlayer {
        private static final int COMMANDS_AT = 5;
        private static final int FOLLOW_AT = 45;
        private static final int POSE_AT = 105;
        private static final int COME_AT = 112;
        private static final int QUIT_AT = 113;
        private static final double OWNER_WALKS_TO_DX = 6.0;
        /**
         * The texture key of the skin a join's body wears: the built-in "sunny" skin, in the body test plan's words
         * (APP-01), whose texture the game ships as {@code assets/minecraft/textures/entity/player/wide/sunny.png} (26.3).
         * Written out here, not made by the product's own {@code Skins.builtIn}, so a wrong mapping there fails.
         */
        private static final String EXPECTED_SKIN_TEXTURE = "minecraft:entity/player/wide/sunny";
        private Location heldAt;
        /** What the body's name plate read on joining, and the texture key of the skin it wore. */
        private String plate;
        private String skin;

        @Override
        public String id() {
            return "demo_join_commands_quit";
        }

        @Override
        public String claim() {
            return "Through the demo's own join, command and quit handlers, with a stand-in for the player: joining gives "
                    + "a companion and a greeting, a body whose name plate reads the companion's name, is shown and has no "
                    + "description line under it, wearing the demo's built-in skin, each /companion word does its job or "
                    + "answers with help, a wrong pose answering \"Poses a companion accepts: \" and the poses (the list "
                    + "is the plugin's own completion, not newly judged here), and quitting removes the companion";
        }

        @Override
        public int timeoutTicks() {
            return QUIT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
            expect(companion != null, "joining gave no companion");
            expect(player.isOperator(), "not made an operator on a server bound to this machine");
            expect(player.heardLineStarting("Ranger is your companion. /companion follow"),
                    "no greeting with the help");
            if (companion != null) {
                plateAndSkin(companion.body());
            }
        }

        /**
         * The body the join made, as the server holds it and sends it to a client: the plate's text, whether it is shown,
         * the description line under it, and the skin. The description read is the mannequin's synced line: the game sends
         * it empty while the line is hidden ({@code Mannequin#updateDescription}, 26.3), so {@code getDescription()} is null
         * exactly when no line goes out; a mannequin not told otherwise sends the game's default line, the one an English
         * client draws as "NPC" ({@code Mannequin.DEFAULT_DESCRIPTION}, key {@code entity.minecraft.mannequin.label}). The
         * skin's texture key is compared with {@link #EXPECTED_SKIN_TEXTURE}, written out in the check: neither the demo's
         * default nor the product's mapping from a skin's name to its texture is read, so a change to either fails.
         */
        private void plateAndSkin(Mannequin body) {
            plate = plain(body.customName());
            expect(plate.equals(companion.name()), "the name plate reads " + plate + ", not " + companion.name());
            expect(body.isCustomNameVisible(), "the name plate is not shown");
            expect(body.getDescription() == null, "a description line goes under the name plate: " + plain(body.getDescription()));
            skin = String.valueOf(body.getProfile().skinPatch().body());
            expect(skin.equals(EXPECTED_SKIN_TEXTURE), "the body wears the skin " + skin + ", not " + EXPECTED_SKIN_TEXTURE);
        }

        private static String plain(Component text) {
            return text == null ? "none" : PlainTextComponentSerializer.plainText().serialize(text);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (companion == null) {
                return verdict("");
            }
            demo.tick();
            if (tick == COMMANDS_AT) {
                wordsThatAnswerAtOnce();
                tabCompletion();
                run("hold");
                heldAt = companion.body().getLocation();
                player.moveTo(arena.at(OWNER_WALKS_TO_DX, 0, Arena.FACING_PLUS_X));
            }
            if (tick == FOLLOW_AT) {
                expect(companion.body().getLocation().distance(heldAt) < 0.5, "on hold it moved after its owner");
                run("follow");
            }
            if (tick == POSE_AT) {
                expect(distanceToOwner() < 4.5, "follow did not bring it to its owner: " + Checks.fmt("%.1f", distanceToOwner()) + " blocks away");
                run("hold");
                run("pose", "sneaking");
            }
            if (tick == COME_AT) {
                expect(companion.body().getPose() == Pose.SNEAKING, "pose sneaking left it " + companion.body().getPose());
                player.moveTo(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
                run("come");
                expect(distanceToOwner() <= 3.0, "come left it " + Checks.fmt("%.1f", distanceToOwner()) + " blocks away");
            }
            if (tick < QUIT_AT) {
                return null;
            }
            Mannequin body = companion.body();
            quit();
            expect(!body.isValid(), "quitting left the body in the world");
            expect(!player.isOperator(), "quitting left the operator rights that joining gave");
            expect(demo.of(player.id()) == null, "quitting left the companion with the demo");
            return verdict("joined: a companion, operator rights, the greeting; the body's name plate " + plate
                    + ", shown, no description line, skin " + skin + "; no word, a wrong word, hunger 6, pose with a"
                    + " wrong name, skin with no name, pack, trade, craft and kit each did their job or answered; backlog,"
                    + " resume and drop said nothing waits; mob was"
                    + " refused without operator rights; quitting took the rights back; tab completion"
                    + " offered pose, sneaking, give, resume, backlog and drop; the console was told to join; hold kept it in place while its owner"
                    + " walked 12 blocks off, follow brought it, pose sneaking showed, come put it beside its owner; quitting"
                    + " removed it; " + player.heard().size() + " chat lines heard");
        }

        private void wordsThatAnswerAtOnce() {
            run();
            expect(lastHeard().startsWith("/companion follow"), "no word did not answer with the help");
            expect(lastHeard().contains(" Right-click the companion for their pack, sneak and right-click to ask them to make"
                    + " something. They follow on foot; come fetches them when they cannot keep up. A new order is weighed"
                    + " against the job in hand: follow and hold set the job aside, backlog lists what waits, resume sends them"
                    + " back, drop forgets it. The world starts peaceful; mob <type> switches it to easy. fresh makes them as"
                    + " new beside you: full health and food; their pack and what they wear stay theirs, and no new kit is"
                    + " given. kit and fresh are test commands for operators. Also: "), "the help reads " + lastHeard());
            run("nosuchword");
            expect(lastHeard().startsWith("/companion follow"), "a wrong word did not answer with the help");
            run("hunger", "6");
            expect(companion.hunger().foodLevel() == 6 && lastHeard().contains("food 6 of 20"), "hunger 6 did not set and report it");
            run("hunger", "20");
            run("pose", "nonsense");
            // The fixed words are judged; the list after them is the plugin's own completion, not newly judged here.
            String poses = "Poses a companion accepts: " + String.join(", ", complete("pose", ""));
            expect(lastHeard().equals(poses), "a wrong pose answered \"" + lastHeard() + "\", not \"" + poses + "\"");
            run("skin");
            expect(lastHeard().startsWith("Skins: "), "skin with no name did not list the skins");
            run("pack");
            expect(player.opened().equals(List.of(companion.pack().getInventory())), "pack did not open the pack screen");
            int heardBefore = player.heard().size();
            run("trade");
            expect(player.tradeScreensOpened() == 0 && player.heard().size() == heardBefore + 1
                    && lastHeard().equals("Ranger can make nothing from their pack or from what you carry. Put logs, planks or"
                            + " ore in their pack (right-click Ranger) and ask again."),
                    "trade with nothing to make did not say so: " + lastHeard());
            PackStore.of(companion.pack()).add(org.bukkit.Material.OAK_LOG, 2);
            run("trade");
            expect(player.tradeScreensOpened() == 1, "trade with logs in the pack did not open the request screen");
            PackStore.of(companion.pack()).take(org.bukkit.Material.OAK_LOG, 2);
            heardBefore = player.heard().size();
            run("craft");
            expect(player.heard().size() == heardBefore + 1, "craft with no item did not answer");
            // Not an operator: one refusal line, and nothing is given (the sword is taken out to see it stay out).
            player.asPlayer().setOp(false);
            companion.pack().getInventory().setItem(40, null);
            run("kit");
            expect(lastHeard().equals(String.format(CompanionCommand.OPERATOR_ONLY_KIT, "Ranger"))
                            && (Items.isNothing(companion.pack().getInventory().getItem(40))
                                    || CompanionPack.isMarker(companion.pack().getInventory().getItem(40))),
                    "kit for a player who is not an operator answered " + lastHeard());
            player.asPlayer().setOp(true);
            run("kit");
            expect(companion.body().getEquipment().getItemInMainHand().getType() == org.bukkit.Material.IRON_SWORD,
                    "after kit it does not hold its sword");
            for (String word : List.of("backlog", "resume", "drop")) {
                run(word);
                // The loop contract's section 3, outcome nothing_waiting, word for word.
                expect(lastHeard().equals("Nothing waits: Ranger has no jobs set aside."),
                        word + " with nothing waiting answered " + lastHeard());
            }
            player.asPlayer().setOp(false);
            run("mob", "zombie");
            expect(lastHeard().startsWith("Only an operator can spawn a mob"), "mob obeyed a player who is not an operator");
            player.asPlayer().setOp(true);
            expect(demo.command().onCommand(Bukkit.getConsoleSender(), null, "companion", new String[0]),
                    "the console was not answered");
        }

        private void tabCompletion() {
            expect(complete("po").equals(List.of("pose")), "tab after po offered " + complete("po"));
            expect(complete("pose", "sn").contains("sneaking"), "tab after pose sn offered " + complete("pose", "sn"));
            expect(complete("hunger", "g").equals(List.of("give")), "tab after hunger g offered " + complete("hunger", "g"));
            expect(complete("re").equals(List.of("resume")), "tab after re offered " + complete("re"));
            expect(complete("ba").equals(List.of("backlog")), "tab after ba offered " + complete("ba"));
            expect(complete("dr").equals(List.of("drop")), "tab after dr offered " + complete("dr"));
            expect(CompanionCommand.HELP.contains("| backlog | resume | drop |"), "the help does not name backlog, resume and drop");
        }

        private void run(String... words) {
            demo.command().onCommand(player.asPlayer(), null, "companion", words);
        }

        private List<String> complete(String... words) {
            return demo.command().onTabComplete(player.asPlayer(), null, "companion", words);
        }

        private double distanceToOwner() {
            return FollowSteering.horizontalDistance(companion.body().getLocation(), player.asPlayer().getLocation());
        }
    }

    /**
     * {@code /companion fresh} on a companion that has been given things, hurt, made hungry, put on hold and
     * sent on an errand: the errand ends as a new order ends it, and the companion is new but for what it carries: its
     * pack and what it wears are kept, and no second kit is given (the owner, 2026-12-26: "Keep the pack, no new kit").
     */
    private static final class MadeFresh extends DemoWithStandInPlayer {
        private static final int FRESH_AT = 10;
        private static final int VERDICT_AT = 15;
        private static final String LOG_LINE = "HALLONIA|demo|Ranger|";
        /**
         * The lines logged during this check's own {@code /companion fresh}, and no others. Every companion of the run is
         * named Ranger and up to 130 checks run at once, so a longer capture would hold the other checks' lines too,
         * in an order that differs with the server's speed.
         */
        private final List<String> logged = new ArrayList<>();
        private final Handler capture = new Handler() {
            @Override
            public void publish(LogRecord entry) {
                String message = entry.getMessage();
                int at = message == null ? -1 : message.indexOf(LOG_LINE);
                if (at >= 0) {
                    logged.add(message.substring(at + LOG_LINE.length()));
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        private DemoCompanion old;
        private Mannequin oldBody;

        /** Never finishes on its own. */
        private static final class Chores implements Errand {
            @Override
            public String name() {
                return "chores";
            }

            /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
            @Override
            public ErrandEnding ending() {
                return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
            }

            /** A stand-in for an errand the owner gave, weighed as one: important, not urgent. */
            @Override
            public String orderWord() {
                return "gather";
            }

            @Override
            public boolean tick(Worker worker) {
                return true;
            }
        }

        @Override
        public String id() {
            return "demo_fresh";
        }

        @Override
        public String claim() {
            return "/companion fresh, from an operator only, ends the companion's errand and keeps its pack: the kit"
                    + " worn and held once, 8 bread, the 64 cobblestone and 3 diamonds it was given, full health, food 20"
                    + " with a new companion's saturation, following, on the ground beside its owner; the owner is told"
                    + " that the pack is theirs still and that there is no new kit";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
            if (companion == null) {
                return;
            }
            companion.pack().getInventory().addItem(new ItemStack(Material.COBBLESTONE, 64), new ItemStack(Material.DIAMOND, 3));
            companion.hunger().set(5, 0.0F);
            companion.body().setHealth(8.0);
            // Hungry with bread in its pack, it eats: Paper ends a meal by the clock as well as by ticks, so one hiccup of
            // the server finishes it before fresh. The kit's bread is out until the tick of fresh (see below).
            companion.pack().getInventory().remove(Material.BREAD);
            run("hold");
            companion.start(new Chores());
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (companion == null) {
                return verdict("");
            }
            demo.tick();
            if (tick == FRESH_AT) {
                List<String> offered = demo.command().onTabComplete(player.asPlayer(), null, "companion", new String[] {"fr"});
                expect(offered.equals(List.of("fresh")), "tab after fr offered " + offered);
                expect(CompanionCommand.HELP.contains("| fresh."), "the help does not name fresh");
                // The bread is back in the pack in the tick of fresh, with no tick between: nothing can be eaten first.
                companion.pack().getInventory().addItem(new ItemStack(Material.BREAD, 8));
                old = companion;
                oldBody = companion.body();
                player.asPlayer().setOp(false);
                run("fresh");
                expect(demo.of(player.id()) == old
                                && lastHeard().equals("Only an operator can make Ranger fresh: it is a test command."),
                        "fresh obeyed a player who is not an operator");
                player.asPlayer().setOp(true);
                JavaPlugin.getPlugin(SpikePlugin.class).getLogger().addHandler(capture);
                try {
                    run("fresh");
                } finally {
                    JavaPlugin.getPlugin(SpikePlugin.class).getLogger().removeHandler(capture);
                }
                companion = demo.of(player.id());
                arena.track(companion.body());
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            judge(arena);
            quit();
            return verdict("as new after fresh: " + packContents(companion) + ", worn and held " + worn(companion)
                    + Checks.fmt(", health %.1f, food %d, saturation %.1f, order %s, %.1f blocks from its owner at height %.2f;",
                    companion.body().getHealth(), companion.hunger().foodLevel(), companion.hunger().saturation(),
                    companion.order(), distanceToOwner(), companion.body().getY() - arena.at(0, 0, 0.0F).getY())
                    + " the owner heard: " + lastHeard() + "; logged: " + logged);
        }

        private void judge(Arena arena) {
            expect(companion != old, "fresh kept the old companion");
            expect(!oldBody.isValid(), "the old body is still in the world");
            expect(!old.workload().hasErrand() && !companion.workload().hasErrand(), "an errand is still running");
            int ended = logged.indexOf("errand ended early: chores");
            int fresh = logged.indexOf("made fresh");
            expect(ended >= 0 && fresh > ended, "the log did not say the errand ended and then made fresh: " + logged);
            expect(packContents(companion).equals(Map.of(Material.IRON_HELMET, 1, Material.IRON_CHESTPLATE, 1,
                            Material.IRON_LEGGINGS, 1, Material.IRON_BOOTS, 1, Material.IRON_SWORD, 1, Material.SHIELD, 1,
                            Material.BREAD, 8, Material.COBBLESTONE, 64, Material.DIAMOND, 3)),
                    "the pack holds " + packContents(companion));
            expect(worn(companion).equals(Map.of(EquipmentSlot.HEAD, Material.IRON_HELMET, EquipmentSlot.CHEST,
                            Material.IRON_CHESTPLATE, EquipmentSlot.LEGS, Material.IRON_LEGGINGS, EquipmentSlot.FEET,
                            Material.IRON_BOOTS, EquipmentSlot.HAND, Material.IRON_SWORD, EquipmentSlot.OFF_HAND, Material.SHIELD)),
                    "it wears and holds " + worn(companion));
            expect(companion.body().getHealth() == companion.body().getAttribute(Attribute.MAX_HEALTH).getValue(),
                    "health is " + companion.body().getHealth());
            expect(companion.hunger().foodLevel() == HungerRules.MAX_FOOD
                    && companion.hunger().saturation() == HungerRules.START_SATURATION && companion.hunger().exhaustion() == 0.0F,
                    "hunger is " + companion.hunger().foodLevel() + " and " + companion.hunger().saturation());
            expect(companion.order() == Stance.Order.FOLLOW, "the order is " + companion.order());
            expect(distanceToOwner() <= 2.5 && companion.body().getY() == arena.at(0, 0, 0.0F).getY(),
                    "it is not on the ground beside its owner");
            expect(lastHeard().equals(PutAwayChecks.FRESH_LINE),
                    "the owner heard " + lastHeard());
        }

        /** Every real item in the pack, by kind, the worn row included; the row's markers and the hunger gauge left out. */
        private static Map<Material, Integer> packContents(DemoCompanion companion) {
            Map<Material, Integer> held = new EnumMap<>(Material.class);
            for (ItemStack item : companion.pack().getInventory().getContents()) {
                if (item != null && !CompanionPack.isMarker(item)) {
                    held.merge(item.getType(), item.getAmount(), Integer::sum);
                }
            }
            return held;
        }

        private static Map<EquipmentSlot, Material> worn(DemoCompanion companion) {
            Map<EquipmentSlot, Material> worn = new EnumMap<>(EquipmentSlot.class);
            EntityEquipment equipment = companion.body().getEquipment();
            for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                    EquipmentSlot.HAND, EquipmentSlot.OFF_HAND)) {
                worn.put(slot, equipment.getItem(slot).getType());
            }
            return worn;
        }

        private void run(String... words) {
            demo.command().onCommand(player.asPlayer(), null, "companion", words);
        }

        private double distanceToOwner() {
            return FollowSteering.horizontalDistance(companion.body().getLocation(), player.asPlayer().getLocation());
        }
    }

    /** A right-click on the companion: the pack screen, or the request screen when sneaking, and nothing for any other click. */
    private static final class RightClickOpensScreens extends DemoWithStandInPlayer {
        private static final int CLICK_AT = 5;
        /**
         * The pack screen's size in the body test plan's words (PCK-02): "four rows, then a worn row", of a chest screen's
         * 9 slots each.
         */
        private static final int PACK_SLOTS = 5 * 9;
        private PackScreens screens;
        private Mannequin stranger;

        @Override
        public String id() {
            return "demo_right_click_screens";
        }

        @Override
        public String claim() {
            return "Through the demo's own click handler, with a stand-in for the player: a right-click on its companion "
                    + "opens the pack screen, titled with the companion's name and \"'s pack\", of 45 slots, a sneaking "
                    + "right-click the request screen, and a click with the other hand or on another mannequin is left to "
                    + "the game";
        }

        @Override
        public int timeoutTicks() {
            return CLICK_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            join(arena);
            screens = new PackScreens(JavaPlugin.getPlugin(SpikePlugin.class), demo,
                    new RequestScreens(JavaPlugin.getPlugin(SpikePlugin.class), LoopCompanions.NONE, demo));
            stranger = arena.mannequin(4, 3);
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (companion == null) {
                return Outcome.fail("joining gave no companion");
            }
            if (tick < CLICK_AT) {
                return null;
            }
            PlayerInteractEntityEvent plain = click(companion.body(), EquipmentSlot.HAND);
            expect(plain.isCancelled() && player.opened().equals(List.of(companion.pack().getInventory())),
                    "a right-click did not open the pack screen");
            String title = player.opened().isEmpty() ? "no screen" : titleOf(player.opened().getFirst());
            int slots = player.opened().isEmpty() ? 0 : player.opened().getFirst().getSize();
            String titleExpected = companion.name() + "'s pack";
            expect(title.equals(titleExpected), "the screen a right-click opened is titled " + title + ", not " + titleExpected);
            expect(slots == PACK_SLOTS, "the screen a right-click opened has " + slots + " slots, not " + PACK_SLOTS);
            PlayerInteractEntityEvent otherHand = click(companion.body(), EquipmentSlot.OFF_HAND);
            expect(!otherHand.isCancelled() && player.opened().size() == 1, "the click's second event, for the other hand, was acted on");
            PlayerInteractEntityEvent onStranger = click(stranger, EquipmentSlot.HAND);
            expect(!onStranger.isCancelled() && player.opened().size() == 1, "a click on another mannequin was acted on");
            player.sneak(true);
            PackStore.of(companion.pack()).add(org.bukkit.Material.OAK_LOG, 2);
            PlayerInteractEntityEvent sneaking = click(companion.body(), EquipmentSlot.HAND);
            expect(sneaking.isCancelled() && player.tradeScreensOpened() == 1 && player.opened().size() == 1,
                    "a sneaking right-click with logs in the pack did not open the request screen");
            // The plugin stops with the player still online: no quit event comes, and the rights must end all the same.
            boolean wasOperator = player.isOperator();
            demo.removeAll();
            expect(wasOperator && !player.isOperator(), "stopping the demo left the operator rights that joining gave");
            expect(!companion.body().isValid(), "stopping the demo left the body in the world");
            return verdict("right-click: pack screen \"" + title + "\" of " + slots + " slots opened and the click cancelled;"
                    + " other hand: left alone; another"
                    + " mannequin: left alone; sneaking with 2 oak logs in the pack: request screen opened; stopping the"
                    + " demo with the player online took its operator rights back and removed the body");
        }

        private PlayerInteractEntityEvent click(Entity clicked, EquipmentSlot hand) {
            PlayerInteractEntityEvent event = new PlayerInteractEntityEvent(player.asPlayer(), clicked, hand);
            screens.onRightClick(event);
            return event;
        }

        /**
         * The title a screen opened on this inventory shows, as plain text. The API gives an inventory no title, only the
         * screen a real player has open ({@code InventoryView#title}), and a stand-in opens no such screen; so the server's
         * own inventory object is asked, by its public {@code title()}, through reflection. A server whose inventory has
         * no such method gives "unreadable", and the check fails. Reflection here is in the check sources, which the loop
         * contract's count of Paper internals leaves out (section 10; {@code spikes/paper_internals.py}); the product's
         * code does not use it.
         *
         * @platform.paper pack-title: Bukkit#createInventory with a title makes Paper's CraftInventoryCustom, whose public
         *     title() returns the title given; called by reflection, in this check only, since Inventory has no title in
         *     the API. Tested in demo_right_click_screens.
         * @platform.neoforge pack-title: The game's own menu opening takes the title with the menu (MenuProvider), so a
         *     check reads it there: pack_opens_for_its_owner_alone: Tested
         *     headless on the mod (GitHub run 53094152712).
         */
        private static String titleOf(Inventory inventory) {
            try {
                Object title = inventory.getClass().getMethod("title").invoke(inventory);
                return title instanceof Component text ? PlainTextComponentSerializer.plainText().serialize(text)
                        : "unreadable (title() gave " + title + ")";
            } catch (ReflectiveOperationException | RuntimeException unreadable) {
                return "unreadable (" + unreadable + ")";
            }
        }
    }

    /**
     * A slime's touch as the last hit. The touch is dealt in the middle of the companion's tick, so the rest of
     * that tick must not go on with a dead body: no work on its errand.
     */
    private static final class DeadBodyDoesNoWork extends ScriptedCompanionCheck {
        private static final int WORK_FROM = 5;
        private static final int TOUCH_AT = 15;
        private final WorkWatch errand = new WorkWatch();

        /** Never finishes, and counts the ticks it was asked to work, and those of them with a dead body. */
        private static final class WorkWatch implements Errand {
            private int worked;
            private int workedWhileDead;

            @Override
            public String name() {
                return "watch";
            }

            /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
            @Override
            public ErrandEnding ending() {
                return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
            }

            /** A stand-in for an errand the owner gave, weighed as one: important, not urgent. */
            @Override
            public String orderWord() {
                return "gather";
            }

            @Override
            public boolean tick(Worker worker) {
                worked++;
                workedWhileDead += worker.body().isDead() ? 1 : 0;
                return true;
            }
        }

        @Override
        public String id() {
            return "demo_dead_body_does_no_work";
        }

        @Override
        public String claim() {
            return "When a slime's touch kills the demo companion in the middle of its tick, the errand is not worked on with "
                    + "the dead body";
        }

        @Override
        public int timeoutTicks() {
            return 120;
        }

        /** No food, so that being hurt does not start a meal, which would pause the errand for another reason. */
        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
            companion.pack().getInventory().remove(org.bukkit.Material.BREAD);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == WORK_FROM) {
                companion.start(errand);
            }
            if (tick == TOUCH_AT) {
                body().setHealth(0.5);
                Slime slime = arena.mob(Slime.class, 0, 0);
                slime.setSize(2);
                slime.teleport(body().getLocation());
            }
            if (timesSaid("killed") == 0) {
                return null;
            }
            return verdict(errand.worked >= TOUCH_AT - WORK_FROM && errand.workedWhileDead == 0,
                    Checks.fmt("the errand was worked on %d ticks, %d of them with a dead body; log: %s",
                            errand.worked, errand.workedWhileDead, log()));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            return Outcome.fail("the slime's touch did not kill it in " + timeoutTicks() + " ticks, so nothing was proven; log: " + log());
        }
    }

    /** The rule that decides whether the demo makes its players operators, by itself. */
    private static final class OperatorsOnLocalServerOnly implements Check {
        private static final List<String> THIS_MACHINE_ONLY = List.of("127.0.0.1", "127.0.1.1", "127.255.255.255", "::1");
        /** The last six look local and are not an address written out in full: host names, a short form, an octet too large. */
        private static final List<String> REACHABLE = List.of("", "0.0.0.0", "192.168.1.20", "10.0.0.5", "203.0.113.7", "::",
                "localhost", "127.0.0.1.example.org", "127.evil", "127.1", "127.0.0.256", "127.0.0.1 ");

        @Override
        public String id() {
            return "demo_operators_local_only";
        }

        @Override
        public String claim() {
            return "The demo makes its players operators only when the server-ip setting keeps the server on this machine;"
                    + " an empty setting, which listens on every network, does not";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            List<String> wrong = new ArrayList<>();
            THIS_MACHINE_ONLY.stream().filter(ip -> !DemoMode.listensOnThisMachineOnly(ip)).forEach(wrong::add);
            REACHABLE.stream().filter(DemoMode::listensOnThisMachineOnly).forEach(wrong::add);
            String detail = Checks.fmt("operators with server-ip %s; none with %s (the first is the empty setting); judged wrongly: %s",
                    THIS_MACHINE_ONLY, REACHABLE, wrong);
            return wrong.isEmpty() ? Outcome.pass(detail) : Outcome.fail(detail);
        }
    }

    /**
     * A hard stop with a player the demo made an operator. The demo is thrown away with neither a quit nor the plugin's
     * stop, and the check puts the player's id on the server's real operator list, as the game keeps a right on disk
     * through a stop (created directly). The first step of the plugin's start, over the same folder, takes the right back
     * from the player, who is not online: the server has no player with that id. The check calls that step itself, so it
     * does not prove that the start does; demo_start_check.py does, with a server started as the demo, and the played
     * case SES-11 in docs/manualTest_companionBody.md. The server's operator list is left as the check found it,
     * whatever the verdict.
     */
    private static final class RightTakenBackAfterAHardStop extends DemoWithStandInPlayer {
        private int operatorsBefore;
        private int operatorsWithIt;
        private int recordedOnJoining;

        @Override
        public String id() {
            return "demo_operator_right_taken_back_after_a_hard_stop";
        }

        @Override
        public String claim() {
            return "An operator right the demo gave does not outlive a hard stop: with the demo thrown away with neither a quit"
                    + " nor a stop, and the right on the server's operator list, the first step of the plugin's next start"
                    + " takes it back from the player, who is not online, and empties the demo's record";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
            operatorsBefore = Bukkit.getOperators().size();
            join(arena);
            expect(player.isOperator(), "joining did not make the stand-in an operator");
            recordedOnJoining = recordLines().size();
            expect(recordLines().equals(List.of(player.id().toString())),
                    "after joining the record held " + recordedOnJoining + " lines, not the stand-in's id alone");
            onTheServersList().setOp(true);
            operatorsWithIt = Bukkit.getOperators().size();
            expect(onTheServersList().isOp(), "the id could not be put on the server's operator list");
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            boolean online;
            boolean operatorAfter;
            int recordedAfter;
            try {
                DemoMode.takeBackRightsLeftFromAStop(JavaPlugin.getPlugin(SpikePlugin.class), recordFolder);
                online = Bukkit.getPlayer(player.id()) != null;
                operatorAfter = onTheServersList().isOp();
                recordedAfter = recordLines().size();
            } finally {
                leaveTheOperatorListAsFound();
            }
            int operatorsAfter = Bukkit.getOperators().size();
            expect(!online, "the server has a player online with the stand-in's id");
            expect(!operatorAfter, "after the start's first step, the player is still an operator");
            expect(recordedAfter == 0, "after the start's first step, the record holds " + recordedAfter + " lines");
            expect(operatorsAfter == operatorsBefore, "the server's operator list was not left as found");
            return verdict(Checks.fmt("joined: an operator, the record held %d line, the stand-in's id; the id put on the"
                    + " server's operator list (%d operators before, %d with it); the demo thrown away; the start's first"
                    + " step run over the same folder: the player, not online, an operator: %s, the record held %d lines;"
                    + " the server's operator list left at %d", recordedOnJoining, operatorsBefore, operatorsWithIt,
                    operatorAfter, recordedAfter, operatorsAfter));
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            leaveTheOperatorListAsFound();
            return super.onTimeout(arena);
        }

        /** The stand-in's id as the server sees it: a player who is not online, by id. */
        private OfflinePlayer onTheServersList() {
            return Bukkit.getOfflinePlayer(player.id());
        }

        /** The check put the stand-in's id on the list, so taking it off leaves the list as found. */
        private void leaveTheOperatorListAsFound() {
            if (player != null && onTheServersList().isOp()) {
                onTheServersList().setOp(false);
            }
        }

        /** The record's lines, read here and not through the demo, so that the demo is not its own witness. */
        private List<String> recordLines() {
            Path file = recordFolder.resolve(DemoMode.RIGHTS_RECORD);
            try {
                return Files.exists(file) ? Files.readAllLines(file).stream().filter(line -> !line.isBlank()).toList() : List.of();
            } catch (IOException unreadable) {
                throw new UncheckedIOException("the check could not read the demo's record", unreadable);
            }
        }
    }

    /**
     * An errand runs when the companion is free and finishes by itself. A follow order sets the next one aside,
     * as it is, and nothing takes it up again until the owner sends it back; it then carries on where it was.
     */
    private static final class ErrandRuns extends ScriptedCompanionCheck {
        private static final int WORK_TICKS = 10;
        private static final int FIRST_AT = 5;
        private static final int SECOND_AT = 30;
        private static final int ORDER_AT = 35;
        private static final int RESUME_AT = 45;
        private static final int VERDICT_AT = 60;
        private final Counting first = new Counting();
        private final Counting second = new Counting();
        private boolean busyBetween;
        private boolean busyWhileSetAside;
        private int waitingWhileSetAside;
        private int workedWhileSetAside;

        /** Finishes after a set number of working ticks, and counts what the companion asked of it. */
        private static final class Counting implements Errand {
            private int worked;
            private int paused;

            @Override
            public String name() {
                return "count";
            }

            /** A stand-in tells its owner nothing when it ends: its ending names no reason. */
            @Override
            public ErrandEnding ending() {
                return new ErrandEnding(EventDetail.ReasonCode.OTHER, "", "");
            }

            /** A stand-in for an errand the owner gave, weighed as one: important, not urgent. */
            @Override
            public String orderWord() {
                return "gather";
            }

            @Override
            public boolean tick(Worker worker) {
                worked++;
                return worked < WORK_TICKS;
            }

            @Override
            public void pause(Worker worker) {
                paused++;
            }
        }

        @Override
        public String id() {
            return "demo_errand";
        }

        @Override
        public String claim() {
            return "The demo companion works on an errand until it is finished; a follow order sets the next one aside,"
                    + " which waits until the owner says resume and then carries on to its end";
        }

        @Override
        public int timeoutTicks() {
            return VERDICT_AT + 10;
        }

        @Override
        public void start(Arena arena) {
            startCompanion(arena, OWNER_DX, 0);
        }

        @Override
        Outcome observe(Arena arena, int tick, List<String> fresh) {
            if (tick == FIRST_AT) {
                companion.start(first);
            }
            if (tick == SECOND_AT - 1) {
                busyBetween = companion.workload().hasErrand();
            }
            if (tick == SECOND_AT) {
                companion.start(second);
            }
            if (tick == ORDER_AT) {
                companion.order(Stance.Order.FOLLOW);
            }
            if (tick == RESUME_AT) {
                busyWhileSetAside = companion.workload().hasErrand();
                waitingWhileSetAside = companion.workload().waitingJobs();
                workedWhileSetAside = second.worked;
                companion.resume();
            }
            if (tick < VERDICT_AT) {
                return null;
            }
            String detail = Checks.fmt("first errand: worked %d ticks, paused %d times; second: worked %d before it was"
                            + " sent back, paused %d, %d in all; while set aside: on an errand %b, %d waiting; on an errand at"
                            + " the end: %b, %d waiting; owner told: %s; log: %s",
                    first.worked, first.paused, workedWhileSetAside, second.paused, second.worked, busyWhileSetAside,
                    waitingWhileSetAside, companion.workload().hasErrand(), companion.workload().waitingJobs(),
                    owner.told(), log());
            boolean firstRanOut = first.worked == WORK_TICKS && first.paused == 0 && !busyBetween;
            boolean secondSetAside = workedWhileSetAside == ORDER_AT - SECOND_AT && second.paused == 1
                    && timesSaid("errand shelved: count") == 1 && !busyWhileSetAside && waitingWhileSetAside == 1;
            boolean secondTakenUp = second.worked == WORK_TICKS && timesSaid("errand taken up again: count") == 1;
            return verdict(firstRanOut && secondSetAside && secondTakenUp && timesSaid("errand started: count") == 2
                    && timesSaid("errand finished: count") == 2 && timesSaid("errand ended early") == 0
                    && !companion.workload().hasErrand() && companion.workload().waitingJobs() == 0, detail);
        }
    }
}
