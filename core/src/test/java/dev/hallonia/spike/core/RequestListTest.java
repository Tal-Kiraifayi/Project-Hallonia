package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/**
 * Expectations: RequestListRules and RequestMenuContents in CraftChecks (the fermented spider eye cases, and
 * the trade list "4 oak_planks for 1 oak_log | 2 charcoal for 2 oak_log | 4 torch for 1 coal + 1 stick"), and
 * the RequestList Javadoc (order, once per item, two hand-over slots).
 */
class RequestListTest {
    private static final Predicate<Stock> ROOM = items -> true;
    private static final Predicate<Stock> NO_ROOM = items -> false;

    private static List<RequestList.Offer> list(Stock pack, Stock owner, Predicate<Stock> room, Formula... crafts) {
        return RequestList.of(List.of(crafts), List.of(Recipes.charcoal()), pack, owner, room);
    }

    private static List<String> lines(List<RequestList.Offer> offers) {
        return offers.stream().map(RequestList.Offer::makes).toList();
    }

    @Test
    void aRecipeWithThreeKindsOfIngredientIsListedWhenThePackHasAllThree() {
        Stock pack = Recipes.stock("brown_mushroom", 1, "spider_eye", 1, "sugar", 1);
        List<RequestList.Offer> offers = list(pack, new Stock(), ROOM, Recipes.fermentedSpiderEye());
        assertEquals(List.of("fermented_spider_eye"), lines(offers));
    }

    @Test
    void aRecipeFromThePackAloneUsesAllThreeKindsFromThePack() {
        Stock pack = Recipes.stock("brown_mushroom", 1, "spider_eye", 1, "sugar", 1);
        RequestList.Offer offer = list(pack, new Stock(), ROOM, Recipes.fermentedSpiderEye()).getFirst();
        assertEquals("1 brown_mushroom, 1 spider_eye, 1 sugar", offer.fromPack().toString());
    }

    @Test
    void aRecipeFromThePackAloneAsksTheOwnerForNothing() {
        Stock pack = Recipes.stock("brown_mushroom", 1, "spider_eye", 1, "sugar", 1);
        RequestList.Offer offer = list(pack, new Stock(), ROOM, Recipes.fermentedSpiderEye()).getFirst();
        assertFalse(offer.needsOwnersItems());
    }

    @Test
    void threeKindsOfIngredientFromTheOwnerAreMoreThanTheOwnerCanHandOver() {
        Stock owner = Recipes.stock("brown_mushroom", 1, "spider_eye", 1, "sugar", 1);
        assertTrue(list(new Stock(), owner, ROOM, Recipes.fermentedSpiderEye()).isEmpty());
    }

    @Test
    void twoKindsOfIngredientFromTheOwnerAreListed() {
        Stock pack = Recipes.stock("sugar", 1);
        Stock owner = Recipes.stock("brown_mushroom", 1, "spider_eye", 1);
        assertEquals(List.of("fermented_spider_eye"), lines(list(pack, owner, ROOM, Recipes.fermentedSpiderEye())));
    }

    @Test
    void twoKindsFromTheOwnerAreTakenFromTheOwnerAndTheRestFromThePack() {
        Stock pack = Recipes.stock("sugar", 1);
        Stock owner = Recipes.stock("brown_mushroom", 1, "spider_eye", 1);
        RequestList.Offer offer = list(pack, owner, ROOM, Recipes.fermentedSpiderEye()).getFirst();
        assertEquals("1 brown_mushroom, 1 spider_eye | 1 sugar", offer.fromOwner() + " | " + offer.fromPack());
    }

    @Test
    void anOfferThatNeedsTheOwnersItemsSaysSo() {
        Stock pack = Recipes.stock("sugar", 1);
        Stock owner = Recipes.stock("brown_mushroom", 1, "spider_eye", 1);
        assertTrue(list(pack, owner, ROOM, Recipes.fermentedSpiderEye()).getFirst().needsOwnersItems());
    }

    @Test
    void whatTheOwnerWouldHandOverIsNotListedWhenThePackHasNoRoomForIt() {
        Stock pack = Recipes.stock("sugar", 1);
        Stock owner = Recipes.stock("brown_mushroom", 1, "spider_eye", 1);
        assertTrue(list(pack, owner, NO_ROOM, Recipes.fermentedSpiderEye()).isEmpty());
    }

    @Test
    void theRoomQuestionIsAskedAboutWhatTheOwnerWouldHandOver() {
        Stock pack = Recipes.stock("sugar", 1);
        Stock owner = Recipes.stock("brown_mushroom", 1, "spider_eye", 1);
        Stock[] asked = new Stock[1];
        list(pack, owner, items -> {
            asked[0] = items;
            return true;
        }, Recipes.fermentedSpiderEye());
        assertEquals("1 brown_mushroom, 1 spider_eye", asked[0].toString());
    }

    @Test
    void aRecipeTheOwnerCannotCompleteEitherIsNotListed() {
        Stock pack = Recipes.stock("sugar", 1);
        assertTrue(list(pack, Recipes.stock("spider_eye", 1), ROOM, Recipes.fermentedSpiderEye()).isEmpty());
    }

    @Test
    void anEmptyPackAndOwnerListNothing() {
        assertTrue(list(new Stock(), new Stock(), ROOM, Recipes.oakPlanks(), Recipes.torch()).isEmpty());
    }

    @Test
    void aCraftOfferIsForOneCraftOfTheRecipe() {
        RequestList.Offer offer = list(Recipes.stock("oak_log", 2), new Stock(), ROOM, Recipes.oakPlanks()).getFirst();
        assertEquals("4 oak_planks for 1 oak_log", offer.amount() + " " + offer.makes() + " for " + offer.fromPack());
    }

    @Test
    void aCraftOfferSaysWhetherTheRecipeNeedsATable() {
        Stock pack = Recipes.stock("oak_planks", 3, "stick", 2);
        RequestList.Offer offer = list(pack, new Stock(), ROOM, Recipes.woodenPickaxe()).getFirst();
        assertTrue(offer.needsTable());
    }

    @Test
    void aSmeltOfferIsForEverythingThePackHoldsThatSmeltsIntoTheItem() {
        RequestList.Offer offer = list(Recipes.stock("oak_log", 2), new Stock(), ROOM).getFirst();
        assertEquals("2 charcoal for 2 oak_log", offer.amount() + " " + offer.makes() + " for " + offer.fromPack());
    }

    @Test
    void aSmeltOfferGathersEveryAcceptedKindInThePack() {
        RequestList.Offer offer = list(Recipes.stock("oak_log", 2, "spruce_log", 3), new Stock(), ROOM).getFirst();
        assertEquals(5, offer.amount());
    }

    @Test
    void aSmeltOfferIsMarkedAsSmelted() {
        assertTrue(list(Recipes.stock("oak_log", 1), new Stock(), ROOM).getFirst().smelted());
    }

    @Test
    void aSmeltOfferNeedsNoTable() {
        assertFalse(list(Recipes.stock("oak_log", 1), new Stock(), ROOM).getFirst().needsTable());
    }

    @Test
    void aSmeltOfferNeverAsksTheOwnerForAnything() {
        assertFalse(list(Recipes.stock("oak_log", 1), new Stock(), ROOM).getFirst().needsOwnersItems());
    }

    @Test
    void aSmeltOfferShowsAtMost64() {
        assertEquals(64, list(Recipes.stock("oak_log", 100), new Stock(), ROOM).getFirst().amount());
    }

    @Test
    void aSmeltOfferOfExactly64ShowsAll64() {
        assertEquals(64, list(Recipes.stock("oak_log", 64), new Stock(), ROOM).getFirst().amount());
    }

    @Test
    void nothingToSmeltIsNotListed() {
        assertTrue(list(Recipes.stock("cobblestone", 9), new Stock(), ROOM).isEmpty());
    }

    @Test
    void craftsThePackCanMakeComeBeforeSmeltsAndThoseBeforeCraftsWithTheOwnersItems() {
        Stock pack = Recipes.stock("oak_log", 2);
        Stock owner = Recipes.stock("coal", 1, "stick", 1);
        List<RequestList.Offer> offers = list(pack, owner, ROOM, Recipes.oakPlanks(), Recipes.torch());
        assertEquals(List.of("oak_planks", "charcoal", "torch"), lines(offers));
    }

    @Test
    void anOfferWithTheOwnersItemsNamesWhatTheOwnerHandsOver() {
        Stock owner = Recipes.stock("coal", 1, "stick", 1);
        RequestList.Offer torch = list(Recipes.stock("oak_log", 2), owner, ROOM, Recipes.oakPlanks(), Recipes.torch()).getLast();
        assertEquals("4 torch for 1 coal, 1 stick", torch.amount() + " " + torch.makes() + " for " + torch.fromOwner());
    }

    @Test
    void anItemIsListedOnceWhereThePackCanMakeItAlone() {
        Stock pack = Recipes.stock("oak_log", 1);
        Stock owner = Recipes.stock("oak_log", 1);
        Formula needsTwoLogs = new Formula("oak_planks", 8, 1, 1, List.of(java.util.Set.of("oak_log"), java.util.Set.of("oak_log")));
        List<RequestList.Offer> offers = RequestList.of(List.of(Recipes.oakPlanks(), needsTwoLogs), List.of(), pack, owner, ROOM);
        assertEquals(List.of("oak_planks"), lines(offers));
    }

    @Test
    void whereThePackCanMakeAnItemAloneTheOwnerIsNotAsked() {
        Stock pack = Recipes.stock("oak_log", 1);
        Stock owner = Recipes.stock("oak_log", 1);
        Formula needsTwoLogs = new Formula("oak_planks", 8, 1, 1, List.of(java.util.Set.of("oak_log"), java.util.Set.of("oak_log")));
        List<RequestList.Offer> offers = RequestList.of(List.of(Recipes.oakPlanks(), needsTwoLogs), List.of(), pack, owner, ROOM);
        assertFalse(offers.getFirst().needsOwnersItems());
    }

    @Test
    void twoRecipesForOneItemMadeFromThePackAreListedOnce() {
        Stock pack = Recipes.stock("oak_log", 1, "spruce_log", 1);
        Formula fromSpruce = new Formula("oak_planks", 4, 1, 1, List.of(java.util.Set.of("spruce_log")));
        List<RequestList.Offer> offers = RequestList.of(List.of(Recipes.oakPlanks(), fromSpruce), List.of(), pack, new Stock(), ROOM);
        assertEquals(1, offers.size());
    }

    /** RequestList.java:95: "keeping the first offer for each item": of two recipes for one item, the first listed. */
    @Test
    void ofTwoRecipesForOneItemTheFirstListedKeepsItsOffer() {
        Stock pack = Recipes.stock("oak_log", 1, "spruce_log", 1);
        Formula fromSpruce = new Formula("oak_planks", 4, 1, 1, List.of(java.util.Set.of("spruce_log")));
        RequestList.Offer oakFirst = RequestList.of(List.of(Recipes.oakPlanks(), fromSpruce), List.of(), pack,
                new Stock(), ROOM).getFirst();
        RequestList.Offer spruceFirst = RequestList.of(List.of(fromSpruce, Recipes.oakPlanks()), List.of(), pack,
                new Stock(), ROOM).getFirst();
        assertEquals(List.of(1, 0), List.of(oakFirst.fromPack().count("oak_log"),
                oakFirst.fromPack().count("spruce_log")));
        assertEquals(List.of(0, 1), List.of(spruceFirst.fromPack().count("oak_log"),
                spruceFirst.fromPack().count("spruce_log")));
    }

    @Test
    void offersOfOneKindAreInAlphabeticalOrder() {
        Stock pack = Recipes.stock("oak_log", 1, "spruce_log", 1);
        List<RequestList.Offer> offers = RequestList.of(List.of(Recipes.sprucePlanks(), Recipes.oakPlanks()), List.of(), pack, new Stock(), ROOM);
        assertEquals(List.of("oak_planks", "spruce_planks"), lines(offers));
    }

    /** From the RequestList Javadoc: where the pack can make an item alone, the owner is not asked for anything. */
    @Test
    void anItemTheOwnerCouldHelpCraftIsNotListedAgainWhenThePackCanSmeltIt() {
        Formula charcoalFromCoal = new Formula("charcoal", 1, 1, 1, List.of(java.util.Set.of("coal")));
        List<RequestList.Offer> offers = RequestList.of(List.of(charcoalFromCoal), List.of(Recipes.charcoal()),
                Recipes.stock("oak_log", 1), Recipes.stock("coal", 1), ROOM);
        assertEquals(List.of("charcoal"), lines(offers));
    }
}
