package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.body.SummonRefusal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.CommandBlock;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.RemoteServerCommandEvent;
import org.bukkit.event.server.ServerCommandEvent;

/**
 * A summon of a mannequin with the companion's tag is refused before it runs ({@link SummonRefusal}), with the one line;
 * the same summon without the tag is the game's. The line is written here, not read from the core.
 */
final class SummonRefusalChecks {
    private static final String LINE =
            "No companion was summoned: the tag hallonia_companion is kept for companions Hallonia makes.";
    private static final String TAGS = " {Tags:[\"hallonia_companion\"]}";

    private SummonRefusalChecks() {
    }

    static List<Check> all() {
        return List.of(new ByACommandBlock(), new AtEachEvent());
    }

    /**
     * Two real command blocks, each powered on the first tick: one summons a tagged mannequin, one an untagged one. The
     * block's own count and last output are the game's record of what ran.
     */
    private static final class ByACommandBlock implements Check {
        private static final int JUDGE_AT = 10;
        private Location taggedAt;
        private Location plainAt;

        @Override
        public String id() {
            return "summon_by_a_command_block_is_refused_before_it_runs";
        }

        @Override
        public String claim() {
            return "A powered command block's summon of a mannequin with the companion's tag counts no success, keeps the"
                    + " one line as its last output, and leaves none there; another block's summon without the tag"
                    + " counts one, keeps the game's line, and leaves one";
        }

        @Override
        public int timeoutTicks() {
            return JUDGE_AT + 5;
        }

        @Override
        public void start(Arena arena) {
            taggedAt = arena.at(-6, 0, Arena.FACING_PLUS_X);
            plainAt = arena.at(6, 0, Arena.FACING_PLUS_X);
            power(arena, -6, taggedAt, TAGS);
            power(arena, 6, plainAt, "");
        }

        private static void power(Arena arena, int dx, Location at, String data) {
            arena.block(dx, 1, 4, Material.COMMAND_BLOCK);
            CommandBlock block = block(arena, dx);
            block.setCommand(Checks.fmt("summon minecraft:mannequin %.1f %.1f %.1f%s", at.getX(), at.getY(), at.getZ(),
                    data));
            block.update();
            arena.block(dx, 1, 5, Material.REDSTONE_BLOCK);
        }

        private static CommandBlock block(Arena arena, int dx) {
            return (CommandBlock) arena.at(dx, 4, Arena.FACING_PLUS_X).getBlock().getState();
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            if (tick < JUDGE_AT) {
                return null;
            }
            CommandBlock refused = block(arena, -6);
            CommandBlock ran = block(arena, 6);
            long tagged = BodyEntryChecks.counted(arena, taggedAt, Mannequin.class, true);
            long plain = BodyEntryChecks.counted(arena, plainAt, Mannequin.class, false);
            String said = plain(refused.lastOutput());
            String saidOfPlain = plain(ran.lastOutput());
            String detail = Checks.fmt("tagged: successes %d (0), last output \"%s\", there %d (0); untagged: successes %d"
                    + " (1), last output \"%s\", there %d (1)", refused.getSuccessCount(), said, tagged,
                    ran.getSuccessCount(), saidOfPlain, plain);
            boolean passed = refused.getSuccessCount() == 0 && said.endsWith(LINE) && tagged == 0
                    && ran.getSuccessCount() == 1 && saidOfPlain.contains("Summoned new Mannequin") && plain == 1;
            return passed ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private static String plain(Component line) {
            return PlainTextComponentSerializer.plainText().serialize(line);
        }
    }

    /**
     * The three events a command comes by, called here as the server calls them, with a stand-in as the sender: a
     * tagged summon is cancelled with the one line; one without the tag is not, nor is a tagged one from a player
     * without the right to summon, and neither gets a line. Nothing is summoned: calling the event runs no command.
     */
    private static final class AtEachEvent implements Check {
        @Override
        public String id() {
            return "summon_is_refused_at_each_command_event";
        }

        @Override
        public String claim() {
            return "At the console's event, rcon's and a player's, a summon of a mannequin with the companion's tag is"
                    + " cancelled and its sender told the one line, once; one without the tag, and a tagged one from a"
                    + " player with no right to summon, is left to the game with no line";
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
            List<String> read = new ArrayList<>();
            boolean passed = true;
            for (String way : List.of("console", "rcon", "player", "player without the right")) {
                boolean refusable = !way.equals("player without the right");
                passed &= asExpected(arena, way, TAGS, refusable, read);
                passed &= asExpected(arena, way, "", false, read);
            }
            String detail = String.join("; ", read);
            return passed ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        private static boolean asExpected(Arena arena, String way, String data, boolean refused, List<String> read) {
            StandInPlayer sender = new StandInPlayer(arena.at(0, 0, Arena.FACING_PLUS_X));
            sender.asPlayer().setOp(!way.equals("player without the right"));
            Event event = event(way, sender.asPlayer(), "summon minecraft:mannequin ~ ~ ~" + data);
            event.callEvent();
            boolean cancelled = ((Cancellable) event).isCancelled();
            read.add(Checks.fmt("%s, %s: cancelled %s (%s), told %s", way, data.isEmpty() ? "no tag" : "tagged",
                    cancelled, refused, sender.heard()));
            return cancelled == refused && sender.heard().equals(refused ? List.of(LINE) : List.of());
        }

        private static Event event(String way, Player sender, String command) {
            return switch (way) {
                case "console" -> new ServerCommandEvent(sender, command);
                case "rcon" -> new RemoteServerCommandEvent(sender, command);
                default -> new PlayerCommandPreprocessEvent(sender, "/" + command, Set.of());
            };
        }
    }
}
