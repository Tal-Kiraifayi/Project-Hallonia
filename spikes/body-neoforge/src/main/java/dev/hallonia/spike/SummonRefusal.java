package dev.hallonia.spike;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.serialization.Codec;
import dev.hallonia.spike.core.SummonLines;
import java.util.List;
import net.minecraft.commands.ParseContext;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.neoforged.neoforge.event.CommandEvent;

/**
 * Refuses, before it runs, a summon of a mannequin whose data's tags hold the companion's tag: its sender is told the
 * core's line ({@link SummonLines#refused}) as one failure line. Every other command is the game's; the entry rule
 * ({@link BodyEntry}) stays underneath. Registered in both modes ({@link SpikeMod}).
 *
 * @platform.neoforge summon-refusal: A CommandEvent listener reads the parsed command: its last context (under
 *     execute ... run, the command after run) starts at the dispatcher's own summon node, its entity argument is
 *     minecraft:mannequin, and its data's Tags, read with the codec the game reads an entity's tags with, hold the
 *     companion's tag. It sends the line to the command's source with sendFailure and cancels the event with no
 *     exception set, so Commands#performCommand returns before the command is built or run and writes nothing more
 *     (26.3 source, NeoForge 26.3.0.119): a command block counts no success, and execute store writes nothing. A
 *     command a function runs never posts the event, so it gets no line. Tested headless
 *     (summon_of_a_tagged_mannequin_is_refused_before_it_runs).
 */
final class SummonRefusal {
    /** How the game reads an entity's tags from its data (Entity's TAG_LIST_CODEC). */
    private static final Codec<List<String>> TAGS = Codec.STRING.sizeLimitedListOf(1024);

    private SummonRefusal() {
    }

    static void onCommand(CommandEvent event) {
        // 26.4.1 parses a command against a copy of the dispatcher's tree typed by ParseContext (ParseBox), and the
        // event carries that parse with the command's source beside it. On 26.3 the parse was typed by the source
        // and the line went to parse.getContext().getSource(); the source is the same CommandSourceStack.
        if (refuses(event.getParseResults().getParseResults())) {
            event.getExecutionContext().sendFailure(Component.literal(SummonLines.refused(Companions.tag())));
            event.setCanceled(true);
        }
    }

    private static boolean refuses(ParseResults<ParseContext> parse) {
        CommandContextBuilder<ParseContext> last = parse.getContext().getLastChild();
        ParsedArgument<ParseContext, ?> entity = last.getArguments().get("entity");
        ParsedArgument<ParseContext, ?> data = last.getArguments().get("nbt");
        return !parse.getReader().canRead()
                && !last.getNodes().isEmpty()
                && last.getNodes().get(0).getNode() == last.getDispatcher().getRoot().getChild("summon")
                && entity != null && entity.getResult() instanceof Holder<?> type && isAMannequin(type)
                && data != null && data.getResult() instanceof CompoundTag tag
                && tag.read("Tags", TAGS).orElse(List.of()).contains(Companions.tag());
    }

    /** The one place the summoned type is judged. */
    private static boolean isAMannequin(Holder<?> type) {
        return type.value() == EntityTypes.MANNEQUIN;
    }
}
