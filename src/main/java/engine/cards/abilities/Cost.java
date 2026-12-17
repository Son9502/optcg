package engine.cards.abilities;

import engine.cards.effects.Target;

public class Cost {
    public enum CostType {
        DON,              // Rest N DON!! from cost area (§8-3-1-5: symbol ①②③...)
        DON_MINUS,        // Return N DON!! to DON!! deck from field/cost areas (§8-3-1-6: DON!! −X)
        DON_REST,         // Rest N active, unattached DON!! cards from the cost area
        TRASH,            // Trash N cards from hand (only cards that match filter, if it has one)
        REVEAL,           // Reveal N cards from hand that match filter; they stay in hand
        TRASH_SELF,       // Trash this card (the card bearing the ability) — 64 cards
        KO_SELF,          // K.O. this card: trashed, and its [On K.O.] fires
        REST_SELF,        // Rest this card (the card bearing the ability) — 128 cards
        REST_NAMED,       // Rest a field card with a specific name — e.g. "rest 1 of your [Uta] cards" — ~5 cards
        REST_CHARACTER,   // Rest N unnamed Characters on your field — e.g. "rest 2 of your Characters"
        REST_ANY,         // Rest N of any of your field cards (unnamed) — e.g. "rest 2 of your cards"
        RETURN_SELF,      // Return this card to its owner's hand — 8 cards
        PLACE_BOTTOM_SELF,// Place this card at the bottom of the owner's deck — 8 cards
        LIFE_TO_HAND,     // Place N cards from the top of Life area into hand (Big Mom archetype)
        LIFE_TO_TRASH,    // Trash N cards from the top of Life area
        LIFE_FACE_UP      // Turn the top N Life cards face-up; payable only while they are face-down
    }
    public CostType type;
    public int amount;
    /** Which hand cards may pay a TRASH or REVEAL ("1 Character card with 8000 power"); null for any card. */
    public Target filter;
}
