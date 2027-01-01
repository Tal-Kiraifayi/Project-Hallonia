package dev.hallonia.spike.paper;

import dev.hallonia.spike.paper.errand.CraftErrand;
import dev.hallonia.spike.paper.errand.RecipeBook;
import dev.hallonia.spike.paper.owner.GameLimits;
import dev.hallonia.spike.paper.work.Errand;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;

/**
 * The protection of the world's spawn holds for a companion as for its owner (the owner's answer of 2026-12-31:
 * "companions follow the same limits as players near spawn"). That the rule is the game's own is asked of the game;
 * what a job does with a no is shown at a crafting table here and at a tree in {@link ProtectedBlockChecks}. Written
 * to fail on the code before the change. Tested in server run 188 (GitHub run 53145179547 at 45427a29), five of five.
 */
final class SpawnProtectionChecks {
    private SpawnProtectionChecks() {
    }

    static List<Check> all() {
        return List.of(new AnswersAsTheGame(), new CraftingTableIsNotUsed());
    }

    /**
     * One tick, on the server's thread, from putting the operators on the list to taking them off: no other check runs
     * in between, so none sees them. The server's own radius is used and not changed.
     */
    private static final class AnswersAsTheGame implements Check {
        @Override
        public String id() {
            return "spawn_protection_answers_as_the_games_own_rule";
        }

        @Override
        public String claim() {
            return "Round the server's own spawn, with its own radius: for the columns at, one inside and one outside"
                    + " the edge on every side, the corners among them, and for the same columns in another world, we"
                    + " say \"protected\" exactly where the game's own rule does, for a player who is no operator and"
                    + " for one who is; the list of operators is then as it was";
        }

        @Override
        public int timeoutTicks() {
            return 5;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Check.Outcome tick(Arena arena, int tick) {
            int radius = Bukkit.getSpawnRadius();
            if (radius <= 0) {
                return Check.Outcome.fail("cannot stage: the server protects no spawn, its radius is " + radius);
            }
            World world = Bukkit.getServer().getRespawnWorld();
            World other = Bukkit.getWorlds().stream().filter(each -> !each.equals(world)).findFirst().orElseThrow();
            Location spawn = world.getSpawnLocation();
            RealPlayer.Login login = RealPlayer.Login.of("spawnlimits");
            Predicate<Block> game = RealPlayer.spawnProtectionFor(login, world);
            StandInPlayer player = new StandInPlayer(spawn);
            GameLimits ours = new GameLimits(player.asPlayer());
            List<Block> here = columnsRound(world, spawn, radius);
            List<Block> elsewhere = columnsRound(other, spawn, radius);
            List<String> wrong = new ArrayList<>();
            long refused;
            Set<UUID> before = operators();
            OfflinePlayer someoneElse = Bukkit.getOfflinePlayer(UUID.randomUUID());
            OfflinePlayer self = Bukkit.getOfflinePlayer(login.id());
            try {
                someoneElse.setOp(true);
                compare("no operator", here, game, ours, wrong);
                compare("no operator, another world", elsewhere, game, ours, wrong);
                refused = here.stream().filter(ours::isSpawnProtected).count();
                self.setOp(true);
                player.asPlayer().setOp(true);
                compare("an operator", here, game, ours, wrong);
            } finally {
                try {
                    someoneElse.setOp(false);
                } finally {
                    self.setOp(false);
                }
            }
            boolean putBack = operators().equals(before);
            long inside = here.stream().filter(block -> Math.abs(block.getX() - spawn.getBlockX()) <= radius
                    && Math.abs(block.getZ() - spawn.getBlockZ()) <= radius).count();
            String detail = Checks.fmt("radius %d; %d of %d columns protected, %d expected; answers that differ from"
                    + " the game's: %s; the list of operators as before: %s", radius, refused, here.size(), inside,
                    wrong, putBack);
            return new Check.Outcome(wrong.isEmpty() && refused == inside && putBack, detail);
        }

        private static void compare(String who, List<Block> blocks, Predicate<Block> game, GameLimits ours,
                                    List<String> wrong) {
            for (Block block : blocks) {
                if (game.test(block) != ours.isSpawnProtected(block)) {
                    wrong.add(who + " at " + block.getX() + " " + block.getZ() + ": the game says "
                            + game.test(block));
                }
            }
        }

        private static List<Block> columnsRound(World world, Location spawn, int radius) {
            Set<Integer> away = new TreeSet<>();
            for (int far : new int[] {0, radius - 1, radius, radius + 1}) {
                away.add(far);
                away.add(-far);
            }
            List<Block> columns = new ArrayList<>();
            for (int dx : away) {
                for (int dz : away) {
                    columns.add(world.getBlockAt(spawn.getBlockX() + dx, spawn.getBlockY(), spawn.getBlockZ() + dz));
                }
            }
            return columns;
        }

        private static Set<UUID> operators() {
            return Bukkit.getOperators().stream().map(OfflinePlayer::getUniqueId).collect(Collectors.toSet());
        }
    }

    private static final class CraftingTableIsNotUsed extends ProtectedBlockChecks.JudgedCheck {
        private static final int RADIUS = 5;
        private static final int PLANKS = 3;
        private static final int STICKS = 2;
        private Block table;

        @Override
        public String id() {
            return "crafting_table_in_spawn_protection_is_not_used";
        }

        @Override
        public String claim() {
            return "A wooden pickaxe asked for where the only crafting table stands on the last protected column round"
                    + " the spawn and the owner is no operator: nothing is made, the 3 planks and 2 sticks are still in"
                    + " the pack, and the owner reads one line, \"Ranger may not use the crafting table here: this"
                    + " place is protected, or you may not build here.\"";
        }

        @Override
        int wanted() {
            return 1;
        }

        @Override
        Errand errand() {
            return new CraftErrand("wooden_pickaxe", wanted(), RecipeBook.ofServer());
        }

        @Override
        void scene(Arena arena) {
            arena.block(1, 1, 3, Material.CRAFTING_TABLE);
            table = blockAt(arena, 1, 1, 3);
            startJudged(arena);
            player.isOn(ServerWithItsSpawnAt.protecting(table.getRelative(RADIUS, 0, 0), RADIUS));
            give(Material.OAK_PLANKS, PLANKS);
            give(Material.STICK, STICKS);
        }

        @Override
        Check.Outcome judge(Arena arena) {
            return judged(inPack(Material.WOODEN_PICKAXE) == 0 && inPack(Material.OAK_PLANKS) == PLANKS
                            && inPack(Material.STICK) == STICKS
                            && toldOnly("Ranger may not use the crafting table here: this place is protected, or you"
                            + " may not build here."),
                    Checks.fmt("in the pack %d pickaxes, %d planks, %d sticks", inPack(Material.WOODEN_PICKAXE),
                            inPack(Material.OAK_PLANKS), inPack(Material.STICK)));
        }

        @Override
        void tidyUp(Arena arena) {
            super.tidyUp(arena);
            table.setType(Material.AIR);
        }
    }
}
