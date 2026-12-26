# Starter deck audit

MVP step 3 asks for every starter deck card to be checked and each gap written down. Step 4 closes the gaps. This is that list. It names cards by ID and describes mechanics in our own words, never card text.

**Decks** (in [`decks/preset/`](../../decks/preset)): Blue Yellow Nami (OP11-041), Green Zoro (OP12-020), Red Ace (OP16-001), Red Luffy (ST21-001), Yellow Luffy (OP15-098). 74 different cards.

**How it was checked** (2026-12-12):
1. `CardReadinessReport` (#72) ran on the five decks, with the search fix (#73) applied. It found 36 cards with findings.
2. Every card's compiled abilities were read against its text by hand. This found more cards that the report calls READY. The report's patterns don't yet catch a keyword stored as a name filter, a power limit stored as a target count, a dropped reveal cost, or a lost minus sign. Those are listed under [Report gaps](#report-gaps) so the report can learn them.

**Result:** 26 cards play as written once #73 is merged, and the other 48 need work. **All five Leaders need work.**

## Cards that play as written

- **No effect text, or only a keyword the engine handles** (17): OP05-108, OP05-113, OP10-013, OP11-003, OP11-052, OP11-053, OP11-105, OP12-002, OP12-023, OP12-025, OP12-032, OP12-103, OP15-107, OP16-004, OP16-016, ST21-008, OP11-016
- **With effects** (9): OP01-016, OP05-117, OP11-048, OP15-108 (searches, after #73), OP15-109, P-069, ST21-014, ST21-010, OP16-021's [Activate: Main] (its search needs #73 too)

## Work, grouped by fix

Each group is one fix that serves several cards:
- **Engine:** the engine doesn't have the mechanic.
- **Compiler:** `tools/` writes the wrong data. A compiler fix also fixes cards outside the starter decks.
- **Per-card:** anything left after the groups, written as hand-written ability data keyed by card ID, which the compiler uses instead of what it parsed ([`src/main/resources/overrides/`](../../src/main/resources/overrides/README.md)).

### Engine

| # | Mechanic | Cards | Notes |
|---|---|---|---|
| E1 | **`[Main]` on Events** is never fired (#22) | OP05-116, OP06-018, OP10-019, OP11-060, OP11-114, OP12-038, OP12-039, ST21-017 | 8 of the 10 Events in the decks. The biggest single gap |
| E2 | **"[Trigger] Activate this card's [Main]"** compiles to a wrong effect | OP05-116, OP11-060, ST21-017 | Needs E1 |
| E3 | **Always-on effects** (passives) are never applied: power, keywords, restrictions. *Fixed* (`ContinuousEffects`, and `PassiveClause` in the compiler): OP10-011, OP11-058 and EB02-019 play; OP16-003's and ST21-015's always-on halves work (OP16-003 waits for its reveal cost, E8; ST21-015 for C4). Left: OP12-036 ("can't be played by effects", and "can't be K.O.'d by (Slash) attribute cards" with power), per-card | OP10-011, OP16-003, ST21-015, OP11-058, OP12-036, EB02-019 | Power on the opponent's turn; a Leader gaining Double Attack and power; Rush with DON!! attached; can't attack with a big hand; can't be played by effects or K.O.'d by some attackers; can attack Characters the turn it's played |
| E4 | **Cost reduction in hand**. *Engine done* with E3: "give this card in your hand −N cost" lowers what the card costs while it's in the hand. Left for all three: their "If" joins two conditions (a Character with a power and a type; a Leader's name and a DON!! count) and OP15-102's text lost its minus sign (C10), so per-card. `CONDITION_UNREAD` and `NOT_DISPATCHED` flag them | OP16-005, OP16-015, OP15-102 | Read when deciding what a player can afford |
| E5 | **`[On Your Opponent's Attack]`** is never fired (#23). *Fixed*: fired on the defender's cards when an attack is declared, before the block step; `[When Attacking]` moved there too. OP11-041 plays. OP16-015's fires and pays its filtered trash cost, but its effect ("base power becomes 7000") waits for E11 | OP11-041 (Leader), OP16-015 | |
| E6 | **Replacement effects** ("would be removed or K.O.'d … instead"). *Fixed* (`AbilityManager.replaceRemoval`, `ReplacementClause`): OP15-098 and OP16-014 play. OP12-027's protected cards have an attribute whose name is missing from the scraped text ("your attribute Character"), so it's per-card. OP11-051 wasn't a replacement: its "when K.O.'d by your opponent's effect" fires since E7, and its search-and-play is C9 | OP15-098 (Leader), OP16-014, OP12-027, OP11-051 | A check before removal or K.O. that asks the field for a replacement |
| E7 | **Abilities timed by an event, with no trigger bracket**. *Fixed* for both (`EventClause`, and new triggers for a Life card removed and a K.O. by an effect). Other events in the database ("when a DON!! card is returned", "when this Character becomes rested") stay `NOT_DISPATCHED` | OP11-041 (Leader: when a Life card is removed), ST15-003 (when K.O.'d by an effect on the opponent's turn) | New trigger points |
| E8 | **Revealing cards from your hand as a cost**. *Fixed*: a `REVEAL` cost with a filter; all five play. The same filter reads C5's filtered hand trash | OP16-002, OP16-003, OP16-007, OP16-010, OP16-011 | Red Ace's main engine. A new cost type |
| E9 | **Restrictions that last the turn**. *Fixed* (`RestrictionClause`): "if this Leader battled a Character this turn" is the condition `IF_BATTLED_CHARACTER`; "can't attack Characters up to a base cost" and "no setting DON!! active with Character effects" are `RESTRICT` effects; the selected Character can't be blocked this turn (`PREVENT_BLOCK`). All end with the turn. OP12-020, OP10-030 and ST21-003 play | OP12-020 (Leader), OP10-030, ST21-003 | Attack targets are checked by `BattleSystem.getValidTargets`, so `LegalMoves` offers only the allowed ones |
| E10 | **A bound that comes from the game**: "a cost up to the opponent's Life count". *Fixed* (`Target.maxCostOf`, `CountBoundClause`): counted when the effect resolves. OP05-116 plays; OP15-102's [On Play] works, and its cost-in-hand half is per-card (E4) | OP15-102, OP05-116 | |
| E11 | **Base power becomes N**. *Fixed*: a `SET_BASE_POWER` effect (`BasePowerClause`). OP16-015's [On Your Opponent's Attack] works; its cost-in-hand half is per-card (E4) | OP16-015 | |
| E12 | **Turning a Life card face-up as a cost**. *Fixed*: its own cost, `LIFE_FACE_UP`. OP15-114's other problem is C10's lost minus sign | OP15-114 | |
| E13 | **A TRASH with no zone can trash your Leader**. *Fixed* earlier: effects that move a card never take a Leader (`CARDS_LOST` 8 → 0) | none in the decks; 8 cards in the database | |

### Compiler

| # | Problem | Cards |
|---|---|---|
| C1 | **Condition numbers missing**: "if you have N or less …" is stored with no N, so it's always true. *Plain counts fixed* (`ConditionClause`): EB02-019, OP09-107, P-053, OP15-103. Left: conditions of another kind, which need their own condition type: two conditions joined by "and", both players' Life added together, a count of Characters with a power or base power, "this Leader battled", and "would be removed / K.O.'d" (E6) | EB02-022, OP09-005, OP11-051, OP11-114, OP12-020, OP12-027, OP16-014, OP16-015 |
| C2 | **Keyword grants stored as a name filter** ("Rush", "Double Attack"). *Fixed* (`KeywordClause`). OP16-001 plays; its "[Name] or a type" choice is read as any of your Characters with the power. OP16-003 and ST21-015 grant always-on, which E3 now applies | OP16-001 (Leader), OP16-003, ST21-015 |
| C3 | **A power limit stored as a target count**: "2000 base power or less" became "up to 2000 targets". *Fixed* (`PowerClause`) for all three; OP16-010 and OP16-011 still need their reveal cost (E8). "Base power" is compared with the printed power since C8 | OP16-010, OP16-011, OP11-051 |
| C4 | **"other than [Name]" outside searches** stored as a filter for only that name. *Fixed* (`OtherThanClause`, every effect): ST21-015 plays; `OTHER_THAN_INVERTED` 40 → 0 | ST21-015 |
| C5 | **Costs dropped**: "you may trash 1 card from your hand:", "rest this Character". *Fixed* (`CostClause`) for all four: OP11-118 and OP15-113 play; OP11-041 plays since E5 and E7; OP12-028 for C9 and C13. A hand trash with a filter ("trash 1 Character card with a power from your hand", OP16-014, OP16-015) is read since E8. `COST_UNREAD` lists every cost wording still unread | OP11-041 (Leader), OP11-118, OP15-113, OP12-028 |
| C6 | **A second trigger lost** when a card has two. *Fixed* (`Parser` gives each trigger its ability; `TRIGGER_MISSING` 74 → 32). OP06-036 plays. EB01-012's two abilities now exist, but its condition is per-card: the Leader's type is written like a name ("[Supernovas] type", read as the name) and is joined to "no other [Name] Characters" | EB01-012 ([When Attacking]), OP06-036 ([On K.O.]; its K.O. also has a name filter that matches nothing, so it never hits) |
| C7 | **Whose cards**: "your" read as the opponent's, or "any" read as one player's. *Fixed* (`TargetClause`) for all five. It also found that a return's or place's zone was its destination, so "return to hand" did nothing (`TARGET_ZONE`); OP11-056, P-056, OP11-118 and P-053 play now. Left: OP11-056's "base cost of 1" (C8), ST21-017's lost minus (C10), and the conditions of OP06-018 and ST21-017 ("if a player has a Character with N power", C1) | OP11-056, P-056, OP11-118, OP06-018, ST21-017 |
| C8 | **Filters lost**: rested, base cost, color, "Character or Stage", "no base effect". *Fixed* (`TargetClause`, and new `Target` filters in the engine) for all seven; OP11-056, OP12-029, OP12-038, OP09-107 and OP15-106 play. Left: OP06-036's second trigger (C6), EB02-022's condition (C1). `FILTER_LOST` flags the rest of the database (86 cards), mostly filters inside costs, conditions and always-on effects | OP06-036, OP11-056, OP12-029, OP12-038, OP09-107, OP15-106, EB02-022 |
| C9 | **Searches in other wordings**: search and play, an attribute filter. *Search and play fixed* (`SEARCH_PLAY`): OP11-051 plays. OP12-028's "an attribute card or a color Event" joins two kinds with "or", which one target can't hold: per-card | OP11-051, OP12-028 |
| C10 | **The minus sign lost in the scraped text** (a scraper problem, not the parser). *Fixed* in the compiler (`PowerSignClause`): a "give … N power" with no sign is a reduction, since boosts always print "+" (82 cards). OP15-114's "K.O. … with 0 power or less" took every Character, since 0 meant no limit; now `Target.ZERO_OR_LESS`. Both play. ST21-017's condition ("if you have a Character with N power") is per-card (C1) | OP15-114 (gives the opponent's Characters +2000), ST21-017 (+5000) |
| C11 | **Wrong zone or target**. *Fixed*: "play this card" targets the card (`PlayThisClause`, about 125 cards, which played nothing) and a [Trigger] that plays its card leaves it in play; DON!! goes to the recipient the text names (`GiveDonClause`). OP15-103 and OP12-031 play; OP15-102's rest was E10 | OP15-103 ("play this card"), OP15-102 (rest), OP12-031 (DON!! to a named Leader) |
| C12 | **Counts**: gives 1 DON!! instead of up to 2, and allows the Leader. *Fixed* with C11's `GiveDonClause`: 2 DON!! to one of your Characters. ST21-001 plays | ST21-001 (Leader) |
| C13 | **Stats swapped in the data**: power holds a type. *Fixed*: `CardCompiler` repairs the scraped stats and attributes, so every entry loads (`LOAD_FAILED` 190 → 0) | OP12-028 |

The five cards with one compiled entry that failed to load (EB01-012, OP05-117, OP09-005, OP12-028, OP12-036) all load since C13.

## Leaders

| Leader | Deck | Needs |
|---|---|---|
| OP11-041 | Blue Yellow Nami | E5, E7, C5 (all done): plays |
| OP12-020 | Green Zoro | E9, C1 (both done): plays |
| OP16-001 | Red Ace | C2 (done) |
| ST21-001 | Red Luffy | C12 (done): plays |
| OP15-098 | Yellow Luffy | E6 (done): plays |

## Report gaps

Checks to add to `CardReadinessReport`, so that READY can be trusted for the starter decks:

- ~~a keyword in a name filter~~: `KEYWORD_AS_NAME` and `KEYWORD_MISSING` (C2)
- ~~a target count larger than any field can hold~~: `TARGET_COUNT` (C3)
- ~~"you may reveal N … from your hand:" with no reveal cost~~: `COST_UNREAD` (C5) names every cost wording the compiler can't read, reveals included
- a power reduction stored as a boost when the text lost its minus sign (needs C10's scraper fix to see the sign)
- ~~an effect the text has that no compiled effect does~~: `CATEGORY_UNREAD`, per category. It found that OP16-014's [On K.O.] plays a Character from the hand, not this card from the trash (`PlayThisClause` reads "play this card", not "play this Character card"): 65 of 74 starter cards READY

## Order

1. **E1 + E2:** `[Main]` on Events. 8 cards, plus 3 triggers.
2. **C1, C2, C3, C5, C7, C8:** compiler fixes that each touch several starter cards.
3. ~~**E3 + E4:** always-on effects and cost reduction.~~ Done; OP12-036, OP16-005, OP16-015 and OP15-102 are left for per-card fixes.
4. ~~**E5, E7, E8:** new trigger points and the reveal cost.~~ Done; OP16-015 is left for E11.
5. ~~**E6:** replacement effects.~~ Done; OP12-027 is left for a per-card fix.
6. **E9–E13, C4, C6, C9–C13,** then per-card fixes for anything left. ~~E9–E13~~ done: 60 of 74 starter cards READY (58 before). ~~C4, C6, C9–C13~~ done: 66 of 74. Left for per-card fixes: the eight cards the report still flags (EB02-022, OP09-005, OP11-114, OP12-027, OP12-036, OP15-102, OP16-005, OP16-015: joined or unusual conditions, and always-on wordings), and three it calls READY that are still wrong (EB01-012's condition, OP12-028's search filter, ST21-017's condition). The override mechanism for them is in place. The category check adds OP16-014 (its play from the trash). ~~Per-card fixes~~ done: an override for each of these 12 cards, after the engine learned either-of filters, battle protection by attacker and "not played by effects" (#95). 74 of 74 starter cards READY.
7. **Guards:** ~~a test that fails if any starter card has a report finding~~ (`StarterDeckReadinessTest`), and ~~a scripted test that plays each starter card at least once~~ (`StarterDeckPlayTest`, the MVP's done-check: each ability with a trigger the test sets up fires; passives and keywords aren't covered).
   - ~~**Card details during effect choices.**~~ Done: `i N` works on any card a decision offers that the chooser may see (`PlayerView.offered`, `PlayerView.canSee`), and prints what the card plays as (`CardText`) under its text. When an effect asked you to pick cards (a search's revealed cards, targets, Life cards), the choices show only names, and `i N` works only on hand and field entries. So a player can't read a card before choosing it (seen with OP15-108's search). Fix it in the same PR as the scripted Search test: `i N` works on any decision's choices, showing only what the chooser may see. Give it its own test, since scripted tests don't check what's printed.
8. **Round trip** (`CardRoundTrip --starters`): the data written back as card text and compared with the text. 64 of 74 starter cards matched. Four of the other ten were READY but wrong; ~~each now has an override~~ (67 of 74 match):
   - EB02-019: its [On Play] lost its Leader-type condition (its text writes the type in quotes);
   - OP06-018: the condition on its second boost, a count of the opponent's Characters by power, became "if you did";
   - OP10-030: the number of DON!! cards it sets active was lost, so it sets all of them;
   - OP16-001: its target has two alternatives, a name or a type with a power floor; only the power floor is kept.

   EB02-019 still differs in wording only: the data's "gains [Rush character]" is categorized as a grant, its printed wording isn't. The other six differ in wording only: OP12-027's text leaves out the attribute's name, OP15-102's scraped text lost a minus sign, OP16-015 matches a part of a name where the data lists three names, EB01-012 says none other where the data says at most 1, OP16-014 plays itself from the trash (where an [On K.O.] card already is), and ST15-003 says "up to 1" of a single Leader.

Re-run this audit after each step and update the counts above.
