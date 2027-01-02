package dev.hallonia.spike.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hallonia.spike.core.StartMode;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

/**
 * What {@code /companion} offers and refuses in the demo and in the normal start (docs/design/normal-start.md), asked
 * by a player who has no companion, so that whatever is not refused is answered with the help.
 */
class CompanionCommandModesTest {
    private static final String REST_OF_THE_HELP = " Right-click the companion for their pack, sneak and right-click to"
            + " ask them to make something. They follow on foot; come fetches them when they cannot keep up."
            + " A new order is weighed against the job in hand: follow and hold set the job aside, backlog lists what"
            + " waits, resume sends them back, drop forgets it.";
    private static final String DEMO_HELP = "/companion follow | hold | come | swing | pose <pose> | skin <own,"
            + " built-in or player name> | kit | pack | trade | mob <type> | backlog | resume | drop | ask <words>"
            + " | book | fresh."
            + REST_OF_THE_HELP
            + " The world starts peaceful; mob <type> switches it to easy. fresh makes them as new beside you:"
            + " full health and food; their pack and what they wear stay theirs, and no new kit is given. kit and fresh"
            + " are test commands for operators. Also: craft <item> [count] | gather <wood|crops> [count]"
            + " | hunger [<food 0-20> [saturation] | give <food item> [count]] | smelt <item> [count].";
    private static final String NORMAL_HELP = "/companion follow | hold | come | skin <own, built-in or player name>"
            + " | pack | trade | backlog | resume | drop | ask <words> | book." + REST_OF_THE_HELP
            + " Also: craft <item> [count] | gather <wood|crops> [count] | hunger | smelt <item> [count].";

    /** Says that a word went past the refusal: the first thing after it is the look for the companion. */
    private static final CompanionRoster ROSTER_NOBODY_MAY_ASK = (CompanionRoster) Proxy.newProxyInstance(
            CompanionRoster.class.getClassLoader(), new Class<?>[] {CompanionRoster.class},
            (self, method, arguments) -> {
                throw new UnsupportedOperationException(method.getName());
            });

    private final List<String> told = new ArrayList<>();
    /** Whom the server knows by the one UUID of these tests; null for nobody. */
    private Player online;

    @Test
    void theDemosHelpIsAsItWas() {
        assertEquals(DEMO_HELP, CompanionCommand.HELP);
        assertEquals(DEMO_HELP, CompanionCommand.help(StartMode.DEMO));
    }

    /** The demo's help without its test commands and without what is true of the demo's world only. */
    @Test
    void theNormalHelpNamesNoTestCommandAndNoPeacefulWorld() {
        assertEquals(NORMAL_HELP, CompanionCommand.help(StartMode.NORMAL));
    }

    @Test
    void inTheNormalStartAnOrdinaryPlayerIsRefusedATestWord() {
        type(StartMode.NORMAL, false, "hunger", "give", "golden_apple", "64");
        type(StartMode.NORMAL, false, "pose", "sneaking");
        assertEquals(List.of("Only an operator can set hunger or give food: it is a test command.",
                "Only an operator can use /companion pose: it is a test command."), told);
    }

    /** A slip of the keyboard is refused as well, and told what there is: "a test command" would not be true of it. */
    @Test
    void inTheNormalStartAnUnknownWordOfAPlayerIsNotCarriedOutAndGetsTheHelp() {
        assertTrue(new CompanionCommand(ROSTER_NOBODY_MAY_ASK, null, LoopCompanions.NONE, StartMode.NORMAL, "Wren", true)
                .onCommand(player(false), null, "companion", new String[] {"madeup"}));
        assertEquals(List.of(NORMAL_HELP), told);
    }

    @Test
    void inTheNormalStartAnOperatorIsNotRefused() {
        type(StartMode.NORMAL, true, "hunger", "give", "bread");
        assertEquals(List.of(NORMAL_HELP), told);
    }

    @Test
    void inTheDemoNobodyIsRefusedThem() {
        type(StartMode.DEMO, false, "hunger", "give", "bread");
        type(StartMode.DEMO, false, "swing");
        assertEquals(List.of(DEMO_HELP, DEMO_HELP), told);
    }

    @Test
    void inTheNormalStartOrdinaryWordsAreEveryones() {
        type(StartMode.NORMAL, false, "hunger");
        type(StartMode.NORMAL, false, "follow");
        assertEquals(List.of(NORMAL_HELP, NORMAL_HELP), told);
    }

    @Test
    void inTheNormalStartAnOrdinaryPlayerIsOfferedNoTestWord() {
        List<String> offered = complete(StartMode.NORMAL, false, "");
        assertEquals(List.of("follow", "hold", "come", "skin", "pack", "trade", "backlog", "resume", "drop", "ask",
                "book", "craft", "gather", "hunger", "smelt"), offered);
        assertEquals(List.of("follow"), complete(StartMode.NORMAL, false, "fo"));
        assertTrue(complete(StartMode.NORMAL, false, "po").isEmpty());
        assertTrue(complete(StartMode.NORMAL, false, "hunger", "").isEmpty());
        assertTrue(complete(StartMode.NORMAL, false, "mob", "").isEmpty());
        assertFalse(complete(StartMode.NORMAL, false, "gather", "").isEmpty());
    }

    @Test
    void anOperatorAndEveryoneInTheDemoAreOfferedAll() {
        List<String> all = complete(StartMode.DEMO, false, "");
        assertTrue(all.containsAll(CompanionCommand.words()));
        assertEquals(all, complete(StartMode.NORMAL, true, ""));
        assertEquals(List.of("give"), complete(StartMode.NORMAL, true, "hunger", "g"));
        assertEquals(List.of("give"), complete(StartMode.DEMO, false, "hunger", "g"));
    }

    /** The error that kept them from coming is in the book, so the help would hide it. */
    @Test
    void anOwnerWithNoCompanionIsToldTheBook() {
        List<Object> asked = new ArrayList<>();
        LoopCompanions loop = (LoopCompanions) Proxy.newProxyInstance(LoopCompanions.class.getClassLoader(),
                new Class<?>[] {LoopCompanions.class}, (self, method, arguments) -> {
                    asked.addAll(List.of(method.getName(), arguments[0], arguments[1], arguments[2]));
                    return null;
                });
        assertTrue(command(StartMode.NORMAL, loop).onCommand(player(false), null, "companion", new String[] {"Book"}));
        assertEquals(List.of("tellBook", new UUID(0, 1), "Wren", true), asked);
        assertEquals(List.of(), told);
    }

    /** A book read before a rejoin is over after it: the old player object is heard by nobody. */
    @Test
    void theBookIsToldToWhoeverHasTheOwnersUuidWhenTheAnswerComes() {
        List<Consumer<String>> answers = new ArrayList<>();
        LoopCompanions loop = (LoopCompanions) Proxy.newProxyInstance(LoopCompanions.class.getClassLoader(),
                new Class<?>[] {LoopCompanions.class}, (self, method, arguments) -> {
                    @SuppressWarnings("unchecked")
                    Consumer<String> owner = (Consumer<String>) arguments[4];
                    answers.add(owner);
                    return null;
                });
        List<String> toldTheOld = new ArrayList<>();
        command(StartMode.NORMAL, loop).onCommand(player(false, toldTheOld), null, "companion", new String[] {"book"});
        answers.getFirst().accept("with nobody online");
        online = player(false);
        answers.getFirst().accept("after the rejoin");
        assertEquals(List.of("with nobody online"), toldTheOld);
        assertEquals(List.of("after the rejoin"), told);
    }

    /** The order a player sees in the demo: the subcommands as listed, then the behaviour commands sorted. */
    @Test
    void theWordsAreOfferedSubcommandsFirstThenTheBehaviourWordsSorted() {
        List<String> inOrder = List.of("follow", "hold", "come", "swing", "pose", "skin", "kit", "pack", "trade", "mob",
                "backlog", "resume", "drop", "fresh", "ask", "book", "craft", "gather", "hunger", "smelt");
        assertEquals(inOrder, complete(StartMode.DEMO, false, ""));
        assertEquals(inOrder, CompanionCommand.words());
    }

    private void type(StartMode mode, boolean operator, String... words) {
        assertTrue(command(mode).onCommand(player(operator), null, "companion", words));
    }

    private List<String> complete(StartMode mode, boolean operator, String... words) {
        return command(mode).onTabComplete(player(operator), null, "companion", words);
    }

    private static CompanionCommand command(StartMode mode) {
        return command(mode, LoopCompanions.NONE);
    }

    private static CompanionCommand command(StartMode mode, LoopCompanions loop) {
        CompanionRoster nobodyHasOne = (CompanionRoster) Proxy.newProxyInstance(CompanionRoster.class.getClassLoader(),
                new Class<?>[] {CompanionRoster.class}, (self, method, arguments) -> {
                    if (method.getName().equals("of")) {
                        return null;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        return new CompanionCommand(nobodyHasOne, null, loop, mode, "Wren", true);
    }

    private Player player(boolean operator) {
        return player(operator, told);
    }

    private Player player(boolean operator, List<String> told) {
        Server server = (Server) Proxy.newProxyInstance(Server.class.getClassLoader(), new Class<?>[] {Server.class},
                (self, method, arguments) -> {
                    if (method.getName().equals("getPlayer")) {
                        return online;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        UUID id = new UUID(0, 1);
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (self, method, arguments) -> switch (method.getName()) {
                    case "isOp" -> operator;
                    case "getUniqueId" -> id;
                    case "getServer" -> server;
                    case "sendMessage" -> {
                        told.add(((TextComponent) (Component) arguments[0]).content());
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
}
