package dev.hallonia.spike.core.loop;

import dev.hallonia.spike.core.Backlog;
import dev.hallonia.spike.core.Presence;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the game holds about a companion and its owner at one moment, in the loop contract's terms (section 2, E-04).
 * The adapter fills it on the main server thread; {@link #toMap} gives the wire form, with fields absent where the
 * contract says so, numbers to one decimal and every text cut to its limit. A {@code null} part means "absent".
 */
public record Snapshot(Companion companion, Owner owner) {
    public enum HungerState { FAST_HEALING, HEALING, STEADY, STARVING }

    public enum Order { FOLLOW, HOLD }

    public enum Walking { FOLLOWING, NO_WAY, LEFT_BEHIND, GOING_ROUND, WALKING_BACK }

    /** A block position: coordinates are whole blocks. */
    public record Place(String world, int x, int y, int z) {
        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("world", TextCut.game(world, TextCut.NAME));
            map.put("x", x);
            map.put("y", y);
            map.put("z", z);
            return map;
        }
    }

    /** The errand in hand: its name, and what it is doing and how far it has got, in the words the owner is told. */
    public record Job(String name, String doing, String progress) {
        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("name", TextCut.game(name, TextCut.NAME));
            map.put("doing", TextCut.game(doing, TextCut.GAME_TEXT));
            map.put("progress", TextCut.game(progress, TextCut.GAME_TEXT));
            return map;
        }
    }

    /** @param blocksFromOwner horizontal distance to its owner, {@code null} with its owner in another world */
    public record WaitingJob(String name, Double blocksFromOwner) {
        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("name", TextCut.game(name, TextCut.NAME));
            putIfPresent(map, "blocks_from_owner", blocksFromOwner == null ? null : oneDecimal(blocksFromOwner));
            return map;
        }
    }

    /**
     * @param presence written as its word under the contract's key {@code state} ({@link #stateWord})
     * @param at where it stands; given only while it is alive
     * @param health its body's health, {@code null} with no body in the world (arriving or unloaded)
     * @param pack item id to count, storage slots only
     * @param held the item id in its hand, or {@code null} for an empty hand
     * @param walking {@code null} while it is not walking after its owner
     * @param job {@code null} with no errand in hand
     * @param fighting the attacker's entity type, or {@code null}
     */
    public record Companion(String name, Presence presence, Place at, Double health, Double maxHealth, int food,
                            HungerState hungerState, Order order, Walking walking, Job job, List<WaitingJob> waitingJobs,
                            Map<String, Integer> pack, String held, String fighting) {
        /** What the backlog holds, and the job kept over a death with a full one (contract, section 2). */
        public static final int MOST_WAITING_JOBS = Backlog.MOST_WAITING + 1;

        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("name", TextCut.game(name, TextCut.NAME));
            map.put("state", stateWord(presence));
            if (presence == Presence.HERE && at != null) {
                map.put("at", at.toMap());
            }
            if (health != null && maxHealth != null) {
                map.put("health", oneDecimal(health));
                map.put("max_health", oneDecimal(maxHealth));
            }
            map.put("food", food);
            map.put("hunger_state", code(hungerState));
            map.put("order", code(order));
            putIfPresent(map, "walking", walking == null ? null : code(walking));
            putIfPresent(map, "job", job == null ? null : job.toMap());
            map.put("waiting_jobs", waitingJobs.stream().limit(MOST_WAITING_JOBS).map(WaitingJob::toMap).toList());
            Map<String, Object> items = new LinkedHashMap<>();
            pack.forEach((id, count) -> items.put(TextCut.game(id, TextCut.NAME), count));
            map.put("pack", items);
            putIfPresent(map, "held", held == null ? null : TextCut.game(held, TextCut.NAME));
            putIfPresent(map, "fighting", fighting == null ? null : TextCut.game(fighting, TextCut.NAME));
            return map;
        }
    }

    /** @param blocksAway horizontal distance from the companion, {@code null} with no body in the owner's world */
    public record Owner(Place at, Double blocksAway, boolean dead, boolean asleep) {
        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("at", at.toMap());
            putIfPresent(map, "blocks_away", blocksAway == null ? null : oneDecimal(blocksAway));
            map.put("dead", dead);
            map.put("asleep", asleep);
            return map;
        }
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        putIfPresent(map, "companion", companion == null ? null : companion.toMap());
        putIfPresent(map, "owner", owner == null ? null : owner.toMap());
        return map;
    }

    /**
     * The companion's state in the loop contract's words (section 2). A switch with no default, so a presence with no
     * word does not compile.
     */
    static String stateWord(Presence presence) {
        return switch (presence) {
            case NOT_ARRIVED -> "arriving";
            case HERE -> "alive";
            case DEAD -> "dead";
            case AWAY -> "unloaded";
        };
    }

    static double oneDecimal(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static String code(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static void putIfPresent(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }
}
