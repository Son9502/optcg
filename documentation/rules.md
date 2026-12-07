# Game Rules Summary

The table and bullets below are a condensed summary of what this engine implements. For the official source, see Bandai's [Rule Manual](https://en.onepiece-cardgame.com/pdf/rule_manual.pdf?20230623) (quick-start basics) and [Comprehensive Rules](https://en.onepiece-cardgame.com/pdf/rule_comprehensive.pdf) (full reference; § citations throughout this repo point here).

| Zone | Contents |
|---|---|
| Deck | 50 Character/Event/Stage cards, same color as leader |
| Don Deck | 10 DON!! cards |
| Hand | Drawn cards |
| Character Area | Up to 5 played characters |
| Cost Area | Rested DON cards used to pay costs |
| Life | Cards placed face-down at game start (equal to leader's life value) |
| Stage | One stage card in play at a time |
| Trash | Used/defeated cards |

**Turn order:** Refresh → Draw (skip on first player's first turn) → DON (1 on P1's first turn, 2 all other turns) → Main → End

**Main Phase actions:**
- Play a card by paying its cost in DON (rest that many DON cards from the cost zone)
- Attack with your leader or any active (non-rested) character
  - Valid targets: opponent's leader, or opponent's rested characters only
  - Attacker rests after attacking; characters cannot attack the turn they are played
- Attach a DON card to your leader or a character (+1000 power **during your turn only**)
- Play Event cards for one-time effects (goes to trash)

**Win condition:** Successfully attack the opponent's leader when they have no life cards remaining.

**Key keywords:**
- **Rush**: Character can attack on the turn it is played
- **Rush: Character**: Character can attack on the turn it is played; valid targets restricted to rested Characters only (cannot attack the opponent's Leader)
- **Blocker**: Can intercept an attack targeting another card
- **Double Attack**: This card deals 2 damage when it attacks
- **Banish**: When this card deals damage, the target life card is trashed without activating its Trigger
- **Unblockable** (§10-1-7): Opponent cannot activate Blocker against this card
- **Trigger**: Activates when a life card is revealed (no DON cost)
- **Counter**: Played from hand when your card is being attacked; goes to trash afterward

**Key rules clarifications (from the official rules):**
- `[DON!! xX]` is a **condition** (§8-3-2-3), not a cost: the card must have ≥X DON attached to activate the effect
- `DON!! −X` (§8-3-1-6) is a distinct **cost type**: return X DON cards to the DON deck (not the cost zone)
