package com.villagertradefinder.trade;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LoreParserTest {

    @Test
    void readsNameAndRomanLevel() {
        assertEquals(new LoreParser.Parsed("Lifesteal", 3), LoreParser.parse("Lifesteal III"));
        assertEquals(new LoreParser.Parsed("Curse of Decay", 1), LoreParser.parse("Curse of Decay I"));
        assertEquals(new LoreParser.Parsed("Auto Smelt", 10), LoreParser.parse("Auto Smelt X"));
    }

    @Test
    void stripsColorCodesAndSpaces() {
        assertEquals(new LoreParser.Parsed("Telepathy", 2), LoreParser.parse("§7§lTelepathy  II "));
    }

    @Test
    void acceptsNumberLevelsAndNoLevel() {
        assertEquals(new LoreParser.Parsed("Replenish", 12), LoreParser.parse("Replenish 12"));
        assertEquals(new LoreParser.Parsed("Soulbound", 1), LoreParser.parse("Soulbound"));
    }

    @Test
    void ignoresDescriptionLines() {
        assertNull(LoreParser.parse("Heals you when you hit enemies"));
        assertNull(LoreParser.parse("heals on hit"));
        assertNull(LoreParser.parse("Max level: 3"));
        assertNull(LoreParser.parse("Applies to: Swords, Axes"));
        assertNull(LoreParser.parse(""));
        assertNull(LoreParser.parse("Drag onto an item to apply"));
    }

    @Test
    void rejectsBadRomanNumerals() {
        assertEquals(-1, LoreParser.romanToInt("IIII"));
        assertEquals(-1, LoreParser.romanToInt("VX"));
        assertEquals(4, LoreParser.romanToInt("IV"));
        assertEquals(1994, LoreParser.romanToInt("MCMXCIV"));
        assertEquals("XIV", LoreParser.toRoman(14));
    }
}
