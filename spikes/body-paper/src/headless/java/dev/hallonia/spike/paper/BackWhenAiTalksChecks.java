package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.BodyMaker;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.MemberMaker;
import dev.hallonia.spike.core.OwnerSeat;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Issue 420, slice 1b (docs/companion-persistence-design.md, section 6; the owner, 2026-12-26: "AI app or command
 * (Recommended)"): a companion put away because its AI app stayed away also comes back when the app talks again. The
 * expected values are the page's rules: a contact that comes while exactly one companion is put away brings that one
 * back, as it went, by the same return as {@code /companion come}; a contact while it is still leaving, or with two put
 * away, brings back none; {@code come} and a contact in one tick make one body; the AI app is told once. Every check
 * counts every item before and after ({@link ItemCount}). None of them has run on a server: Hypothesis.
 */
final class BackWhenAiTalksChecks {
    private static final String BACK_LINE = "Ranger is back.";
    private static final int NAMED_SLOT = 17;
    private static final long BODY_LIMIT_SECONDS = 20;

    private BackWhenAiTalksChecks() {
    }

    static List<Check> all() {
        return List.of(new ComesBackAsItWent(), new StillLeavingBringsNothing(), new TwoPutAwayBringNone(),
                new SameTick(true), new SameTick(false));
    }

    /** The loop's own, a clock the check moves, and the loop's second ticked by the server's own ticks. */
    private abstract static class TalkCheck extends AiLeaveChecks.LeaveCheck {
        @Override
        void everyTick(int tick) {
            own.demo.tick();
        }

        /** The AI drove the companion, and the app went silent: put away at 200 seconds after its last contact. */
        void putAwayAtTheCount() throws Exception {
            putAwayAtTheCount(() -> { });
        }

        /** As above; {@code beforeTheLeave} runs just before the last 80 seconds, so just before it goes. */
        void putAwayAtTheCount(Runnable beforeTheLeave) throws Exception {
            int heard = heardCount(owner);
            call("wait_for_event", Map.of());
            clock.advance(120);
            within(() -> goneLineHeard(heard), "no gone line within 15 seconds of 120");
            beforeTheLeave.run();
            clock.advance(80);
            within(this::companionAbsent, "the companion was not put away within 15 seconds of 200");
        }

        boolean bodyStands(DemoCompanion companion) {
            try {
                return onMain(() -> companion.body() != null && companion.body().isValid());
            } catch (Exception unreadable) {
                return false;
            }
        }

        /** Every item the owner and the companion have, and on the ground round where either is or was. */
        Map<String, Integer> itemsOf(DemoCompanion companion, Location wasThere) throws Exception {
            return onMain(() -> {
                Player player = owner.player.asPlayer();
                List<Location> places = companion.body() == null ? List.of(wasThere, player.getLocation())
                        : List.of(wasThere, player.getLocation(), companion.body().getLocation());
                return new ItemCount().with(companion).with(player).lyingRound(places, Set.of()).amounts();
            });
        }

        long bodiesNearTheOwner() throws Exception {
            return onMain(() -> owner.player.asPlayer().getLocation().getNearbyEntitiesByType(Mannequin.class, 16.0)
                    .stream().filter(Mannequin::isValid).count());
        }

        /** The event of the AI's next wait call, or null if three calls brought none. */
        @SuppressWarnings("unchecked")
        Map<String, Object> nextEventOrNull() {
            for (int tries = 0; tries < 3; tries++) {
                if (call("wait_for_event", Map.of()).get("event") instanceof Map<?, ?> event) {
                    return (Map<String, Object>) event;
                }
            }
            return null;
        }
    }

    /** A contact after the leave: the same companion is beside its owner as it went, and the AI app is told once. */
    private static final class ComesBackAsItWent extends TalkCheck {
        private static final double HEALTH = 7.0;
        private static final int FOOD = 13;

        @Override
        public String id() {
            return "back_when_ai_app_talks_comes_back_as_it_went";
        }

        @Override
        public String claim() {
            return "Put away at 200 seconds, hurt and hungry, with a named item in its pack: the AI app's next wait"
                    + " call brings the same companion back beside its owner, at the same health and food, the named"
                    + " item in its slot, one of each kit piece, one body, every item as before; the app is told once,"
                    + " on that call, with an event that says they left for its silence and their jobs were dropped";
        }

        @Override
        @SuppressWarnings("unchecked")
        void play() throws Exception {
            holdTyped();
            int heard = heardCount(owner);
            DemoCompanion companion = onMain(() -> owner.companion());
            Location stood = onMain(() -> companion.body().getLocation());
            ItemStack kept = PutAwayChecks.named();
            onMain(() -> {
                companion.pack().getInventory().setItem(NAMED_SLOT, kept);
            });
            // The 200 seconds run on the game's own ticks too: a companion that is hurt and hungry, with food, eats and
            // heals before it goes. So the food is taken out of its pack first, and named, and it is hurt and hungry
            // as late as it can be: just before the last 80 seconds. What counts is that it returns as it LEFT.
            Map<Material, Integer> taken = onMain(() -> takeFoodOut(companion));
            Map<String, Integer> items = itemsOf(companion, stood);
            double[] leftWith = new double[2];
            putAwayAtTheCount(() -> {
                try {
                    onMain(() -> {
                        companion.body().setHealth(HEALTH);
                        companion.hunger().set(FOOD, 0.0F);
                    });
                    leftWith[0] = onMain(() -> companion.body().getHealth());
                    leftWith[1] = onMain(() -> (double) companion.hunger().foodLevel());
                } catch (Exception unreadable) {
                    throw new IllegalStateException(unreadable);
                }
            });
            expect(leftWith[0] < 20.0 && leftWith[1] < 20.0, "it was not hurt and hungry as it left: " + leftWith[0]
                    + " health, " + leftWith[1] + " food");
            seen.add("food taken out of the pack first: " + taken + "; left with health " + leftWith[0] + ", food "
                    + leftWith[1]);
            expectEqual(items, itemsOf(companion, stood), "every item there is, once put away");
            Map<String, Object> event = nextEventOrNull();
            expect(event != null, "three wait calls after the leave brought no event");
            if (event != null) {
                expectEqual("returned", event.get("kind"), "the event's kind");
                expectEqual("ai_app_silent", event.get("left_because"), "why it says they left");
                expectEqual(true, event.get("jobs_dropped"), "jobs dropped");
                Map<String, Object> snapshot = (Map<String, Object>) event.get("snapshot");
                Map<String, Object> shown = (Map<String, Object>) snapshot.get("companion");
                expectEqual("alive".equals(shown.get("state")), event.get("beside_owner"),
                        "beside_owner, as the snapshot's state " + shown.get("state") + " says");
                seen.add("told once: " + event.get("kind") + ", beside_owner " + event.get("beside_owner")
                        + ", state " + shown.get("state"));
            }
            until(() -> bodyStands(companion), BODY_LIMIT_SECONDS, "no body stood beside the owner in time");
            onMain(() -> {
                expect(owner.companion() == companion, "another companion came");
                expectEqual(leftWith[0], companion.body().getHealth(), "its health, as it left");
                expectEqual((int) leftWith[1], companion.hunger().foodLevel(), "its food, as it left");
                expectEqual(kept, companion.pack().getInventory().getItem(NAMED_SLOT), "the named item's slot");
                double away = companion.body().getLocation().distance(owner.player.asPlayer().getLocation());
                expect(away <= 16.0, Checks.fmt("it stands %.1f blocks from its owner", away));
            });
            onMain(() -> {
                for (Material piece : List.of(Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS,
                        Material.IRON_BOOTS, Material.IRON_SWORD, Material.SHIELD)) {
                    expectEqual(1, countOf(companion, piece), piece + " in the pack");
                }
            });
            expectEqual(1L, bodiesNearTheOwner(), "bodies of theirs alive");
            expectEqual(items, itemsOf(companion, stood), "every item there is, once back");
            List<String> told = lines(heard);
            expect(told.contains(PutAwayChecks.LEFT_LINE), "the owner was not told they left: " + told);
            expectEqual(1L, told.stream().filter(BACK_LINE::equals).count(), "times the owner heard it is back");
            expect(told.stream().noneMatch(line -> line.contains("too far away")), "the owner heard " + told);
            expect(nextEventOrNull() == null, "the AI app was told a second time");
            seen.add("back as it went; the owner heard " + lines(heard));
        }

        /** Every edible item out of the pack, counted by kind: what the companion could eat while it waited. */
        private static Map<Material, Integer> takeFoodOut(DemoCompanion companion) {
            Map<Material, Integer> taken = new java.util.TreeMap<>();
            org.bukkit.inventory.Inventory pack = companion.pack().getInventory();
            for (int slot = 0; slot < pack.getSize(); slot++) {
                ItemStack item = pack.getItem(slot);
                if (item != null && item.getType().isEdible() && !CompanionPack.isMarker(item)) {
                    taken.merge(item.getType(), item.getAmount(), Integer::sum);
                    pack.setItem(slot, null);
                }
            }
            return taken;
        }

        private static int countOf(DemoCompanion companion, Material type) {
            int count = 0;
            for (ItemStack item : companion.pack().getInventory()) {
                count += item != null && item.getType() == type && !CompanionPack.isMarker(item) ? item.getAmount() : 0;
            }
            return count;
        }
    }

    /** What a check of its own staged: a loop, and a demo whose companions' bodies do not go while told not to. */
    private static final class StillLeavingBringsNothing extends TalkCheck {
        private volatile boolean bodiesStay = true;
        private DemoMode staged;
        private Arena arena;
        private final List<String> eventLog = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public String id() {
            return "back_when_ai_app_talks_while_still_leaving_brings_nothing";
        }

        @Override
        public String claim() {
            return "A companion whose body will not go out of the world is leaving: the AI app's contact then asks for"
                    + " nothing, it stays leaving, one body, nobody told it is back; once it is put away, that earlier"
                    + " contact does not bring it back, and the next one does";
        }

        @Override
        void setUp(Arena arena) {
            this.arena = arena;
            MemberMaker<PlayerOwner, DemoCompanion> maker = new MemberMaker<>() {
                @Override
                public DemoCompanion make(OwnerSeat<PlayerOwner> seat) {
                    return new DemoCompanion(arena.held, arena.beds, DemoMode.COMPANION_NAME, new SeatedOwner(seat),
                            eventLog::add, StillLeavingBringsNothing.this::watched);
                }

                @Override
                public Optional<Replacement<DemoCompanion>> makeInPlaceOf(OwnerSeat<PlayerOwner> seat,
                                                                          DemoCompanion old) {
                    return Optional.empty();
                }
            };
            staged = DemoMode.onTheShadowWithAnyMaker(JavaPlugin.getPlugin(SpikePlugin.class), maker,
                    own.started.companions(), CompanionSettings.DEFAULTS, InstantSource.system(),
                    CheckRecordFolders.fresh());
            ending.onEnd(() -> {
                bodiesStay = false;
                staged.removeAll();
            });
            owner = AiOrderChecks.TypedScene.joined(arena, staged, StandInPlayer.NAME);
        }

        private BodyMaker<MannequinBody> watched(BodyMaker<MannequinBody> usual) {
            return at -> new MannequinBody(arena.track(usual.make(at).mannequin()), arena.held) {
                @Override
                public void takeOutOfTheWorld() {
                    if (bodiesStay) {
                        throw new IllegalStateException(id());
                    }
                    super.takeOutOfTheWorld();
                }
            };
        }

        @Override
        void everyTick(int tick) {
            staged.tick();
        }

        @Override
        boolean companionHere() throws Exception {
            return onMain(() -> owner.companion() != null && !staged.isPutAway(owner.player.id()));
        }

        @Override
        void play() throws Exception {
            holdTyped();
            DemoCompanion companion = onMain(() -> owner.companion());
            call("wait_for_event", Map.of());
            clock.advance(120);
            clock.advance(80);
            until(() -> onMainQuietly(() -> staged.isLeaving(owner.player.id())), 15,
                    "the companion was not leaving within 15 seconds of 200");
            call("get_status", Map.of());
            call("wait_for_event", Map.of());
            quietly();
            quietly();
            expect(onMain(() -> staged.isLeaving(owner.player.id())), "it was not still leaving after the contact");
            expect(onMain(() -> staged.isPutAway(owner.player.id())) == false, "it was put away with its body in");
            expect(onMain(() -> owner.companion()) == companion, "another companion");
            bodiesStay = false;
            until(() -> onMainQuietly(() -> staged.isPutAway(owner.player.id())), 15,
                    "it was not put away once it could");
            quietly();
            quietly();
            expect(onMain(() -> staged.isPutAway(owner.player.id())), "the earlier contact brought it back");
            expect(onMain(() -> companion.body()) == null, "it has a body again before a contact");
            call("get_status", Map.of());
            until(() -> bodyStands(companion), BODY_LIMIT_SECONDS, "the next contact did not bring it back");
            expectEqual(1L, bodiesNearTheOwner(), "bodies of theirs alive");
            seen.add("still leaving: contact asked nothing; put away: the next contact brought it back");
        }

        private boolean onMainQuietly(java.util.concurrent.Callable<Boolean> work) {
            try {
                return onMain(work);
            } catch (Exception unreadable) {
                return false;
            }
        }
    }

    /** Two companions put away: a contact names nobody, so it brings none; each owner's {@code come} works. */
    private static final class TwoPutAwayBringNone extends TalkCheck {
        private AiOrderChecks.TypedScene second;

        @Override
        public String id() {
            return "back_when_ai_app_talks_with_two_put_away_brings_none";
        }

        @Override
        public String claim() {
            return "Two companions of two owners, both put away: wait_for_event and get_status calls bring back neither"
                    + " over more than two runs of the loop's own second; each owner's /companion come then brings back"
                    + " their own, one body each";
        }

        @Override
        void setUp(Arena arena) {
            owner = AiOrderChecks.TypedScene.joined(arena, own.demo, StandInPlayer.NAME, 0);
            second = AiOrderChecks.TypedScene.joined(arena, own.demo, "stand-in-two", 4);
        }

        @Override
        boolean companionHere() throws Exception {
            return !onMain(() -> own.demo.isPutAway(owner.player.id()) && own.demo.isPutAway(second.player.id()));
        }

        @Override
        void play() throws Exception {
            until(() -> bodyOf(owner) && bodyOf(second), 15, "the companions had no bodies within 15 seconds");
            DemoCompanion first = onMain(() -> owner.companion());
            DemoCompanion other = onMain(() -> second.companion());
            Location firstStood = onMain(() -> first.body().getLocation());
            Location otherStood = onMain(() -> other.body().getLocation());
            Map<String, Integer> items = bothItems(firstStood, otherStood);
            onMain(() -> own.demo.leaveFor(owner.player.id()) && own.demo.leaveFor(second.player.id()));
            until(() -> !companionHereQuietly(), 15, "both were not put away within 15 seconds");
            call("get_status", Map.of());
            call("wait_for_event", Map.of());
            quietly();
            quietly();
            expect(!companionHere(), "a contact brought one of them back");
            expect(onMain(() -> first.body()) == null, "the first one has a body");
            expect(onMain(() -> other.body()) == null, "the second one has a body");
            expectEqual(items, bothItems(firstStood, otherStood), "every item there is, after the contacts");
            onMain(() -> owner.type("come"));
            onMain(() -> second.type("come"));
            until(() -> bodyStands(first) && bodyStands(other), BODY_LIMIT_SECONDS, "come did not bring both back");
            expectEqual(items, bothItems(firstStood, otherStood), "every item there is, once both are back");
            seen.add("two put away: two contacts and two runs of the second brought none; come brought each back");
        }

        private boolean bodyOf(AiOrderChecks.TypedScene scene) {
            try {
                return onMain(() -> scene.companion() != null && scene.companion().body() != null);
            } catch (Exception notYet) {
                return false;
            }
        }

        private boolean companionHereQuietly() {
            try {
                return companionHere();
            } catch (Exception unreadable) {
                return true;
            }
        }

        private Map<String, Integer> bothItems(Location firstStood, Location otherStood) throws Exception {
            return onMain(() -> new ItemCount().with(owner.companion()).with(second.companion())
                    .with(owner.player.asPlayer()).with(second.player.asPlayer())
                    .lyingRound(List.of(firstStood, otherStood), Set.of()).amounts());
        }
    }

    /**
     * {@code /companion come} and a contact's request on the same server tick: the first returns it and the second
     * finds it here, so one body. In both orders; the contact is the loop's own notice, on the main thread.
     */
    private static final class SameTick extends TalkCheck {
        private final boolean comeFirst;

        SameTick(boolean comeFirst) {
            this.comeFirst = comeFirst;
        }

        @Override
        public String id() {
            return comeFirst ? "back_when_ai_app_talks_same_tick_come_then_contact_is_one_body"
                    : "back_when_ai_app_talks_same_tick_contact_then_come_is_one_body";
        }

        @Override
        public String claim() {
            return "Put away, then /companion come and the AI app's contact with the loop's second in one server tick, "
                    + (comeFirst ? "come first" : "the contact first") + ": the same companion, one body in all, every"
                    + " item as before, the owner told it is back once, the AI app told once";
        }

        @Override
        void play() throws Exception {
            holdTyped();
            DemoCompanion companion = onMain(() -> owner.companion());
            Location stood = onMain(() -> companion.body().getLocation());
            Map<String, Integer> items = itemsOf(companion, stood);
            putAwayAtTheCount();
            int heard = heardCount(owner);
            onMain(() -> {
                loop().heardFrom();
                if (comeFirst) {
                    owner.type("come");
                    expect(!own.demo.isPutAway(owner.player.id()), "come did not return it");
                    loop().askWhetherToReturn();
                } else {
                    loop().askWhetherToReturn();
                    expect(!own.demo.isPutAway(owner.player.id()), "the contact's request did not return it");
                    owner.type("come");
                }
            });
            until(() -> bodyStands(companion), BODY_LIMIT_SECONDS, "no body stood beside the owner in time");
            quietly();
            expect(onMain(() -> owner.companion()) == companion, "another companion");
            expectEqual(1L, bodiesNearTheOwner(), "bodies of theirs alive");
            expectEqual(items, itemsOf(companion, stood), "every item there is, once back");
            expectEqual(1L, lines(heard).stream().filter(BACK_LINE::equals).count(),
                    "times the owner heard it is back");
            Map<String, Object> event = nextEventOrNull();
            expect(event != null && "returned".equals(event.get("kind")), "the AI app was not told: " + event);
            expect(nextEventOrNull() == null, "the AI app was told twice");
            seen.add("same tick, " + (comeFirst ? "come first" : "contact first") + ": one body, told once");
        }

        private dev.hallonia.spike.core.loop.Loop loop() {
            return own.loop().loop();
        }
    }
}
