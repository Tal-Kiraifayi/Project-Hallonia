package dev.hallonia.spike;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.Stance;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /companion follow} and {@code /companion hold}, the mod's only commands (owner, 2026-12-31): a player's own
 * companion takes the order, and no one else's. As on Paper nothing is said of an order taken, and a companion with no
 * body to carry it out answers with why ({@link SessionCompanion#whyNoOrderIsTaken}).
 *
 * @platform.paper follow-and-hold: Words of the /companion command of plugin.yml, which names no permission, so every
 *     player may type them; its executor reads them in any case and answers a word it does not know with its help.
 * @platform.neoforge follow-and-hold: RegisterCommandsEvent on NeoForge.EVENT_BUS, which the game's Commands posts each
 *     time it is made, so after every /reload too (NeoForge 26.3.0.119: RegisterCommandsEvent, EventHooks
 *     #onCommandRegister). Brigadier literals with no requirement, so every player may type them, as on Paper. The
 *     game completes them, and answers another word, capitals or words after them with an error of its own. Under
 *     execute as it is the player named there who gives the order. Tested headless (GitHub run 53103259403):
 *     companion_command_is_its_owners_alone and companion_hold_lasts_over_its_death_not_over_a_leave, the words, the
 *     completion and who is told what. Not run: Hypothesis (another word, a capital, a word too many, /reload, execute
 *     as).
 */
final class CompanionCommands {
    /** Paper's line for whoever is no player. */
    private static final String NOT_A_PLAYER = "Join the server and run this as a player.";
    /** In the form Paper's help begins with, and with these two words alone. */
    private static final String USAGE = "/companion follow | hold.";
    private static final int NOT_TAKEN = 0;

    private final Function<UUID, Optional<SessionCompanion<MannequinBody>>> companionOf;

    /** @param companionOf the companion of the player with this id, if they have one */
    CompanionCommands(Function<UUID, Optional<SessionCompanion<MannequinBody>>> companionOf) {
        this.companionOf = companionOf;
    }

    void onRegister(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> companion = Commands.literal("companion")
                .executes(typed -> tellHowToUseIt(typed.getSource()));
        for (Stance.Order order : Stance.Order.values()) {
            companion.then(Commands.literal(order.word()).executes(typed -> give(order, typed.getSource())));
        }
        event.getDispatcher().register(companion);
    }

    private int give(Stance.Order order, CommandSourceStack sender) {
        Optional<SessionCompanion<MannequinBody>> theirs =
                Optional.ofNullable(sender.getPlayer()).map(ServerPlayer::getUUID).flatMap(companionOf);
        if (theirs.isEmpty()) {
            return tellHowToUseIt(sender);
        }
        SessionCompanion<MannequinBody> companion = theirs.get();
        Optional<String> whyNot = companion.whyNoOrderIsTaken();
        if (whyNot.isPresent()) {
            return tell(sender, whyNot.get());
        }
        companion.order(order);
        return Command.SINGLE_SUCCESS;
    }

    private static int tellHowToUseIt(CommandSourceStack sender) {
        return tell(sender, sender.isPlayer() ? USAGE : NOT_A_PLAYER);
    }

    private static int tell(CommandSourceStack sender, String line) {
        sender.sendSystemMessage(Component.literal(line));
        return NOT_TAKEN;
    }
}
