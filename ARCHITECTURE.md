# Architecture

This document describes how `optcg` is put together: the two subsystems in the repo, how a card goes from scraped text to a runtime object, how a turn actually executes, and the invariants that keep those pieces from drifting apart. For feature status and what's left to build, see [ROADMAP.md](ROADMAP.md) and [MVP.md](MVP.md#current-capabilities); for what "minimum shippable product" concretely means, see [MVP.md](MVP.md) — this file is about structure, not progress or scope.

---

## Two subsystems, one boundary

The repo is really two programs that share a data format:

```
tools/   offline pipeline   raw card text  ──►  compiled JSON   (run by hand, ahead of time)
engine/  game runtime       compiled JSON  ──►  a playable match (run every time someone plays)
```

Nothing in `engine/` ever calls into `tools/`, and nothing in `tools/` depends on game state. The only contract between them is the compiled JSON file shape that `CardCompiler` writes and `CardDatabase` reads. This separation is why `tools/` is allowed to be messy/iterative (CSV reports, coverage stats, manual-override lists) without risking the runtime, and why the runtime never pays a text-parsing cost during a game.

---

## System roles

Above the class level, the system is a small set of roles. Some exist today and some are planned. What they're for, and what each must *not* do, matters more than which classes implement them. Status per role is tracked in [MVP.md](MVP.md#current-capabilities), not here.

```
Librarian (tools/) ──compiled JSON──► Referee (engine) ──Decision + legal moves──► Decider ──► Players
                                            │                                         │        ├─ Human (through Presentation: CLI, later browser)
                                            │                                         │        ├─ CPU ─────────┐
                                       PlayerView                                 Recorder                     ├─ shared Evaluator
                                   (hidden info removed)                       (decision log)                  │
                                                                                      │          Advisor ──────┘
                                                                                      └──► replay (v2.1), playstyle profiler (v1.5), training data (v4)
```

| Role | What it does | What it must not do |
|---|---|---|
| **Librarian**: `tools/` | Translates card text into structured ability records (trigger, condition, cost, effect) that use only building blocks the engine knows. Reports which cards it can't translate, so a person can extend the grammar or add a manual override. | Decide what an effect *does* at runtime. A mechanic the engine hasn't implemented is engine work, and `CardCompatibilityReport` flags it. |
| **Registrar**: planned, `engine.decks` | Reads deck lists (starter decks from the jar, custom decks from `~/.optcg/decks/`), checks each against the deck construction rules, and returns every broken rule and every card the engine doesn't fully support as data. Hands legal decks to `GameFactory`. | Keep a second copy of the rules anywhere else: the deck menu, `deck-check`, the `deck` command and the later `DeckEditor` all ask `DeckValidator`. Print anything, or call into `tools/`. |
| **Referee**: `engine/` (`GameState`, `TurnManager`, `BattleSystem`, `AbilityManager`, `EffectFactory`) | Owns the rules and the full game state. Builds the list of legal moves at every decision point, applies the chosen move, and declares the winner. | Read input or print output. Show any player more than that player is allowed to see. |
| **Decider**: `engine.control` (every in-game choice) | The one go-between for the referee and every player. It sends each `Decision` to the right player, checks the answer is a legal index, and logs it. | Contain rules. It routes and records, nothing more. |
| **Players**: `PlayerController` implementations | Pick one option by index. Human, CPU, scripted (tests) and random (smoke tests, easiest difficulty) are interchangeable. | Know the rules or see `GameState`. A player decides from the option list and its `PlayerView` only. |
| **PlayerView**: `engine.control` | A read-only view of the game for one player: own hand, both fields and trashes, face-up cards, and counts for everything hidden. | Leak the opponent's hand, face-down life or deck order. |
| **Presentation**: `ui/cli/` today, a web client in v2 | Displays the game and turns a person's keystrokes or clicks into an option index for the human player. | Decide what is legal. Today `CliController` breaks this rule. Moving that logic out is [controller-layer.md](documentation/planning/controller-layer.md). |
| **Evaluator**: planned | Scores moves or positions and returns its *reasons* as structured data. The CPU and the advisor share it, so advice always matches how the AI plays. Hand-written rules of thumb in v1; search and learned models in v4. | Use hidden information, or restate rules the referee already enforces. |
| **CPU**: planned | A player that picks using the evaluator. Difficulty changes how it picks (noise, aggression, lookahead), not what it is allowed to see. | Cheat. Same view as a human. |
| **Advisor**: planned | Runs the evaluator on the human's current decision and explains the ranking in sentences, answering a fixed set of questions (`suggest`, `why`, `compare`, `explain`, `what if`). It's a local command in the human's controller, never a move. | Choose the move, or state a rule on its own authority. An optional LLM may reword the reasons, never invent them. |
| **Recorder**: `Decider.log()` (in memory; saving it to a file comes later) | Writes one record per decision: the options offered and the index chosen. Seed + decks + that list replays a game exactly. | Store live object references. `GameHistoryManager` does this today, so it can't replay anything (see the note below the diagram in [Orchestration](#orchestration)). |

The rule that holds this together: **only the referee knows the rules.** The CPU and the advisor judge the moves the referee offers. If either kept its own copy of the rules, the copies would drift, and the advisor would teach the wrong game. Deck construction rules follow the same idea: only `DeckValidator` knows them.

### Game screen

Planned for v1 ([MVP.md](MVP.md) item 12). Display only: it draws what it's given and decides nothing.

```
┌ board ─────────────────────────────┐   BoardRenderer(PlayerView, turn, phase) → lines
│ opponent: Leader, life, counts,    │   drawn from the deciding player's view, so the
│   Stage, Trash, field              │   opponent's hand and face-down life can only
├── turn · phase ────────────────────┤   appear as counts
│ you: field, Stage, Trash, counts,  │
│   Leader, life                     │
└────────────────────────────────────┘
  log      what just happened (moves, effects, damage), last few lines
  advisor  the latest answer to suggest / why / compare / explain / what if
  hand     your hand, in full
  options  the Decision's options, numbered; advisor commands re-prompt
```

- **80 columns, stacked.** Widths are measured without ANSI color codes, long names are shortened, a full field wraps onto a second line, and there's an ASCII fallback for terminals without box-drawing characters. No two-column-wide symbols (such as ❤), which break alignment in many terminals.
- **Redraw only at a real terminal.** With piped input (no console), each decision prints as plain text, so scripted runs and tests read a normal transcript.
- **Cards on the board are numbered** ([1], [2], …), so options and advisor answers can refer to them ("Attack: [3] → Leader").

### Deck lists

Planned for v1 ([MVP.md](MVP.md) item 11). A deck list is a small JSON file of card numbers only, never card text:

```json
{ "name": "Example", "leaderId": "OP12-020", "cards": { "OP12-038": 4, "OP12-039": 2 } }
```

```
starter lists (in the jar)    custom lists (~/.optcg/decks/)
             │                            ▲
             ▼                            │ saves
       DeckListReader              `deck` command (stretch), DeckEditor (v1.5)
             │                            │ asks after every change
             ▼                            ▼
         DeckList ──────────────►  DeckValidator ◄── CardDatabase, banned list
                                          │
                     DeckCheck: broken rules + unsupported cards, as data
             ┌────────────────────────────┼────────────────────────────┐
             ▼                            ▼                            ▼
      deck menu in Main            `deck-check` command         GameFactory → GameState
      (legal decks only;           (one file, from the
       warns on unsupported)        terminal)
```

- **Rules:** one Leader; exactly 50 cards and no Leaders among them; at most 4 of each card number; every card shares a color with the Leader; nothing on the banned list. `DeckValidator` reports every broken rule at once, not only the first.
- **Card numbers, not printings.** Alternate arts share their card number (`card_set_id`) and differ only in `card_image_id` (e.g. `OP01-060` and `OP01-060_p2`). `CardDatabase` is indexed by card number, so deck lists use it and the copy limit counts every printing together.
- **Support status is data.** Whether the engine fully supports a card comes from the librarian: `CardCompiler` writes it into each compiled card, and the registrar reads it. This keeps the compiled JSON the only contract between `tools/` and `engine/`.
- **The banned list is data**, a file of card numbers updated by hand when the official list changes, not code.
- **Naming:** `engine.setup.DeckBuilder` already exists and puts a card list into a player's zones. The interactive builder is called `DeckEditor` to keep the two apart.

---

## The offline pipeline (`src/main/java/tools/`)

```
CardScraper
   │  hits the OPTCG API, writes raw JSON → src/main/resources/raw/data/{sets,decks,promos}/
   ▼
CardCompiler
   │  for each raw card: strips scrape-only fields, dedupes by card_set_id,
   │  calls Parser.parse(card_text) to get ability records, writes:
   │  compiled JSON → src/main/resources/compiled/data/{sets,decks,promos}/   (gitignored — regenerate locally, don't expect it to be committed)
   │  csv/card_checklist.csv (via CardChecklistCsvGenerator)
   ▼
EffectLexer → EffectParser → EffectTables
   │  word-level tokenizer + grammar used inside Parser/CardCompiler to turn
   │  ability text into {trigger, condition, cost(s), character, effect} records
   ▼
CardCompatibilityReport / CardReadinessReport / LexerCoverageReport / CsvGenerator
      offline-only analysis tools — read compiled JSON or CSV templates,
      write reports to csv/. Never imported by engine/.
```

Key point: `CardCompiler` is the only place that writes `compiled/`. If `CardCompatibilityReport` or `CardDatabase` ever report numbers that look implausibly low, the fix is almost always "re-run `CardCompiler`," not "the engine regressed" — `compiled/` is a local build artifact (gitignored), and it can quietly go stale relative to the current `AbilityData`/`EffectData` schema if raw data changes or the compiler's output shape changes but the directory isn't regenerated. See the note under [Current baseline](documentation/card-pipeline.md#current-baseline) in card-pipeline.md for a concrete instance of this.

`Parser` (top-level, not in `tools/`'s sub-namespace despite living in `tools/`) is the bridge: it's what `CardCompiler` calls per-card, and it's also unit-tested directly (`ParserTest`) independent of the file-writing side of the pipeline.

---

## The runtime (`src/main/java/engine/`)

### Orchestration

```
Main.java
   └─► GameEngine
         ├─ GameSetup        — one-time: shuffle, draw opening hands, mulligan, set starting life
         ├─ TurnManager       — owns Phase sequencing (REFRESH → DRAW → DON → MAIN → END) and turn count
         ├─ AbilityManager    — dispatch(trigger, card, actingPlayer) / dispatchAll(...)
         ├─ CliController     — prompts and output; reads through the one shared InputHandler
         ├─ GameHistoryManager — snapshots state after setup and after each recorded point (replay/undo chain)
         └─ GameState         — single source of truth; everything above reads/mutates through it
```

`GameEngine.run()` drives the loop: it asks `TurnManager` what phase it is, and only hands control to `CliController` when `Phase.isInteractive()` is true (MAIN). REFRESH/DRAW/DON auto-advance and are merely announced after the fact (`announcePhaseResult`) — there's no interactive step for them.

`GameHistoryManager` keeps a linked list of `GameHistory` nodes, but each node holds live `Player` references, not copies. Every node therefore points at the current state, and only its phase and turn number are really historical. Replay will come from the decision log instead (see [System roles](#system-roles)).

### Where logic is allowed to live

| Concern | Owner | Notes |
|---|---|---|
| Combat resolution | `battle/BattleSystem` | attacker/defender validity, blocker/counter windows, power math, K.O., trigger reveal |
| All state mutation | `core/GameState` | draw, trash, play, attach DON, pay costs — every zone move funnels through here |
| Phase/turn sequencing | `core/TurnManager` | advances `Phase`, fires `OPPONENTS_TURN` dispatch at the DON→MAIN boundary |
| Ability dispatch | `core/AbilityManager` | looks up a card's `Ability` objects, skips negated ones, calls into `EffectFactory` |
| Effect execution | `cards/effects/EffectFactory` | the `switch` over `EffectType` that actually does e.g. `DRAW`, `KO`, `GRANT_KEYWORD` |
| Human interaction | `ui/cli/CliController` + `InputHandler` | menus, prompts, announcements — **no rules logic**, only calls into `GameState`/`BattleSystem` |

`CliController` is UI-only by convention, not by compiler enforcement — if you find rules logic growing there (anything that decides a *legal* outcome rather than *displaying* one), it belongs in `BattleSystem` or `GameState` instead.

### Where each trigger is dispatched

| Trigger | Dispatched from |
|---|---|
| `ON_PLAY` | `GameState`, after the card enters its zone (normal and free plays) |
| `WHEN_ATTACKING` | `BattleSystem.declareAttack`, when the attack is declared, before the block step |
| `OPPONENTS_ATTACK` | `BattleSystem.declareAttack`, right after `WHEN_ATTACKING`, for the defender's Leader, Characters and Stage |
| `COUNTER` | `BattleSystem`, when a counter Event is played |
| `TRIGGER` | `BattleSystem.resolveTrigger`, after the life card's owner accepts it; the card is trashed afterwards |
| `ON_KO` | `GameState.trash`, when the card left the field |
| `KO_BY_EFFECT` / `KO_BY_OPPONENT_EFFECT` | `GameState.koByEffect`, after `ON_KO`, when a K.O. effect took the card (the second only when it was the other player's effect) |
| `LIFE_REMOVED` / `OPPONENT_LIFE_REMOVED` | `GameState`, whenever a card leaves a Life area (damage, Banish, costs, effects), for both players' cards in play |
| `OPPONENTS_TURN` | `TurnManager`, at the DON → MAIN boundary, for the non-active player's cards |
| `END_OF_YOUR_TURN` / `END_OF_OPPONENTS_TURN` | `TurnManager`, at end of turn |
| `ACTIVATED_MAIN` | `CliController.activateAbility`, after the cost is paid (moves to the engine with the controller layer) |
| `WOULD_BE_KO…` / `WOULD_BE_REMOVED…` (replacement effects) | Not dispatched: `AbilityManager.replaceRemoval`, called by `GameState.koByEffect`, `GameState.removeByEffect` and `BattleSystem.resolve` before a Character leaves the field, offers them to its owner |
| `PASSIVE` | Not dispatched: `ContinuousEffects` applies its power, keyword and cost effects while they hold |
| `ON_BLOCK` | Not dispatched yet; see [MVP.md engine gaps](MVP.md#engine-gaps) |

### Card data lifecycle (compiled JSON → object you can call `.attack()` on)

```
compiled JSON (on disk)
   │  CardDatabase.loadAllCards() — Jackson deserializes into CardData records,
   │  indexed by card_set_id (primary) and lowercase name (secondary, getByName/getBySubtype)
   ▼
CardData  (immutable record — the "template": base power/cost/text/abilities[])
   │  CardFactory.createCard(CardData, Player owner)
   ▼
Card / Leader / DonCard  (the runtime, mutable, owned-by-a-player instance)
   │  AbilityFactory hydrates each AbilityData in CardData.abilities() into a
   │  real Ability object attached to the Card — this is what AbilityManager.dispatch() iterates
   ▼
played onto a Zone (Deque-backed: add()=addFirst/top, draw()=removeFirst/top, addBottom()=addLast)
```

`GameFactory`/`DeckBuilder` currently build the 12 synthetic single/dual-color test decks directly (not yet sourced from `CardDatabase` — see [MVP.md](MVP.md) item 4), so today's actual games never exercise the `CardDatabase` load path. `CardCompatibilityReport` is the only thing currently exercising full-database loading end-to-end.

---

## Directory layout

Concrete grounding for the two subsystems above — where each class from the diagrams actually lives:

```
src/
├── main/
│   ├── java/
│   │   ├── engine/
│   │   │   ├── Main.java                        ← Entry point
│   │   │   ├── battle/
│   │   │   │   └── BattleSystem.java            ← All combat logic
│   │   │   ├── cards/
│   │   │   │   ├── Card.java
│   │   │   │   ├── CardData.java                ← Immutable record; Jackson-mapped
│   │   │   │   ├── CardFactory.java             ← Creates Leader or Card from CardData
│   │   │   │   ├── ColorDeserializer.java       ← Handles space-separated multi-color API strings
│   │   │   │   ├── DonCard.java
│   │   │   │   ├── Leader.java
│   │   │   │   ├── abilities/                   ← Trigger, Condition, Cost, CostSelector, AbilityData, Ability, AbilityFactory
│   │   │   │   ├── effects/                     ← Effect, EffectData, EffectType, Duration, Target, EffectFactory, TargetSelector, ModalSelector, EffectText (short effect descriptions for labels)
│   │   │   │   ├── keywords/                    ← Keyword enum (Rush, Blocker, Double Attack, Banish, Unblockable, Trigger, Rush: Character)
│   │   │   │   └── types/                       ← CardType, Color, Attribute, Rarity enums
│   │   │   ├── control/                         ← Player controller types (controller-layer.md): PlayerController, Decision, DecisionType, Option, Move, PlayerView, Decider (with the decision log, DecisionRecord), ScriptedController, RandomController. Every in-game choice goes through Decider: mulligan, main phase, block, counter, trigger, effect targets, "choose one" and cost payments
│   │   │   ├── core/
│   │   │   │   ├── GameEngine.java              ← Main game loop
│   │   │   │   ├── Battle.java                  ← Runs an attack: the defender's block and counter windows, the battle, then a [Trigger] window per life card taken
│   │   │   │   ├── EffectChoices.java           ← Effect targets, "choose one" branches and cost payments, asked through Decider; installed on GameState as its selectors
│   │   │   │   ├── LegalMoves.java              ← The option lists: main-phase moves (cost filter, no attacks before turn 3, DON!! to any of your cards), blockers, counters, [Trigger] yes/no
│   │   │   │   ├── MainPhase.java               ← Asks for a main-phase move through Decider and applies it
│   │   │   │   ├── GameState.java               ← All state mutations; assigns each card's per-game instanceId
│   │   │   │   ├── Phase.java                   ← Turn phase enum
│   │   │   │   └── TurnManager.java             ← Phase transitions, active player
│   │   │   ├── data/
│   │   │   │   ├── CardDatabase.java            ← Primary (id) + secondary (name) indexes; getByName, getBySubtype, getAllCards
│   │   │   │   ├── ProjectPaths.java            ← Project root (found from pom.xml) and the raw, compiled and csv folders under it
│   │   │   │   └── NullableIntDeserializer.java ← Handles "NULL" string / string-encoded ints
│   │   │   ├── history/
│   │   │   │   ├── GameHistory.java
│   │   │   │   └── GameHistoryManager.java      ← Snapshot chain (live references today, so not yet usable for replay)
│   │   │   ├── player/
│   │   │   │   └── Player.java
│   │   │   ├── setup/
│   │   │   │   ├── DeckBuilder.java
│   │   │   │   ├── DeckChoice.java              ← A player's deck: built-in (synthetic) or a DeckList of real cards
│   │   │   │   ├── DeckList.java                ← A deck as card IDs: name, Leader ID, copies of each card
│   │   │   │   ├── DeckListReader.java          ← Reads deck-list JSON (decks/preset/); checks the file's shape, not deck legality
│   │   │   │   ├── GameFactory.java             ← Test decks (Luffy vs Zoro), 12 synthetic game decks, and games from deck lists
│   │   │   │   └── GameSetup.java               ← initializeGame, mulligan, setUpLife
│   │   │   ├── ui/
│   │   │   │   └── cli/
│   │   │   │       ├── CliController.java       ← The game's display: status, fields, announcements. Reads no input
│   │   │   │       ├── CliPlayerController.java ← PlayerController for a person at the terminal: grouped menus, local commands
│   │   │   │       └── InputHandler.java        ← The only stdin reader, created once in Main and shared: readInt, confirm, readString
│   │   │   └── zones/
│   │   │       ├── Deck.java
│   │   │       ├── DonDeck.java
│   │   │       ├── DonZone.java
│   │   │       ├── Zone.java                    ← Deque-backed; add = top, draw = top
│   │   │       └── ZoneType.java
│   │   └── tools/                               ← Offline data pipeline (not part of game runtime)
│   │       ├── CardScraper.java                 ← Fetches raw card data from API
│   │       ├── CardCompiler.java                ← raw JSON → compiled JSON + abilities[]
│   │       ├── CsvGenerator.java                ← Rebuilds card_names_subtypes.csv from compiled/raw data
│   │       ├── Parser.java                      ← Parses card text into structured abilities
│   │       ├── ParsedAbility.java               ← Record: trigger, condition, cost, character, effect
│   │       ├── TokenType.java                   ← 13-value enum (VERB, QUANTITY, PLAYER, CARD_TYPE, FILTER, SUBTYPE_FILTER, NAME_FILTER, ATTRIBUTE_FILTER, ZONE, DURATION, CONDITION, CONNECTOR, MODIFIER)
│   │       ├── Token.java                       ← Record: (TokenType type, String raw, Object value)
│   │       ├── EffectTables.java                ← All phrase→TokenType entries, sorted lists, regex filter Patterns (shared by EffectLexer and EffectParser)
│   │       ├── EffectLexer.java                 ← Word-level scanner; produces List<Token> from raw effect text
│   │       ├── ParsedEffect.java                ← Intermediate structured effect record (tools pipeline only)
│   │       ├── EffectParser.java                ← Token→ParsedEffect parser; resolveVerb, splitClauses, extractPlayer/Zone/CardType/Filters/Duration/Condition
│   │       ├── SearchClause.java                ← After the parser: compiles "look at N cards; reveal up to M … add it to your hand; rest at the bottom" into one SEARCH_DECK with its count and filters
│   │       ├── EffectTemplateCsvGenerator.java  ← Reads compiled JSON → Parser → generalise → split compound effects → write generic/unique CSV pair
│   │       ├── CardChecklistCsvGenerator.java   ← Reads compiled cards → EffectLexer → collects UNKNOWN tokens → writes csv/card_checklist.csv
│   │       ├── LexerCoverageReport.java         ← Runs EffectLexer on all CSV templates; reports fully-tokenised % and top unknown tokens
│   │       ├── CardCompatibilityReport.java     ← Static check: flags cards using unimplemented mechanics, empty abilities or unknown words; writes csv/card_compatibility_report.csv
│   │       └── CardReadinessReport.java         ← Checks compiled data against card text, flags triggers the engine never fires, and resolves each card in a test game; writes csv/card_readiness_report.csv
│   └── resources/
│       ├── compiled/data/                       ← Engine-ready JSON (CardDatabase reads this)
│       │   ├── sets/                            ← One file per card set (e.g. OP01.json)
│       │   ├── decks/                           ← Pre-constructed deck files
│       │   └── promos/                          ← Promotional card files
│       └── raw/data/                            ← Scraped JSON from API (CardScraper output)
│           ├── sets/
│           ├── decks/
│           └── promos/
└── test/
    └── java/
        ├── engine/
        │   ├── TestUtils.java                   ← Shared makeCardData / makeCard helpers
        │   ├── battle/BattleHandlerTest.java
        │   ├── cards/CardTest.java
        │   ├── cards/effects/EffectFactoryTest.java
        │   ├── control/ControlTypesTest.java, PlayerViewTest.java, DeciderTest.java, ScriptedControllerTest.java
        │   ├── core/AbilityManagerTest.java
        │   ├── core/InstanceIdTest.java, SharedInputTest.java
        │   ├── core/GameStateTest.java
        │   ├── core/TurnManagerTest.java
        │   ├── core/LegalMovesTest.java, MainPhaseTest.java, BattleTest.java, EffectChoicesTest.java, RandomGameTest.java (MainPhaseBoard: a real game set up to the first main phase)
        │   ├── data/CardDatabaseTest.java, ProjectPathsTest.java
        │   ├── player/PlayerTest.java
        │   ├── setup/GameSetupTest.java
        │   ├── setup/GameFactoryTest.java, DeckListReaderTest.java
        │   ├── core/PresetDeckGameTest.java     ← random games with the real preset decks; skipped without card data
        │   ├── ui/cli/InputHandlerTest.java, CliPlayerControllerTest.java, CliControllerDelayTest.java
        │   └── zones/DeckTest.java, ZoneTest.java
        └── tools/
            ├── ParserTest.java
            ├── TokenTest.java
            ├── EffectLexerTest.java
            └── EffectParserTest.java
```

---

## Invariants (violate these and something subtle breaks)

- **`BattleSystem` owns all combat logic; `CliController` is presentation only.**
- **`GameState` is the single source of truth.** Every draw/trash/play/attach/cost-payment mutation goes through it — no other class should mutate a `Zone` or `Player` directly.
- **DON attachment source = the cost zone, not hand** — matches `drawDon()` behavior. `DON!! −X` (§8-3-1-6) is a cost that *returns* DON to the DON deck, which is different from `[DON!! xX]` (§8-3-2-3), which is a *condition* (≥X DON attached) with no cost at all. These are easy to conflate; they're separate enum paths (`CostType.DON_MINUS` vs. a `Condition`).
- **Attack targets are opponent's leader + opponent's rested characters only.** Active (non-rested) characters can't be attacked.
- **`Zone` is `Deque`-backed.** `add()` → `addFirst` (top of pile), `draw()` → `removeFirst` (top), `addBottom()` → `addLast`. Anything that needs "put at the bottom of the deck" must use `addBottom`, not `add`.
- **`Duration` values route to separate, independently-cleared buckets on `Card`** (`bonusPower`/`bonusCost` for `THIS_TURN`, `bonusBattlePower` for `THIS_BATTLE`, `bonusPowerOpponentTurn`/`bonusCostOpponentTurn` for `OPPONENTS_NEXT_TURN`, `bonusPowerWhileInPlay`/`bonusCostWhileInPlay` for `WHILE_IN_PLAY`) — never add a temporary boost directly to base `power`/`cost`, or it won't clear at the right time.
- **`tools/` is an offline, run-once-per-data-change pipeline.** It is never imported by `engine/`, and its output directory (`compiled/`) is gitignored — don't assume it reflects the latest `raw/` + parser state without regenerating it.

---

## Testing shape

Tests mirror the package layout under `src/test/java/` (`engine.battle`, `engine.core`, `engine.cards.effects`, `tools`, …) and are unit-level: each test exercises one class's behavior in isolation (battle resolution math, a single `EffectFactory` case, turn-phase transitions). There is currently no test that plays a full game via `CliController`/`GameEngine` end-to-end to a win condition — that's a deliberate gap, not an oversight; see the README's Current Status before treating unit-green as "the game works." The [test plan](documentation/test-plan.md) lays out the levels above unit tests (scenario, whole-game, replay, statistical) and which role each one covers.
