package dev.hallonia.spike.paper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodType;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * A player of the game's own with no person behind it: a real inventory, container, file, join, quit and clicks, on a
 * connection that lives in memory. {@link StandInPlayer} is none of that; a check takes this one only where the game's
 * own handling of a player is what it proves.
 *
 * <p>It is made in the steps of the game's {@code GameTestHelper#makeMockServerPlayerInLevel}, with three differences:
 * it has a login of its own, so that a second one can be the same player; it reads its file first, as a login does;
 * and the server ticks its connection, so that a client that goes away is noticed where the server notices one. It
 * answers no keep-alive, so a server takes it off after about 31 seconds of real time by default; the checks' own run
 * starts its server with a limit of 300 (build.gradle.kts). Once it is off, the game drops each click unheard
 * (ServerPlayer#isImmobile, asked first in handleContainerClick; read in the jar of 26.3 build 273).
 *
 * <p>The API has none of this, so the server's own classes are reached by name ({@link Inside}). Check sources only.
 *
 * @platform.paper real-player: Reached by reflection, as the build compiles against the API alone: PlayerList's
 *     placeNewPlayer with a ServerPlayer on a Connection in a netty EmbeddedChannel. A packet is handed to its listener
 *     on another thread, which queues it for the server's thread. Read in the jar of 26.3 build 273 and tested
 *     on it.
 * @platform.neoforge real-player: SessionChecks#putOn makes one the same way for a single call, without a file, a tick
 *     or a packet. One that stays on the server: Not built.
 */
final class RealPlayer {
    /** Who logs in. Two players of one login are the same player with the same file. */
    record Login(UUID id, String name) {
        /** With a new id, so that nothing from an earlier run or another login can be taken for the player's. */
        static Login of(String name) {
            return new Login(UUID.randomUUID(), name);
        }
    }

    /** In chunks: enough to stand on a floor, and little for the server to load. */
    private static final int SIGHT = 2;
    private static final long CLIENT_THREAD_MILLIS = 5000;
    /** In ticks; the server's rate is an int. */
    private static final long LONGER_THAN_ANY_RATE = 1L << 32;

    private final Object handle;
    private final Object channel;

    private RealPlayer(Object handle, Object channel) {
        this.handle = handle;
        this.channel = channel;
    }

    /** Logs the player in, with what its file holds, standing at the place. No mob spawns round it. */
    static RealPlayer join(Login login, Location at) {
        Object cookie = cookieOf(login);
        Object handle = newPlayer(cookie, at.getWorld());
        fileOf(login).ifPresent(file -> load(handle, file));
        Inside.call(handle, "snapTo", at.getX(), at.getY(), at.getZ(), at.getYaw(), at.getPitch());
        Player player = bukkit(handle);
        player.setAffectsSpawning(false);
        player.setViewDistance(SIGHT);
        player.setSimulationDistance(SIGHT);

        Object serverbound = Inside.read(Inside.type("net.minecraft.network.protocol.PacketFlow"), "SERVERBOUND");
        Object connection = Inside.make("net.minecraft.network.Connection", serverbound);
        Object channel = channelOn(connection);
        withNoNameFileWritten(() -> Inside.call(playerList(), "placeNewPlayer", connection, handle, cookie));
        connectionsTheServerTicks().add(connection);
        return new RealPlayer(handle, channel);
    }

    /**
     * What a second player of the same id gets from the file, read as a login reads it, without joining: its inventory
     * and its container. Empty if there is no file.
     */
    static Optional<Player> readFromFile(Login login, World world) {
        return fileOf(login).map(file -> {
            Object second = newPlayer(cookieOf(login), world);
            load(second, file);
            return bukkit(second);
        });
    }

    /**
     * The game's own answer, for a player of this login, to whether the spawn's protection keeps a block from them. The
     * player is made and does not join: the rule reads of them only who they are.
     *
     * @platform.paper spawn-protection-oracle: DedicatedServer#isUnderSpawnProtection(ServerLevel, BlockPos, Player),
     *     called through the server's own classes. Read in the jar of 26.3 build 273; not run.
     * @platform.neoforge spawn-protection-oracle: MinecraftServer#isUnderSpawnProtection. Not built.
     */
    static Predicate<Block> spawnProtectionFor(Login login, World world) {
        Object player = newPlayer(cookieOf(login), world);
        return block -> (boolean) Inside.call(server(), "isUnderSpawnProtection",
                Inside.call(block.getWorld(), "getHandle"),
                Inside.make("net.minecraft.core.BlockPos", block.getX(), block.getY(), block.getZ()), player);
    }

    /**
     * Switches Paper's wall-clock rule off for the meal a body is eating: the game's {@code eatStartTime} is set to -1,
     * and the game's own count of ticks still ends the meal. A new use of the item sets it again.
     *
     * @platform.paper meal-wall-clock-off: Paper's LivingEntity#updateUsingItem ends a meal early by the wall clock
     *     only while its field eatStartTime is not -1, so the checks set it to -1, through the server's own classes,
     *     at the look that sees the meal in use. Read in the Paper 26.3 jar with javap.
     * @platform.neoforge meal-wall-clock-off: Nothing to switch off: NeoForge has no wall-clock rule for a meal (see
     *     meal-wall-clock), so no check needs this, and the field does not exist there. Read from code.
     */
    static void withNoWallClockOnTheMeal(Mannequin body) {
        Inside.write(Inside.call(body, "getHandle"), "eatStartTime", -1L);
    }

    Player asPlayer() {
        return bukkit(handle);
    }

    /**
     * The lines of chat the server has sent to this login, oldest first, as they lie in the connection's own memory,
     * those of this very call too: during its tick the server holds back the flush of each connection, and until then
     * a line is written and not yet among the sent ones. Read in the classes of 26.3 build 273
     * (MinecraftServer#tickChildren, Connection#send); one run showed lines missing without the flush here.
     */
    List<String> told() {
        Inside.call(channel, "flush");
        List<String> lines = new ArrayList<>();
        for (Object packet : (Iterable<?>) Inside.call(channel, "outboundMessages")) {
            if (packet.getClass().getSimpleName().equals("ClientboundSystemChatPacket")) {
                lines.add(String.valueOf(Inside.call(Inside.call(packet, "content"), "getString")));
            }
        }
        return lines;
    }

    /**
     * "Done" in the editor of the book in this hotbar slot, with all its pages, taken by the server at once. The server
     * puts a client off that does so twice within 20 ticks, or within 20 ticks of its join.
     */
    void editBookNow(int slot, List<String> pages) {
        sendBook(slot, pages, Optional.empty());
    }

    /** As above with "Sign" and this title, in the place of "Done". */
    void signBookNow(int slot, List<String> pages, String title) {
        sendBook(slot, pages, Optional.of(title));
    }

    private void sendBook(int slot, List<String> pages, Optional<String> title) {
        Inside.call(Inside.read(handle, "connection"), "handleEditBook", Inside.make(
                "net.minecraft.network.protocol.game.ServerboundEditBookPacket", slot, pages, title));
    }

    /** Whether the server has shown this login a book by itself: the packet is in a bundle with the book's item. */
    boolean sawABookOpen() {
        Inside.call(channel, "flush");
        for (Object packet : (Iterable<?>) Inside.call(channel, "outboundMessages")) {
            if (packet.getClass().getSimpleName().equals("ClientboundBundlePacket")) {
                for (Object part : (Iterable<?>) Inside.call(packet, "subPackets")) {
                    if (part.getClass().getSimpleName().equals("ClientboundOpenBookPacket")) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** The items that the trades of this server's data ask for, one for each price. */
    static List<String> wantedInTrades() {
        Object trades = Inside.call(Inside.call(server(), "registryAccess"), "lookupOrThrow",
                Inside.read(Inside.type("net.minecraft.core.registries.Registries"), "VILLAGER_TRADE"));
        List<String> wanted = new ArrayList<>();
        for (Object trade : (Iterable<?>) trades) {
            wanted.add(itemOf(Inside.read(trade, "wants")));
            ((Optional<?>) Inside.read(trade, "additionalWants")).ifPresent(cost -> wanted.add(itemOf(cost)));
        }
        return wanted;
    }

    private static String itemOf(Object tradeCost) {
        return String.valueOf(Inside.call(Inside.call(tradeCost, "item"), "getRegisteredName"));
    }

    /** A window's contents as the game encodes them for a client: the bytes whole, and deflated as they are sent. */
    static int[] sizeForAClient(List<ItemStack> items) {
        Class<?> craftItem = Inside.type("org.bukkit.craftbukkit.inventory.CraftItemStack");
        List<Object> theirs = items.stream().map(item -> Inside.call(craftItem, "asNMSCopy", item)).toList();
        String name = "net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket";
        Object packet = Inside.make(name, 1, 1, theirs, theirs.getFirst());
        Object buffer = Inside.make("net.minecraft.network.RegistryFriendlyByteBuf",
                Inside.call(Inside.type("io.netty.buffer.Unpooled"), "buffer"), Inside.call(server(), "registryAccess"));
        Inside.call(Inside.read(Inside.type(name), "STREAM_CODEC"), "encode", buffer, packet);
        byte[] whole = new byte[(int) Inside.call(buffer, "readableBytes")];
        Inside.call(buffer, "getBytes", 0, whole);
        Deflater deflater = new Deflater();
        deflater.setInput(whole);
        deflater.finish();
        byte[] part = new byte[8192];
        int deflated = 0;
        while (!deflater.finished()) {
            deflated += deflater.deflate(part);
        }
        deflater.end();
        return new int[] {whole.length, deflated};
    }

    /** A left click on a slot of the screen that is open, from a client's thread; the server handles it later. */
    void click(int slot) {
        click(slot, 0, "PICKUP");
    }

    /**
     * A click of another kind, in the packet's own terms: {@code input} is the name of the game's ContainerInput
     * (PICKUP, QUICK_MOVE, SWAP, THROW, PICKUP_ALL, QUICK_CRAFT) and {@code button} what the packet carries with it: 0
     * left and 1 right for a pick-up, the hotbar key 0 to 8 or 40 for the off hand for a swap, 0 one and 1 all for a
     * throw, the stage and the button of a drag for QUICK_CRAFT. A slot of -999 is outside the window. The server
     * rejects a click of a stale state number, so each is sent after the one before was handled, one to a tick.
     * Hypothesis: the kinds other than PICKUP have not been sent to a server yet.
     */
    void click(int slot, int button, String input) {
        send(clickPacket(slot, button, input));
    }

    /**
     * The same click, handled on the server's main thread at once, from the caller's own call: when it returns the move
     * is done and not one tick, task or tidying has run since. For checks that read the record at the end of the
     * packet. Hypothesis: the handler is entered from outside the packet queue for the first time.
     */
    void clickNow(int slot, int button, String input) {
        Inside.call(Inside.read(handle, "connection"), "handleContainerClick", clickPacket(slot, button, input));
    }

    /** A line of the trade screen that is open chosen, handled at once as {@link #clickNow} does it. */
    void chooseNow(int line) {
        Inside.call(Inside.read(handle, "connection"), "handleSelectTrade",
                Inside.make("net.minecraft.network.protocol.game.ServerboundSelectTradePacket", line));
    }

    private Object clickPacket(int slot, int button, String input) {
        Object menu = Inside.read(handle, "containerMenu");
        return Inside.make("net.minecraft.network.protocol.game.ServerboundContainerClickPacket",
                Inside.read(menu, "containerId"), Inside.call(menu, "getStateId"), (short) slot, (byte) button,
                Inside.read(Inside.type("net.minecraft.world.inventory.ContainerInput"), input),
                Inside.make("it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap"),
                Inside.read(Inside.type("net.minecraft.network.HashedStack"), "EMPTY"));
    }

    /** The button on the death screen and at the end of the credits, from a client's thread. */
    void askToRespawn() {
        String packet = "net.minecraft.network.protocol.game.ServerboundClientCommandPacket";
        send(Inside.make(packet, Inside.read(Inside.type(packet + "$Action"), "PERFORM_RESPAWN")));
    }

    /** What the End's way out does to a player: out of the world, with the credits on. */
    void leaveTheEnd() {
        Inside.call(handle, "showEndCredits");
    }

    /** The client is gone. The player's own tick comes next, and after it the server's look at its connections. */
    void hangUp() {
        Inside.call(channel, "close");
    }

    /**
     * The client is gone just after the player's tick, so that the server's look at its connections comes first. A
     * check cannot run between the two, so it does here what the server does there.
     */
    void hangUpAfterItsTick() {
        closeAndHandle(handle);
    }

    /** What the server does with who is on when the same player logs in again; that login itself is {@link #join}. */
    static void beginSecondLogin(Login login) {
        Inside.call(playerList(), "disconnectAllPlayersWithProfile", profileOf(login));
    }

    /**
     * The server's own autosave takes this player at the end of this tick, and no other one before its time. The rate
     * itself is every player's, and the checks run side by side: with it set to 1, saves fell into scenes of other
     * checks that stage a save that does nothing. Read in the classes of 26.3 build 273: after the scheduler's and the
     * worlds' part of a tick, PlayerList#saveAll saves each player whose own lastSave is at least the rate ago, and
     * PlayerList#save sets that to the tick it is.
     */
    void isDueForItsAutosave() {
        Inside.write(handle, "lastSave", Bukkit.getCurrentTick() - LONGER_THAN_ANY_RATE);
    }

    /** Whether no autosave has taken it since {@link #isDueForItsAutosave}. */
    boolean isStillDueForItsAutosave() {
        return Bukkit.getCurrentTick() - (long) Inside.read(handle, "lastSave") >= LONGER_THAN_ANY_RATE;
    }

    /**
     * Throws if a player of that id is on, or a file or folder is named after it. To be asked before a clean-up with
     * {@link #takeAway} is promised, which would delete what was there before.
     */
    static void refuseIfTaken(Login login) {
        List<String> there = leftOf(login);
        if (!there.isEmpty()) {
            throw new IllegalStateException("cannot stage: already there: " + there);
        }
    }

    /**
     * Off the server at once, its name no longer kept, and its own files deleted ({@link #ownFilesOf}), no others. Does
     * nothing if there is nothing.
     */
    static void takeAway(Login login) {
        try {
            Player online = Bukkit.getPlayer(login.id());
            if (online != null) {
                takeOffTheServer(login, Inside.call(online, "getHandle"));
            }
        } finally {
            forgetTheName(login);
            ownFilesOf(login).forEach(RealPlayer::delete);
        }
    }

    /**
     * What is still there of the player: nothing, once it was taken away. A file that only begins with its id is told
     * too, though {@link #takeAway} leaves it: nobody else has the id, so it came with the player.
     */
    static List<String> leftOf(Login login) {
        List<String> left = new ArrayList<>();
        if (Bukkit.getPlayer(login.id()) != null) {
            left.add(login.name() + " is on the server");
        }
        namedAfter(login).forEach(file -> left.add("file " + file.getFileName()));
        return left;
    }

    private static void takeOffTheServer(Login login, Object handle) {
        closeAndHandle(handle);
        if (Bukkit.getPlayer(login.id()) != null) {
            Inside.call(playerList(), "remove", handle);
        }
    }

    private static void closeAndHandle(Object handle) {
        Object connection = Inside.read(Inside.read(handle, "connection"), "connection");
        Inside.call(Inside.read(connection, "channel"), "close");
        Inside.call(connection, "handleDisconnection");
    }

    /**
     * Hands the packet to the server's listener on a thread of its own, as a client's packet arrives. Off its own
     * thread the server queues the packet and says so with an exception, which the connection of a client swallows.
     */
    private void send(Object packet) {
        Object listener = Inside.read(handle, "connection");
        AtomicReference<String> answer = new AtomicReference<>("no answer in " + CLIENT_THREAD_MILLIS + " ms");
        Thread client = new Thread(() -> answer.set(Inside.thrownBy(packet, "handle", listener)), "hallonia-client");
        client.setDaemon(true);
        client.start();
        try {
            client.join(CLIENT_THREAD_MILLIS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        if (!answer.get().contains("RunningOnDifferentThreadException")) {
            throw new IllegalStateException("the server did not queue the packet: " + answer.get());
        }
    }

    // ---- how the server makes, loads and keeps a player ----

    private static Object server() {
        return Inside.call(Bukkit.getServer(), "getServer");
    }

    private static Object playerList() {
        return Inside.call(server(), "getPlayerList");
    }

    private static Player bukkit(Object handle) {
        return (Player) Inside.call(handle, "getBukkitEntity");
    }

    private static Object profileOf(Login login) {
        return Inside.make("com.mojang.authlib.GameProfile", login.id(), login.name());
    }

    private static Object cookieOf(Login login) {
        return Inside.call(Inside.type("net.minecraft.server.network.CommonListenerCookie"), "createInitial",
                profileOf(login), false);
    }

    private static Object newPlayer(Object cookie, World world) {
        return Inside.make("net.minecraft.server.level.ServerPlayer", server(), Inside.call(world, "getHandle"),
                Inside.call(cookie, "gameProfile"), Inside.call(cookie, "clientInformation"));
    }

    private static Optional<?> fileOf(Login login) {
        return (Optional<?>) Inside.call(playerList(), "loadPlayerData",
                Inside.make("net.minecraft.server.players.NameAndId", login.id(), login.name()));
    }

    private static void load(Object handle, Object file) {
        Object silent = Inside.read(Inside.type("net.minecraft.util.ProblemReporter"), "DISCARDING");
        Inside.call(handle, "load", Inside.call(Inside.type("net.minecraft.world.level.storage.TagValueInput"),
                "create", silent, Inside.call(server(), "registryAccess"), file));
    }

    private static Object channelOn(Object connection) {
        Object handlers = Array.newInstance(Inside.type("io.netty.channel.ChannelHandler"), 1);
        Array.set(handlers, 0, connection);
        return Inside.make("io.netty.channel.embedded.EmbeddedChannel", handlers);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> connectionsTheServerTicks() {
        return (List<Object>) Inside.call(Inside.call(server(), "getConnection"), "getConnections");
    }

    /** A join writes usercache.json unless the server is set to write it at its stop, so it is set so meanwhile. */
    private static void withNoNameFileWritten(Runnable join) {
        Class<?> spigot = Inside.type("org.spigotmc.SpigotConfig");
        Object before = Inside.read(spigot, "saveUserCacheOnStopOnly");
        Inside.write(spigot, "saveUserCacheOnStopOnly", true);
        try {
            join.run();
        } finally {
            Inside.write(spigot, "saveUserCacheOnStopOnly", before);
        }
    }

    /** Out of the names in memory too, so that no later write of usercache.json has it. */
    private static void forgetTheName(Login login) {
        Object names = Inside.call(Inside.call(server(), "services"), "nameToIdCache");
        ((Map<?, ?>) Inside.read(names, "profilesByUUID")).remove(login.id());
        ((Map<?, ?>) Inside.read(names, "profilesByName")).remove(login.name().toLowerCase(Locale.ROOT));
    }

    /**
     * The four files the server keeps of a player, there or not: the data, the data before it, the statistics and the
     * advancements.
     */
    static List<Path> ownFilesOf(Login login) {
        Path data = folder("PLAYER_DATA_DIR");
        return List.of(data.resolve(login.id() + ".dat"), data.resolve(login.id() + ".dat_old"),
                folder("PLAYER_STATS_DIR").resolve(login.id() + ".json"),
                folder("PLAYER_ADVANCEMENTS_DIR").resolve(login.id() + ".json"));
    }

    private static Path folder(String name) {
        Object resource = Inside.read(Inside.type("net.minecraft.world.level.storage.LevelResource"), name);
        return ((Path) Inside.call(server(), "getWorldPath", resource)).toAbsolutePath().normalize();
    }

    /** Whatever begins with the id in the folder that has the players' folders, and in those. Only to look at. */
    private static List<Path> namedAfter(Login login) {
        try (Stream<Path> files = Files.walk(folder("PLAYER_DATA_DIR").getParent(), 2)) {
            return files.filter(file -> file.getFileName().toString().startsWith(login.id().toString())).toList();
        } catch (IOException unread) {
            throw new UncheckedIOException(unread);
        }
    }

    private static void delete(Path file) {
        try {
            if (Files.isRegularFile(file)) {
                Files.delete(file);
            }
        } catch (IOException kept) {
            throw new UncheckedIOException(kept);
        }
    }

    /**
     * The server's own classes, methods and fields, found by name. A class given as the target means its static ones.
     * What is not there, or throws, is told by its name in an {@link IllegalStateException}, so that a run on a changed
     * server says which one.
     */
    private static final class Inside {
        private Inside() {
        }

        static Class<?> type(String name) {
            try {
                return Class.forName(name, true, Bukkit.getServer().getClass().getClassLoader());
            } catch (ClassNotFoundException missing) {
                throw new IllegalStateException("the server has no class " + name, missing);
            }
        }

        static Object make(String type, Object... args) {
            Constructor<?> constructor = fitting(type(type).getConstructors(), type, args);
            return run(type, () -> constructor.newInstance(args));
        }

        static Object call(Object target, String name, Object... args) {
            Method method = method(target, name, args);
            return run(method.getDeclaringClass().getSimpleName() + "." + name, () -> method.invoke(target, args));
        }

        /** What the call threw, by its class's name; "nothing" if it returned. */
        static String thrownBy(Object target, String name, Object... args) {
            try {
                call(target, name, args);
                return "nothing";
            } catch (IllegalStateException thrown) {
                return String.valueOf(thrown.getCause() == null ? thrown : thrown.getCause().getClass().getName());
            }
        }

        static Object read(Object target, String name) {
            Field field = field(target, name);
            return run(name, () -> field.get(target));
        }

        static void write(Object target, String name, Object value) {
            Field field = field(target, name);
            run(name, () -> {
                field.set(target, value);
                return null;
            });
        }

        private static Class<?> classOf(Object target) {
            return target instanceof Class<?> type ? type : target.getClass();
        }

        private static Method method(Object target, String name, Object[] args) {
            Class<?> type = classOf(target);
            Method[] named = Arrays.stream(type.getMethods())
                    .filter(method -> method.getName().equals(name)).toArray(Method[]::new);
            return fitting(named, type.getName() + "." + name, args);
        }

        private static Field field(Object target, String name) {
            for (Class<?> type = classOf(target); type != null; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (field.getName().equals(name)) {
                        return opened(field);
                    }
                }
            }
            throw new IllegalStateException("the server has no field " + classOf(target).getName() + "." + name);
        }

        private static <E extends Executable> E fitting(E[] candidates, String name, Object[] args) {
            for (E candidate : candidates) {
                if (takes(candidate.getParameterTypes(), args)) {
                    return opened(candidate);
                }
            }
            throw new IllegalStateException("the server has no " + name + " that takes " + Arrays.stream(args)
                    .map(arg -> arg.getClass().getSimpleName()).toList());
        }

        private static boolean takes(Class<?>[] types, Object[] args) {
            if (types.length != args.length) {
                return false;
            }
            for (int i = 0; i < types.length; i++) {
                if (!MethodType.methodType(types[i]).wrap().returnType().isInstance(args[i])) {
                    return false;
                }
            }
            return true;
        }

        private static <A extends AccessibleObject> A opened(A member) {
            member.setAccessible(true);
            return member;
        }

        private static Object run(String name, Reflective work) {
            try {
                return work.run();
            } catch (InvocationTargetException thrown) {
                Throwable cause = thrown.getCause();
                throw new IllegalStateException("the server's " + name + " threw " + cause, cause);
            } catch (ReflectiveOperationException refused) {
                throw new IllegalStateException("the server's " + name + " could not be used: " + refused, refused);
            }
        }

        private interface Reflective {
            Object run() throws ReflectiveOperationException;
        }
    }
}
