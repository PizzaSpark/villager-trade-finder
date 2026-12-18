package com.villagertradefinder.hall;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Everything remembered about one villager: where it was last seen, its job and level, and
 * the trades it offered the last time anyone opened its trade screen. Gson reads and writes
 * the fields directly.
 */
public final class KnownVillager {

    /** The villager's UUID, as text. */
    public String id;
    /** Profession id, e.g. "minecraft:fletcher". */
    public String profession;
    /** 1 (Novice) to 5 (Master). */
    public int level;
    public int x, y, z;
    /** When it was last in sight, and when its trades were last read (epoch millis; 0 = never). */
    public long seenAt, tradesReadAt;
    public List<Trade> trades = new ArrayList<>();
    /** What the leveler found out, shown on labels and the Villagers tab: "Has Tripwire Hook", "No Saddle"... */
    public String note;
    /** Set once the leveler's goal for it (e.g. "minecraft:fletcher|tripwire hook") was reached or ruled out; skipped from then on. */
    public String finishedFor;
    /** The leveler leaves it alone until then (waiting for a restock or for materials), epoch millis. */
    public long waitUntil;

    /** One trade, as text so it survives without the game's registries. */
    public record Trade(Stack wants, Stack alsoWants, Stack gives, int uses, int maxUses, int xp) {
        public boolean outOfStock() {
            return uses >= maxUses;
        }

        /** True if any of the items' names contain the text (case ignored). */
        public boolean mentions(String text) {
            return Stack.mentions(wants, text) || Stack.mentions(alsoWants, text) || Stack.mentions(gives, text);
        }

        /** "8 Tripwire Hook → 1 Emerald", or with a second cost "5 Arrow + 2 Emerald → 5 Tipped Arrow". */
        public String text() {
            String cost = wants.text() + (alsoWants == null ? "" : " + " + alsoWants.text());
            return cost + " → " + gives.text();
        }
    }

    /** An item and how many. {@code name} is what the player sees, enchantments included. */
    public record Stack(String item, int count, String name) {
        public String text() {
            return count + " " + name;
        }

        static boolean mentions(Stack stack, String text) {
            return stack != null && (stack.name.toLowerCase(Locale.ROOT).contains(text) || stack.item.contains(text));
        }
    }

    public boolean tradesKnown() {
        return tradesReadAt > 0;
    }

    /** The first trade mentioning the text, or null. */
    public Trade tradeMentioning(String text) {
        for (Trade trade : trades) if (trade.mentions(text)) return trade;
        return null;
    }
}
