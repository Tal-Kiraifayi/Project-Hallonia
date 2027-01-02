package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.CompanionSettings;
import dev.hallonia.spike.core.OwnerPages;
import dev.hallonia.spike.core.Presence;
import dev.hallonia.spike.core.loop.LifeBook;
import dev.hallonia.spike.core.loop.Standstill;
import dev.hallonia.spike.paper.pack.CompanionPack;
import dev.hallonia.spike.paper.pack.LifeBookItem;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.WrittenBookContent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.BlockFace;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * The Book of Life as an item (its design, sections 5 and 6), over the game's own player ({@link RealPlayer}) and live
 * records: what "Done" in a copy keeps, and of whom; the copy taken from the pack's window; its renewal; and that
 * nobody buys it. What each check demands is the design's rule, not what a run gave. What makes each fail is named in
 * the README. Tested on Paper in server run 199 at a0906d39, 2027-01-01, 5 of 5 starts;
 * the log's reads were changed after that and need a new run.
 */
final class LifeBookChecks {
    private static final String HELLO = "Hello from the owner";

    private LifeBookChecks() {
    }

    static List<Check> all() {
        return List.of(new EventHandsOverThePages(), new OwnersPagesAreKeptAndCut(), new PagesAfterALoginAndARestart(),
                new AnotherPlayersAndForgedCopies(), new AStaleCopy(), new OpenedAsItIsRenewed(), new ASignedCopy(),
                new EmptiedByItsOwnerAlone(), new TheSlotNeverEmpties(),
                new RenewedOnceASecond(), new WhileItStandsStill(), new WantedByNobody(), new TheFullestChestFits(),
                new CompanionBookChecks.LifeBookDrawnFromTheLog());
    }

    /** A player whose first hotbar slot is in their hand, with what it takes to write in a book there. */
    private abstract static class BookCheck extends JoinChecks.JoinCheck {
        /** Longer than the server lets a client wait between two edits, 20 ticks, and than a renewal takes. */
        private static final int PAUSE = 25;
        final List<PlayerEditBookEvent> edits = new ArrayList<>();

        BookCheck(int number) {
            super(number);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onEdited(PlayerEditBookEvent event) {
            if (isMine(event.getPlayer())) {
                edits.add(event);
            }
        }

        final void hold(ItemStack item) {
            self().getInventory().setItem(0, item);
            self().getInventory().setHeldItemSlot(0);
        }

        final List<String> held() {
            return LifeBookItem.pagesOf(self().getInventory().getItem(0));
        }

        final OwnerPages stored() {
            return reading().record().ownerPages();
        }

        /** A copy as the plugin makes it, with these pages for its owner's six. */
        static ItemStack copyOf(UUID ownerId, String... owners) {
            List<String> six = new ArrayList<>(List.of(owners));
            six.addAll(Collections.nCopies(OwnerPages.COUNT - six.size(), ""));
            return LifeBookItem.copyFor(ownerId, LifeBook.title(DemoMode.COMPANION_NAME),
                    LifeBook.pages(DemoMode.COMPANION_NAME, LifeBook.FromLog.nothingBut(List.of()),
                            new OwnerPages(six), CompanionSettings.DEFAULTS, LifeBook.PAGES_IN_A_COPY));
        }

        /** These pages with {@code text} on the page of this number, counted from 1. */
        static List<String> with(List<String> book, int page, String text) {
            List<String> changed = new ArrayList<>(book);
            changed.set(page - 1, text);
            return changed;
        }

        /** "Done" in the copy in hand, with {@code text} on this page; then until the event was seen, and a tick. */
        final List<Step> writes(int page, String text) {
            int[] before = new int[1];
            return List.of(ticks(PAUSE), doIt(() -> {
                before[0] = edits.size();
                player.editBookNow(0, with(held(), page, text));
            }), until(() -> edits.size() > before[0]), ticks(1));
        }

        /** Their client opens the copy in hand; what the server has there may be newer than what the client shows. */
        final void opens() {
            Bukkit.getPluginManager().callEvent(new PlayerInteractEvent(self(), Action.RIGHT_CLICK_AIR,
                    self().getInventory().getItem(0), null, BlockFace.SELF, EquipmentSlot.HAND));
        }

        /** The stored pages, and a copy in hand that has them. */
        final void has(String... owners) {
            pack().ownerPagesAre(OwnerPages.in(LifeBookItem.pagesOf(copyOf(login.id(), owners))));
            hold(copyOf(login.id(), owners));
        }

        /** What the owner wrote is in the pack, in the record and, if {@code inHand}, in the copy they hold. */
        final void expectPages(String when, boolean inHand, String... owners) {
            OwnerPages should = OwnerPages.in(LifeBookItem.pagesOf(copyOf(login.id(), owners)));
            expect(companion != null && pack().ownerPages().equals(should), when + ": the pack has "
                    + (companion == null ? "no companion" : pack().ownerPages()) + ", and should have " + should);
            expect(stored().equals(should), when + ": the record has " + stored() + ", and should have " + should);
            expect(!inHand || OwnerPages.in(held()).equals(should), when + ": the copy in hand has " + held());
        }
    }

    /** The Hypothesis of the design's section 5, asked of the game alone, with an item that is no copy of ours. */
    private static final class EventHandsOverThePages extends BookCheck {
        EventHandsOverThePages() {
            super(176);
        }

        @Override
        public String id() {
            return "life_book_edit_event_hands_over_the_pages";
        }

        @Override
        public String claim() {
            return "\"Done\" in a written book that holds a writable book's pages fires the event for an edited book;"
                    + " its new data, put on an item, have the new pages, and the game leaves the item as it was";
        }

        @Override
        List<Step> script() {
            List<String> before = List.of("one", "two");
            return oneAfterTheOther(
                    List.of(doIt(() -> hold(LifeBookItem.with(before, new ItemStack(Material.WRITTEN_BOOK))))),
                    writes(2, HELLO),
                    List.of(() -> {
                        PlayerEditBookEvent event = edits.getFirst();
                        List<String> found = LifeBookItem.pagesOf(LifeBookItem.of(event.getNewBookMeta()));
                        expect(found.equals(List.of("one", HELLO)), "the new data have " + found);
                        expect(LifeBookItem.pagesOf(LifeBookItem.of(event.getPreviousBookMeta())).equals(before),
                                "the data before are not the pages before");
                        expect(held().equals(before), "the game changed the item to " + held());
                        return verdict("one event, signing " + event.isSigning() + ", getPageCount "
                                + event.getNewBookMeta().getPageCount() + ", by the data " + found);
                    }));
        }
    }

    /** The template's rule for pages 4 to 9, the size guard of a page, and no text but plain text. */
    private static final class OwnersPagesAreKeptAndCut extends BookCheck {
        private List<String> before;

        OwnersPagesAreKeptAndCut() {
            super(177);
        }

        @Override
        public String id() {
            return "life_book_keeps_its_owners_pages_and_no_other";
        }

        @Override
        public String claim() {
            return "The owner writes on every page of a copy: pages 4 to 9 are in the record and the copy, with no"
                    + " formatting code or control character, cut at 14 lines and 1,024 bytes between two characters,"
                    + " with a line to them for each page cut; every other page is as the server writes it";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(ticks(25), doIt(() -> {
                hold(copyOf(login.id()));
                before = held();
                List<String> written = new ArrayList<>(Collections.nCopies(before.size(), "forged"));
                written.set(3, "hello \u00a7cred\u0007 you\ud800 ");
                written.set(4, "\u00e9".repeat(1024));
                written.set(5, "line\n".repeat(20));
                IntStream.range(6, 9).forEach(at -> written.set(at, ""));
                player.editBookNow(0, written);
            }), until(() -> !edits.isEmpty()), ticks(2), () -> {
                expectPages("written", true, "hello cred you", "\u00e9".repeat(512),
                        String.join("\n", Collections.nCopies(14, "line")));
                expect(held().subList(0, 3).equals(before.subList(0, 3))
                        && held().subList(9, held().size()).equals(before.subList(9, before.size())),
                        "the server's pages are " + held());
                List<String> told = player.told().stream().filter(line -> line.startsWith("Page ")).toList();
                expect(told.equals(List.of(LifeBook.cutLine(5), LifeBook.cutLine(6))), "the owner was told " + told);
                return verdict("the owner told " + told);
            }));
        }
    }

    /** They live in the record beside the pack: through a death, logins, a stop and a start, and a fresh companion. */
    private static final class PagesAfterALoginAndARestart extends BookCheck {
        PagesAfterALoginAndARestart() {
            super(178);
        }

        @Override
        public String id() {
            return "life_book_pages_after_a_death_a_login_and_a_restart";
        }

        @Override
        public String claim() {
            return "What the owner wrote is there while the companion is dead, after the next login, after the plugin's"
                    + " stop and start, and after /companion fresh";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(
                    List.of(until(this::hasABody), doIt(() -> hold(copyOf(login.id())))),
                    writes(4, HELLO),
                    List.of(doIt(() -> {
                        expectPages("written", true, HELLO);
                        companion.body().setHealth(0.0);
                    }), until(() -> companion.presence() == Presence.DEAD), ticks(2),
                            doIt(() -> expectPages("dead", true, HELLO))),
                    again(() -> expectPages("the next login", true, HELLO)),
                    List.of(doIt(() -> {
                        stopTheDemo.run();
                        putAtWork();
                    })),
                    again(() -> expectPages("the login after the restart", true, HELLO)),
                    List.of(until(this::hasABody), doIt(() -> companion = demo.makeFresh(self())), ticks(2), () -> {
                        expectPages("fresh", true, HELLO);
                        return verdict("the pages kept");
                    }));
        }
    }

    /** A copy of somebody else's book, a book that only looks like ours, and one whose mark is no text. */
    private static final class AnotherPlayersAndForgedCopies extends BookCheck {
        AnotherPlayersAndForgedCopies() {
            super(179);
        }

        @Override
        public String id() {
            return "life_book_takes_nothing_from_another_players_or_a_forged_copy";
        }

        @Override
        public String claim() {
            return "A player who writes in a copy of somebody else's book, in a book of the same name and pages without"
                    + " our mark, or in one whose mark is no text, changes no stored page, and no such book is renewed";
        }

        @Override
        List<Step> script() {
            ItemStack renamed = new ItemStack(Material.WRITTEN_BOOK);
            renamed.editMeta(meta -> meta.displayName(
                    Component.text(LifeBook.title(DemoMode.COMPANION_NAME))));
            ItemStack forged = new ItemStack(Material.WRITTEN_BOOK);
            forged.editMeta(meta -> meta.getPersistentDataContainer().set(new NamespacedKey("hallonia", "book"),
                    PersistentDataType.INTEGER, 1));
            List<String> theirs = LifeBookItem.pagesOf(copyOf(login.id(), "theirs"));
            return oneAfterTheOther(
                    isLeftAlone("somebody else's", copyOf(UUID.randomUUID(), "theirs")),
                    isLeftAlone("a book of the same name", LifeBookItem.with(theirs, renamed)),
                    isLeftAlone("one with another mark", LifeBookItem.with(theirs, forged)),
                    List.of(() -> verdict(edits.size() + " edits seen, nothing kept")));
        }

        private List<Step> isLeftAlone(String what, ItemStack book) {
            return oneAfterTheOther(List.of(doIt(() -> hold(book.clone()))), writes(5, HELLO), List.of(doIt(() -> {
                expectPages(what, false);
                expect(held().equals(LifeBookItem.pagesOf(book)), what + " is now " + held());
            })));
        }
    }

    /** A copy from a chest has older pages than the record. Its owner opens it, and it is renewed while they write. */
    private static final class AStaleCopy extends BookCheck {
        private List<String> asOpened;

        AStaleCopy() {
            super(180);
        }

        @Override
        public String id() {
            return "life_book_stale_copy_puts_no_old_page_back";
        }

        @Override
        public String claim() {
            return "An owner opens an old copy and writes on page 5, and the copy is renewed in their hand meanwhile:"
                    + " page 5 is kept, and page 4 stays as it was written since";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(ticks(25), doIt(() -> {
                pack().ownerPagesAre(OwnerPages.in(LifeBookItem.pagesOf(copyOf(login.id(), "new"))));
                hold(copyOf(login.id(), "old"));
                asOpened = held();
                opens();
            }), until(() -> held().get(3).equals("new")), doIt(() ->
                    player.editBookNow(0, with(asOpened, 5, HELLO))), until(() -> !edits.isEmpty()), ticks(1), () -> {
                expectPages("written in an old copy", true, "new", HELLO);
                return verdict("the pages " + stored());
            }));
        }
    }

    /** The same, but the server renews the copy before it hears that it was opened: the client shows the old one. */
    private static final class OpenedAsItIsRenewed extends BookCheck {
        private List<String> asOpened;

        OpenedAsItIsRenewed() {
            super(184);
        }

        @Override
        public String id() {
            return "life_book_opened_as_it_is_renewed_puts_no_old_page_back";
        }

        @Override
        public String claim() {
            return "An owner opens an old copy whose renewal is on its way to their client, and writes on page 5:"
                    + " page 5 is kept, and page 4 stays as it was written since";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(ticks(25), doIt(() -> {
                has("new");
                hold(copyOf(login.id(), "old"));
                asOpened = held();
            }), until(() -> held().get(3).equals("new")), doIt(() -> {
                opens();
                player.editBookNow(0, with(asOpened, 5, HELLO));
            }), until(() -> !edits.isEmpty()), ticks(2), () -> {
                expectPages("opened as it was renewed", true, "new", HELLO);
                return verdict("the pages " + stored());
            }));
        }
    }

    /** "Sign" in the editor: the game takes the writable pages out of the new data, so nothing of them can be read. */
    private static final class ASignedCopy extends BookCheck {
        ASignedCopy() {
            super(185);
        }

        @Override
        public String id() {
            return "life_book_signed_copy_empties_no_page";
        }

        @Override
        public String claim() {
            return "An owner who signs a copy is told that it can't be signed; their pages stay as they were, the copy"
                    + " in hand is no signed book, and what it would have become is not taken for the Book of Life";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(ticks(25), doIt(() -> {
                has("first", "second");
                player.signBookNow(0, with(held(), 5, HELLO), "signed");
            }), until(() -> !edits.isEmpty()), ticks(2), () -> {
                expectPages("signed", true, "first", "second");
                expect(player.told().stream().filter(line -> line.contains("can't be signed")).count() == 1,
                        "signed: the owner was told " + player.told());
                expect(!self().getInventory().getItem(0).hasData(DataComponentTypes.WRITTEN_BOOK_CONTENT),
                        "the copy in hand is signed");
                expect(LifeBookItem.ownerOf(LifeBookItem.of(edits.getFirst().getNewBookMeta())).isEmpty(),
                        "a signed copy is taken for the Book of Life");
                return verdict("the pages " + stored());
            }));
        }
    }

    /**
     * A page that had text is blank only after its owner took the text away. The client leaves out the blank pages at a
     * book's end, and a page of nothing but codes has no text to keep.
     */
    private static final class EmptiedByItsOwnerAlone extends BookCheck {
        /** So long after a renewal the client shows the renewed copy. */
        private static final int SEEN = 30;

        EmptiedByItsOwnerAlone() {
            super(186);
        }

        @Override
        public String id() {
            return "life_book_page_is_emptied_by_its_owner_alone";
        }

        @Override
        public String claim() {
            return "A page that is missing from what the client sends, or has nothing in it that can be kept, stays as"
                    + " it was, and its owner is told; a page whose text its owner took away is blank";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(ticks(25), doIt(() -> {
                has("first", "second", "third");
                List<String> written = with(held(), 4, "\u00a7\u0007");
                player.editBookNow(0, written.subList(0, 5));
            }), until(() -> !edits.isEmpty()), ticks(2), doIt(() -> {
                expectPages("sent in part", true, "first", "second", "third");
                List<String> told = player.told().stream().filter(line -> line.startsWith("Page ")).toList();
                expect(told.size() == 2 && told.getFirst().startsWith("Page 4 ")
                        && told.getLast().startsWith("Page 6 "), "sent in part: the owner was told " + told);
                hold(copyOf(login.id(), "", "second", "third"));
            }), until(() -> held().get(3).equals("first")), ticks(SEEN), doIt(this::opens)),
                    writes(4, ""), List.of(() -> {
                        expectPages("emptied", true, "", "second", "third");
                        return verdict("the pages " + stored());
                    }));
        }
    }

    /** The place of the book in the pack's window. */
    private static final class TheSlotNeverEmpties extends BookCheck {
        TheSlotNeverEmpties() {
            super(181);
        }

        @Override
        public String id() {
            return "life_book_slot_gives_copies_and_never_empties";
        }

        @Override
        public String claim() {
            return "In the pack's window a left click on the book gives a copy, one a second; a right click closes the"
                    + " window and shows the book; a shift-click, a number key and the drop key take nothing; the book"
                    + " stays in its place";
        }

        private void click(int button, String input) {
            player.clickNow(CompanionPack.BOOK_SLOT, button, input);
            expect(CompanionPack.isMarker(packInventory().getItem(CompanionPack.BOOK_SLOT)),
                    input + " " + button + " emptied the book's place");
        }

        private boolean aCopyIsOnTheCursor() {
            return LifeBookItem.ownerOf(self().getItemOnCursor()).filter(login.id()::equals).isPresent();
        }

        @Override
        List<Step> script() {
            return List.of(until(this::hasABody), doIt(() -> {
                self().getInventory().clear();
                companion.showsItsPackTo(self());
                click(0, "QUICK_MOVE");
                click(0, "SWAP");
                click(0, "THROW");
                expect(inInventory(self()).isEmpty() && onTheCursor().isEmpty() && onTheGround().isEmpty(),
                        "another click took something: " + whatIsLoose());
                click(0, "PICKUP");
                expect(aCopyIsOnTheCursor(), "the first left click gave no copy");
                expect(self().getItemOnCursor().getMaxStackSize() == 1, "copies stack");
                self().setItemOnCursor(null);
                click(0, "PICKUP");
                expect(!aCopyIsOnTheCursor(), "a second copy in the same second");
            }), ticks(LifeBooks.PAUSE_TICKS), doIt(() -> {
                click(0, "PICKUP");
                expect(aCopyIsOnTheCursor(), "no copy a second later");
                self().setItemOnCursor(null);
                expect(!player.sawABookOpen(), "a book was shown before the right click");
                click(1, "PICKUP");
            }), ticks(3), () -> {
                expect(player.sawABookOpen(), "the right click showed no book");
                expect(self().getOpenInventory().getType() == InventoryType.CRAFTING, "the window is still open");
                return verdict("copies and a book shown");
            });
        }
    }

    /** "Held copy renewed at most once a second, elsewhere stale": the design, section 6. */
    private static final class RenewedOnceASecond extends BookCheck {
        private static final int WATCHED = 90;
        private static final int ELSEWHERE = 5;
        private final List<Integer> renewedAt = new ArrayList<>();
        private String last = "";
        private int tick;

        RenewedOnceASecond() {
            super(182);
        }

        @Override
        public String id() {
            return "life_book_in_hand_is_renewed_once_a_second";
        }

        @Override
        public String claim() {
            return "With a page that changes each tick, the copies in both hands are renewed with at least a second"
                    + " between two renewals, and one elsewhere in the inventory stays as it was";
        }

        @Override
        List<Step> script() {
            return List.of(doIt(() -> {
                hold(copyOf(login.id()));
                self().getInventory().setItemInOffHand(copyOf(login.id()));
                self().getInventory().setItem(ELSEWHERE, copyOf(login.id()));
            }), () -> {
                tick++;
                if (!held().get(3).equals(last)) {
                    last = held().get(3);
                    renewedAt.add(tick);
                }
                pack().ownerPagesAre(OwnerPages.in(LifeBookItem.pagesOf(copyOf(login.id(), "tick " + tick))));
                return tick < WATCHED ? WAIT : null;
            }, () -> {
                expect(renewedAt.size() >= 3, "renewed at " + renewedAt);
                expect(IntStream.range(1, renewedAt.size())
                        .allMatch(at -> renewedAt.get(at) - renewedAt.get(at - 1) >= LifeBooks.PAUSE_TICKS),
                        "two renewals within a second: " + renewedAt);
                expect(LifeBookItem.pagesOf(self().getInventory().getItemInOffHand()).get(3).startsWith("tick "),
                        "the copy in the other hand was not renewed");
                expect(LifeBookItem.pagesOf(self().getInventory().getItem(ELSEWHERE)).get(3).isEmpty(),
                        "the copy elsewhere was renewed");
                return verdict("renewed at " + renewedAt);
            });
        }
    }

    /** A companion whose pack can't be saved takes nothing in ({@link Standstill}), and no page either. */
    private static final class WhileItStandsStill extends BookCheck {
        WhileItStandsStill() {
            super(183);
        }

        @Override
        public String id() {
            return "life_book_keeps_nothing_while_the_companion_stands_still";
        }

        @Override
        public String claim() {
            return "An owner who writes while their companion stands still, as its pack can't be saved, is told that it"
                    + " could not be kept, and no page is changed";
        }

        @Override
        List<Step> script() {
            return oneAfterTheOther(List.of(doIt(() -> {
                hold(copyOf(login.id()));
                pack().standsStillWhile(() -> Optional.of(Standstill.packNotSaved()));
            })), writes(5, HELLO), List.of(() -> {
                expectPages("stands still", true);
                expect(player.told().contains(LifeBook.NOT_KEPT), "the owner was told " + player.told());
                return verdict("nothing kept, and the owner told");
            }));
        }
    }

    /** What is asked of the server alone, in one tick. */
    private abstract static class AtOnce implements Check {
        abstract Outcome judge(Arena arena);

        @Override
        public int timeoutTicks() {
            return 20;
        }

        @Override
        public void start(Arena arena) {
        }

        @Override
        public Outcome tick(Arena arena, int tick) {
            return judge(arena);
        }
    }

    /** The owner, 2027-01-01: "Nobody will actually take them at the vendor." */
    private static final class WantedByNobody extends AtOnce {
        private static final int TRADES_AT_LEAST = 50;

        @Override
        public String id() {
            return "life_book_is_wanted_by_nobody";
        }

        @Override
        public String claim() {
            return "No trade of a villager or a wandering trader on this server asks for an item of this kind, and the"
                    + " recipe that copies a signed book does not take a copy of the Book of Life";
        }

        @Override
        Outcome judge(Arena arena) {
            List<String> wanted = RealPlayer.wantedInTrades();
            ItemStack signed = new ItemStack(Material.WRITTEN_BOOK);
            signed.setData(DataComponentTypes.WRITTEN_BOOK_CONTENT,
                    WrittenBookContent.writtenBookContent("signed", "a check").addPage(Component.text(HELLO)));
            boolean signedIsCopied = isCopied(signed, arena);
            ItemStack ours = BookCheck.copyOf(UUID.randomUUID());
            boolean oursIsCopied = isCopied(ours, arena);
            boolean oursIsWanted = wanted.contains(ours.getType().getKey().toString());
            String saw = wanted.size() + " prices, a book of our kind wanted " + oursIsWanted
                    + "; the recipe takes a signed book " + signedIsCopied + ", ours " + oursIsCopied;
            return wanted.size() >= TRADES_AT_LEAST && !oursIsWanted && signedIsCopied && !oursIsCopied
                    ? Outcome.pass(saw) : Outcome.fail(saw);
        }

        private static boolean isCopied(ItemStack book, Arena arena) {
            ItemStack[] grid = new ItemStack[9];
            grid[0] = book;
            grid[1] = new ItemStack(Material.WRITABLE_BOOK);
            return Bukkit.getCraftingRecipe(grid, arena.at(0, 0, 0.0F).getWorld()) != null;
        }
    }

    /** The size guard (section 6): every slot of a double chest and of the player's own 36, and the cursor. */
    private static final class TheFullestChestFits extends AtOnce {
        private static final int BOOKS = 91;
        /** What the game takes of one packet, and of one as it is sent. */
        private static final int MOST_WHOLE = 8_388_608;
        private static final int MOST_DEFLATED = 2_097_151;
        /** The characters of Unicode's block "CJK Unified Ideographs Extension B", four bytes each. */
        private static final int WIDE = 0x20000;
        private static final int WIDE_COUNT = 42_000;

        @Override
        public String id() {
            return "life_book_fullest_chest_fits_in_a_packet";
        }

        @Override
        public String claim() {
            return "A double chest and the player's own 36 slots full of copies, each with 30 pages full of different"
                    + " four-byte characters, and one on the cursor, fit in one packet, whole and deflated";
        }

        @Override
        Outcome judge(Arena arena) {
            int[] size = RealPlayer.sizeForAClient(IntStream.range(0, BOOKS).mapToObj(Random::new)
                    .map(TheFullestChestFits::fullest).toList());
            String saw = size[0] + " bytes of at most " + MOST_WHOLE + ", deflated " + size[1] + " of at most "
                    + MOST_DEFLATED;
            return size[0] > BOOKS * 20_000 && size[0] < MOST_WHOLE && size[1] < MOST_DEFLATED ? Outcome.pass(saw)
                    : Outcome.fail(saw);
        }

        private static ItemStack fullest(Random random) {
            OwnerPages owners = new OwnerPages(IntStream.range(0, OwnerPages.COUNT)
                    .mapToObj(page -> wide(random, 400)).toList());
            LifeBook.FromLog log = new LifeBook.FromLog(Optional.of(LocalDate.EPOCH), 1, false, List.of(),
                    IntStream.range(0, 100).mapToObj(sentence -> wide(random, 190)).toList());
            List<String> pages = LifeBook.pages(DemoMode.COMPANION_NAME, log, owners, CompanionSettings.DEFAULTS,
                    LifeBook.PAGES_IN_A_COPY);
            return LifeBookItem.copyFor(UUID.randomUUID(), LifeBook.title(DemoMode.COMPANION_NAME), pages);
        }

        private static String wide(Random random, int characters) {
            StringBuilder text = new StringBuilder();
            random.ints(characters, WIDE, WIDE + WIDE_COUNT).forEach(text::appendCodePoint);
            return text.toString();
        }
    }
}
