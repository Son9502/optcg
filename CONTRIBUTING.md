# Contributing to optcg

Thanks for your interest. This is a personal learning and portfolio project, built in the open. Some areas are open to contributions and some are kept for the maintainer. Please read this page before you start, so your time isn't wasted.

## What's open, and what isn't

**Contributions welcome:**
- **Card bug reports**: a card that does the wrong thing in a game. Use the *Card behaves incorrectly* issue template.
- **Parser coverage**: cards that `CardCompatibilityReport` flags as `UNKNOWN_TOKENS` or `EMPTY_ABILITY`. These fixes live in `tools/` (`EffectTables`, `EffectLexer`, `EffectParser`), each one is small, and the report tells you when it's done.
- **Scripted card tests**: tests that play a specific card and check the result.
- **Rules clarifications**: corrections to [documentation/rules.md](documentation/rules.md), each backed by a § reference to the [Comprehensive Rules](https://en.onepiece-cardgame.com/pdf/rule_comprehensive.pdf).
- **Docs**: typos, broken links, unclear explanations.

Issues labelled **`good first issue`** or **`help wanted`** are ready to pick up. Comment on the issue before you start, so two people don't do the same work.

Each issue also carries one **area** label, saying which part of the system it touches (the parts are described in [ARCHITECTURE.md](ARCHITECTURE.md#system-roles)), and a **version** label once it's scheduled (`v1` is the MVP):

| Label | Area |
|---|---|
| `tools` | The card-text pipeline (`src/main/java/tools/`) |
| `engine` | The rules: game state, turns, battles, abilities, effects |
| `controller` | The decision layer: `Decider`, legal moves, player controllers, `PlayerView`, the decision log |
| `ai` | The evaluator, the CPU opponent, difficulty levels and the move advisor |
| `cli` | The terminal UI: menus, prompts, display |
| `content` | The walkthrough and the leader guides |
| `testing` | Tests and CI that aren't part of another area's change |
| `ml` | The ML track |
| `documentation` | Docs only |

**Not open to outside contributions (for now):**
- The v1 core: the `PlayerController` layer, the legal-move list, the AI opponent, difficulty levels, the move advisor, the walkthrough and the leader guides. These issues carry the **`maintainer`** label. The project's [DEVLOG.md](DEVLOG.md) records which parts were designed and written by hand, and these are among them.
- Large refactors of `engine/`. Please open an issue to discuss them first. The controller layer (v1 item 1) will change how every decision is made, and work done before it lands will likely need redoing.

If you're not sure where something falls, open an issue and ask.

## The one hard rule: no card text, no card art

"One Piece Card Game," its card names, text and art belong to Bandai. This repo ships **code and card IDs only**. Please don't commit:

- scraped or compiled card data (`raw/`, `compiled/` and the generated CSVs are gitignored for this reason)
- card images or scans
- decklists that include card text (a list of card IDs such as `OP01-001` is fine)
- copies of Bandai's rule documents (link to them instead)

In issues and tests, refer to cards by ID and name. A test may quote the single ability line it's testing, but no more than that.

PRs that add bulk card data or art will be closed.

## Getting set up

**Prerequisites:** Java 21+ and Maven 3.8+.

```bash
git clone https://github.com/Son9502/optcg.git
cd optcg
mvn test
```

The game runs without card data (it uses synthetic decks), but most parser and coverage work needs it. To fetch and compile it locally:

```bash
mvn exec:java -Dexec.mainClass="tools.CardScraper"
mvn exec:java -Dexec.mainClass="tools.CardCompiler"
mvn exec:java -Dexec.mainClass="tools.CardCompatibilityReport"   # writes csv/card_compatibility_report.csv
```

The [card pipeline doc](documentation/card-pipeline.md) explains each step and what each report flag means. [ARCHITECTURE.md](ARCHITECTURE.md) explains how `tools/` and `engine/` fit together. Read it before changing anything that crosses the compiled-JSON boundary between them.

## Tests

`mvn test` runs the whole suite. GitHub Actions runs it on Java 21 for every pull request; please make sure it's green before asking for a review. Some `CardDatabaseTest` cases need compiled card data and skip themselves (via `assumeTrue`) when it isn't there, so a clean checkout passes without it.

Tests mirror the package layout under `src/test/java/`:

| Test class | Covers |
|---|---|
| `BattleHandlerTest` | Attackers, targets, battle resolution, keyword semantics |
| `AbilityManagerTest` | Trigger dispatch, DON!! conditions, once-per-turn, activation costs |
| `TurnManagerTest` | Phase transitions, turn count, DON draws, opponent's-turn dispatch |
| `GameStateTest` | Draw, trash, play card, life, refresh, cost payment, field/stage limits |
| `GameSetupTest` | Initialization, mulligan, life setup |
| `CardTest` | Rest/activate, DON attach/detach, summoning sickness, granted keywords |
| `EffectFactoryTest` | Every `EffectType`, targets, conditions, durations |
| `DeckTest`, `ZoneTest`, `PlayerTest` | Zones and player setup |
| `CardDatabaseTest` | Card loading and lookups (partly data-dependent) |
| `GameFactoryTest` | The synthetic decks |
| `ParserTest`, `EffectLexerTest`, `EffectParserTest`, `TokenTest` | The card-text pipeline |

**Every PR that changes behavior must add or update a test**, and a PR without one will be asked for it. The [test plan](documentation/test-plan.md) says which kind fits which change. In short:

- A card bug: a scenario test that plays the card and fails before the fix.
- A rules or engine change: a unit test for the class, plus a scenario test if it changes what happens in a game.
- A `tools/` change: parser tests, plus `CardCompatibilityReport` before/after counts in the PR description.
- Docs only: no test, but check the links still work.

Once the full-game test exists, it runs in every PR too, and it must stay green.

Tests must give the same result on every run. Anything random in the engine goes through the game's seeded `Random` (`GameState.getRandom()`, or `gameState.shuffle(player)` for decks), so a test that needs a shuffle builds its `GameState` with a fixed seed: `new GameState(p1, p2, 42L)`. For a card bug, the best PR has a failing test that reproduces it, then the fix.

## Making a change

1. Fork the repo and create a branch from `main` (`fix/op05-091-on-play`, `parser/unknown-token-treat`, and so on).
2. Keep each PR to one change. A parser fix and a refactor go in separate PRs.
3. Run `mvn test`. If you touched `tools/`, re-run `CardCompiler` and `CardCompatibilityReport` and put the before/after counts in the PR description.
4. Write the commit message as `type: what changed`, e.g. `fix: dispatch ON_BLOCK after a Blocker is declared` or `docs: fix broken link in card-pipeline.md`.
5. Open the PR and link the issue it closes.

### Current `CardCompatibilityReport` before/after counts (2,967-card dataset)

> **Static compatibility check only:** `CardCompatibilityReport` verifies that parsed abilities reference implemented triggers, costs, conditions, and effects and have no `EMPTY_ABILITY` or `UNKNOWN_TOKENS` flags. It does **not** execute cards and is **not** proof of runtime correctness.

Run against the same 2,967-card compiled dataset (`src/main/resources/compiled/data/`):

**Before (`main`):**
```text
Card Compatibility Report Summary:
Total cards analyzed: 2967
Distinct cards with issues: 646
Cards passing the static check: 2321 (78.2%)
  (static check only: no flags raised; does not execute cards or verify parse correctness)
  UNIMPLEMENTED_TRIGGER        380 cards
  COMPOUND_COST                6 cards
  EMPTY_ABILITY                223 cards
  UNKNOWN_TOKENS               119 cards
```

**After (`fix/compound-cost-patterns`):**
```text
Card Compatibility Report Summary:
Total cards analyzed: 2967
Distinct cards with issues: 642
Cards passing the static check: 2325 (78.4%)
  (static check only: no flags raised; does not execute cards or verify parse correctness)
  UNIMPLEMENTED_TRIGGER        380 cards
  EMPTY_ABILITY                223 cards
  UNKNOWN_TOKENS               119 cards
  COMPOUND_COST                6 cards (informational)
```

- Reclassifying `COMPOUND_COST` (6 cards) as informational moves 4 cards with no other flags (`EB02-060`, `OP09-060`, `OP10-028`, `OP15-100`) from failing to passing the static check (`2321 -> 2325`, `+0.2%`).
- `EB05-017` (`UNIMPLEMENTED_TRIGGER`) and `OP11-022` (`EMPTY_ABILITY`) retain their failure flags.

## Using AI tools

You're welcome to use AI coding tools. Please say so in the PR description, and roughly what they did. This project keeps an honest record of what was AI-assisted (see [DEVLOG.md](DEVLOG.md)), and that only works if contributions are labelled too. You're responsible for understanding and testing everything you submit.

## Reporting a bug

- **A card does the wrong thing:** use the *Card behaves incorrectly* template. Give the card ID, what should happen (with a § reference if you can), and what the engine did.
- **Anything else:** use the *Bug report* template, with steps to reproduce.

## Code of conduct

Be kind and assume good faith. Harassment or personal attacks aren't tolerated, and the maintainer may remove comments, close issues or block accounts to keep things civil. Everyone taking part agrees to the [Code of Conduct](CODE_OF_CONDUCT.md), which also explains how to report a problem.
