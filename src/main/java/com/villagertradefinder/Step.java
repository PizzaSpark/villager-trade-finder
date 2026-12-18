package com.villagertradefinder;

/** Where the reroll loop is. {@link TradeFinder#onTick()} runs one step per game tick. */
public enum Step {
    OFF,
    /** "/tf select manual": waiting for a click on a librarian and one on a lectern. */
    PICKING,
    /** Opening the librarian's trades. */
    TALK,
    /** Trades asked for; waiting for the server to send the list. */
    LISTEN,
    BREAK_STATION,
    /** Getting the dropped lectern back into the inventory. */
    FETCH,
    /** Walking back to the spot the search began from. */
    WALK_BACK,
    PLACE_STATION,
    /** Buying the found book once so the librarian keeps offering it. */
    BUY,
    PAUSED
}
