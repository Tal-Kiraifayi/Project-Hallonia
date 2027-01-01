package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BoundedLog;
import dev.hallonia.spike.core.CompanionRecord;
import dev.hallonia.spike.core.LookThreads;
import dev.hallonia.spike.core.MemberMaker;
import dev.hallonia.spike.core.OwnerSeat;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.player.PlayerOwner;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * {@link RecordUse#LIVE}: the one {@link LiveRecord}, and so the one keeper, of each owner's login, from its join to
 * its quit. It belongs to the login and not to the companion: a fresh one, or one that takes another's place, goes on
 * with it.
 */
final class LiveRecords implements OwnerRecords {
    private final Plugin plugin;
    private final SavingSetting saving;
    private final Map<UUID, LiveRecord> records = new HashMap<>();
    /** What each owner's last quit left, while their companion waits for a second login: used up by the next join. */
    private final Map<UUID, CompanionRecord> images = new HashMap<>();
    private final BoundedLog log = new BoundedLog(this::say, LiveRecord.LOG_LINES);
    /** For all owners and all their logins. */
    private final LookThreads looks = new LookThreads();
    private LiveRecord.Seams seams = LiveRecord.Seams.NONE;

    /** {@code saving}: whether the server saves its players, as read at the plugin's start. */
    LiveRecords(Plugin plugin, SavingSetting saving) {
        this.plugin = plugin;
        this.saving = saving;
    }

    /** For the checks, before an owner joins. */
    void seams(LiveRecord.Seams newSeams) {
        seams = newSeams;
    }

    /** The maker, but a companion made for a login comes as the stored record of that login has it. */
    MemberMaker<PlayerOwner, DemoCompanion> readBefore(StoredPackMaker maker) {
        return new MemberMaker<>() {
            @Override
            public DemoCompanion make(OwnerSeat<PlayerOwner> seat) {
                return records.get(seat.login().player().getUniqueId()).makes(maker, seat);
            }

            @Override
            public GoneOn goesOn(PlayerOwner newLogin, DemoCompanion inMemory) {
                return records.get(newLogin.player().getUniqueId()).goesOnWith(inMemory, maker);
            }

            @Override
            public Optional<Replacement<DemoCompanion>> makeInPlaceOf(OwnerSeat<PlayerOwner> seat,
                                                                      DemoCompanion old) {
                return maker.makeInPlaceOf(seat, old);
            }

            @Override
            public DemoCompanion makeFresh(OwnerSeat<PlayerOwner> seat, DemoCompanion old) {
                return maker.makeFresh(seat, old);
            }

            @Override
            public Optional<Staged> stage(DemoCompanion next, DemoCompanion old) {
                return maker.stage(next, old);
            }
        };
    }

    @Override
    public boolean begins(Player login) {
        UUID ownerId = login.getUniqueId();
        LiveRecord before = records.get(ownerId);
        if (before != null && before.isOf(login)) {
            return false;
        }
        if (before != null) {
            // Of a login that never quit: let go of unwritten, and it leaves no image: the file has the word.
            before.stopsLooking();
        }
        records.put(ownerId, new LiveRecord(login, Optional.ofNullable(images.remove(ownerId)), looks, seams,
                saving, this::say));
        return true;
    }

    @Override
    public boolean isOver(Player login) {
        LiveRecord now = records.get(login.getUniqueId());
        return now == null || !now.isOf(login);
    }

    @Override
    public void nobodyCame(UUID ownerId) {
        records.get(ownerId).nobodyCame();
    }

    @Override
    public Optional<OwnerRecord> of(UUID ownerId) {
        return Optional.ofNullable(records.get(ownerId));
    }

    @Override
    public boolean isOpen(UUID ownerId, Optional<Player> present) {
        LiveRecord record = records.get(ownerId);
        return isOfThePresent(record, present) && record.isOpen();
    }

    @Override
    public Optional<Standstill> standstill(UUID ownerId, Optional<Player> present) {
        LiveRecord record = records.get(ownerId);
        return isOfThePresent(record, present) ? record.standstill() : Optional.empty();
    }

    @Override
    public boolean letsMoveOn(WriteOutcome before) {
        return before == WriteOutcome.HELD;
    }

    private static boolean isOfThePresent(LiveRecord record, Optional<Player> present) {
        return record != null && present.filter(record::isOf).isPresent();
    }

    /**
     * The pack's word is the record, so nothing comes in without the present login's own: while the companion waits for
     * a second login, or into the pack of one that is gone. Whoever has the item keeps it. (A pack that could not be
     * read no longer stops this: the companion comes with an empty pack and the owner is told why.)
     */
    @Override
    public String refusal(UUID ownerId, Optional<Player> present, DemoCompanion companion, List<ItemStack> incoming,
                          List<ItemStack> displaced, CompanionPack.Door.Move move) {
        LiveRecord record = records.get(ownerId);
        if (isOfThePresent(record, present)) {
            return record.refusal(companion, incoming, displaced, move);
        }
        return PackDoor.whileNothingIsWritten(companion.name(), incoming);
    }

    @Override
    public void ends(UUID ownerId) {
        LiveRecord over = records.remove(ownerId);
        if (over != null) {
            over.stopsLooking();
            over.imageOfTheQuit().ifPresent(image -> images.put(ownerId, image));
        }
    }

    @Override
    public void companionEnded(UUID ownerId) {
        images.remove(ownerId);
    }

    @Override
    public void demoEnds() {
        records.values().forEach(LiveRecord::stopsLooking);
        looks.end();
    }

    @Override
    public BoundedLog log() {
        return log;
    }

    private void say(String line) {
        seams.lines().accept(line);
        plugin.getLogger().warning("HALLONIA|record|live|" + line);
    }
}
