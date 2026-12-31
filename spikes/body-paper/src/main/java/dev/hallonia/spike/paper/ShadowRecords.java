package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BoundedLog;
import dev.hallonia.spike.core.RecordBound;
import dev.hallonia.spike.core.RecordShadow;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** {@link RecordUse#SHADOW}: the shadow of each owner's companion's record, from their join to their last write. */
final class ShadowRecords implements OwnerRecords {
    private final Plugin plugin;
    private final Map<UUID, ShadowRecord> shadows = new HashMap<>();
    private final BoundedLog log = new BoundedLog(this::say, ShadowRecord.LOG_LINES);
    /** The seams of the checks (all the plugin's own are the defaults): a throwing container, a small bound, a log. */
    private UnaryOperator<RecordShadow.Target> through = target -> target;
    private long bound = RecordBound.BYTES;
    private Consumer<String> lines = line -> {
    };

    ShadowRecords(Plugin plugin) {
        this.plugin = plugin;
    }

    /**
     * For the checks, before an owner joins: what wraps the shadow's container (a write that throws), the bound for the
     * sum (a small one), and where its lines are copied to.
     */
    void seams(UnaryOperator<RecordShadow.Target> newThrough, long newBound, Consumer<String> newLines) {
        through = newThrough;
        bound = newBound;
        lines = newLines;
    }

    @Override
    public boolean begins(Player login) {
        shadows.computeIfAbsent(login.getUniqueId(), id -> new ShadowRecord(this::say, through, bound));
        return true;
    }

    /** The shadow follows whichever login the seat holds, and a quit is taken as it comes. */
    @Override
    public boolean isOver(Player login) {
        return false;
    }

    @Override
    public void nobodyCame(UUID ownerId) {
        // A shadow with no companion is never written.
    }

    @Override
    public Optional<OwnerRecord> of(UUID ownerId) {
        return Optional.ofNullable(shadows.get(ownerId));
    }

    /** A shadow governs nothing in play. */
    @Override
    public boolean isOpen(UUID ownerId, Optional<Player> present) {
        return true;
    }

    @Override
    public Optional<Standstill> standstill(UUID ownerId, Optional<Player> present) {
        return Optional.empty();
    }

    @Override
    public boolean letsMoveOn(WriteOutcome before) {
        return true;
    }

    /** With no shadow everything is let in: play goes on as before there was one. */
    @Override
    public String refusal(UUID ownerId, Optional<Player> present, DemoCompanion companion, List<ItemStack> incoming,
                          List<ItemStack> displaced, CompanionPack.Door.Move move) {
        return of(ownerId).map(record -> record.refusal(companion, incoming, displaced, move)).orElse(null);
    }

    @Override
    public void ends(UUID ownerId) {
        ShadowRecord shadow = shadows.remove(ownerId);
        if (shadow == null || shadow.cost().checks() + shadow.cost().failures() == 0) {
            return;
        }
        try {
            plugin.getLogger().info(shadow.costLine());
        } catch (RuntimeException threw) {
            // A log that throws must not keep the quit from its clean-up.
            log.once("cost-line", "the cost of the record's shadow could not be logged: " + threw);
        }
    }

    @Override
    public void companionEnded(UUID ownerId) {
        // A shadow is never compared, so it leaves nothing to forget.
    }

    @Override
    public void demoEnds() {
        // A shadow does all its work on the server's thread.
    }

    @Override
    public BoundedLog log() {
        return log;
    }

    /** For the checks: what this owner's shadow has cost so far; null if it has none. */
    RecordShadow.Cost cost(UUID ownerId) {
        ShadowRecord shadow = shadows.get(ownerId);
        return shadow == null ? null : shadow.cost();
    }

    private void say(String line) {
        lines.accept(line);
        plugin.getLogger().warning("HALLONIA|record|shadow|" + line);
    }
}
