# Card Data Pipeline

How a card gets from the community API to a runtime object, and how to run each step. For *why* the pipeline is split from the engine, see [ARCHITECTURE.md](../ARCHITECTURE.md).

```
CardScraper ──► raw/data/ ──► CardCompiler ──► compiled/data/ ──► CardDatabase (engine)
                                   │
                                   └──► csv/card_checklist.csv
```

## Running it

```bash
mvn exec:java -Dexec.mainClass="tools.CardScraper"             # 1. fetch raw JSON into src/main/resources/raw/data/
mvn exec:java -Dexec.mainClass="tools.CardCompiler"            # 2. compile into src/main/resources/compiled/data/
mvn exec:java -Dexec.mainClass="tools.CardCompatibilityReport" # 3. check coverage; writes csv/card_compatibility_report.csv
mvn exec:java -Dexec.mainClass="tools.CardReadinessReport"     # 4. check the data against the text and play each card; writes csv/card_readiness_report.csv and csv/card_categories_by_set.csv
```

Every path above is relative to the project root, wherever you run from: `ProjectPaths` walks up from the current folder to this project's `pom.xml`. Run from outside the project (the folder above it, for example) and a tool stops with a message, instead of writing a second `csv/` or reading another copy of the card data.

Optional tools:

```bash
mvn exec:java -Dexec.mainClass="tools.CsvGenerator"               # rebuild csv/card_names_subtypes.csv
mvn exec:java -Dexec.mainClass="tools.EffectTemplateCsvGenerator" # rebuild effect_templates_{generic,unique}.csv
mvn exec:java -Dexec.mainClass="tools.LexerCoverageReport"        # lexer coverage + manual_overrides_*.csv
mvn exec:java -Dexec.mainClass="tools.CardRoundTrip"              # the data written back as card text, compared with the text (below)
```

`LexerCoverageReport` writes two versions of each override file. `manual_overrides_{generic,unique}.csv` hold only the effect type, trigger and unknown tokens, and are committed. `manual_overrides_{generic,unique}_examples.csv` add the example ability text and stay on your machine.

`raw/`, `compiled/`, `csv/card_checklist.csv`, and `csv/effect_templates_{generic,unique}.csv` are gitignored and not shipped in this repo: they're large, regenerable outputs that reproduce most of the scraped card-text database in bulk. Nothing in `engine/` depends on them being present at build time, only on `CardDatabase`'s runtime load path finding data in `compiled/`.

> **Numbers look implausibly low?** Re-run `CardCompiler` before trusting `CardCompatibilityReport`. A stale `compiled/` directory written by an older compiler can make `CardDatabase` silently skip most cards on load.

## CardCompiler

`CardCompiler` deduplicates cards by `card_set_id` (keeping the base version over SP/Parallel variants), strips fields unused by the engine, appends a structured `abilities[]` array to each card using `Parser`, and populates each ability's `effects[]` array by running `EffectParser` on the effect body text. The lexer and grammar it relies on are documented in [effect-grammar.md](effect-grammar.md).

At the end of compilation it calls `CardChecklistCsvGenerator` to write `csv/card_checklist.csv`: a per-card checklist of unknown tokens and override flags for tracking parser coverage.

Deck searches get one more step. The word-level parser splits "look at N cards from the top of your deck; reveal up to M … and add it to your hand. Then, place the rest at the bottom of your deck in any order" into three effects and loses N. `SearchClause` runs after it and writes one `SEARCH_DECK` with N, M and the reveal's filters (types, card type, color, cost, power, "other than [Name]"). When the reveal joins different kinds of filter with "or", the count is fixed but no filter is kept. Other search wordings (play the card, trash the rest) are left to the parser, and `CardReadinessReport` still flags them.

Count conditions get one too. The parser finds the kind of condition ("If you have N or less Life cards") but not N, and a condition with no number is always true; it also read "your opponent has … in their hand" as your own hand. `ConditionClause` reads each "If …," clause it knows (Life, hand, DON!!, Characters, rested Characters, a Character with a cost of N, trash, deck; yours or the opponent's) and writes the condition and `conditionValue` onto the effects of that kind: −N for "N or less", N for "N or more". It skips a clause joined to another condition, an exact count, and "0 or less", which `conditionValue` can't express.

Keyword grants get one more. The parser reads "gains [Rush]" as a card named "Rush": a `GRANT_KEYWORD` with no keyword, which grants nothing. `KeywordClause` writes the keyword from each "gains [X]" onto the grants in order, removes a name filter that is only a keyword from `GRANT_KEYWORD` and `PREVENT_BLOCK`, and makes "This Character gains [X]" target the card itself (`THIS_CARD`). Other effects with a keyword in the name filter ("K.O. a Character with [Blocker]") mean a card that has the keyword, which a target can't express yet; the report flags them as `KEYWORD_AS_NAME`.

Power limits get one too. The parser stored "with 2000 base power or less" as a count of 2000 targets with no power limit, so the effect took every Character. `PowerClause` looks at each target whose count is 100 or more, finds that number in a power phrase ("P power or less", "a power of P or more", "Q to P power", "with P power"), writes `maxPower` / `minPower`, and sets the count from the same sentence ("up to N", "N of", or 0 for all). A count it can't place, usually a "+P power" from another clause that landed in the wrong effect, is left for the report's `TARGET_COUNT`. "Base power" is marked by `TargetClause`, below, so the engine compares the printed power.

Costs have their own reader, `CostClause`. `Parser` takes the cost off the front of the body: "(N)" or "[N]" (DON!! to rest), "DON!! −N" (DON!! to return), each with its reminder text, then "You may X:". `CostClause` splits that at commas and "and", gives a part with no verb the verb before it ("rest 1 of your DON!! cards and this Character" is two rests), and matches each part whole against one wording per cost type. A part that matches nothing, such as a filtered cost ("trash 1 Event from your hand") or one with no cost type ("reveal …", "rest 1 of your cards"), is left out, and the report's `COST_UNREAD` names it. "Turn N cards from the top of your Life cards face-up" is its own cost, `LIFE_FACE_UP`: the top N Life cards turn face-up and stay in Life, and it can't be paid while any of them is already face-up. Revealing or trashing hand cards with a filter ("reveal 2 Character cards with 8000 power from your hand", "trash 1 {Navy} type card from your hand") is a `REVEAL` or `TRASH` cost with a `filter`, read the way a search's filters are; only matching cards can pay, and revealed cards stay in the hand. A filter that doesn't fit one target ("a card with a [Trigger]", two kinds joined by "or") is left unread.

Whose cards an effect takes gets a step too. The parser picks a target's player, zone and limits from anywhere near the effect: a return with no owner ("up to 1 Character") became the opponent's, a return's or place's destination ("to the owner's hand") became its zone, which the engine reads as where to take the card from, and an "if" clause's power or cost ended up on the target. `TargetClause` finds each K.O., return, place and power effect's own phrase, in order, and when an ability has as many phrases as effects of that kind it reads from each: the owner from the words before any "with …" ("your opponent's", "your", "this Character", or no owner, which is any player's: `ALL`), the zone from "from your trash" and the like (or the field), "Leader or Character", and the phrase's own power and cost limits in place of any that aren't in it. A phrase that points back ("it", "the rest") is left alone.

The same step reads each target's filters, for rests, plays and "set … as active" as well: "rested", a color (not one inside a type or name, as in {Red-Haired Pirates}), "Character or Stage" (`CHARACTER_OR_STAGE`), "base cost" and "base power" (compare the printed number; without "base" the engine compares the number after changes), "no base effect" (a card with no effect text), an exact cost ("a cost of 3"), and a power or cost limit the parser lost. Filters stop at "and up to …", where a second target starts. A play keeps its player and zone. A Stage target is looked for in the Stage area.

Always-on abilities (no timing bracket) get the last step, `PassiveClause`. The parser gave "this Character cannot attack" no effect, "can attack Characters on the turn in which it is played" a play effect, "gains [Double Attack] and +2000 power" only the keyword, "gains +4 cost" a cost change to every Character, and "give this card in your hand −3 cost" a cost change to every card in your hand; it also often read the "If" as another condition. When a passive ability's whole text is one statement about this card, this Leader or your Leader (cannot attack, can attack Characters the turn it's played, gains a keyword and/or ±N power or cost, give it ±N power, or this card in your hand costs ±N), with an optional "If …," in front, `PassiveClause` replaces its effects with what the text says. The "If" must be a count `ConditionClause` reads, or your Leader's type or name; otherwise the ability is left alone and the report flags it (`CONDITION_UNREAD`). An always-on ability in any other wording ("+1000 power for every 5 cards in your trash", "all of your {X} type Characters gain …") keeps the parser's effects, and the report flags it too (`ALWAYS_ON_UNREAD`).

The engine applies always-on power, keyword and cost effects in `ContinuousEffects`: it clears them and applies them again from the current state whenever a card moves, DON!! is given or taken, the phase or turn changes, an ability resolves, and before any decision or battle. An effect holds while its card is in play (or, for "this card in your hand", while it's in the hand), its `[DON!! xN]` is met, its `[Your Turn]` / `[Opponent's Turn]` matches, and its condition holds, so it ends as soon as any of these stops being true. An always-on effect takes every card its target matches. Other effects on a passive ability fire on events.

Some abilities with no timing bracket start with an event instead: "When this Character is K.O.'d by your opponent's effect, …", "This effect can be activated when a card is removed from your or your opponent's Life cards. …". `EventClause` reads the event before the effects are parsed and gives the ability the trigger the engine fires for it (`KO_BY_EFFECT`, `KO_BY_OPPONENT_EFFECT`, `LIFE_REMOVED`, `OPPONENT_LIFE_REMOVED`, and `OPPONENTS_ATTACK` for "when your opponent attacks"); the text after the event is parsed as the effects. Other events stay passive, and the report flags their effects as `NOT_DISPATCHED`.

Replacement effects get one more: "If your {X} type Character would be removed from the field by your opponent's effect, you may trash 1 card from your hand instead." `ReplacementClause` reads the cards it protects (this Character, or your Characters with the phrase's filters, read as a search's are, "base" included, and "other than this Character"), the removal it replaces (K.O.'d, or removed from the field; by an effect, by your opponent's effect, by your opponent, in battle) and the action done instead, which must be a cost `CostClause` reads ("K.O. this Character" is the new `KO_SELF`). It gives the ability a `WOULD_BE_…` trigger, the action as its costs, and one `REPLACE` effect whose target is the protected cards. The engine offers it to the owner before the removal; if they pay, the card stays. An "instead" that isn't a cost ("give this Character −2000 power"), a protected phrase with a filter the reader doesn't keep ("rested", an attribute), or a removal joined to another stays passive and flagged.

Three more steps read mechanics that came with audit E9–E11. `CountBoundClause` reads a cost bound counted from the game ("a cost equal to or less than the number of your opponent's Life cards", or of DON!! cards on your or your opponent's field). The parser took "Life cards" as the zone to choose from, so the effect found nothing; the step writes `Target.maxCostOf` on the first effect that chooses a card, puts the zone back (the field, or the hand for a play "from your hand") and keeps "other than [Name]" as an exclusion. The engine counts the bound when the effect resolves.

`BasePowerClause` reads "… base power becomes N" into a `SET_BASE_POWER` effect: for your Leader (with an optional type), this Character, both, up to N of your opponent's Characters, up to N of your Leader or Character cards, or all of your [Name] cards; "during this turn" (`THIS_TURN`), "until the end of your opponent's next End Phase" (`OPPONENTS_NEXT_TURN`) or always-on. It drops the parser's effects that hold the same number (a TRASH of 7000 cards). After an "If", it keeps the parser's condition, or takes the one count `ConditionClause` reads; with neither, or for "becomes the same as …" and other subjects ("your monocolored Leader"), it leaves the ability alone and the report flags it (`BASE_POWER_UNREAD`). The engine's base power is the new number; boosts still add to it.

`RestrictionClause` reads turn-long restrictions and battle facts: "If this Leader battles your opponent's Character during this turn" (the condition `IF_BATTLED_CHARACTER`), "cannot attack your opponent's Characters with a base cost of N or less during this turn" and "you cannot set DON!! cards as active using Character effects during this turn" (`RESTRICT` effects, named by subtype), and "select up to N of your {X} type Characters … If the selected Character attacks during this turn, your opponent cannot activate [Blocker]" (a turn-long `PREVENT_BLOCK` on the chosen Character). All of them end with the turn. Other wordings are flagged `RESTRICTION_UNREAD`.

The last steps repair wordings the earlier ones get wrong. `OtherThanClause` makes "other than [Name]" an exclusion on any effect, not only a search's. `PowerSignClause` repairs power numbers: the scraped text dropped the minus from many reductions ("give up to 1 of your opponent's Characters 2000 power"), and a boost is always printed with "+", so an unsigned "give … N power" becomes a `POWER_REDUCE`; and "with 0 power or less" gets `maxPower` `Target.ZERO_OR_LESS`, because 0 means no limit. `PlayThisClause` gives "play this card" the target `THIS_CARD` (the parser wrote none, so it played nothing), with the count condition of its own sentence. `GiveDonClause` reads "give up to N rested DON!! cards to …": `value` is N and the target is who gets them (your Leader, your Leader or one of your Characters, N of your Characters, optionally named or typed), chosen by the player; before, the DON!! always went to your Leader. `SearchClause` also reads a search that plays the card ("look at N cards …; play up to M …") into a `SEARCH_PLAY`.

`Parser` gives a card with two triggers ("[On Play] / [On K.O.]") one ability per trigger, with the same cost and effect; it used to keep only the first. Before any of this, `CardCompiler` repairs the scraped stats so every entry loads: "NULL" is no value; where the fields shifted (the power or cost holds the types and the types hold the counter), the types and counter go back and the power or cost comes from another entry with the same ID; a target's attribute must be a real attribute (the parser also picked up "(Note: …)"); and of a card's two attributes ("Slash Special") the first is kept, since `CardData` holds one. A name loses its printing's label (`CardCompiler.baseName`): "(001)", "(Alternate Art)", " - OP01-016 (Reprint)", "[Serial Number]" and other brackets that name a promo, foil or event, so every printing of a card has one name and a name in an effect or condition matches all of them. A bracket that is part of the name, an alias, stays.

### Per-card overrides

Some cards the compiler can't get right in any general way. Their abilities are written by hand, one file per card ID, in [`src/main/resources/overrides/`](../src/main/resources/overrides/README.md), and `CardCompiler` uses them in place of what it parsed, for every entry with that ID. A file holds the card ID, a reason, and the abilities in compiled form; no card text. `mvn exec:java -Dexec.mainClass="tools.CardOverrides" -Dexec.args="<ID>"` starts one from the card's compiled abilities. The compiler refuses to run while any override is invalid, and `CardOverridesTest` checks every file. `CardReadinessReport` skips its data checks on overridden cards (they compare the text's patterns with the compiler's output) but still runs the engine and play checks.

## CardDatabase

`CardDatabase` loads compiled JSON at startup. Cards are indexed by `card_set_id` (primary) and by `name` (secondary, case-insensitive, multi-result).

| Method | Returns | Notes |
|---|---|---|
| `getCardData(id)` | `CardData` | O(1); throws `IllegalArgumentException` if not found |
| `getByName(name)` | `List<CardData>` | O(1); case-insensitive; multiple results for reprints |
| `getBySubtype(subtype)` | `List<CardData>` | O(n) `contains()` scan (multi-word subtype names cannot be tokenised on whitespace) |
| `getAllCards()` | `Collection<CardData>` | Unmodifiable view of the full index |

Each effect's conditions become **requirements** when it loads (`Requirement`, on `EffectData.requirements`): what is counted (Life, hand, trash, deck or DON!! cards, cards that pass a filter, the Leader, this card rested, the turn), whose, and a comparison with a number. The effect happens only if all of them hold. The compiler still writes the old `condition`, `conditionValue` and `subtype`, and loading turns them into requirements with the same meaning: −N becomes "at most N", a Leader name is the whole name. Overrides can write requirements directly, and two or more on one effect mean "and". An ability's own condition is still read only for [Your Turn] and [Opponent's Turn].

Multi-color cards (e.g., `"Green Yellow"` in the API) are fully supported: `ColorDeserializer` parses all space-separated color tokens into a `List<Color>` on `CardData.colors`. The CLI alternates ANSI color codes per character when displaying multi-color card names.

## CardCompatibilityReport

An offline check of every card in `CardDatabase` against what the engine implements. It flags:

| Flag | Meaning |
|---|---|
| `UNIMPLEMENTED_TRIGGER` | The ability's trigger (e.g. `[Main]`, `[On Block]`) isn't dispatched by the engine yet |
| `UNIMPLEMENTED_EFFECT` / `UNIMPLEMENTED_CONDITION` / `UNIMPLEMENTED_COST` | The parsed ability uses a mechanic the engine doesn't support |
| `COMPOUND_COST` | An ability with more than one cost. **Informational:** listed in the report but doesn't make a card fail, since `payActivationCost` pays compound costs all-or-nothing |
| `WHILE_IN_PLAY_DURATION` | A continuous effect that depends on its source staying in play (needs the recalculate-on-query layer) |
| `EMPTY_ABILITY` | The parser produced no effects for an ability (excluding pure keywords) |
| `UNKNOWN_TOKENS` | The lexer left words it couldn't classify |
| `NO_ABILITIES` | A card with text but no parsed abilities |

A card that passes has no failure flags: every parsed ability uses only implemented mechanics. Informational flags (`COMPOUND_COST`) are listed but don't count. **That is a static check, not proof the card plays correctly**: no card is executed.

### Current baseline

Re-verified 2026-12-11, after `COMPOUND_COST` became informational (#39). The data is unchanged since the OP15–OP17 and EB05 rescrape.

| | Cards |
|---|---|
| Total | 2851 |
| Passing the static check | 2246 (78.8%) |
| `UNIMPLEMENTED_TRIGGER` | 366 (`[Main]` 298, `[On Your Opponent's Attack]` 56, `[On Block]` 12) |
| `EMPTY_ABILITY` | 213 |
| `UNKNOWN_TOKENS` | 104 |
| `COMPOUND_COST` | 6 (informational) |
| `UNIMPLEMENTED_COST` | 0 (`LIFE` was split into `LIFE_TO_HAND` / `LIFE_TO_TRASH`) |
| `NO_ABILITIES` | 0 (was 107 at the end of Phase 2) |

Reclassifying `COMPOUND_COST` moved four cards with no other flags (`EB02-060`, `OP09-060`, `OP10-028`, `OP15-100`) from failing to passing (2242 → 2246). The other two compound-cost cards still fail on other flags: `EB05-017` (`UNIMPLEMENTED_TRIGGER`) and `OP11-022` (`EMPTY_ABILITY`). The contributor's run on a newer 2,967-card scrape showed the same +4 (2321 → 2325).

Update this table after each rescrape or parser change. Which of these gaps the MVP has to close is in [MVP.md](../MVP.md#engine-gaps).

**If the numbers look implausibly low** (for example, only a few hundred cards analyzed), regenerate `compiled/` with `CardCompiler` before trusting them. `compiled/` is gitignored and can go stale against the current schema. It has happened once already: a stale cache still used the old singular `"cost"` field instead of `"costs"`, so `CardDatabase` silently skipped most cards on load. The 1903/82% figure in `DEVLOG.md` is a real snapshot from Phase 2, measured with an older, looser version of the report.

## CardReadinessReport

`CardCompatibilityReport` checks that each card uses only building blocks the engine knows. `CardReadinessReport` checks whether those blocks say what the card says, and whether the card resolves in a game:

1. **Data checks.** It reads the card text a second, independent way, with a few narrow patterns, and compares it with the compiled abilities. For example, "look at 4 cards" needs a `SEARCH_DECK` with value 4.
2. **Engine check.** It flags abilities whose trigger the engine never fires.
3. **Play check.** It puts a copy of the card on the field of a real game between two built-in decks, resolves every ability the engine fires with random choices (costs aren't paid), and flags an error or a change in the number of cards.

```bash
mvn exec:java -Dexec.mainClass="tools.CardReadinessReport"                                          # every card
mvn exec:java -Dexec.mainClass="tools.CardReadinessReport" -Dexec.args="--deck decks/preset/red_Luffy.json"  # one deck, card by card
mvn exec:java -Dexec.mainClass="tools.CardReadinessReport" -Dexec.args="--card OP11-048"            # one card
```

`--deck` and `--card` can be repeated. The CSV has card IDs, names and findings, never card text. Each finding's kind says who fixes it:

| Kind | Check | Meaning |
|---|---|---|
| DATA | `LOAD_FAILED` | The compiled entry can't be read (another entry with the same ID may still load) |
| DATA | `TRIGGER_MISSING` | The text has a trigger, such as `[On K.O.]`, with no ability for it |
| DATA | `EMPTY_ABILITY` | An ability with no effects |
| DATA | `SEARCH_COUNT` | "Look at N cards" stored without N, so the engine looks at the whole deck |
| DATA | `SEARCH_FILTER` | The search lost its type or cost filter |
| DATA | `OTHER_THAN_INVERTED` | "other than [Name]" stored as a filter for only that name |
| DATA | `UNKNOWN_NAME_FILTER` | A name filter that matches no card's name: a trigger or type ended up there |
| DATA | `KEYWORD_AS_NAME` | A keyword ("rush", "blocker") stored as a name filter, so it looks for a card's name |
| DATA | `FILTER_LOST` | A target filter in the text ("rested", "base cost", "base power", a color, "no base effect", "Character or Stage") that no target in the data has |
| DATA | `TARGET_ZONE` | A return or place whose zone is where the card goes ("hand", "deck"), so the engine takes cards from there |
| DATA | `TARGET_COUNT` | A target count of 100 or more, which no field can hold: a power or cost stored as the count |
| DATA | `KEYWORD_MISSING` | A `GRANT_KEYWORD` with no keyword, so it grants nothing |
| DATA | `CONDITION_NUMBER` | A count condition with no number, so it's always true |
| DATA | `POWER_SIGN` | A power reduction stored as a boost |
| DATA | `COST_MISSING` | "You may trash N cards from your hand:", "You may rest N of your DON!!" or "DON!! −N" with no cost in the data |
| DATA | `COST_UNREAD` | A cost wording `CostClause` can't read, so the compiled ability leaves that part out |
| DATA | `CONDITION_UNREAD` | An always-on ability `PassiveClause` would compile but for its "If", which it can't read, so the condition may be wrong |
| DATA | `ALWAYS_ON_UNREAD` | An always-on power, keyword or cost ability in a wording `PassiveClause` doesn't read, so the parser's effects (often wrong) are applied |
| DATA | `BASE_POWER_UNREAD` | "base power becomes N" with no `SET_BASE_POWER` of N in the data |
| DATA | `COUNT_BOUND_UNREAD` | "a cost equal to or less than the number of …" with no counted bound (`maxCostOf`) on any target |
| DATA | `RESTRICTION_UNREAD` | A turn-long restriction or "battles your opponent's Character during this turn" that `RestrictionClause` reads, missing from the data |
| DATA | `CATEGORY_UNREAD` | The text is in a [category](#categories) that no compiled effect, cost or target does (the detail names it): a Removal card with no `KO`, `TRASH`, `RETURN_TO_HAND` or deck move on the opponent's cards, a Draw card with no `DRAW`, a Recursion card with nothing from the trash. A Vanilla card must have no effects. Unique is never flagged |
| DATA | `STRAY_ADD_DON` | An `ADD_DON` effect when the text never mentions the DON!! deck |
| ENGINE | `NOT_DISPATCHED` | An ability whose trigger the engine never fires (`[On Block]`), or a passive ability's effect that isn't always-on power, keyword or cost (the detail names its types), usually an event `EventClause` doesn't read |
| PLAY | `CRASHES` | Resolving the card threw an error |
| PLAY | `CARDS_LOST` | Resolving the card changed the number of cards in the game |

A card with no findings is READY. **READY means no check failed, not that the card is proven right**: the patterns cover common wording only, and the play check finds crashes and lost cards, not wrong outcomes.

### Readiness baseline

Baseline measured 2026-12-12 on `main`, before any compiler fix. Now: after the search fix (#73), `[Main]` on Events (#76), condition numbers (#77), keyword grants (#79), power limits (#80), costs (#81), whose cards (#82), target filters (#83), always-on effects (#85), event triggers with reveal costs (#86), replacement effects (#87) and the turn rules of E9–E12 (#88) the compiler fixes C4, C6 and C9–C13, the category check, and names without printing labels:

| | Baseline | Now |
|---|---|---|
| Checked | 2851 | 2851 |
| READY | 1197 (42.0%) | 1756 (61.6%), with `COST_UNREAD`, `TARGET_ZONE`, `FILTER_LOST`, `CONDITION_UNREAD`, `ALWAYS_ON_UNREAD`, `BASE_POWER_UNREAD`, `COUNT_BOUND_UNREAD` `RESTRICTION_UNREAD` and `CATEGORY_UNREAD` new (1415 before `CostClause`, 1483 before `TargetClause`, 1477 before filters, 1549 before always-on effects, 1612 before event triggers, 1700 before replacements, 1739 before the turn rules, whose three new checks took 11 cards off READY that they then fixed, 1744 before the compiler fixes, 1897 before the category check, which took 135 cards off READY, 1762 before names lost their printing labels, which showed that "film" in 9 cards' name filters is a type) |
| `NOT_DISPATCHED` | 804 | 211 (528 before always-on effects, 310 before event triggers, 251 before replacements; a second trigger that is `[On Block]` now counts) |
| `CONDITION_NUMBER` | 382 | 191 (two misreads the cost fix uncovered) |
| `UNKNOWN_NAME_FILTER` | 245 | 96 (87 before names lost their printing labels: "film" matched a printing's label) |
| `STRAY_ADD_DON` | 241 | 82 |
| `SEARCH_COUNT` | 233 | 64 |
| `LOAD_FAILED` | 203 (all have another entry with the same ID that loads) | 0 (190 before the stat repair) |
| `EMPTY_ABILITY` | 199 | 183 |
| `CRASHES` | 183 (181 are a target with no player, #69) | 0 |
| `COST_MISSING` | 147 | 4 (276 with the DON!! −N check, before `CostClause`) |
| `SEARCH_FILTER` | 110 | 23 |
| `TRIGGER_MISSING` | 74 | 32 (74 before a second trigger was kept) |
| `OTHER_THAN_INVERTED` | 61 | 0 (40 before `OtherThanClause`) |
| `CARDS_LOST` | 8 (a `TRASH` with no zone can trash your Leader) | 0 |
| `KEYWORD_MISSING` | (new) | 2 (165 before `KeywordClause`) |
| `KEYWORD_AS_NAME` | (new) | 17 (184 before) |
| `TARGET_COUNT` | (new) | 18 (60 before `PowerClause`) |
| `COST_UNREAD` | (new) | 163 (233 before reveal and filtered trash costs) |
| `TARGET_ZONE` | (new) | 10 (138 before `TargetClause`) |
| `FILTER_LOST` | (new) | 76 (215 before filters) |
| `CONDITION_UNREAD` | (new) | 82 |
| `ALWAYS_ON_UNREAD` | (new) | 90 |
| `BASE_POWER_UNREAD` | (new) | 6 (16 before `BasePowerClause`) |
| `COUNT_BOUND_UNREAD` | (new) | 0 (12 before `CountBoundClause`) |
| `RESTRICTION_UNREAD` | (new) | 0 (4 before `RestrictionClause`) |
| `CATEGORY_UNREAD` | (new) | 394: Recursion 101, Deck setup 60, Disruption 47, Boost 45, Protection 37, Removal 36, Life 25, Give DON!! 21, others under 20 |

A card can have several findings. Update this table after each compiler or engine fix.

### Categories

The report also sorts each card by what it does, so readiness can be read per kind of effect: "most Removal cards work, almost no Protection cards do" says which fix to make next. `CardCategories` reads the card text, not the compiled data, so a card the compiler got wrong still counts in the category it's meant to be in. A card can be in several categories.

| Category | What the card does |
|---|---|
| Vanilla | No effect, or keywords only |
| Removal | Takes the opponent's cards off the field: K.O., back to hand or deck, trash |
| Disruption | Weakens what stays: rest it, lower its power or cost, stop it acting, negate it |
| Boost | Adds power |
| Draw | Draws cards |
| Search | Looks through the deck for a card |
| Deploy | Plays a card without paying for it the usual way |
| Ramp | More DON!!: from the DON!! deck, or set active |
| Give DON!! | Gives DON!! to a Leader or Character |
| Reactivate | Sets your rested Characters or Leader active again |
| Life | Changes Life cards: adds, moves to hand, turns face-up, trashes |
| Protection | Keeps your cards on the field: "can't be K.O.'d", "… instead" |
| Grant | Gives keywords or other abilities |
| Recursion | Gets cards back from the trash |
| Cost cut | Lowers what your cards cost to play |
| Hand attack | Makes the opponent trash or place cards from their hand |
| Deck setup | Puts cards on top of or under your own deck, shuffles it, or trashes from its top |
| Unique | Has effects none of the above cover: the likeliest to need a hand-written fix |

Two more columns describe each card: **keywords** it has itself (Blocker, Rush, Rush: Character, Double Attack, Banish, Unblockable; not ones it gives to others) and **timing**, when its effects happen (On Play, When Attacking, Activate: Main, Counter, Trigger, …, With DON!! for `[DON!! xN]`, and Always for an effect written before any timing tag).

`csv/card_readiness_report.csv` has the set, categories, keywords and timing of every card. `csv/card_categories_by_set.csv` has the cards and READY cards in each category, for each set and for all sets (`ALL`). The summary prints the overall table.

The categories are also a check. `CATEGORY_UNREAD` flags a card whose text is in a category when nothing in its compiled data does that kind of thing. It's a coarse check: it asks only whether some effect of the right kind is there, not whether it's the right one, so a card can pass with a wrong effect. What it catches is an effect that's missing or compiled as something else ("draw" compiled as `SET_DON_ACTIVE`, "add to your hand" as `ADD_DON`, "−3 cost" as `TRASH`, "play this card from your trash" as a play from the hand). A power reduction stored as a `POWER_BOOST` below 0 on the opponent's cards counts as Disruption, not Boost.

The patterns cover common wordings. A restriction ("you cannot add Life cards to your hand", "you cannot set DON!! cards as active") and a battle K.O. ("K.O.'s your opponent's Character") aren't the effects they name. Text that lost its minus sign (C10 in the [starter deck audit](planning/starter-deck-audit.md)) is still read as Disruption when it targets the opponent's cards.

Measured 2026-12-12, with `[Main]` counted as fired (#77):

| Category | All cards | READY | Starter decks | READY |
|---|---|---|---|---|
| Vanilla | 327 | 99.7% | 16 | 100% |
| Removal | 456 | 62.1% | 18 | 72.2% |
| Disruption | 439 | 56.7% | 9 | 55.6% |
| Boost | 500 | 50.0% | 10 | 40.0% |
| Draw | 396 | 61.6% | 6 | 66.7% |
| Search | 243 | 52.7% | 8 | 62.5% |
| Deploy | 401 | 59.1% | 7 | 57.1% |
| Ramp | 208 | 66.3% | 2 | 50.0% |
| Give DON!! | 126 | 61.1% | 8 | 87.5% |
| Reactivate | 79 | 57.0% | 2 | 50.0% |
| Life | 206 | 53.4% | 5 | 60.0% |
| Protection | 110 | 8.2% | 2 | 0% |
| Grant | 184 | 7.1% | 3 | 33.3% |
| Recursion | 102 | 42.2% | 1 | 0% |
| Cost cut | 16 | 12.5% | 2 | 0% |
| Hand attack | 42 | 54.8% | 0 | |
| Deck setup | 151 | 59.6% | 0 | |
| Unique | 123 | 24.4% | 1 | 0% |

Protection, Grant and Cost cut were low because they are mostly always-on effects and replacement effects. The engine now applies always-on effects (E3, E4): after that fix, Grant is 16.3% READY and Cost cut 25.0%. Most of the rest are always-on wordings `PassiveClause` doesn't read yet and replacement effects (E6), at 5.5% for Protection.

## CardRoundTrip

`CardRoundTrip` writes each card's compiled abilities back as card text (`CardText`, the same text `i N` shows under "Plays as:") and compares it with the printed text. Wordings never match, so it compares facts each text mentions:

- **numbers:** costs, powers, counts;
- **names:** `[Name]`, tags left out;
- **types:** `{Type}`, `"Type"` or `[Type] type`;
- **attributes:** `(Slash)`;
- **timing**, **own keywords** and **categories:** `CardCategories` run on both texts, so the categories say whether the data does what the text does.

A card whose facts all agree is MATCH; otherwise each missing or extra fact is listed. It's a lead, not a finding: some differences are only wording ("no other [Name]" against "1 or less"), and some are the printed text's ("3 cost" where the scrape lost a minus sign). It finds what the readiness checks don't look for, such as a lost condition, a lost alternative or a count that became "all".

```bash
mvn exec:java -Dexec.mainClass="tools.CardRoundTrip"                                   # every card
mvn exec:java -Dexec.mainClass="tools.CardRoundTrip" -Dexec.args="--starters"          # the preset decks
mvn exec:java -Dexec.mainClass="tools.CardRoundTrip" -Dexec.args="--sample 25 --seed 7" # 25 at random, the same 25 each time
mvn exec:java -Dexec.mainClass="tools.CardRoundTrip" -Dexec.args="--card OP11-048"     # one card; --deck works too
```

It writes `csv/card_round_trip.csv`, which holds both texts, so it stays on your machine like the card data. With 20 cards or fewer it also prints each card's two texts and differences.

## CsvGenerator

A standalone offline tool that rebuilds `card_names_subtypes.csv` from compiled data (or falls back to raw), strips parenthetical variant suffixes and trailing ` - SETID` patterns from card names, deduplicates on `(name, cardType)`, and writes a sorted CSV.
