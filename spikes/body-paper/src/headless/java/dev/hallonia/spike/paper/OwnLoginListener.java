package dev.hallonia.spike.paper;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryEvent;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Registers a listener so that it hears the events of one login only. A check that runs beside others on the same
 * server must not have its demo answer the clicks, joins and quits of the logins of those: the first demo to hear a
 * click wears the piece, cancels the click and records its own roster, and the demo the click was meant for is then
 * skipped. An event that belongs to no player (a reload, an entity) is passed on as it is.
 */
final class OwnLoginListener {
    private OwnLoginListener() {
    }

    /** The same registration as the plugin's own, a handler at a time, each one asking whose event it is first. */
    static void register(Listener listener, UUID login) {
        SpikePlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
        for (Method method : listener.getClass().getMethods()) {
            EventHandler handler = method.getAnnotation(EventHandler.class);
            if (handler == null || method.getParameterCount() != 1
                    || !Event.class.isAssignableFrom(method.getParameterTypes()[0])) {
                continue;
            }
            Class<? extends Event> type = method.getParameterTypes()[0].asSubclass(Event.class);
            method.setAccessible(true);
            Bukkit.getPluginManager().registerEvent(type, listener, handler.priority(), (heard, event) -> {
                if (!type.isInstance(event) || isOfAnother(event, login)) {
                    return;
                }
                try {
                    method.invoke(heard, event);
                } catch (InvocationTargetException failed) {
                    throw new EventException(failed.getCause());
                } catch (IllegalAccessException refused) {
                    throw new EventException(refused);
                }
            }, plugin, handler.ignoreCancelled());
        }
    }

    /** True if the event is a player's and that player is not this login. */
    static boolean isOfAnother(Event event, UUID login) {
        UUID who = whose(event);
        return who != null && !who.equals(login);
    }

    private static UUID whose(Event event) {
        HumanEntity human = null;
        if (event instanceof PlayerEvent player) {
            human = player.getPlayer();
        } else if (event instanceof InventoryClickEvent click) {
            human = click.getWhoClicked();
        } else if (event instanceof InventoryDragEvent drag) {
            human = drag.getWhoClicked();
        } else if (event instanceof InventoryCloseEvent close) {
            human = close.getPlayer();
        } else if (event instanceof InventoryEvent inventory) {
            human = inventory.getView().getPlayer();
        }
        return human == null ? null : human.getUniqueId();
    }
}
