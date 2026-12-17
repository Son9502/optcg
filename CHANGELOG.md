# Changelog

What each finished phase delivered, and from v1 on, what each version delivers. Work merged to `main` but not yet part of a finished version is under **Unreleased**. For what's next, see [ROADMAP.md](ROADMAP.md). For how each piece was built (by hand vs. AI-assisted), see [DEVLOG.md](DEVLOG.md).

> Card-coverage figures recorded while these phases were underway came from an older, looser `CardCompatibilityReport` that called passing cards "fully playable". The report has since been made stricter and only claims a static check; the current figure is in the [README](README.md#current-status).

---

## Unreleased: v1 (MVP) in progress

Mostly design and planning so far, plus one rules fix and the first step 1 groundwork.

**Engine**
- Five starter decks of real cards: Blue Yellow Nami, Green Zoro, Red Ace, Red Luffy and Yellow Luffy (Red Ace and Yellow Luffy are new)
- A game now uses the starter decks. `--test-decks` starts a game with the 12 made-up decks instead, which check the engine's rules. Without card data, a plain start says how to get it and points to `--test-decks`
- Seeded games: `GameFactory.createGame` and `createTestGame` take a seed, and `Main` accepts `--seed <number>` and prints each game's seed, so the same seed and decks deal the same cards
- Player controller types in `engine.control`: `PlayerController`, `Decision`, `DecisionType`, `Option`, a sealed `Move`, and `PlayerView` (a per-decision snapshot without hidden information). Nothing calls them yet
- Every card gets a per-game `instanceId`, assigned by `GameState` at game creation (same decks, same ids, whatever the seed), with `getCardByInstanceId` to look one up. Moves name cards by it
- One input reader: `Main` creates a single `InputHandler` and passes it to deck selection, `CliController` and `CliPlayerController`, replacing the two `Scanner`s on standard input. Piped input now plays through instead of crashing at the first mulligan, and running out of input stops the game with a message
- `CliPlayerController`: the `PlayerController` for a person at the terminal (numbered options, shared reader)
- The main phase goes through `Decider`. `LegalMoves` builds one flat list of complete moves (play, give DON!!, attack, activate, end phase) and `MainPhase` applies the chosen one. At the terminal, the "Reveal" menu items became the commands h, f and o, which show the game without making a move. Rules that lived in the menu are now in the engine and corrected:
  - only cards you can afford are offered (the menu let you pick any card and then refused it)
  - DON!! can be given to a rested Leader
  - an attacker with `RUSH_CHARACTER` can't target the Leader
  - activating an ability fires only that ability, and abilities that wouldn't fire aren't offered
  - the main phase stops as soon as the game is won, instead of waiting for End Phase
  - playing a Stage over another replaces it without a y/n question
- At the terminal, the main phase is a short menu of groups (Play a card, Give DON!!, Attack, Activate an ability, each with how many choices it holds, then End phase) instead of one long list. Choosing a group opens its list, with `0` to go back; an attack is chosen in two steps, attacker then target, each showing power. The engine still asks for and gets one complete move: `Option` gained a `path`, the option as menu steps, which `LegalMoves` fills and `CliPlayerController` turns into menus. New commands at every question: `t` (both trashes), `i N` (details of the card in entry N) and `?` (help). After any command the question is printed again
- Preset decks of real cards: Red Luffy, Green Zoro and Blue Yellow Nami, as card-ID lists in `decks/preset/`. `DeckListReader` reads them, `GameFactory` builds a game from any mix of built-in and listed decks (`DeckChoice`), and the deck menu offers them (13–15) when the compiled card data is present. `PresetDeckGameTest` plays random games between every pair of presets; it needs the card data, so it is skipped in CI
- `CardDatabase` no longer prints a line for every file it loads
- Events resolve their `[Main]` (#22). Playing an Event fired `[On Play]`, which Events don't have, so no Event effect ever happened. "[Trigger] Activate this card's [Main] effect" now does that (a new `ACTIVATE_MAIN` effect, 54 cards; it compiled to setting DON!! active)
- An ability that fires on its own (`[Main]`, `[On Play]`, `[Counter]`, `[Trigger]` …) with a cost is skipped if the cost can't be paid; otherwise the player is asked whether to pay (`PAY_COST`, through `Decider`), and the cost is paid first. Before, the effect happened for free
- Effects that remove or move a card (K.O., trash, return to hand, to the deck, play) never take a Leader. Compiled data with no zone and no card type offered it, so a card could trash its own Leader
- `RandomController` (picks uniformly with its own seed) and a decision log: `Decider.log()` records every answer with its turn, phase, chooser, the options offered and the index chosen. The seed, the decks and the chosen indices replay a game exactly
- Whole-game test (`RandomGameTest`): two `RandomController`s play each of the 12 built-in decks to a winner with no input, under a decision cap so a loop fails instead of hanging; the same seeds give the same log twice, and replaying the log's indices gives the same game. 600 games across all decks ran clean locally
- `GameEngine(state, player1, player2)`: a game run only by controllers, with no input reader and no pauses
- `--fast`: no pause after automatic phases, for piped input and replays (a piped game that took a minute takes 3 seconds)
- Effect choices go through `Decider`, asked of the player whose effect it is: targets (one card per question, with "Choose none" / "Stop here"), deck-search picks, life cards to flip, and the branch of a "choose one" effect. Before, the terminal asked whoever was at the keyboard, since the selectors were never told who was choosing. Labels never name a card the chooser can't see: face-down life cards and the other player's hand are shown by position
- Activation costs that need a choice are decisions: which hand cards to trash and which Characters to rest (`COST_TRASH`, `COST_REST`). Before, the first cards in hand or on the field paid silently
- `CliController` reads no input: every in-game choice is asked through `Decider`. "Choose one" labels moved to `EffectText`
- The block, counter and trigger windows after an attack go through `Decider` too, asked of the defender, so scripted players can play a whole attack with no input. `Battle` runs them; `LegalMoves` builds the options. Each window is one numbered question with a pass option, replacing a y/n question followed by a list with Cancel. The question shows both cards' power, including counters played so far. Changed with the move:
  - the [Trigger] question is only asked for a life card that has a [Trigger]; other life cards go to hand without a question (before, every life card taken asked "Activate trigger?")
  - copies of a counter card in hand are offered once
  - resting a Blocker that blocks is done by the engine, not the screen code
- `Decider`, the only caller of `PlayerController.choose`: it asks the decision's chooser with their own `PlayerView` and rejects an answer that isn't an option. `ScriptedController` plays a list of moves and fails loudly on one that isn't offered
- The mulligan is the first decision asked through `Decider`: `GameEngine` takes a controller for each player, and scripted players can start a game with no input. At the terminal it is now a numbered choice (1 keep, 2 mulligan) instead of y/n
- The 1 s pause after automatic phases moved from `GameEngine` into `CliController` (`pauseAfterAutomaticPhase`, delay configurable, 0 for none), so rules code never sleeps
- New command `l` at every question: both Leaders with their text, power, life and attached DON!!, without opening either field

**Fixes**
- Deck searches ("look at N cards; reveal up to M … and add it to your hand") looked at the whole deck, ignored their filters and gave a DON!! card besides: the parser lost N and read "add" as ADD_DON. A new compiler step, `SearchClause`, writes N, M and the filters onto one `SEARCH_DECK`. The rest now go to the bottom of the deck, as the cards say (they went back on top). Readiness: `SEARCH_COUNT` 233 → 75 cards, `SEARCH_FILTER` 110 → 23, `STRAY_ADD_DON` 241 → 86, READY 1197 → 1290
- Count conditions ("If you have 2 or less Life cards", "If your opponent has 5 or more cards in their hand") had no number, so they were always true, and the opponent's counts were read as yours. A new compiler step, `ConditionClause`, writes the condition and its number. "DON!! cards on your field" now counts rested and given DON!!, not only active ones. Readiness: `CONDITION_NUMBER` 382 → 225 cards, READY 1565 → 1647; 4 starter cards fixed, and the 8 left need other kinds of condition
- Keyword grants ("gains [Rush]") granted nothing: the parser stored the keyword as a card name. A new compiler step, `KeywordClause`, writes the keyword, drops the keyword-only name filter, and makes "This Character gains [X]" target the card itself. `CardReadinessReport` flags a grant with no keyword (`KEYWORD_MISSING`, 165 → 2 cards) and a keyword stored as a name (`KEYWORD_AS_NAME`, 184 → 20, which mean "a card with [Blocker]"). READY 1634 → 1665. The Red Ace Leader (OP16-001) plays
- Power limits on targets ("K.O. up to 1 … with 2000 base power or less") took every Character: the parser stored the power as the number of targets. A new compiler step, `PowerClause`, writes the power limit and the real count. `CardReadinessReport` flags a target count no field can hold (`TARGET_COUNT`, 60 → 19 cards; the rest are a "+N power" that landed in the wrong effect). Fixes OP16-010, OP16-011 and OP11-051's return
- Costs were dropped, so the effect was free: "trash 1 card from your hand" (the compiler wanted "from hand"), "DON!! −N" (its reminder text swallowed the number), anything after a comma, and the second half of "rest 1 of your DON!! cards and this Character". Cost reading moved to `CostClause`, which also reads "the top or bottom of your Life cards" and "rest N of your Characters", and no longer compiles "place a card from your hand at the bottom of your deck" or "turn a Life card face-down" as trashing it. The parser also reads "[On Play] / [When Attacking]" (keeping the first trigger) and DON!! costs whose scraped text lost a minus sign or parentheses. `CardReadinessReport` flags a cost wording the compiler can't read (`COST_UNREAD`, 233 cards, mostly filtered costs and costs with no cost type yet) and a missing DON!! −N. `COST_MISSING` 276 → 5; 156 more cards READY. Fixes OP11-118, OP15-113, and the costs of OP11-041 (Leader) and OP12-028
- Effects took the wrong player's cards, or none. "Return up to 1 Character … to the owner's hand" (either player's) was stored as the opponent's only; the zone of a return or place was where the card goes, which the engine reads as where it comes from, so "return to hand" picked a card already in a hand and did nothing (138 cards); and a condition's words leaked into the target ("if your opponent has a Character with 7000 power or more, up to 1 of your Characters gains" boosted the opponent's). A new compiler step, `TargetClause`, reads each K.O., return, place and power effect's owner, zone, card type and limits from its own phrase. `CardReadinessReport` flags a return or place whose zone is its destination (`TARGET_ZONE`, 138 → 10 cards); 83 more cards READY. Fixes OP11-056, P-056, OP11-118, OP06-018 and ST21-017's targets
- Target filters were lost: "rested", "base cost", "base power", a color, "Character or Stage" and "no base effect", so "K.O. up to 1 of your opponent's rested Characters" took an active one. `Target` gained `rested`, `baseCost`, `basePower` and `noEffect`, and `CardType` gained `CHARACTER_OR_STAGE`. A cost or power filter now compares the cost or power after changes, and the printed one only when the text says "base". `TargetClause` reads these filters, an exact cost ("a cost of 3"), and a limit the parser lost, for rests, plays and "set … as active" too; a Stage target gets the Stage area. Playing a card from hand no longer drops "other than [Name]". `CardReadinessReport` flags a lost filter (`FILTER_LOST`, 215 → 86 cards); 72 more cards READY. Fixes OP06-036's, OP11-056's, OP12-029's, OP12-038's, OP09-107's, OP15-106's and EB02-022's filters
- Always-on effects were never applied: "[Opponent's Turn] This Character gains +2000 power", "[DON!! x2] This Character gains [Rush]", "this Character cannot attack", "give this card in your hand −3 cost". `ContinuousEffects` applies always-on power, keyword and cost effects while their card is in play (or in the hand, for "this card in your hand"), their `[DON!! xN]` is met, their turn matches and their condition holds, and drops them as soon as any of these stops; `GameState` tracks whose turn it is. A new compiler step, `PassiveClause`, writes these abilities from their text when they're one statement about the card or your Leader with an optional "If …,". "[DON!! X1]" with a capital X is now read. Rush is checked when a card attacks, so one that gains Rush after it's played can attack; a `RUSH_CHARACTER` card can attack Leaders from its next turn (before, never). `CardReadinessReport` counts always-on effects as applied and flags an "If" `PassiveClause` can't read (`CONDITION_UNREAD`, 82 cards) and an always-on wording it doesn't read (`ALWAYS_ON_UNREAD`, 91). `NOT_DISPATCHED` 528 → 310 cards; READY 1549 → 1612. Fixes OP10-011, OP11-058, EB02-019, and the always-on halves of OP16-003 and ST21-015
- `[On Your Opponent's Attack]` never fired, and `[When Attacking]` fired after the block and counter steps instead of when the attack was declared. Declaring an attack (`BattleSystem.declareAttack`) now fires the attacker's `[When Attacking]`, then the defender's `[On Your Opponent's Attack]` on their Leader, Characters and Stage, before the block step; an attack whose attacker an effect took off the field ends there. Abilities timed by an event with no bracket fire too: "when a card is removed from your (or your opponent's) Life cards" whenever a card leaves a Life area, and "when this Character is K.O.'d by an effect" (or "by your opponent's effect") after a K.O. effect. A new compiler step, `EventClause`, gives these abilities their trigger. Fired abilities now respect `[Your Turn]` / `[Opponent's Turn]`. Costs can reveal hand cards ("You may reveal 2 Character cards with 8000 power from your hand:", a new `REVEAL` cost) and trash only matching ones ("trash 1 {Navy} type card"): `Cost` gained a `filter`, and the player chooses among the cards that match. `COST_UNREAD` 233 → 175 cards, `NOT_DISPATCHED` 310 → 251; READY 1612 → 1700. Fixes OP11-041 (Leader), ST15-003, and the reveal costs of OP16-002, OP16-003, OP16-007, OP16-010 and OP16-011
- Replacement effects ("If your {X} type Character would be removed from the field by your opponent's effect, you may trash 1 card from your hand instead") did nothing, or happened at once as if they were always-on. Before a Character is K.O.'d in battle, K.O.'d by an effect, or returned, placed or trashed by an effect, `AbilityManager.replaceRemoval` offers its owner each replacement on their cards in play that covers that removal and that card and whose cost they can pay; if they pay, the card stays. A new compiler step, `ReplacementClause`, reads the protected cards, the removal and the action done instead, as a cost; "K.O. this Character" is a new cost (`KO_SELF`), and `CostClause` also reads "rest N of your cards", "rest N of your active DON!! cards" and "return N DON!! cards from your field to your DON!! deck". A filter phrase with "N or more" next to a type and a card type was read as two filters joined by "or" and dropped. `NOT_DISPATCHED` 251 → 210 cards; READY 1700 → 1739. Fixes OP15-098 (Leader) and OP16-014
- Four mechanics were missing, so their cards did something else. "Base power becomes N" became a stray effect (a TRASH of 7000 cards): it's now a `SET_BASE_POWER` effect, for the turn, until the end of the opponent's next turn, or always-on, and power boosts add to the new base. "A cost equal to or less than the number of your opponent's Life cards" looked for Characters in the Life area: `Target` gained `maxCostOf`, a bound counted when the effect resolves (Life cards, or DON!! on either field). "Turn 1 card from the top of your Life cards face-up" was paid by trashing it: it's its own cost, `LIFE_FACE_UP`. And turn-long rules: "if this Leader battles your opponent's Character during this turn" (a new condition), "cannot attack your opponent's Characters with a base cost of N or less during this turn" and "you cannot set DON!! cards as active using Character effects during this turn" (`RESTRICT` effects), and "if the selected Character attacks during this turn, your opponent cannot activate [Blocker]"; all end with the turn. New compiler steps `BasePowerClause`, `CountBoundClause` and `RestrictionClause` read them, and `CardReadinessReport` flags what they can't (`BASE_POWER_UNREAD`, `COUNT_BOUND_UNREAD`, `RESTRICTION_UNREAD`); 11 cards it had called READY were wrong this way and are now fixed. READY 1739 → 1744; starter cards 58 → 60 of 74. Fixes OP12-020 (Leader), ST21-003, OP10-030, OP05-116, the [On Play] of OP15-102 and the [On Your Opponent's Attack] of OP16-015
- Type filters with more than one word ("Straw Hat Crew") never matched, because card types were split on spaces. They now match the whole phrase, and `"A|B"` matches either
- "other than [Name]" in a search is now an exclusion (`Target.excludeName`), not a filter for only that name
- Effect targets with no player in the compiled data (405 cards, #69) crashed the game; they now mean the effect controller's own cards, since card text names the opponent whenever it means them. Found by the first random games with real cards: 75 of 180 crashed
- A "play a card" effect with no zone in the compiled data played from the field, so a card could play itself and loop until the stack ran out. It now plays from the hand, and `playCardFree` refuses a card that is already in play
- The built-in decks gave each copy of a card its own card ID, so the main phase offered "Play X" once per copy. Copies now share one ID, as real cards do
- A Character K.O.'d in battle no longer prints "No Don cards to detach" twice
- A life card's [Trigger] text no longer prints as "[Trigger] [Trigger] …"
- The winning attack no longer crashes the game: hitting a Leader with no life left put an empty entry into the trigger list, and the trigger window failed on it
- Tools and `CardDatabase` find their folders from the project root (`ProjectPaths`, which walks up to this project's `pom.xml`) instead of the folder they were started from. Started from the folder above the project, they used to write a second `csv/` there and read a stale copy of the card data without saying so; now they stop with a message
- `.gitignore`: the three committed CSVs are listed as exceptions to `csv/*`, so the ignore file matches what's committed
- `DON_REST` costs ("rest N of your DON!!") now rest active, unattached DON!! from the cost area. Before, they looked for DON!! on the field, where none are ever placed, so those abilities could never be activated. A `DON` and a `DON_REST` cost on the same ability can no longer count the same DON!! twice (#39)
- `CardCompatibilityReport`: `COMPOUND_COST` is now informational and no longer makes a card fail, since compound costs are paid all-or-nothing (#39). Baseline in [card-pipeline.md](documentation/card-pipeline.md#current-baseline) updated: 2246 of 2851 cards pass (78.8%)

**Tools**
- `CardReadinessReport`: checks each card's compiled abilities against its text (search counts and filters, "other than" names, name filters, condition numbers, costs, triggers, stray ADD_DON), flags triggers the engine never fires (`[Main]` now counts as fired), and resolves each card in a test game to catch crashes and lost cards. `--deck` and `--card` print findings card by card. Baseline in [card-pipeline.md](documentation/card-pipeline.md#readiness-baseline): 1197 of 2851 cards READY

- Card categories in `CardReadinessReport`: each card's categories (Removal, Disruption, Boost, Draw, Search, Deploy, Ramp, Give DON!!, Reactivate, Life, Protection, Grant, Recursion, Cost cut, Hand attack, Deck setup, Vanilla, Unique), its own keywords and its timing, read from the card text by `CardCategories`. The report shows how many cards in each category are READY, overall and per set (`csv/card_categories_by_set.csv`). Figures in [card-pipeline.md](documentation/card-pipeline.md#categories)

**Design**
- Player controller layer designed ([controller-layer.md](documentation/planning/controller-layer.md)): one `PlayerController` interface for every player, engine-built legal-move lists, `PlayerView` for hidden information, and a decision log that replays games exactly
- [ARCHITECTURE.md](ARCHITECTURE.md): the system described as roles (librarian, referee, decider, players, evaluator, CPU, advisor, recorder), with what each must not do; a table of where each trigger is dispatched

**Planning**
- [Starter deck audit](documentation/planning/starter-deck-audit.md): every card in the five starter decks checked against its text. 26 of 74 play as written; the other 48 are grouped into engine and compiler fixes, in order. `MVP.md` brought up to date: steps 1–3 done, steps 4–5 in progress
- Custom decks are part of the MVP (item 11, work-order step 13): deck lists in `~/.optcg/decks/`, checked by one `DeckValidator` that the deck menu and a `deck-check` command share, with a warning for cards the engine doesn't fully support. A `deck` command for building lists is a stretch goal; the interactive `DeckEditor` is planned for v1.5. [ARCHITECTURE.md](ARCHITECTURE.md#deck-lists) describes the new registrar role. v3 renamed "Deck rating & online play"
- The game screen and advisor questions are part of the MVP: a board drawn from the player's view, a log and an advisor region, stacked in 80 columns (item 12, step 14), and an advisor that answers `suggest`, `why`, `compare`, `explain` and `what if` (item 7). Side-by-side panels and tmux are out of scope; free-form LLM chat with the advisor is after v1 and not yet scheduled
- [MVP.md](MVP.md): an assessment of what works today, the known engine gaps, and a step-by-step work order. A guide for each starter-deck leader is now part of the MVP. Mentions of later versions removed, so the MVP stands on its own.
- [ROADMAP.md](ROADMAP.md): new v1.1 (smarter opponent, trained on AI-vs-AI games); ML steps placed on the version timeline instead of after it; v2 sends each browser its own view of the game, never the full state; v2.1 builds on v1's decision log
- MVP item 10, a downloadable release: a runnable jar built by a tag-triggered workflow and attached to a GitHub Release, so a learner doesn't need to clone the repo or run Maven
- [Test plan](documentation/test-plan.md): seven test levels, what each part of the system is checked by, the invariants every whole game must keep, and how each MVP done-check is verified
- [CONTRIBUTING.md](CONTRIBUTING.md): a test is required for every behavior change; area labels for issues
- Removed the Phase 2, 2.5 and 3 planning notes. Their still-current content moved to MVP.md (engine gaps), [card-pipeline.md](documentation/card-pipeline.md#current-baseline) (coverage baseline) and ARCHITECTURE.md (trigger dispatch points)

---

## Phase 2: Abilities, Effects, and Keywords *(complete)*

All 29 items complete, 370 tests green.

**Abilities and effects**
- `AbilityData` wired end-to-end: `CardCompiler` emits typed ability JSON, `CardDatabase` deserializes into `List<AbilityData>`, `AbilityFactory` hydrates runtime `Ability` objects on every card, `Card.hasKeyword()` works as a single-line predicate
- `GRANT_KEYWORD`: cards can temporarily grant keywords (e.g. gains [Blocker] until end of turn) via `Card.grantKeyword(Keyword)` / `clearGrantedKeywords()`; `hasKeyword()` checks runtime grants before permanent abilities; `GameState.refreshField()` clears grants each turn; `WHILE_IN_PLAY` duration adds a permanent `Ability` object instead
- `SEARCH_DECK`: look at top N cards, player selects up to M matching cards to hand, rest return to deck top
- `MOVE_TO_TOP_DECK` / `MOVE_TO_BOTTOM_DECK`: move cards to top or bottom of a player's deck
- `PREVENT_ATTACK` / `PREVENT_KO` / `PREVENT_BLOCK`: enforced via temporary keywords (`CANNOT_ATTACK`, `CANNOT_KO`, `UNBLOCKABLE`); cleared during REFRESH
- `PLAY_CARD`: play a card for free from hand or trash (routes by card type: CHARACTER → field, EVENT → trash, STAGE → stage); `ON_PLAY` dispatched normally
- `MODAL`: choose-one branching; `ModalSelector` functional interface stored on `GameState`; engine picks branch 0 by default (interactive CLI menu available via `setModalSelector`)
- `NEGATE`: suppresses all abilities on the targeted card for the current turn via `Ability.isNegated`; `AbilityManager.dispatch()` skips negated abilities; cleared by `ability.resetTurn()` during REFRESH
- `SHUFFLE_DECK`: `Deck.shuffle()` implemented and wired in `EffectFactory`
- `Duration` enum (`THIS_BATTLE`, `THIS_TURN`, `OPPONENTS_NEXT_TURN`, `WHILE_IN_PLAY`), each routed to a separate power/cost bucket on `Card` and cleared at the correct time: `THIS_BATTLE` post-battle, `THIS_TURN` each turn, `OPPONENTS_NEXT_TURN` by `TurnManager.endTurn()` on the non-active player, `WHILE_IN_PLAY` when the card leaves the field
- Target filtering by subtype, name, attribute and color: `Target` record carries `subtype`, `nameFilter`, `attribute`, `color`; `matchesFilters()` checks all four
- `Condition` implementations: `IF_FIELD_CHARACTER_POWER`, `IF_FIELD_CHARACTER_NAME`, `IF_FIELD_CHARACTER_NAME_RESTED`, `IF_FIELD_CHARACTER_COST_COUNT`, `IF_RESTED_CHARACTER_COUNT`, `IF_NOT_FIELD_CHARACTER_NAME`, `IF_OPPONENT_CHARACTER_COUNT`, `IF_OPPONENT_RESTED_CHARACTER_COUNT`, `IF_OPPONENT_DON_COUNT`, `IF_OPPONENT_FIELD_CHARACTER_POWER`, `IF_OPPONENT_LIFE_COUNT`, `IF_OPPONENT_HAND_COUNT`, `IF_LEADER_MULTICOLORED`, `IF_LEADER_NAME`, `IF_LEADER_TYPE`, `IF_LEADER_ATTRIBUTE`, `IF_FIELD_CHARACTER_TYPE` (`IF_LEADER_COLOR` renamed to `IF_LEADER_MULTICOLORED`)

**Keywords**
- Rush, Rush: Character (rested Characters only, not the Leader), Blocker, Double Attack, Banish (life card to trash, no Trigger), Unblockable (blocker window skipped)
- CLI defend window: sequential blocker → counter loop → single `BattleSystem.resolve()`
- Life card **Trigger** system: `BattleSystem.resolve()` returns the revealed life cards; `BattleSystem.resolveTrigger(Player, Card)` dispatches via `AbilityManager` then trashes the card; `CliController.trigger()` offers the choice with an effect text preview; Banish skips the offer

**Activated abilities and costs**
- `[Activate:Main]` abilities wired in `CliController`: `GameState.canAffordActivation()` / `payActivationCost()` for all 9 `CostType` values (DON, DON_MINUS, DON_REST, TRASH, TRASH_SELF, REST_SELF, REST_NAMED, REST_CHARACTER, REST_ANY); `CliController.activateAbility(Player)` with interactive cost menu and `formatActivationCost()` display
- Compound activation costs: `AbilityData` uses `List<Cost> costs`; `canAffordActivation` checks all costs atomically; `payActivationCost` iterates only after the guard succeeds
- `CostType.LIFE` split into `LIFE_TO_HAND` (Big Mom archetype) and `LIFE_TO_TRASH`; `CardCompiler` detects destination from cost text; all 30 previously flagged LIFE cost cards resolved
- `[Opponent's Turn]` dispatch: `TurnManager.advancePhase(DON)` calls `am.dispatchAll(OPPONENTS_TURN, opponent, opponent)` for the non-active player's field + leader; boosts use `THIS_TURN` duration

**Card text pipeline** (see [documentation/card-pipeline.md](documentation/card-pipeline.md) and [documentation/effect-grammar.md](documentation/effect-grammar.md))
- Card text corpus analysed (3,115 cards) → `effect_templates_generic.csv` + `effect_templates_unique.csv`; `EffectType` enum redesigned to 23 types
- `EffectLexer` word-level scanner backed by `EffectTables`: longest-phrase-first matching; bracket forms emit `NAME_FILTER` (`[Name]`), `SUBTYPE_FILTER` (`{Subtype}`), `ATTRIBUTE_FILTER` (`(Attribute)`); 7 regex patterns for numeric cost/power filters; normalisations for K.O., en-dash and quoted type names
- `MODIFIER` token type (`may` / `must`) populates `ParsedEffect.optional`
- `EffectParser`: `List<Token>` → `List<ParsedEffect>`; covers DRAW, TRASH, REST, KO, RETURN_TO_HAND, POWER_BOOST, COST_MODIFY, ADD_DON, SET_DON_ACTIVE, GRANT_KEYWORD, PLAY_CARD, NEGATE, PREVENT_ATTACK, UNREST, ATTACH_DON; clause splitting; condition classification; subject-first clauses
- `CardCompiler.toEffectJson()`: each non-keyword ability's `effects[]` populated from `EffectParser`
- `EffectTemplateCsvGenerator`, `LexerCoverageReport` (lexer coverage **99.0% generic / 96.0% unique**), `CardChecklistCsvGenerator` (runs at the end of `CardCompiler`)
- `Parser.splitOnEmbeddedTriggers` fix: `[Blocker] (explanation) [On Block] effect` is now split into two abilities
- `CardType.fromValue()` `@JsonCreator` for case-insensitive deserialization
- `CardCompatibilityReport` tool (see [documentation/card-pipeline.md](documentation/card-pipeline.md#cardcompatibilityreport))

**CLI**
- 12 selectable dummy decks via `GameFactory`: 6 single-color + 6 dual-color, picked from a numbered menu in `Main.java`
- Ability/effect descriptions under each card in hand view, field view and card-played announcements
- Multi-color cards: `CardData.colors` is `List<Color>`; the CLI alternates ANSI codes per character

## Phase 1: CMU Complete *(complete)*

- Cost payment enforcement (rest DON cards to play characters)
- Summoning sickness (characters cannot attack the turn they are played)
- Field character limit (5 characters, UI prompts to replace when full); stage limit (1 stage, replaced on play)
- Card data pipeline: raw scraped JSON → `CardCompiler` → compiled JSON → `CardDatabase`
- `Parser` producing structured `{trigger, condition, cost, character, effect}` ability records
- `CardData.subTypes` mapped from API `sub_types`; normalized at load time (`null`/`"null"` → `""`)
- `CardDatabase` secondary indexes: `getByName()` (O(1), case-insensitive), `getBySubtype()` (O(n)), `getAllCards()`
- `CsvGenerator` tool: rebuilds `card_names_subtypes.csv` with name normalization and deduplication
- `asText()` deprecation resolved in `CardCompiler` and `CsvGenerator`
- Rulebook-correct keyword list: Rush, Rush: Character, Blocker, Double Attack, Banish, Unblockable, Trigger, Counter

## Phase 0: CMU Prototype *(complete)*

Single-machine two-player CLI game with dummy decks, validating the core rules engine:
- Full turn cycle: REFRESH → DRAW → DON → MAIN → END
- MAIN phase menu: Attack, Play Card, Attach Don, View Hand/Field/Opponent Field, End Phase
- Battle resolution against the opponent's leader or rested characters
- Mulligan on game start
- Life system: a successful attack on the leader moves a life card to the opponent's hand; the game ends when an attack hits a leader with no life left
