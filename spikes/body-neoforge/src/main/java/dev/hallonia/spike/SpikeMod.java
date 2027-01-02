package dev.hallonia.spike;

import com.mojang.logging.LogUtils;
import dev.hallonia.spike.core.CompanionSession;
import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.HeldBodies;
import dev.hallonia.spike.core.JoinLines;
import dev.hallonia.spike.core.JoinRule;
import dev.hallonia.spike.core.KnownError;
import dev.hallonia.spike.core.LevelledLog;
import dev.hallonia.spike.core.SessionCompanion;
import dev.hallonia.spike.core.SessionListener;
import dev.hallonia.spike.core.SessionListeners;
import dev.hallonia.spike.core.SessionLog;
import dev.hallonia.spike.core.SessionWords;
import java.time.InstantSource;
import java.util.List;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/**
 * Throwaway spike: proves or disproves the companion body claims on a headless dedicated server. Started with
 * {@code -Dhallonia.spike.mode=checks} it runs the headless checks and stops the server. Started with
 * {@code -Dhallonia.spike.mode=demo} it is the play start: one companion for each player who joins
 * ({@link CompanionSession}, driven by {@link DemoEvents}), and the rule that keeps a companion's body out of a level
 * unless the mod made it ({@link BodyEntry}). Both modes register that rule. With anything else, or nothing, it does
 * nothing and logs one line saying so: the checks build their arenas in the overworld and stop the server, which must
 * never happen to a world by a slip of the keyboard. The same switch and values as the Paper plugin's
 * {@code SpikePlugin}, which with nothing given makes its normal start (docs/design/normal-start.md). Which Gradle
 * task sets which value is in the README.
 *
 * <p>The AI loop (Epic 0, S0.2.1) is on Paper only. Its notes for this side:
 *
 * @platform.neoforge ai-loop-start: Not built: the AI loop runs on Paper only in Epic 0 (decision 6); see
 *     docs/neoforge-postponed-features.md, feature 2. The listener and JSON code are free of Paper types, so they move
 *     as they are; the mod would open them on the server-started event and close them on server-stopping.
 * @platform.neoforge ai-loop-clock: Not built: the AI loop runs on Paper only in Epic 0 (decision 6); see
 *     docs/neoforge-postponed-features.md, feature 2. Whether the AI has gone, then E-06 row 13's question, would be
 *     asked every 20th server tick from the ServerTickEvent the mod already listens to, on the server thread.
 * @platform.neoforge ai-leave: Not built: the AI loop runs on Paper only in Epic 0 (decision 6); see
 *     docs/neoforge-postponed-features.md, feature 2. Putting a companion away while its owner is still on the server
 *     would be the session's own ({@link CompanionSession#putAway}); the mod's companion shuts its pack for
 *     it and ends its meal.
 * @platform.neoforge ai-return: Not built: the AI loop runs on Paper only in Epic 0 (decision 6); see
 *     docs/neoforge-postponed-features.md, feature 2. A companion put away is brought back by the session's own
 *     {@link CompanionSession#comeBack}, as the AI app's contact asks for it; the mod has no AI loop to ask.
 * @platform.neoforge ai-loop-settings: Not built: the AI loop runs on Paper only in Epic 0 (decision 6); see
 *     docs/neoforge-postponed-features.md, feature 2, and feature 6 for the settings record. The core's record takes a
 *     plain map; a NeoForge configuration file would fill it.
 * @platform.neoforge main-thread-hand-off: Not built: the AI loop runs on Paper only in Epic 0 (decision 6); see
 *     docs/neoforge-postponed-features.md, feature 2. The server's own executor would run the work on its main thread.
 * @platform.neoforge main-thread-guard: Not built: the AI loop runs on Paper only in Epic 0 (decision 6). The server
 *     says whether the calling thread is its own (isSameThread, which MinecraftServer has from BlockableEventLoop; read
 *     in the 26.3 game jar), which the guard would ask.
 * @platform.neoforge ai-loop-snapshot: Not built: the AI loop runs on Paper only in Epic 0 (decision 6); see
 *     docs/neoforge-postponed-features.md, feature 2. It needs the reads behind a snapshot, which F0.4 lifts into
 *     ports.
 * @platform.neoforge ai-loop-tool-list: Not built: the AI loop runs on Paper only in Epic 0 (decision 6); see
 *     docs/neoforge-postponed-features.md, feature 2. The mod jar would carry the same data file as a resource.
 * @platform.neoforge companion-ask: Not built: /companion ask is Paper only for now (Epic 0 design, S0.2.2). It would
 *     be a word more of the mod's Brigadier command ({@link CompanionCommands}) and take its words as a greedy string
 *     argument.
 * @platform.neoforge ai-loop-decision-log: Not built: the AI loop runs on Paper only in Epic 0 (decision 6). A mod has
 *     no plugin data folder; the day files would go in a folder of the mod's own under the server folder, written the
 *     same way, as the core makes every line.
 * @platform.neoforge ai-loop-orders: Not built: the AI loop runs on Paper only in Epic 0 (decision 6). The mod's typed
 *     orders, follow and hold, reach the companion by SessionCompanion#order; the AI's would do the same, on the server
 *     thread the server's executor hands work to.
 */
@Mod(value = SpikeMod.MOD_ID, dist = Dist.DEDICATED_SERVER)
public final class SpikeMod {
    static final String MOD_ID = "hallonia_spike";
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The server's log as the demo's parts have it: what one threw is an error there, with its stack trace. */
    private static final SessionLog LOG = new LevelledLog(LOGGER::info, LOGGER::warn,
            (line, trouble) -> LOGGER.error(line, trouble));
    private static final String MODE_PROPERTY = "hallonia.spike.mode";
    private static final String DEMO = "demo";
    /** The play start's companions' name and its session's log line prefix. */
    private static final String COMPANION_NAME = "Ranger";
    private static final String DEMO_LINE_PREFIX = "SPIKE|demo|";
    private static final String CHECKS = "checks";
    /** The ids of the companion bodies held on this server: the mod runs on a dedicated server, one per process. */
    private static final HeldBodies HELD_BODIES = new HeldBodies();
    private static SpikeRun run;

    /**
     * Reads the mode once, as the mod loads, and registers what that mode needs, and the packs' attachment in every
     * mode: NeoForge drops a player's attachment it has no type for, and with it a pack, at their next save.
     */
    public SpikeMod(IEventBus modBus) {
        registerPacks(modBus);
        String mode = System.getProperty(MODE_PROPERTY, "");
        switch (mode) {
            case DEMO -> startDemo(modBus);
            case CHECKS -> startChecks(modBus);
            case ServerTimeMobsRun.MODE -> startServerTimeMobs(modBus);
            default -> {
                LOGGER.error("SPIKE|not started: -D{} must be \"{}\", \"{}\" or \"{}\" and was \"{}\". Nothing in"
                        + " any world was touched.", MODE_PROPERTY, DEMO, CHECKS, ServerTimeMobsRun.MODE, mode);
                LOGGER.error(KnownError.START_MODE.line());
            }
        }
    }

    private static void registerPacks(IEventBus modBus) {
        DeferredRegister<AttachmentType<?>> types =
                DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MOD_ID);
        types.register("companion_pack", () -> CompanionPack.ON_ITS_OWNER);
        types.register(modBus);
    }

    /**
     * The entry rule, the summon's refusal, the rule that a companion tramples no farmland, the session's four
     * handlers, the owners' clicks on doors and on their companions, their two commands, what a dispenser puts on a
     * companion, what of a saved pack could not be read, the monsters' hunting goal and the mannequin's attack damage,
     * which a companion's strike reads, and nothing else. It says that it has started once the server has, as only then
     * the attack damage can be read back.
     */
    private static void startDemo(IEventBus modBus) {
        registerBodyEntry();
        registerSummonRefusal();
        registerFarmlandRule();
        SessionWords words = new SessionWords(COMPANION_NAME, DEMO_LINE_PREFIX, JoinLines::welcome);
        CompanionDoors doors = RunningServer.doors(LOG);
        CompanionPacks packs = new CompanionPacks(COMPANION_NAME, LOG);
        SessionListener<ModOwner, SessionCompanion<MannequinBody>> parts =
                new SessionListeners<>(List.of(doors, new CompanionFights(LOG), packs));
        DemoEvents events = new DemoEvents(new CompanionSession<>(words,
                SessionCompanion.maker(words, name -> RunningServer.makerFor(name, HELD_BODIES), RunningServer.ground(),
                        RunningServer.turns(), (MannequinBody body) -> {
                        }, RunningServer::returnFor, LOG),
                new JoinRule(CompanionSettings.DEFAULTS, InstantSource.system()), parts, LOG,
                CompanionSettings.DEFAULTS.secondLoginWait(), InstantSource.system()), doors, packs, LOG);
        NeoForge.EVENT_BUS.addListener(events::onLogin);
        NeoForge.EVENT_BUS.addListener(events::onLogout);
        NeoForge.EVENT_BUS.addListener(events::onServerTick);
        NeoForge.EVENT_BUS.addListener(events::onServerStopping);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PlayerInteractEvent.RightClickBlock.class,
                doors::onClick);
        NeoForge.EVENT_BUS.addListener(packs::onRightClick);
        NeoForge.EVENT_BUS.addListener(packs::onPutOn);
        NeoForge.EVENT_BUS.addListener(new CompanionCommands(events.session()::companionOf)::onRegister);
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, ServerTickEvent.Post.class,
                tick -> packs.tellWhatCouldNotBeRead());
        NeoForge.EVENT_BUS.addListener(new MobHunting(LOG)::onEntityJoinLevel);
        modBus.addListener(SpikeMod::giveMannequinAttackDamage);
        NeoForge.EVENT_BUS.addListener(SpikeMod::onDemoServerStarted);
    }

    private static void onDemoServerStarted(ServerStartedEvent event) {
        LOGGER.info("SPIKE|demo|started: registered entity join level (the companion body's entry rule, and the goal"
                + " that has monsters hunt a companion), command (a summon with the companion's tag refused before it"
                + " runs), player logged in, player logged out, server tick post, server stopping, right click block"
                + " (which doors an owner opens), entity interact (an owner opens their companion's pack), vanilla game"
                + " event (armour a dispenser puts on a companion goes into its pack), farmland trample (a companion"
                + " tramples none) and register commands (/companion"
                + " follow and /companion hold);"
                + " a player who joins gets one companion, Ranger; {}",
                attackDamageReadBack());
    }

    /** What the game has for every mannequin, read from its type and not from what was registered here. */
    static String attackDamageReadBack() {
        AttributeSupplier mannequin = DefaultAttributes.getSupplier(EntityTypes.MANNEQUIN);
        return mannequin.hasAttribute(Attributes.ATTACK_DAMAGE)
                ? "a mannequin's attack damage reads " + mannequin.getBaseValue(Attributes.ATTACK_DAMAGE)
                : "a mannequin has no attack damage, so a companion cannot strike";
    }

    private static void startChecks(IEventBus modBus) {
        registerBodyEntry();
        registerSummonRefusal();
        registerFarmlandRule();
        modBus.addListener(SpikeMod::giveMannequinAttackDamage);
        modBus.addListener(SpikeMod::giveMannequinFollowRange);
        NeoForge.EVENT_BUS.addListener(SpikeMod::onServerTick);
        NeoForge.EVENT_BUS.addListener(SpikeMod::onEntityJoinLevel);
    }

    /**
     * The server-time measurement of step 3 (issue #177, S0.5.4), asked for by the Gradle run {@code runServerTimeMobs}
     * alone: the play start's three rules (the body's entry, the summon's refusal and the mannequin's attack damage,
     * which a companion's strike reads) and the run's two tick listeners; no check, no session of the play start, and
     * no hunting goal but the run's own. It stops the server when it is done, as the checks do.
     */
    private static void startServerTimeMobs(IEventBus modBus) {
        registerBodyEntry();
        registerSummonRefusal();
        modBus.addListener(SpikeMod::giveMannequinAttackDamage);
        ServerTimeMobsRun.register(HELD_BODIES);
    }

    /** At a priority above the default, so that a refused entity reaches no other listener ({@link BodyEntry}). */
    private static void registerBodyEntry() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, EntityJoinLevelEvent.class,
                new BodyEntry(HELD_BODIES)::onEntityJoinLevel);
    }

    /** A summon of a mannequin with the companion's tag, refused before it runs ({@link SummonRefusal}). */
    private static void registerSummonRefusal() {
        NeoForge.EVENT_BUS.addListener(SummonRefusal::onCommand);
    }

    /** A companion's body tramples no farmland ({@link FarmlandRule}). */
    private static void registerFarmlandRule() {
        NeoForge.EVENT_BUS.addListener(FarmlandRule::onTrample);
    }

    /**
     * A mannequin has no attack damage in vanilla; this is the supported NeoForge way to add it. It lets a held weapon
     * count. The attribute is not marked syncable, so it is never sent to a client. Both modes register it, and the
     * play start reads it back ({@link #attackDamageReadBack}), as no check runs there.
     *
     * @platform.neoforge attack-attribute: EntityAttributeModificationEvent adds the attribute to the mannequin
     *     type once at startup. Tested on 26.3 in the checks (GitHub run 53082608062); in the play start not
     *     run yet: Hypothesis.
     */
    private static void giveMannequinAttackDamage(EntityAttributeModificationEvent event) {
        event.add(EntityTypes.MANNEQUIN, Attributes.ATTACK_DAMAGE);
    }

    /** Read by vanilla's nearest-entity sensor, which only the checks give a mannequin; not syncable either. */
    private static void giveMannequinFollowRange(EntityAttributeModificationEvent event) {
        event.add(EntityTypes.MANNEQUIN, Attributes.FOLLOW_RANGE);
    }

    /**
     * @platform.neoforge per-tick: A server tick event drives the checks here, and in the play start the session's
     *     companions, once a server tick after the levels have ticked (ServerTickEvent.Post, DemoEvents); not tested
     *     headless for the play start, whose played case comes with the join's. The movement input a companion's tick
     *     writes is read by the game in the body's next tick, as in the arena's walking checks, so no entity tick event
     *     is needed.
     */
    private static void onServerTick(ServerTickEvent.Post event) {
        if (run == null) {
            run = new SpikeRun(event.getServer(), Checks.all(HELD_BODIES));
        }
        run.tick();
    }

    /**
     * Level#addFreshEntity fires this as a projectile enters the level, so a check sees each launch (NeoForge's
     * EntityJoinLevelEvent Javadoc). The checks only read the event and never cancel it. An entity the body entry rule
     * refused does not reach this listener, which is at the default priority and skips a cancelled event.
     *
     * @platform.neoforge attack-seen: EntityJoinLevelEvent, which Level#addFreshEntity fires, passed to the running
     *     checks; a hunt check takes a projectile whose owner is its mob, while the mob's target is the mannequin, as
     *     that mob's attack. Tested on 26.3.
     */
    private static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (run != null) {
            run.entityJoined(event.getEntity());
        }
    }
}
