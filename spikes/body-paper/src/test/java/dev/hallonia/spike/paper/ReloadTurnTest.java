package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The look of the reload checks at their packs: once for the roster, and the same outcome for every start. */
class ReloadTurnTest {
    @Test
    void startsOneTickApartAllGetTheOutcomeOfTheFirstLookNotATakenPack(@TempDir Path packs) throws IOException {
        ReloadTurn.Looked roster = new ReloadTurn.Looked();
        String first = roster.outcome(() -> ReloadTurn.refusal(ReloadTurn.WORLD, packs));
        // The first check made its pack in its first tick; the second check starts after that.
        Files.createDirectory(packs.resolve(ReloadTurn.NAMESPACES.get(0)));
        String second = roster.outcome(() -> ReloadTurn.refusal(ReloadTurn.WORLD, packs));
        assertNull(first);
        assertNull(second);
        assertNotNull(ReloadTurn.refusal(ReloadTurn.WORLD, packs), "a look made now would refuse");
    }

    @Test
    void aFolderThereBeforeTheFirstStartRefusesEveryStartWithTheSameWords(@TempDir Path packs) throws IOException {
        Files.createDirectory(packs.resolve(ReloadTurn.NAMESPACES.get(2)));
        ReloadTurn.Looked roster = new ReloadTurn.Looked();
        String first = roster.outcome(() -> ReloadTurn.refusal(ReloadTurn.WORLD, packs));
        Files.delete(packs.resolve(ReloadTurn.NAMESPACES.get(2)));
        String second = roster.outcome(() -> ReloadTurn.refusal(ReloadTurn.WORLD, packs));
        assertTrue(first.contains(ReloadTurn.NAMESPACES.get(2)), first);
        assertEquals(first, second);
    }

    @Test
    void anotherWorldRefuses(@TempDir Path packs) {
        assertTrue(ReloadTurn.refusal("world", packs).startsWith("inconclusive: started in the world world"));
    }

    /**
     * Through {@link ReloadTurn#preflight()} itself, which reads the server's world and world folder: a stand-in server
     * gives them. The roster's look is static and made once, so it is reset for this test and put back after it. A
     * preflight that asked {@code refusal()} directly at each start would refuse the second start here, as the first
     * check's pack is by then in its folder; one that never looked would leave the roster's {@code looked} false.
     */
    @Test
    void preflightLooksOnceAndASecondStartAfterTheFirstChecksPackIsNotRefused(@TempDir Path container)
            throws Exception {
        // Bukkit.setServer asks more of a server than the stand-in answers (it threw NoSuchElementException):
        // the field is what Bukkit's statics read. The server and the roster's look are put back as they were.
        Field server = Bukkit.class.getDeclaredField("server");
        server.setAccessible(true);
        Object serverBefore = server.get(null);
        Object roster = field(ReloadTurn.class, "ROSTER").get(null);
        Field looked = field(ReloadTurn.Looked.class, "looked");
        Field refusal = field(ReloadTurn.Looked.class, "refusal");
        Object lookedBefore = looked.get(roster);
        Object refusalBefore = refusal.get(roster);
        try {
            server.set(null, standInServer(container));
            looked.set(roster, false);
            refusal.set(roster, null);
            askPreflightTwice(container);
            assertTrue((boolean) looked.get(roster), "the first start made the roster's look");
        } finally {
            server.set(null, serverBefore);
            looked.set(roster, lookedBefore);
            refusal.set(roster, refusalBefore);
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void askPreflightTwice(Path container) throws IOException {
        assertDoesNotThrow(ReloadTurn::preflight, "the first start finds no pack and the reload world");
        // The first check made its pack in its first tick; the second check starts after that.
        Path packs = container.resolve(ReloadTurn.WORLD).resolve("datapacks");
        Files.createDirectories(packs.resolve(ReloadTurn.NAMESPACES.get(0)));
        assertNotNull(ReloadTurn.refusal(ReloadTurn.WORLD, packs), "a look made now would refuse");
        assertDoesNotThrow(ReloadTurn::preflight, "the second start gets the outcome of the first look");
    }

    /** A server that knows only its first world's name and its world folder, as {@code preflight()} asks. */
    private static Server standInServer(Path container) {
        World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class},
                answers(Map.of("getName", ReloadTurn.WORLD)));
        return (Server) Proxy.newProxyInstance(Server.class.getClassLoader(), new Class<?>[] {Server.class},
                answers(Map.of("getWorlds", List.of(world), "getWorldContainer", container.toFile(),
                        "getLogger", Logger.getLogger("ReloadTurnTest"), "getName", "stand-in", "getVersion", "0",
                        "getBukkitVersion", "0")));
    }

    private static InvocationHandler answers(Map<String, Object> byMethod) {
        return (proxy, method, args) -> {
            if (!byMethod.containsKey(method.getName())) {
                throw new UnsupportedOperationException(method.getName());
            }
            return byMethod.get(method.getName());
        };
    }
}
