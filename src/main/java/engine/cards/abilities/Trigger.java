package engine.cards.abilities;

public enum Trigger {
    ON_PLAY,                 // [On Play]           — auto effect when card is played (§10-2-6)
    WHEN_ATTACKING,          // [When Attacking]     — auto effect on attack declaration (§10-2-5)
    ON_KO,                   // [On K.O.]            — auto effect when card is K.O.'d on field (§10-2-17)
    ON_BLOCK,                // [On Block]           — auto effect when Blocker is activated (§10-2-15)
    ACTIVATED_MAIN,          // [Activate: Main]     — activate effect during Main Phase (§10-2-2)
    MAIN,                    // [Main]               — Event card effect in Main Phase (§10-2-3)
    OPPONENTS_TURN,          // [Opponent's Turn]  — engine dispatch point at start of opponent's turn (§10-2-12);
                             //   distinct from Condition.OPPONENTS_TURN which is the rulebook condition gate
    COUNTER,                 // [Counter]            — Event card effect in Counter Step (§10-2-4)
    TRIGGER,                 // [Trigger]            — life card trigger on damage (§10-1-5)
    END_OF_YOUR_TURN,        // [End of Your Turn]   — auto effect at End Phase (§10-2-7)
    END_OF_OPPONENTS_TURN,   // [End of Your Opponent's Turn] — auto effect at opponent's End Phase (§10-2-8)
    OPPONENTS_ATTACK,        // [On Your Opponent's Attack]  — auto effect after opponent's When Attacking (§10-2-16);
                             //   also "This effect can be activated when your opponent attacks"
    LIFE_REMOVED,            // "when a card is removed from your or your opponent's Life cards"
    OPPONENT_LIFE_REMOVED,   // "when a card is removed from your opponent's Life cards"
    KO_BY_EFFECT,            // "when this Character is K.O.'d by an effect"
    KO_BY_OPPONENT_EFFECT,   // "when this Character is K.O.'d by your opponent's effect"
    // Replacement effects: "If <a Character> would be <removed>, you may <cost> instead." Never
    // dispatched: AbilityManager.replaceRemoval asks for them before the removal happens.
    WOULD_BE_KO,                        // "would be K.O.'d" (in battle or by any effect)
    WOULD_BE_KO_BY_EFFECT,              // "would be K.O.'d by an effect"
    WOULD_BE_KO_BY_OPPONENT_EFFECT,     // "would be K.O.'d by your opponent's effect"
    WOULD_BE_KO_IN_BATTLE,              // "would be K.O.'d in battle"
    WOULD_BE_REMOVED,                   // "would be removed from the field" (any way)
    WOULD_BE_REMOVED_BY_OPPONENT,       // "… by your opponent" (their effect or a battle)
    WOULD_BE_REMOVED_BY_OPPONENT_EFFECT, // "… by your opponent's effect"
    KEYWORD,                 // Rush, Blocker, Double Attack, Banish, Unblockable, Rush:Character
    PASSIVE,                 // [DON!! xX] passive with no further trigger bracket
}
