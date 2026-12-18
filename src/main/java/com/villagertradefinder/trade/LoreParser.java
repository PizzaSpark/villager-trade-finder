package com.villagertradefinder.trade;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads enchantments that server plugins (EcoEnchants, AdvancedEnchantments, ...) write as
 * plain text on a book, like "Lifesteal III" in the lore. No Minecraft classes, so it can be
 * unit tested.
 */
public final class LoreParser {

    public record Parsed(String name, int level) {}

    private static final Pattern FORMATTING = Pattern.compile("(?i)§[0-9a-fk-orx]");
    private static final Pattern LINE = Pattern.compile("^([\\p{L}][\\p{L}'’\\- ]{1,38}?)(?:\\s+([IVXLCDM]{1,7}|\\d{1,3}))?$");
    /** Small words that may stay lowercase in a title ("Curse of Binding"). */
    private static final Set<String> SMALL_WORDS = Set.of("of", "the", "and", "a", "an", "in", "on", "to", "de", "du", "la");

    private LoreParser() {}

    /** Returns the enchantment on this line, or null if the line doesn't look like one. */
    public static Parsed parse(String line) {
        if (line == null) return null;
        String text = FORMATTING.matcher(line).replaceAll("").replaceAll("\\s+", " ").trim();
        if (text.isEmpty() || text.length() > 45) return null;

        Matcher m = LINE.matcher(text);
        if (!m.matches()) return null;
        String name = m.group(1).trim();
        String levelText = m.group(2);

        String[] words = name.split(" ");
        if (words.length > 4) return null;
        boolean hasLevel = levelText != null;
        // Without a level, only accept short Title Case names, so description lines don't count.
        if (!hasLevel && words.length > 3) return null;
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            if (word.isEmpty()) return null;
            boolean small = i > 0 && SMALL_WORDS.contains(word.toLowerCase(Locale.ROOT));
            if (!small && !Character.isUpperCase(word.charAt(0))) return null;
        }

        int level = 1;
        if (hasLevel) {
            level = Character.isDigit(levelText.charAt(0)) ? Integer.parseInt(levelText) : romanToInt(levelText);
            if (level < 1 || level > 255) return null;
        }
        return new Parsed(name, level);
    }

    /** Roman numeral to number, or -1 if it isn't a valid one. */
    public static int romanToInt(String roman) {
        if (roman == null || roman.isEmpty()) return -1;
        int total = 0;
        int previous = 0;
        for (int i = roman.length() - 1; i >= 0; i--) {
            int value = switch (roman.charAt(i)) {
                case 'I' -> 1;
                case 'V' -> 5;
                case 'X' -> 10;
                case 'L' -> 50;
                case 'C' -> 100;
                case 'D' -> 500;
                case 'M' -> 1000;
                default -> -1;
            };
            if (value < 0) return -1;
            total += value < previous ? -value : value;
            previous = Math.max(previous, value);
        }
        // Reject odd spellings like "IIII" or "VX" by checking it round-trips.
        return toRoman(total).equals(roman) ? total : -1;
    }

    public static String toRoman(int number) {
        if (number <= 0) return String.valueOf(number);
        int[] values = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] symbols = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            while (number >= values[i]) {
                number -= values[i];
                out.append(symbols[i]);
            }
        }
        return out.toString();
    }
}
