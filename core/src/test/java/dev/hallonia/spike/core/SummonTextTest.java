package dev.hallonia.spike.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Which command texts are a summon of a mannequin carrying the tag; "TAG" in a row stands for the tag. */
class SummonTextTest {
    private static final String TAG = "hallonia_spike_companion";

    private static boolean refused(String typed) {
        return SummonText.summonsAMannequinTagged(TAG, typed.replace("TAG", TAG));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "summon minecraft:mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "/summon minecraft:mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "minecraft:summon mannequin 1.5 64 -3 {Tags:[\"TAG\"]}",
        "summon :mannequin ^ ^1 ^ {Tags:[\"TAG\"]}",
        "execute as @a at @s run summon mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "minecraft:execute at @s run minecraft:execute as @p run summon mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "return run summon mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "/execute at @s run return run summon mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
    })
    void aSummonOfATaggedMannequinHoweverTheCommandStarts(String typed) {
        assertTrue(refused(typed));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{Tags:['TAG']}",
        "{Tags:[TAG]}",
        "{\"Tags\":[\"TAG\"]}",
        "{'Tags':[\"TAG\"]}",
        " { Tags : [ \"TAG\" , ] , }",
        "{Tags:[\"other\",\"TAG\"]}",
        "{Tags:[1,\"TAG\"]}",
        "{CustomName:\"a } ] \\\" , b\",Tags:[\"TAG\"]}",
        "{CustomName:'it\\'s',Tags:[\"TAG\"]}",
        "{CustomName:'say \"hi\"',Tags:[\"TAG\"]}",
        "{Tags:[\"TAG\"],Rotation:[90.0f,0f],Pos:[1d,2d,3d],equipment:{mainhand:{id:stone,count:1}}}",
        "{UUID:[I;1,2,3,4],Tags:[\"TAG\"]}",
        "{UUID:uuid(\"00000000-0000-0000-0000-000000000001\"),Invulnerable:bool(1),Tags:[\"TAG\"]}",
        "{Tags:[\"other\"],Tags:[\"TAG\"]}",
        "{equipment:{},active_effects:[],Tags:[\"TAG\"]}",
        "{Tags:[\"TAG\"]} ",
    })
    void aTagInTheDataHoweverItIsWritten(String data) {
        assertTrue(refused("summon mannequin ~ ~ ~ " + data));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "{Tags:[]}",
        "{Tags:[\"another_tag\"]}",
        "{Tags:[\"TAG_2\"]}",
        "{Tags:\"TAG\"}",
        "{tags:[\"TAG\"]}",
        "{Tags:[[\"TAG\"]]}",
        "{Tags:[{Tags:[\"TAG\"]}]}",
        "{CustomName:\"TAG\"}",
        "{CustomName:\"Tags:['TAG']\"}",
        "{data:{Tags:[\"TAG\"]}}",
        "{Passengers:[{id:mannequin,Tags:[\"TAG\"]}]}",
        "{Tags:[\"TAG\"],Tags:[\"other\"]}",
        "{Tags:[\"TAG\"],Tags:1}",
    })
    void dataThatGivesTheMannequinNoSuchTagIsTheGames(String data) {
        assertFalse(refused("summon mannequin ~ ~ ~ " + data));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "/",
        "summon",
        "summon mannequin",
        "summon mannequin ~ ~ ~",
        "summon armor_stand ~ ~ ~ {Tags:[\"TAG\"]}",
        "summon other:mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "SUMMON mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "//summon mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "other:summon mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "say summon mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "say run summon mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "execute as @a run say run summon mannequin ~ ~ ~ {Tags:[\"TAG\"]}",
        "execute as @a",
        "return 1",
        "return",
        "tag @e[type=mannequin,limit=1] add TAG",
        "execute if entity @e[type=mannequin,tag=TAG]",
        "kill @e[type=mannequin,tag=TAG]",
    })
    void anotherCommandIsTheGames(String typed) {
        assertFalse(refused(typed));
    }

    /** The game answers these with its own error, so nothing would have been summoned. */
    @ParameterizedTest
    @ValueSource(strings = {
        "{Tags:[\"TAG\"]",
        "{Tags:[\"TAG\"",
        "{Tags:[\"TAG",
        "{Tags:[\"TAG\"]} more",
        "{Tags:[\"TAG\"]}}",
        "{Tags [\"TAG\"]}",
        "{:[\"TAG\"]}",
        "[\"TAG\"]",
        "{Tags:[\"TAG\"],a:}",
        "{",
        "\\",
    })
    void dataTheGameCannotReadIsTheGames(String data) {
        assertFalse(refused("summon mannequin ~ ~ ~ " + data));
    }

    @Test
    void dataNestedDeeperThanTheGameKeepsIsLeftToTheGame() {
        String deep = "[".repeat(40_000);
        assertFalse(refused("summon mannequin ~ ~ ~ {a:" + deep + "}"));
    }

    /** What the reader does not see (LIM-12): the entry rule still keeps the mannequin out, and no line is said. */
    @Test
    void aTagWrittenWithAnEscapeIsMissed() {
        assertFalse(refused("summon mannequin ~ ~ ~ {Tags:[\"\\x68allonia_spike_companion\"]}"));
    }
}
