package dev.hallonia.spike.paper.body;

import dev.hallonia.spike.core.SummonLines;
import dev.hallonia.spike.core.SummonText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.RemoteServerCommandEvent;
import org.bukkit.event.server.ServerCommandEvent;

/**
 * Refuses, before it runs, a summon of a mannequin whose data's tags hold the companion's tag: its sender is told the
 * core's line ({@link SummonLines#refused}) once, in red. Every other command is the game's; the entry rule
 * ({@link BodyEntry}) stays underneath. Registered in every mode ({@link CompanionPlugin}).
 *
 * @platform.paper summon-refusal: Paper's API has no event with the parsed command, so the core's SummonText reads
 *     the text. Three listeners at EventPriority.HIGHEST, so they read the text as every other plugin left it: ServerCommandEvent for
 *     the console and command blocks; RemoteServerCommandEvent for rcon, which extends it but has a handler list of
 *     its own, so a listener for the first does not get it; PlayerCommandPreprocessEvent for a player and a clicked
 *     sign. Cancelled, the command never runs and the game says nothing, so the line is the plugin's to send: a command
 *     block counts no success and keeps the line as its last output. A player without the right to summon is left to
 *     the game's own answer. No event is called for a function's commands, another plugin's Bukkit#dispatchCommand or
 *     an alias from commands.yml: no line there (LIM-12). Tested headless with a real command block and with the three
 *     events called by the check (summon_by_a_command_block_is_refused_before_it_runs,
 *     summon_is_refused_at_each_command_event); the reader is unit tested. A typed console line, rcon, a sign and a
 *     real player: Read (26.3).
 */
public final class SummonRefusal implements Listener {
    /** The game's own right to use the command, as Paper names it. */
    private static final String MAY_SUMMON = "minecraft.command.summon";

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onServerCommand(ServerCommandEvent event) {
        judge(event, event.getSender(), event.getCommand());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onRemoteCommand(RemoteServerCommandEvent event) {
        judge(event, event.getSender(), event.getCommand());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (event.getPlayer().hasPermission(MAY_SUMMON)) {
            judge(event, event.getPlayer(), event.getMessage());
        }
    }

    private static void judge(Cancellable event, CommandSender sender, String typed) {
        if (Companions.tags().stream().anyMatch(tag -> SummonText.summonsAMannequinTagged(tag, typed))) {
            event.setCancelled(true);
            sender.sendMessage(Component.text(SummonLines.refused(Companions.tag()), NamedTextColor.RED));
        }
    }
}
