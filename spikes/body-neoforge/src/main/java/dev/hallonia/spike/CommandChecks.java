package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.Suggestion;
import dev.hallonia.spike.PackChecks.PackPlayer;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.Facing;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.Home;
import dev.hallonia.spike.core.HorizontalDistance;
import dev.hallonia.spike.core.Position;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.Standing;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * The mod's two commands ({@link CompanionCommands}), typed by players on no list through the game's own command path,
 * who are no operators. The commands are made as the game makes them at a reload, so the mod's come in by NeoForge's
 * own event. What a player's own client shows, and that the play start registers them, is a played case.
 */
final class CommandChecks {
    private static final String USAGE = "/companion follow | hold.";
    private static final double POST = 0.5;

    private CommandChecks() {
    }

    static List<Check> all(HeldBodies held) {
        return List.of(new IsItsOwnersAlone(held), new HoldLasts(held));
    }

    /** The game's commands, made anew, with the mod's for this session. */
    private static Commands commandsFor(SessionCheck check, MinecraftServer server,
            CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session) {
        check.hears(EventPriority.NORMAL, RegisterCommandsEvent.class,
                new CompanionCommands(session::companionOf)::onRegister);
        Commands commands = new Commands(Commands.CommandSelection.DEDICATED,
                CommandBuildContext.simple(server.registryAccess(), server.getWorldData().enabledFeatures()));
        check.stopHearing(); // or the next check's commands would have this one's among them
        return commands;
    }

    private static void type(Commands commands, PackPlayer player, String command) {
        commands.performPrefixedCommand(player.createCommandSourceStack(), command);
    }

    private static void record(CheckAnswers answers, String what, List<String> seen, List<String> expected) {
        answers.record(fmt("%s: %s (%s)", what, seen, expected), seen.equals(expected));
    }

    /**
     * A player with no companion types hold, and the companion still follows its own owner 12 blocks; its owner types
     * hold, and it stays for 100 ticks while they go back; they type follow, and it comes.
     */
    private static final class IsItsOwnersAlone extends FollowChecks.Following {
        private static final int ARRIVE_WITHIN = 150;
        /** After it came: by then it has come to rest. */
        private static final int HOLD_AFTER = 20;
        private static final int ON_HOLD_FOR = 100;
        private Commands commands;
        private PackPlayer player;
        private PackPlayer stranger;
        private Vec3 post;
        private double moved;
        private int cameAfterTheStranger;
        private int holdAt = -1;
        private int followAt = -1;

        IsItsOwnersAlone(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "companion_command_is_its_owners_alone";
        }

        @Override
        public String claim() {
            return "/companion hold typed by its owner keeps the companion at its post and follow brings it, with"
                    + " nothing said; typed by a player with no companion it changes nothing and they are told the two"
                    + " words, which are also what the game completes; the console is told to join";
        }

        @Override
        public int timeoutTicks() {
            return OWNER_MOVES_AT + 2 * ARRIVE_WITHIN + HOLD_AFTER + ON_HOLD_FOR;
        }

        @Override
        void script(Arena arena, int tick) {
            if (commands == null) {
                commands = commandsFor(this, arena.level.getServer(), session);
                player = new PackPlayer(arena.level, id);
                stranger = new PackPlayer(arena.level, idOf(id() + " stranger"));
            }
            if (tick == OWNER_MOVES_AT) {
                type(commands, stranger, "/companion hold");
                moveOwner(arena, 7, 0, 0);
            } else if (arrivedAt >= 0 && holdAt < 0 && tick >= arrivedAt + HOLD_AFTER) {
                cameAfterTheStranger = arrivedAt - OWNER_MOVES_AT;
                holdAt = tick;
                type(commands, player, "/companion hold");
                post = body().position();
                moveOwner(arena, OWNER_START_DX, 0, 0);
            } else if (holdAt >= 0 && tick == holdAt + ON_HOLD_FOR) {
                followAt = tick;
                arrivedAt = -1;
                type(commands, player, "/companion follow");
            }
        }

        @Override
        Outcome observe(Arena arena, int tick) {
            if (holdAt < 0) {
                noteArrival(tick, OWNER_MOVES_AT);
                return null;
            }
            if (followAt < 0) {
                moved = Math.max(moved, across(post, body().position()));
                return null;
            }
            noteArrival(tick, followAt);
            if (arrivedAt < 0) {
                return null;
            }
            answers.record(fmt("after a stranger's hold it came in %d ticks (at most %d); after its owner's it moved"
                    + " %.2f blocks (under %.1f); on follow it came in %d ticks (at most %d)", cameAfterTheStranger,
                    ARRIVE_WITHIN, moved, POST, arrivedAt - followAt, ARRIVE_WITHIN),
                    cameAfterTheStranger <= ARRIVE_WITHIN && moved < POST && arrivedAt - followAt <= ARRIVE_WITHIN);
            record(answers, "its owner told by the commands", player.told(), List.of());
            record(answers, "its owner told by the companion", toldSinceTheWelcome(), List.of());
            record(answers, "the stranger told", stranger.told(), List.of(USAGE));
            type(commands, player, "/companion");
            record(answers, "its owner told with no word", player.told(), List.of(USAGE));
            record(answers, "the console told", toldTheConsole(arena.level.getServer()),
                    List.of("Join the server and run this as a player."));
            record(answers, "completed", completed(), List.of("follow", "hold"));
            return finish(arena.level);
        }

        private List<String> toldTheConsole(MinecraftServer server) {
            List<Component> told = new ArrayList<>();
            commands.performPrefixedCommand(server.createCommandSourceStack()
                    .withSource(SummonRefusalCheck.keeping(told)), "companion hold");
            return told.stream().map(Component::getString).toList();
        }

        private List<String> completed() {
            CommandDispatcher<CommandSourceStack> dispatcher = commands.getDispatcher();
            return dispatcher.getCompletionSuggestions(
                    dispatcher.parse("companion ", player.createCommandSourceStack())).join().getList().stream()
                    .map(Suggestion::getText).toList();
        }
    }

    /**
     * Killed, and told to hold while it is dead: back at a bed 12 blocks from its owner, it stays there for 60 ticks.
     * Its owner leaves and joins where no chunk is loaded, so the companion has no ground to come to, and types hold
     * again, which is refused. Then they stand in the arena, it comes, and they go to the arena's far end: it follows.
     */
    private static final class HoldLasts extends SessionCheck {
        private static final int OWNER_DX = -7;
        private static final int BED_DX = 5;
        private static final int FAR_END_DX = 10;
        private static final int KILLED_AT = 5;
        private static final int TYPED_AT = 10;
        /** From the kill: the return's 5 seconds, and its try a second. */
        private static final int BACK_WITHIN = 150;
        private static final int ON_HOLD_FOR = 60;
        private static final int COMES_WITHIN = 60;
        private static final int SETTLES = 10;
        private static final int ARRIVE_WITHIN = 150;
        private static final String WAITING = "Ranger is waiting: there is no ground under you they can stand on.";
        private final UUID id = idOf(id());
        private CompanionSession<ModOwner, SessionCompanion<MannequinBody>> session;
        private CheckOwner owner;
        private PackPlayer player;
        private Commands commands;
        private boolean deadWhenTyped;
        private Vec3 post;
        private double moved;
        private int backAt = -1;
        private int cameAt = -1;
        private double ownerGoesTo;

        HoldLasts(HeldBodies held) {
            super(held);
        }

        @Override
        public String id() {
            return "companion_hold_lasts_over_its_death_not_over_a_leave";
        }

        @Override
        public String claim() {
            return "/companion hold typed while the companion is dead is kept when it comes back; over its owner's"
                    + " leaving it is not, as on Paper; typed while it has no ground to come to, it is refused with"
                    + " Paper's line and changes nothing";
        }

        @Override
        public int timeoutTicks() {
            return KILLED_AT + BACK_WITHIN + ON_HOLD_FOR + COMES_WITHIN + SETTLES + ARRIVE_WITHIN;
        }

        @Override
        Outcome step(Arena arena, int tick) {
            if (tick == 1) {
                return joins(arena);
            }
            if (tick == KILLED_AT) {
                made.getLast().mannequin().kill(arena.level);
            } else if (tick == TYPED_AT) {
                deadWhenTyped = made.getLast().isDead();
                type(commands, player, "/companion hold");
            }
            session.tick();
            return switch (made.size()) {
                case 1 -> null;
                case 2 -> isBackFromItsDeath(arena, tick);
                default -> isWithItsOwnerAgain(arena, tick);
            };
        }

        private Outcome joins(Arena arena) {
            session = session(arena.level.getServer());
            commands = commandsFor(this, arena.level.getServer(), session);
            player = new PackPlayer(arena.level, id);
            owner = ownerAt(arena, OWNER_DX, 0);
            Position bed = new Position(OVERWORLD, arena.x(BED_DX), FEET, arena.z(0));
            owner.respawnsAt(() -> Optional.of(new Home(Optional.of(new Standing(bed, new Facing(0.0F, 0.0F))),
                    "your bed")));
            session.joined(id, owner);
            if (made.size() != 1) {
                answers.cannotStage(fmt("%d bodies made by the join, lines %s", made.size(), lines));
                return finish(arena.level);
            }
            return null;
        }

        private Outcome isBackFromItsDeath(Arena arena, int tick) {
            if (backAt < 0) {
                backAt = tick;
                post = made.getLast().mannequin().position();
            }
            if (tick > backAt + ON_HOLD_FOR) {
                return null; // its owner has left and joined: it waits for ground under them
            }
            Vec3 at = made.getLast().mannequin().position();
            moved = Math.max(moved, HorizontalDistance.between(post.x(), post.z(), at.x(), at.z()));
            if (tick < backAt + ON_HOLD_FOR) {
                return null;
            }
            answers.record(fmt("dead when told to hold: %s (yes); back, its owner 12 blocks off, it moved %.2f blocks"
                    + " in %d ticks (under %.1f)", yesNo(deadWhenTyped), moved, ON_HOLD_FOR, POST),
                    deadWhenTyped && moved < POST);
            record(answers, "its owner told by the command", player.told(), List.of());
            session.left(id);
            owner.moveTo(new Position(OVERWORLD, -200_000.0 + 0.5, FEET, 50_000.0 + 0.5)); // no chunk is loaded there
            session.joined(id, owner);
            type(commands, player, "/companion hold");
            record(answers, "told with no ground for it to come to", player.told(), List.of(WAITING));
            owner.moveTo(new Position(OVERWORLD, arena.x(OWNER_DX), FEET, arena.z(0)));
            return null;
        }

        private Outcome isWithItsOwnerAgain(Arena arena, int tick) {
            Vec3 at = made.getLast().mannequin().position();
            if (cameAt < 0) {
                cameAt = tick; // beside them, or where it stood before they left
                ownerGoesTo = arena.x(at.x() < arena.x(0) ? FAR_END_DX : -FAR_END_DX);
            }
            if (tick == cameAt + SETTLES) {
                owner.moveTo(new Position(OVERWORLD, ownerGoesTo, FEET, arena.z(0)));
            }
            if (tick <= cameAt + SETTLES
                    || HorizontalDistance.between(at.x(), at.z(), ownerGoesTo, arena.z(0)) > FollowChecks.STOP) {
                return null;
            }
            int came = tick - cameAt - SETTLES;
            answers.record(fmt("after the leave it followed its owner to the far end in %d ticks (at most %d)", came,
                    ARRIVE_WITHIN), came <= ARRIVE_WITHIN);
            return finish(arena.level);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            answers.record(fmt("timed out; bodies made %d (3), back at tick %d, with its owner again at tick %d; the"
                    + " player told %s; lines: %s", made.size(), backAt, cameAt,
                    player == null ? List.of() : player.told(), lines), false);
            return finish(arena.level);
        }
    }
}
