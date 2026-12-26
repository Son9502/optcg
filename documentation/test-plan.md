# Test plan

How each part of `optcg` is checked, at what level, and when the check runs. Unit tests alone can't show the game works: until November 2026, every main-menu choice on turns 1–2 ran the wrong action while all 370 unit tests passed. So the plan has several levels, each catching what the one below misses.

The parts are the roles in [ARCHITECTURE.md](../ARCHITECTURE.md#system-roles). What "done" means for the MVP is in [MVP.md](../MVP.md#definition-of-done); the last section below maps each of its checks to a test.

---

## Test levels

| Level | What it checks | How | When it runs |
|---|---|---|---|
| **1. Unit** | One class's behavior in isolation | JUnit, one test class per source class, mirroring the package layout | Every PR (`mvn test` in CI) |
| **2. Scenario** | One card, rule or decision window, in a real game state | JUnit with a hand-built board and two `ScriptedController`s; assert the state after the scripted moves | Every PR |
| **3. Whole game** | That complete games stay legal and finish | Two seeded `RandomController`s play to a winner; [invariants](#invariants) are checked after every decision | Every PR: a fixed set of seeds. Nightly: many more seeds |
| **4. Replay** | That games are reproducible | The same seed and decks give the same decision log twice; replaying a log gives the same final state | Every PR |
| **5. Statistical** | That the AI is good enough and difficulty levels differ | Hundreds of seeded AI-vs-AI games, compared on win rate | On demand and nightly; tagged `@Tag("slow")` and excluded from the per-PR run |
| **6. Pipeline** | That the card-text pipeline hasn't lost coverage | `CardCompiler` + `CardCompatibilityReport`, compared with the [baseline](card-pipeline.md#current-baseline) | By hand, on any `tools/` change; before/after counts go in the PR description |
| **7. Manual playtest** | That a new player can actually use it | A person who hasn't seen the CLI plays a first game with the walkthrough, following a written checklist | Before calling the MVP done, and before each release |

Levels 3–5 need the controller layer ([MVP.md](../MVP.md) item 1). Until it lands, only levels 1, 2 (partly, through `TestUtils`) and 6 exist.

Every test gives the same result on every run: anything random goes through the game's seeded `Random`, and a failing whole-game test prints its seed so it can be rerun alone.

## By role

| Role | Level 1: unit | Level 2: scenario | Levels 3–5 | Other checks |
|---|---|---|---|---|
| **Librarian** (`tools/`) | `ParserTest`, `EffectLexerTest`, `EffectParserTest`, `TokenTest`: each grammar rule and token type | — | — | Level 6. Every card in the starter decks must show no flags: `StarterDeckReadinessTest` fails on any `CardReadinessReport` finding in them (it needs compiled card data, so it's skipped in CI). |
| **Card database** | `CardDatabaseTest` (data-dependent cases skip without compiled data) | Real decks load from card-ID lists | Level 3 runs on the real decks once they're in | A first-run test: with no `compiled/` folder, card data is fetched and compiled, then the game starts |
| **Registrar** (deck lists) | `DeckValidatorTest`: one case per rule, and a list breaking several rules reports all of them; `DeckListReaderTest`: a malformed file gives a clear error, not a crash | The deck menu lists only legal decks and warns about unsupported cards; the same file gives the same result from `deck-check` and from the menu | Level 3 runs a custom deck once custom decks are in | The `deck` command (if built): each subcommand with scripted input |
| **Referee** (`engine/`) | `GameStateTest`, `TurnManagerTest`, `BattleHandlerTest`, `AbilityManagerTest`, `EffectFactoryTest`, `CardTest`, zone tests | **Every card in the starter decks is played at least once**, and each of its abilities fires (`StarterDeckPlayTest`, with real card data, so skipped in CI). Each rules bug gets a failing scenario first, then the fix. | Level 3 invariants; level 4 | — |
| **Decider and controllers** | `Decider` rejects an out-of-range index; `ScriptedController` fails loudly on a move that isn't offered | Each decision window (mulligan, main phase, block, counter, trigger, effect targets, modal) asked through `Decider` with the right chooser | Level 4 is the decision log's test | `SharedInputTest` checks that `System.in` appears in exactly one source file |
| **Legal moves** (`LegalMoves`) | For a set of hand-built boards, the offered list matches the expected list exactly, in order | Unaffordable cards, Attack before turn 3, rested Leader for DON!!, full field | Level 3: every move chosen was in the offered list | — |
| **PlayerView** | The view of each player contains none of the opponent's hand, face-down life or deck order | — | Level 3: checked at every decision | — |
| **Presentation** (`CliController`) | Display helpers that format cards and costs | — | — | `CliController` makes no calls into `BattleSystem`, `GameState` mutators or `AbilityManager`; checked by review, or by an ArchUnit-style test once it's worth adding |
| **Evaluator and CPU** | Scores on hand-built positions move the right way (more life, more board, more cards → higher); every score comes with at least one reason | The CPU takes an obvious winning attack, and doesn't skip a block that loses the game | Level 5: the CPU beats `RandomController` in at least 90% of games over a fixed set of seeds | — |
| **Difficulty levels** | Each level's settings (noise, aggression, lookahead) are read correctly | — | Level 5: win rates are ordered by level, each gap larger than the confidence interval | — |
| **Game screen** (`BoardRenderer`) | For hand-built views: every line is exactly 80 columns (measured without color codes), a full field wraps instead of overflowing, and the opponent's hand and face-down life never appear | Piped input gives a plain transcript with no screen-clearing codes | Level 3: rendering at every decision never fails | Level 7 on a real terminal |
| **Advisor** | Every suggestion is a move from the offered list and has at least one reason in plain sentences; `why`, `compare` and `explain` answer for every option and every glossary term | The suggestion matches the CPU's choice from the same view | Level 3: asking for a suggestion at every decision never fails | Its output never states a rule the engine doesn't enforce; checked by review |
| **Walkthrough** | — | It runs start to finish with scripted player input, on its fixed seed | — | Level 7 |
| **Leader guides** | Every card ID a guide mentions exists and is in that leader's deck | Each guide's practice game starts with the right leader and deck | — | No card text beyond names: checked in review (see [CONTRIBUTING.md](../CONTRIBUTING.md#the-one-hard-rule-no-card-text-no-card-art)). Level 7 for at least one guide. |

## Invariants

Checked after every decision in level 3 and level 4 games. A failure stops the game and prints the seed and the decision index.

- Each player's cards are conserved: deck, hand, field, stage, trash, life and Leader together always hold the same cards, and no card is in two zones.
- At most 5 Characters and 1 Stage per player.
- DON!! cards across the DON!! deck, cost area and attached cards always total 10 per player.
- The chosen move was one of the options offered.
- Neither player's `PlayerView` contains the other's hidden cards.
- The game ends within a turn cap (a hang is a failure, not a timeout), and a winner is set exactly when the game is over.

## MVP definition of done → tests

| Definition-of-done check ([MVP.md](../MVP.md#definition-of-done)) | Verified by |
|---|---|
| Decisions go through `PlayerController`; one stdin reader | Decider and controller unit and scenario tests; `SharedInputTest` |
| A full game plays to a correctly declared winner | Level 3, on synthetic and then real decks |
| `GameFactory` deals 4–6 real starter decks | Card database scenario test; level 3 on the real decks |
| Every card in those decks passes the report and is played by a scripted test | Level 6 on the deck cards (`StarterDeckReadinessTest`); level 2 for each card (`StarterDeckPlayTest`) |
| Difficulty measurably changes the AI's play | Level 5 |
| A move suggestion at any decision point, with reasons | Advisor unit tests; level 3 with suggestions requested at every decision |
| A new player gets through the walkthrough unaided | Walkthrough scenario test; level 7 |
| Every starter-deck leader has a guide and a practice game | Leader-guide unit and scenario tests |
| A custom deck list is checked, explained and playable | Registrar unit and scenario tests |
| Every decision shows the board, log and options within 80 columns | Game-screen unit tests; level 3 |
| A learner can download and run the v1 release | The release workflow (tests pass, jar built, jar checked for card data); a manual run of the downloaded jar on a clean machine |

## CI

Today CI runs `mvn test` on every pull request and on pushes to `main`, and `main` requires it to pass. Three additions come with the MVP work:

- With the full-game test ([MVP.md](../MVP.md#work-order) step 2): a fixed set of seeds in `mvn test`, so every PR plays whole games.
- With the heuristic CPU (step 7): a nightly workflow that runs the `slow`-tagged tests (more seeds, CPU and difficulty win rates) and uploads the results.
- With the release (step 12): a workflow on `v*` tags that runs the tests, builds the runnable jar, fails if the jar contains card data, and attaches it to a GitHub Release.

Card data is never fetched in CI, so card text can't reach CI logs. Tests that need real cards skip themselves without compiled data, as `CardDatabaseTest` does today; level 6 and real-deck games run locally until that's solved.
