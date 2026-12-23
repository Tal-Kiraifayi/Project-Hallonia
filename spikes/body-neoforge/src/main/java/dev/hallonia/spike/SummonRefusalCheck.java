package dev.hallonia.spike;

import static dev.hallonia.spike.CheckAnswers.fmt;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A summon of a mannequin with the companion's tag is refused before it runs ({@link SummonRefusal}); others are the
 * game's. Six summons typed on tick 1 through Commands#performPrefixedCommand by a source of the check's own, which
 * keeps each line and counts each success as a command block does, each at its own spot, counted before and a tick
 * after; what they made is then taken out, on a timeout and a throw too. The line is written here, not read from the
 * core. (2) shows the line reaches its sender under execute as; that it goes to the top source is by reading, as a
 * redirect's child context carries the source the command was parsed with (Brigadier 1.3.11).
 */
final class SummonRefusalCheck implements Check {
    private static final String LINE =
            "No companion was summoned: the tag hallonia_spike_companion is kept for companions Hallonia makes.";
    private static final String TAG = "hallonia_spike_companion";
    private static final Predicate<Entity> TAGGED = e -> e instanceof Mannequin && e.entityTags().contains(TAG);
    private static final Predicate<Entity> MANNEQUIN = e -> e instanceof Mannequin;
    private static final String SUMMONED = "Summoned new Mannequin";
    private static final String STAND = "Summoned new Armor Stand";
    private final CheckAnswers answers = new CheckAnswers();
    private final List<Case> cases = new ArrayList<>();
    private final List<Reply> replies = new ArrayList<>();

    /** One summon: where, what it types ("%s" for its spot), what counts there; the line, refusal, count expected. */
    private record Case(String name, int dx, String command, Predicate<Entity> counted, String line, boolean refused,
            int after) {
    }

    /** What a summon got: the lines sent to the check's source, the successes reported, the count before it. */
    private record Reply(List<Component> lines, int successes, int before) {
    }

    @Override
    public String id() {
        return "summon_of_a_tagged_mannequin_is_refused_before_it_runs";
    }

    @Override
    public String claim() {
        return "A summon of a mannequin with the companion's tag, typed or under execute as, is refused before it runs,"
                + " with the one line, nothing summoned; one without it or with another tag, an armor stand, and an"
                + " armor stand with the tag, not: that one is kept out with the game's own answer (that the line goes"
                + " to the top source: by reading)";
    }

    @Override
    public int timeoutTicks() {
        return 20;
    }

    @Override
    public void start(Arena arena) {
    }

    @Override
    public Outcome tick(Arena arena, int tick) {
        try {
            if (tick == 1) {
                String as = "execute as " + arena.mannequin(0, 4, 0.0F).getStringUUID() + " run ";
                String tags = " {Tags:[\"" + TAG + "\"]}";
                Predicate<Entity> stand = e -> e instanceof ArmorStand;
                cases.add(new Case("(1) typed", -12, "summon minecraft:mannequin %s" + tags, TAGGED, LINE, true, 0));
                cases.add(new Case("(2) execute as", -7, as + "summon minecraft:mannequin %s" + tags, TAGGED, LINE,
                        true, 0));
                cases.add(new Case("(3) no tag", -2, "summon minecraft:mannequin %s", MANNEQUIN, SUMMONED, false, 1));
                cases.add(new Case("(4) another tag", 3, "summon minecraft:mannequin %s {Tags:[\"another_tag\"]}",
                        MANNEQUIN, SUMMONED, false, 1));
                cases.add(new Case("(5) an armor stand", 8, "summon minecraft:armor_stand %s", stand, STAND, false,
                        1));
                cases.add(new Case("(6) an armor stand with the tag", 13, "summon minecraft:armor_stand %s" + tags,
                        stand, STAND, false, 0));
                cases.forEach(c -> replies.add(type(arena, c)));
                return null;
            }
            for (int i = 0; i < cases.size(); i++) {
                judge(arena, cases.get(i), replies.get(i));
            }
            takeOut(arena);
            return answers.outcome();
        } catch (RuntimeException | Error thrown) {
            takeOut(arena);
            throw thrown;
        }
    }

    private static Reply type(Arena arena, Case c) {
        List<Component> lines = new ArrayList<>();
        int[] successes = new int[1];
        int before = atItsSpot(arena, c).size();
        CommandSourceStack source = arena.level.getServer().createCommandSourceStack().withSource(keeping(lines))
                .withLevel(arena.level).withCallback((success, result) -> successes[0] += success ? 1 : 0);
        Vec3 spot = spot(arena, c);
        arena.level.getServer().getCommands().performPrefixedCommand(source,
                c.command().formatted(fmt("%.1f %.1f %.1f", spot.x, spot.y, spot.z)));
        return new Reply(lines, successes[0], before);
    }

    private void judge(Arena arena, Case c, Reply reply) {
        List<String> texts = reply.lines().stream().map(Component::getString).toList();
        boolean red = reply.lines().size() == 1 && TextColor.fromLegacyFormat(ChatFormatting.RED)
                .equals(reply.lines().get(0).getStyle().getColor());
        int after = atItsSpot(arena, c).size();
        int successes = c.refused() ? 0 : 1;
        answers.record(fmt("%s: lines %s ([%s]); red %s (%s); successes %d (%d); at its spot before %d, a tick after %d"
                + " (0, %d)", c.name(), texts, c.line(), red ? "yes" : "no", c.refused() ? "yes" : "no",
                reply.successes(), successes, reply.before(), after, c.after()),
                texts.equals(List.of(c.line())) && red == c.refused() && reply.successes() == successes
                        && reply.before() == 0 && after == c.after());
    }

    private static Vec3 spot(Arena arena, Case c) {
        return new Vec3(arena.x(c.dx()), Arena.FLOOR_Y + 1, arena.z(0));
    }

    private static List<Entity> atItsSpot(Arena arena, Case c) {
        return arena.level.getEntities((Entity) null, AABB.ofSize(spot(arena, c), 3.0, 3.0, 3.0), c.counted());
    }

    private void takeOut(Arena arena) {
        cases.forEach(c -> atItsSpot(arena, c).forEach(Entity::discard));
    }

    /** A source that accepts every line and keeps it, and tells no operator. */
    private static CommandSource keeping(List<Component> lines) {
        return new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                lines.add(message);
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
    }

    @Override
    public Outcome onTimeout(Arena arena) {
        takeOut(arena);
        return Outcome.fail("timed out");
    }
}
