package dev.hallonia.spike.paper.items;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/**
 * The words after {@code craft} or {@code smelt}. Only the case that needs no look into the game's list of items is
 * here: no words. A wrong item, a wrong count and a good line each ask {@code Items.material}, which needs a
 * server, so they are server checks.
 */
class ItemWordsTest {
    /** A player who keeps the plain text of every message sent to them. */
    private static Player listening(List<String> heard) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("sendMessage") && args != null && args[0] instanceof Component line) {
                        heard.add(((TextComponent) line).content());
                    }
                    return null;
                });
    }

    @Test
    void noWordsGivesTheCommandsOwnUsageLineAndNothingElse() {
        assertEquals(List.of("/companion craft <item> [count]. Items go by their game id, for example oak_planks."),
                heardWithNoWords(1, "craft <item> [count]"));
        assertEquals(List.of("/companion smelt <item> [count]. Items go by their game id, for example oak_planks."),
                heardWithNoWords(Integer.MAX_VALUE, "smelt <item> [count]"));
    }

    private static List<String> heardWithNoWords(int countIfNotGiven, String usage) {
        List<String> heard = new ArrayList<>();
        assertNull(ItemWords.read(listening(heard), List.of(), countIfNotGiven, usage));
        return heard;
    }
}
