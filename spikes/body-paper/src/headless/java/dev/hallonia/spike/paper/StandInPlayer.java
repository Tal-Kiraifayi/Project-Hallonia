package dev.hallonia.spike.paper;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.PlayerInventory;

/**
 * A player with no client behind it, for the demo's join, command, click and quit handlers. Those take a
 * {@code Player}, and the public API cannot make one with nobody online, so this answers the few questions
 * the handlers ask (who, where, sneaking) and writes down what they do to it (chat lines, screens opened and closed,
 * operator rights). It is never asleep: it has no bed to lie in. It is dead once a check says so. Every other question
 * gets an empty answer: false, 0 or null, and {@link UntaughtCalls} writes the call down: the run then
 * gives the check an error, whatever its verdict was, so an empty answer is never taken for a right one.
 *
 * <p>It is a stand-in for the handlers only. It must not be handed to the server itself, which expects its
 * own player class.
 *
 * @platform.paper stand-in-player: java.lang.reflect.Proxy over the Bukkit Player interface. Tested: the
 *     demo's join, command, right-click and quit handlers run against it.
 * @platform.neoforge stand-in-player: NeoForge ships FakePlayer, a real server player with no connection,
 *     for this purpose. Not built.
 */
final class StandInPlayer implements InvocationHandler {
    private static final int STORAGE_SLOTS = 36;
    private static final int PLAIN_SLOTS = 9;
    /** A standing player's eyes above their feet, as the game has it. */
    private static final double EYE_HEIGHT = 1.62;

    /** The name every stand-in has unless a check gives it another: never a real person's. */
    static final String NAME = "stand-in";

    private final UUID id;
    private final String name;
    private final List<String> heard = new ArrayList<>();
    /** When each line of {@link #heard} came, in the same order. */
    private final List<Arrival> arrivals = new ArrayList<>();
    private final List<String> heardOffTheMainThread = new ArrayList<>();
    private final List<Inventory> opened = new ArrayList<>();
    private final Player player;
    private final PlayerInventory emptyInventory;
    /** What the stand-in carries: nothing unless a check gives it something ({@link #carry}). */
    private final ItemStack[] carried = new ItemStack[STORAGE_SLOTS];
    private Location at;
    private boolean sneaking;
    private boolean dead;
    private boolean throwsOnceItHasTakenIn;
    /** What the next message sent to it throws, once; null for nothing. */
    private String messageThrows;
    private int messagesThrown;
    private boolean refusesToClose;
    private boolean cancelsOpenings;
    /** What the game says the player has open: a plain inventory while nothing is. */
    private InventoryView view = viewOf(Bukkit.createInventory(null, PLAIN_SLOTS));
    private boolean operator;
    private GameMode mode = GameMode.SURVIVAL;
    private ItemStack inMainHand = ItemStack.empty();
    private ItemStack inOffHand = ItemStack.empty();
    private Server server = Bukkit.getServer();
    private int tradeScreensOpened;
    private int screensClosed;
    private Location respawnAt;
    private Location respawnBlock;

    StandInPlayer(Location at) {
        this(at, NAME);
    }

    /** A stand-in with a name of the check's own, for checks with two players. */
    StandInPlayer(Location at, String name) {
        this(at, name, UUID.randomUUID());
    }

    /** One with an id of the check's own: a second login of the same player, or players in a known order. */
    StandInPlayer(Location at, String name, UUID id) {
        this.id = id;
        this.at = at;
        this.name = name;
        this.player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class}, this);
        this.emptyInventory = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(),
                new Class<?>[] {PlayerInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getStorageContents", "getContents" -> carried.clone();
                    case "addItem" -> taken((ItemStack[]) args[0]);
                    case "getItemInMainHand" -> inMainHand;
                    case "getItemInOffHand" -> inOffHand;
                    case "getItem" -> args[0] instanceof Integer slot ? carried[slot]
                            : args[0] instanceof EquipmentSlot hand && isHand(hand) ? inHand(hand)
                            : emptyAnswer(proxy, method, args);
                    case "setItem" -> {
                        if (args[0] instanceof EquipmentSlot hand && isHand(hand)) {
                            holdsIn(hand, (ItemStack) args[1]);
                            yield null;
                        }
                        if (!(args[0] instanceof Integer slot)) {
                            yield emptyAnswer(proxy, method, args);
                        }
                        carried[slot] = (ItemStack) args[1];
                        yield null;
                    }
                    default -> emptyAnswer(proxy, method, args);
                });
    }

    /** From now on it plays in this game mode; in survival until then. */
    void plays(GameMode now) {
        mode = now;
    }

    /** What its main hand holds, which is none of what it carries: nothing unless a check says so. */
    void holds(ItemStack item) {
        inMainHand = item;
    }

    private static boolean isHand(EquipmentSlot slot) {
        return slot == EquipmentSlot.HAND || slot == EquipmentSlot.OFF_HAND;
    }

    private ItemStack inHand(EquipmentSlot hand) {
        return hand == EquipmentSlot.HAND ? inMainHand : inOffHand;
    }

    private void holdsIn(EquipmentSlot hand, ItemStack item) {
        if (hand == EquipmentSlot.HAND) {
            inMainHand = item;
        } else {
            inOffHand = item;
        }
    }

    /** The same for its other hand. */
    void holdsInOffHand(ItemStack item) {
        inOffHand = item;
    }

    /** From now on it sees this server as its own ({@link ServerWithItsSpawnAt}); the real one until then. */
    void isOn(Server seen) {
        server = seen;
    }

    /** Puts these in the stand-in's inventory directly, from its first slot: what the owner carries. */
    void carry(ItemStack... items) {
        for (int slot = 0; slot < items.length; slot++) {
            carried[slot] = items[slot];
        }
    }

    /**
     * For a later login of the same player, before it joins: its container holds what the earlier login's holds now, as
     * the game reads it from the file that login's save left. The two are apart from then on.
     */
    void withTheContainerOf(StandInPlayer earlierLogin) {
        earlierLogin.container().copyTo(container(), true);
    }

    /** Every slot full, so that nothing more goes in. */
    void fillUp() {
        for (int slot = 0; slot < carried.length; slot++) {
            carried[slot] = new ItemStack(Material.COBBLESTONE, 64);
        }
    }

    /**
     * {@code Inventory#addItem}: each stack in an empty slot of its own, no stacks joined, and what found none by its
     * place in the call.
     */
    private HashMap<Integer, ItemStack> taken(ItemStack[] items) {
        HashMap<Integer, ItemStack> noRoom = new HashMap<>();
        for (int item = 0; item < items.length; item++) {
            int free = 0;
            while (free < carried.length && carried[free] != null) {
                free++;
            }
            if (free < carried.length) {
                carried[free] = items[item].clone();
            } else {
                noRoom.put(item, items[item]);
            }
        }
        if (throwsOnceItHasTakenIn) {
            throw new IllegalStateException("staged: the inventory throws after it took the items in");
        }
        return noRoom;
    }

    /** The next message sent to it throws once, with this message, as another plugin's part in it may. */
    void throwOnTheNextMessage(String message) {
        messageThrows = message;
    }

    /** How often a message sent to it has thrown, as {@link #throwOnTheNextMessage} staged. */
    int messagesThrown() {
        return messagesThrown;
    }

    /** From now on its inventory takes items in and then throws, as another plugin's part in it may. */
    void throwOnceItHasTakenIn() {
        throwsOnceItHasTakenIn = true;
    }

    /** While true its open screens do not close: {@code closeInventory} throws. */
    void refuseToClose(boolean refuses) {
        refusesToClose = refuses;
    }

    /** From now on every {@code openMerchant} is cancelled, as another plugin may: the player's own view comes back. */
    void cancelOpenings(boolean cancels) {
        cancelsOpenings = cancels;
    }

    /** As if another plugin had opened this inventory for the player in place of what was open. */
    void showsInstead(Inventory inventory) {
        view = viewOf(inventory);
    }

    private static InventoryView viewOf(Inventory top) {
        return (InventoryView) Proxy.newProxyInstance(InventoryView.class.getClassLoader(),
                new Class<?>[] {InventoryView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getTopInventory" -> top;
                    default -> emptyAnswer(proxy, method, args);
                });
    }

    private static MerchantInventory merchantInventoryOf(Merchant merchant) {
        return (MerchantInventory) Proxy.newProxyInstance(MerchantInventory.class.getClassLoader(),
                new Class<?>[] {MerchantInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getMerchant" -> merchant;
                    default -> emptyAnswer(proxy, method, args);
                });
    }

    Player asPlayer() {
        return player;
    }

    UUID id() {
        return id;
    }

    void moveTo(Location where) {
        at = where;
    }

    void die() {
        dead = true;
    }

    void revive() {
        dead = false;
    }

    void sneak(boolean nowSneaking) {
        sneaking = nowSneaking;
    }

    /** As a player who slept in the bed whose block is given: the game would stand them up at {@code standAt}. */
    void sleptIn(Location bedBlock, Location standAt) {
        respawnBlock = bedBlock;
        respawnAt = standAt;
    }

    /** The moment a line came: a {@link System#nanoTime} reading and the server's own tick. */
    record Arrival(long nanos, int tick) {
    }

    /** When the line at {@code index} of {@link #heard} came. */
    Arrival arrivalOf(int index) {
        return arrivals.get(index);
    }

    /** Every chat line sent to this player, as plain text, oldest first. */
    List<String> heard() {
        return heard;
    }

    /** The chat lines sent to this player from any thread but the main server thread (G-08). */
    List<String> heardOffTheMainThread() {
        return heardOffTheMainThread;
    }

    boolean heardLineStarting(String start) {
        return heard.stream().anyMatch(line -> line.startsWith(start));
    }

    /** The inventories whose screens were opened for this player, oldest first. */
    List<Inventory> opened() {
        return opened;
    }

    int tradeScreensOpened() {
        return tradeScreensOpened;
    }

    /** How many times a handler closed this player's open screen ({@code closeInventory}). */
    int screensClosed() {
        return screensClosed;
    }

    boolean isOperator() {
        return operator;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "getUniqueId":
                return id;
            case "getName":
                return name;
            case "getLocation":
                return at.clone();
            case "getEyeLocation":
                return at.clone().add(0, EYE_HEIGHT, 0);
            case "getWorld":
                return at.getWorld();
            case "getRespawnLocation":
                return respawnAt == null ? null : respawnAt.clone();
            case "getPotentialRespawnLocation":
                return respawnBlock == null ? null : respawnBlock.clone();
            case "getServer":
                return server;
            case "getGameMode":
                return mode;
            case "isSneaking":
                return sneaking;
            case "isOp", "hasPermission":
                return operator;
            case "setOp":
                operator = (Boolean) args[0];
                return null;
            case "getInventory":
                return emptyInventory;
            case "getPersistentDataContainer":
                // As a player's own: the companion's record is written into it. The container of an item's meta is one.
                return container();
            case "openInventory":
                if (args[0] instanceof Inventory inventory) {
                    opened.add(inventory);
                    view = viewOf(inventory);
                }
                return null;
            case "openMerchant":
                if (cancelsOpenings) {
                    // Another plugin cancelled the event: the server answers the player's own view, not null
                    // (read in the bytecode by the coordinator, #501), and shows nothing new.
                    return view;
                }
                tradeScreensOpened++;
                view = viewOf(merchantInventoryOf((Merchant) args[0]));
                return view;
            case "getOpenInventory":
                return view;
            case "closeInventory":
                if (refusesToClose) {
                    throw new IllegalStateException("staged: the screen does not close");
                }
                screensClosed++;
                view = viewOf(Bukkit.createInventory(null, PLAIN_SLOTS));
                return null;
            case "isOnline":
                return true;
            case "isDead":
                return dead;
            case "isSleeping":
                return false;
            case "sendMessage":
                if (messageThrows != null) {
                    String message = messageThrows;
                    messageThrows = null;
                    messagesThrown++;
                    throw new IllegalStateException(message);
                }
                for (Object said : args) {
                    hear(said);
                }
                return null;
            default:
                return emptyAnswer(proxy, method, args);
        }
    }

    private org.bukkit.persistence.PersistentDataContainer container;
    private org.bukkit.inventory.meta.ItemMeta containerHolder;

    private org.bukkit.persistence.PersistentDataContainer container() {
        if (container == null) {
            containerHolder = org.bukkit.Bukkit.getItemFactory().getItemMeta(org.bukkit.Material.STONE);
            container = containerHolder.getPersistentDataContainer();
        }
        return container;
    }

    private void hear(Object said) {
        Arrival now = new Arrival(System.nanoTime(), Bukkit.getCurrentTick());
        List<String> lines = new ArrayList<>();
        if (said instanceof ComponentLike line) {
            lines.add(PlainTextComponentSerializer.plainText().serialize(line.asComponent()));
        } else if (said instanceof String line) {
            lines.add(line);
        } else if (said instanceof String[] several) {
            lines.addAll(List.of(several));
        }
        heard.addAll(lines);
        lines.forEach(line -> arrivals.add(now));
        if (!Bukkit.isPrimaryThread()) {
            heardOffTheMainThread.addAll(lines);
        }
    }

    /** What any object can be asked, answered as itself; everything else answered with nothing. */
    private static Object emptyAnswer(Object proxy, Method method, Object[] args) {
        Class<?> type = method.getReturnType();
        return switch (method.getName()) {
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> "a stand-in";
            default -> {
                UntaughtCalls.record(method);
                if (type == boolean.class) {
                    yield false;
                } else if (type == char.class) {
                    yield '\0';
                } else if (type == float.class) {
                    yield 0.0F;
                } else if (type == double.class) {
                    yield 0.0;
                } else if (type == long.class) {
                    yield 0L;
                } else if (type == int.class) {
                    yield 0;
                } else if (type == short.class) {
                    yield (short) 0;
                } else if (type == byte.class) {
                    yield (byte) 0;
                } else {
                    yield null;
                }
            }
        };
    }
}
