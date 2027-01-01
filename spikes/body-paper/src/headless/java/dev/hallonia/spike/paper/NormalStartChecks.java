package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.StartMode;
import dev.hallonia.spike.paper.items.Items;
import dev.hallonia.spike.paper.pack.CompanionPack;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Mannequin;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Owner decision of 2026-12-29 (relayed): in a normal start a new companion has empty hands and an empty pack, with no
 * iron kit, no bread, and no refill of bread later. A login with no record sets the pack to empty (owner ruling of
 * 2026-12-26: nothing doubled, which the kit used to do by replacing the pack). The set-up goes through the plugin's own
 * wiring for a normal start: the demo is made by {@link DemoMode#withSettingsFile} in {@link StartMode#NORMAL}, a
 * stand-in player joins it, and the maker for the login with no record is {@link DemoMode#companionsOf}.
 */
final class NormalStartChecks {
    private static final int LOOKS_AT = 150;
    private static final int PUT_IN_AT = 40;

    private NormalStartChecks() {
    }

    static List<Check> all() {
        return List.of(new NewCompanionHasNothing());
    }

    private static final class NewCompanionHasNothing implements Check {
        private DemoMode demo;
        private StandInPlayer player;
        private String atFirst = "";
        private String afterTheLogin = "";
        private boolean putIn;

        @Override
        public String id() {
            return "normal_start_new_companion_has_empty_hands_and_pack";
        }

        @Override
        public String claim() {
            return "A companion that joins in a normal start has nothing in its hands, on its body or in its pack, still"
                    + " has nothing after 150 ticks (no bread comes later), and a login with no record sets a pack with"
                    + " 3 dirt in it to empty";
        }

        @Override
        public int timeoutTicks() {
            return LOOKS_AT + 40;
        }

        @Override
        public void start(Arena arena) {
            SpikePlugin plugin = JavaPlugin.getPlugin(SpikePlugin.class);
            demo = DemoMode.withSettingsFile(plugin, arena.held, arena.beds, LoopCompanions.NONE,
                    new YamlConfiguration(), line -> { }, InstantSource.system(), CheckRecordFolders.fresh(),
                    RecordUse.LIVE, SavingSetting.PLAYERS_ARE_SAVED, StartMode.NORMAL);
            player = new StandInPlayer(arena.at(ScriptedCompanionCheck.OWNER_DX, 0, Arena.FACING_PLUS_X));
            Location bedSide = arena.at(ScriptedCompanionCheck.OWNER_DX + 2, 0, 90.0F);
            player.sleptIn(bedSide, bedSide);
            demo.onJoin(new PlayerJoinEvent(player.asPlayer(), Component.empty()));
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            demo.tick();
            DemoCompanion companion = demo.of(player.id());
            if (companion == null || companion.body() == null) {
                return null;
            }
            if (tick >= PUT_IN_AT && !putIn) {
                putIn = true;
                atFirst = whatIsHeld(companion);
                companion.pack().getInventory().setItem(0, new ItemStack(Material.DIRT, 3));
                DemoMode.companionsOf(JavaPlugin.getPlugin(SpikePlugin.class), arena.held, arena.beds,
                        StartMode.NORMAL).startsAnew(companion);
                afterTheLogin = whatIsHeld(companion);
            }
            if (tick < LOOKS_AT) {
                return null;
            }
            String later = whatIsHeld(companion);
            boolean pass = putIn && atFirst.isEmpty() && afterTheLogin.isEmpty() && later.isEmpty();
            String detail = "at the join: [" + atFirst + "]; after the login with no record: [" + afterTheLogin
                    + "]; at 150 ticks: [" + later + "]";
            demo.removeAll();
            return pass ? Outcome.pass(detail) : Outcome.fail(detail);
        }

        @Override
        public Outcome onTimeout(Arena arena) {
            demo.removeAll();
            return Outcome.fail("no companion with a body in time");
        }

        @Override
        public void onThrow(Arena arena) {
            if (demo != null) {
                demo.removeAll();
            }
        }

        /** Everything on the body and in the pack, by kind and amount, as one line; empty if there is nothing. */
        private static String whatIsHeld(DemoCompanion companion) {
            List<String> each = new ArrayList<>();
            Inventory pack = companion.pack().getInventory();
            for (int slot : CompanionPack.CARRIED_SLOTS) {
                ItemStack item = pack.getItem(slot);
                if (!Items.isNothing(item) && !CompanionPack.isMarker(item)) {
                    each.add(item.getAmount() + " " + item.getType());
                }
            }
            Mannequin body = companion.body();
            EntityEquipment worn = body.getEquipment();
            for (ItemStack item : List.of(worn.getHelmet(), worn.getChestplate(), worn.getLeggings(), worn.getBoots(),
                    worn.getItemInMainHand(), worn.getItemInOffHand())) {
                if (!Items.isNothing(item)) {
                    each.add("on the body: " + item.getAmount() + " " + item.getType());
                }
            }
            return String.join(", ", each);
        }
    }
}
