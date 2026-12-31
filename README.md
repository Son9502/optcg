# One Piece Virtual TCG — `optcg`

[![Tests](https://github.com/Son9502/optcg/actions/workflows/test.yml/badge.svg)](https://github.com/Son9502/optcg/actions/workflows/test.yml)

A Java-based digital engine for the One Piece Card Game (OPTCG), built primarily as a **text-based learning and practice tool** for new and returning players. It has four goals:

1. **Play the game correctly:** full games in the terminal against an AI opponent whose difficulty can be tuned.
2. **Understand why a move is good:** a move advisor that explains its reasoning, and the strategy behind it.
3. **Find decks that fit how you play:** a short quiz and your own in-game choices point you to colors, starter decks and matchups that suit you, with the reasons spelled out.
4. **Learn the leaders:** a concrete guide to playing most, ideally all, leaders.

The longer-term goal is for that AI's play to be grounded in real games played by real people, rather than hand-tuned heuristics alone. [MVP.md](MVP.md) defines what "done enough to call it a product" means, and why that's scoped well short of the full [roadmap](ROADMAP.md). Browser play, game recording and replay, online play and deck simulation are stretch goals that follow *after* the core learn/practice loop works, not prerequisites for it.

> This is an unofficial, non-commercial fan project. "One Piece Card Game," its card data, names, and text are the property of Bandai and the One Piece Card Game's respective rights holders. This project is not affiliated with or endorsed by them. Card data is sourced from the community-run [optcgapi.com](https://www.optcgapi.com) API, not from Bandai directly. The official rules this engine implements are published by Bandai as the [Comprehensive Rules](https://en.onepiece-cardgame.com/pdf/rule_comprehensive.pdf); § references throughout this repo's docs point to that document.

---

## Current Status

**Phase 2 complete; v1 (the learn-and-practice MVP) in progress.** Steps 1–3 of the [MVP work order](MVP.md#work-order) are done, and the starter decks are in the game. Step 4, making every starter-deck card play as written, is under way: the [starter deck audit](documentation/planning/starter-deck-audit.md) tracks what's left.

Measured 2026-12-13:
- 613 tests green (13 need locally compiled card data and skip in CI)
- 2,519 of 2,851 cards (88.4%) pass the static `CardCompatibilityReport` check: every parsed ability uses only mechanics the engine implements
- 1,549 of 2,851 cards (54.3%) have no findings in `CardReadinessReport`, a stricter check. It also compares the compiled data with the card text (missing costs, lost filters, wrong targets) and plays each card once. Neither number means a card has been proven right in real games
- Seeded random games play the test decks and the starter decks through to a winner

**What works today:**
- Full turn cycle (Refresh → Draw → DON → Main → End), mulligan, life and win condition
- Cost payment, summoning sickness, the 5-character and 1-stage limits
- Battles with a defend window: Blockers, then counters, then a single resolve; life-card Triggers
- Keywords: Rush, Rush: Character, Blocker, Double Attack, Banish, Unblockable, Trigger, Counter
- Card effects (draw, K.O., power boosts, search, play from hand or trash, negate and more), conditions, durations, `[Main]` on Events, `[Activate:Main]` abilities and compound costs
- Every decision, yours or the computer's, goes through one controller layer that lists the legal moves
- A card-text pipeline (scraper → parser → lexer → effect parser → correction passes → compiled JSON) with 98.5% / 94.0% lexer coverage (generic / unique templates)
- Five starter decks of real cards (Blue Yellow Nami, Green Zoro, Red Ace, Red Luffy, Yellow Luffy), plus 12 made-up test decks for checking the rules

The full list, phase by phase, is in [CHANGELOG.md](CHANGELOG.md).

---

## Quick Start

**Prerequisites:** Java 21+ and Maven 3.8+.

```bash
git clone https://github.com/Son9502/optcg.git
cd optcg
mvn compile
mvn exec:java -Dexec.mainClass="engine.Main"                                # a two-player game with the starter decks (real cards)
mvn exec:java -Dexec.mainClass="engine.Main" -Dexec.args="--test-decks"     # the made-up test decks, for checking the rules
mvn test                                        # run the test suite
```

In a game, your main phase is a short menu: Play a card, Give DON!!, Attack, Activate an ability, End phase. Choosing a group opens its list, and `0` goes back. At any question you can type `h` (your hand), `f` (your field), `o` (opponent's field), `l` (both Leaders, with power, life and attached DON!!), `t` (both trashes), `i N` (details of the card in entry N) or `?` (help); none of them uses up your move.

Each game prints its seed. To replay the same shuffles, pass it back: `mvn exec:java -Dexec.mainClass="engine.Main" -Dexec.args="--seed 42"`. Include the seed when you report a bug. Add `--fast` to skip the one-second pause after each automatic phase, which helps with piped input and replays: `-Dexec.args="--seed 42 --fast"`.

Or run `engine.Main` from your IDE. A game uses the five starter decks in [`decks/preset/`](decks/preset) (Blue Yellow Nami, Green Zoro, Red Ace, Red Luffy, Yellow Luffy). They're real cards, stored as card IDs only, so they need the card data below. Without it, `--test-decks` plays the 12 made-up decks built in code: they need no card data and exist to check the engine's rules, not to teach the game.

To work with real card data, run the scraper and compiler. The output is gitignored and stays on your machine; see [documentation/card-pipeline.md](documentation/card-pipeline.md).

```bash
mvn exec:java -Dexec.mainClass="tools.CardScraper"
mvn exec:java -Dexec.mainClass="tools.CardCompiler"
```

**Tech stack:** Java 21, Maven, JUnit 5, Jackson.

---

## Roadmap

| Version | What a player gets | Status |
|---|---|---|
| **v1 — MVP** | Learn and practice in the terminal: real decks or your own deck list, an AI opponent with difficulty levels, a move advisor, a short walkthrough and a guide for each starter-deck leader, shipped as a downloadable release | In progress |
| **v1.1 — Smarter opponent** | A stronger AI and better advice, from models trained on AI-vs-AI games and measured on a bot ladder | Planned |
| **v1.5 — Find your playstyle** | A beginner quiz and a playstyle profile that recommends colors, starter decks and matchups, plus a deck editor | Planned |
| **More leader guides** | Guides for leaders beyond the starter decks, with practice games against the advisor | Planned, as coverage grows |
| **v2 — Play in the browser** | The same game against the AI in a web page | Planned |
| **v2.1 — Game recording** | Every game saved as a replayable log | Planned |
| **v3 — Deck rating & online play** | Rate decks as you build them; play friends online | Planned |
| **v4 — Stronger AI** | Search- and learning-based opponents | Planned |

The machine-learning work runs along the same timeline: a card-text model can start now, alongside the MVP; models trained on AI-vs-AI games come in v1.1; models trained on human games wait for v2.1's recordings. See [documentation/ml-track.md](documentation/ml-track.md).

Details for each version are in [ROADMAP.md](ROADMAP.md).

---

## Documentation

| Doc | What's in it |
|---|---|
| [MVP.md](MVP.md) | What v1 must do, what works today, the order to build it in, and a checkable definition of done |
| [ROADMAP.md](ROADMAP.md) | Every version after Phase 2, in detail |
| [ARCHITECTURE.md](ARCHITECTURE.md) | How the engine and the offline tools fit together, and the invariants between them |
| [CONTRIBUTING.md](CONTRIBUTING.md) | Why pull requests aren't accepted, how to report a bug, and the no-card-text rule |
| [CHANGELOG.md](CHANGELOG.md) | What each finished phase delivered |
| [DEVLOG.md](DEVLOG.md) | What was built by hand, what was AI-assisted, the key prompts used, and what changed through iteration |
| [documentation/rules.md](documentation/rules.md) | Condensed game rules, as this engine implements them |
| [documentation/color-identity.md](documentation/color-identity.md) | Each color's playstyle, from effect counts across the card corpus |
| [documentation/card-pipeline.md](documentation/card-pipeline.md) | Scraping, compiling and checking card data |
| [documentation/effect-grammar.md](documentation/effect-grammar.md) | The token vocabulary and grammar the effect parser uses |
| [documentation/test-plan.md](documentation/test-plan.md) | How each part is tested, at which level, and how each MVP done-check is verified |
| [documentation/ml-track.md](documentation/ml-track.md) | The machine-learning plan, step by step, with its evaluation ladder |
| [documentation/hosting-aws.md](documentation/hosting-aws.md) | How v2's game server and v2.1's logs will be hosted |
| [documentation/planning/](documentation/planning/) | Design docs for work in progress (currently the player controller layer) |

---

## Contributing

This project is open source but closed to contributions: pull requests aren't accepted. Bug reports are welcome as issues, and you're free to fork it under the MIT License. [CONTRIBUTING.md](CONTRIBUTING.md) explains why, and the rule that no card text or card art goes into this repo.

## License

The engine's source code is MIT-licensed; see [LICENSE](LICENSE). "One Piece Card Game" and all card data/names/text belong to Bandai and are not covered by this license; see the disclaimer at the top of this README.
