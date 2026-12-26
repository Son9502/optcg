# MVP — Minimum Viable Project

This document defines the smallest version of `optcg` that actually fulfills the project's stated purpose (see [README.md](README.md)): **a text-based tool a new or returning player can use to learn the One Piece Card Game, learn the leaders they can play, and practice against a difficulty-tuned AI opponent.** It exists so "MVP" has a concrete, checkable definition instead of meaning "whatever's next". Anything not listed under [In scope](#in-scope) is not part of it.

Status reporting convention, same as the rest of this repo: a line item below is "done" only when it's actually been exercised, not when the code exists but is untested.

---

## The one-sentence target

A learner can download the game, launch the CLI, pick a difficulty, play a full game against the AI using real OPTCG decks (a starter deck or a legal deck list of their own) to a win or loss, ask "what's the best move here and why" mid-game, read how to play each starter deck's leader, and trust that what they're seeing reflects the actual rules — not a simplified or buggy approximation of them.

---

## In scope

Items 1–4 make the game correct and completable; items 5–9 are the purpose-defining features; item 10 puts it in a learner's hands; item 11 lets them bring their own deck; item 12 is the screen they play on. The order to build them in is under [Work order](#work-order).

| # | Item | Why it's load-bearing for the MVP | Current status |
|---|---|---|---|
| 1 | **Player controller layer**: a `PlayerController` interface (human CLI, AI, scripted), an engine-generated legal-move list, and a single input reader replacing the two `Scanner`s on `System.in` | Every later item needs to ask "what are the legal moves?" and hand the choice to someone other than the keyboard. Today all decisions live inside `CliController` (1,100+ lines). Two stdin readers also break piped and scripted input, which item 2 relies on. | **Done** (step 1): every decision goes through `Decider` and a `PlayerController`, with one input reader ([controller-layer.md](documentation/planning/controller-layer.md)) |
| 2 | **End-to-end match test**: an automated test that plays a full game through `GameEngine` to an actual win condition | Separates "the pieces work in isolation" (370 unit tests, already true) from "the game actually works". Proof it's needed: until November 2026, every main-menu choice on turns 1–2 ran the wrong action and all 370 unit tests still passed. | **Done** (step 2): `RandomGameTest` plays seeded random games of all 12 test decks to a winner, with a decision cap; `PresetDeckGameTest` does the same with the starter decks when card data is present. Still to add: invariant checks after every decision (#21) |
| 3 | **Engine completion, scoped to the starter decks**: the [engine gaps](#engine-gaps) that any card in the MVP decks needs (`[Main]` dispatch is almost certainly one) | A learning tool that gets cards wrong teaches the wrong game. Scoping to the decks a learner can actually pick turns "near-100% of 2,851 cards" into a finishable target. | In progress: the [starter deck audit](documentation/planning/starter-deck-audit.md)'s engine, compiler and per-card fixes are done, and `CardReadinessReport` finds nothing in the 74 starter cards. Still to do: the guards (a test that fails on any finding, and a scripted test that plays each card) |
| 4 | **Real-card decks**: 4–6 real starter decks in `GameFactory`, shipped as card-ID lists and chosen to cover the basic concepts between them; card data fetched and compiled on first run | The point is to learn *this* game with *its* cards. Shipping IDs only keeps card text out of the repo and spares a new player from running the scraper by hand. | Mostly done: five starter decks in `decks/preset/` as card IDs, read by `DeckListReader` and dealt by `GameFactory` from `CardDatabase`; a game starts with them (`--test-decks` for the made-up decks). Still to do: fetch and compile card data on first run |
| 5 | **Heuristic AI opponent** | Without this there's no "practice" in "practice tool." Doesn't need to be strong, just legal and not obviously dumb: greedy selection over item 1's legal-move list, scored on board, life, DON and card advantage. No training data needed. | Not started |
| 6 | **Difficulty levels** | "Based on a certain difficulty" is explicit in the project's purpose statement. Cheapest version: vary lookahead depth, how often the AI deliberately picks a weaker move, and how aggressively it blocks/attacks. | Not started |
| 7 | **Move advisor** ("what's the best move and why"), answering a fixed set of questions: `suggest` (top moves with reasons), `why N`, `compare A B`, `explain <rule or card>`, and `what if N` | This *is* the "helper agent" half of the purpose, and nearly free once #5 exists: the same scoring function exposed as a question instead of an action. The AI returns its reasons as structured data and the advisor prints them as sentences. Rules it mentions come from a glossary in our own words, so it never states a rule the engine doesn't enforce. | Not started |
| 8 | **Minimal guided walkthrough** (a scripted first-few-turns explainer, not a polished tutorial UI) | "Learning tool for new players" implies *some* onboarding beyond "figure out the CLI menus yourself". | Not started |
| 9 | **A guide for each starter-deck leader**: what the leader's ability does, its win plan, the key cards in its deck, common mistakes, then a practice game against the AI with the advisor on | Knowing the rules isn't knowing how to play a deck. Each guide covers a deck the MVP already supports and tests in full, so it adds writing and a menu entry, not engine work. | Not started |
| 10 | **Downloadable release**: a runnable jar attached to a GitHub Release, built and published by a workflow when a version tag is pushed. Needs only Java 21 to run. The jar holds no card data; card data is fetched on first run (item 4) | The learner is someone learning the card game, not a Java developer. Today the only way to play is to clone the repo and run Maven. Building the release in CI means every release is built from tested code the same way, and confirms no card text is packaged. | Not started: `pom.xml` builds a plain jar without its dependencies, and there is no release workflow |
| 11 | **Custom decks**: a learner writes a deck list (a Leader and card numbers with counts), puts it in `~/.optcg/decks/`, and plays it once it's legal. One `DeckValidator` holds the deck construction rules and reports every rule a list breaks. The deck menu and a `deck-check` command both use it. A legal deck with cards the engine doesn't fully support plays, with a warning naming those cards. **Stretch:** a `deck` command that creates and edits a list one change at a time (`deck new`, `deck add`, `deck remove`, `deck show`), printing the validator's result after each | Players want to practice with the deck they own or plan to buy, not only the starter decks. Checking legality in one place means the game and the command line never disagree about whether a deck is legal. | Not started. The deck-list format and reader are done (the starter decks use them); `DeckValidator`, `~/.optcg/decks/` and `deck-check` remain |
| 12 | **Game screen**: at every decision the terminal shows three regions, redrawn each time: a **board** (both Leaders, life, hand and deck counts, DON!!, Stage, Trash, numbered Characters), a **log** of what just happened, and the **advisor's** latest answer above the option list. Stacked to fit 80 columns. With piped input it prints a plain transcript instead of redrawing | Today a player sees two status lines and has to pick "Reveal" menu items to see either field, and the menu reprints after each. A learner needs to see the whole position at once, and the walkthrough and advisor need somewhere to explain. | Not started |

## Current capabilities

Assessed against the code on 2026-12-10, one row per role in [ARCHITECTURE.md](ARCHITECTURE.md#system-roles). "Works" means exercised by a test or by playing, not only that the code exists.

| Role | Works today | Gaps that block the MVP |
|---|---|---|
| **Librarian** (`tools/`) | Scraper → lexer → parser → compiled JSON. Lexer coverage 99% / 96%. 2246 of 2851 cards (78.8%) pass the static compatibility check ([baseline](documentation/card-pipeline.md#current-baseline)). `CardReadinessReport` (#72) also checks the data against the text and plays each card. About 95 parser tests. | Many cards compile wrong (see the [starter deck audit](documentation/planning/starter-deck-audit.md)). 213 cards have an ability with no parsed effect, and 104 have unknown words. A new player has no way to get card data without running the scraper and compiler by hand (item 4). |
| **Card database** (`CardDatabase`) | Loads compiled JSON, indexes by id, name and subtype. `GameFactory` deals the starter decks from it. | Card data isn't fetched on first run. |
| **Registrar** (deck lists) | `DeckList` and `DeckListReader` read the five starter decks from `decks/preset/`. | No `DeckValidator` or `deck-check` (item 11). Compiled data doesn't yet say which cards the engine fully supports, so the game can't warn about them. |
| **Referee** (`engine/`) | Full turn cycle, mulligan, life, win detection. Battles with blocker and counter windows. 25 effect types, about 140 `EffectFactory` tests. Triggers fired: On Play, When Attacking, On K.O., Counter, Trigger, Opponent's Turn, End of Turn, Activate: Main. | The [engine gaps](#engine-gaps) below, and the starter-deck work in the [audit](documentation/planning/starter-deck-audit.md). No deep copy. |
| **Decider, players, PlayerView** | Every decision (mulligan, main phase, block, counter, trigger, effect targets, choose-one branches, costs) goes through `Decider` to a `PlayerController`: `CliPlayerController` (grouped menus and the h, f, o, l, t, i N, ? commands), `ScriptedController` and `RandomController`. One reader on standard input. | No CPU controller yet (step 7). |
| **Presentation** (`CliController`, `CliPlayerController`) | Plays a full two-human game in the terminal; `CliController` only displays, and `CliPlayerController` asks. | No game screen yet (step 14). |
| **Recorder** | `Decider` keeps a decision log in memory; `GameHistoryManager` keeps a node per phase. | The log replays a game (tested); it isn't written to a file yet. History nodes hold live references, so they record the phase and turn number only. |
| **Evaluator, CPU, advisor, walkthrough, leader guides** | — | Not started. |
| **Whole-game tests** | About 520 tests. Seeded random games play to a winner on the test decks (CI) and the starter decks (locally, with card data). | No invariant checks after each decision (#21). |
| **Delivery** | CI runs `mvn test` on every PR and push to `main`, and it is a required check. | No runnable jar, no release workflow (item 10). |

### Engine gaps

Known mechanics the engine doesn't support yet. Item 3 fixes only the ones that a card in the chosen decks uses; step 3 of the work order finds out which.

| Gap | Cards affected (all sets) | Where the fix goes |
|---|---|---|
| `[Main]` on Events | 298 | **Done** (#22): playing an Event fires its `[Main]`, and "activate this card's [Main]" runs it from a `[Trigger]`. |
| `[On Your Opponent's Attack]` | 56 | **Done** (E5): fired on the defender's cards when an attack is declared, after the attacker's `[When Attacking]` and before the block step. |
| `[On Block]` | 12 | `BattleSystem`: dispatch on the blocker once it is declared, before the battle resolves. |
| Continuous effects ("while X is in play…") | flagged as `WHILE_IN_PLAY_DURATION` | **Done for always-on power, keywords and cost** (E3, E4): `ContinuousEffects` reapplies them from the current state whenever the game changes. Wordings the compiler doesn't read are flagged `ALWAYS_ON_UNREAD`. |
| Abilities timed by an event, with no trigger bracket | 70 or so, in many wordings | **Started** (E7): a Life card removed, and "K.O.'d by an effect", are fired. Other events ("when a DON!! card is returned", "when this Character becomes rested") are still flagged `NOT_DISPATCHED`. |
| Replacement effects ("if this would be K.O.'d… instead") | about 75 | **Done** (E6): before a Character is K.O.'d (in battle or by an effect) or removed by an effect, `AbilityManager.replaceRemoval` offers its owner each replacement that covers it, and the removal doesn't happen if they pay. Wordings the compiler doesn't read (an "instead" that isn't a cost, such as "give this Character −2000 power") are flagged `NOT_DISPATCHED`. |
| Turn rules: "base power becomes N", a cost bound counted from the game, a Life card turned face-up as a cost, restrictions that last the turn | about 60 | **Done** (E9–E12): `SET_BASE_POWER`, `Target.maxCostOf`, the `LIFE_FACE_UP` cost, `RESTRICT` effects and the `IF_BATTLED_CHARACTER` condition. Wordings the compiler doesn't read are flagged `BASE_POWER_UNREAD`, `COUNT_BOUND_UNREAD` or `RESTRICTION_UNREAD`. |
| Global negation (e.g. OP09-081, OP13-064) | a handful | A check in `AbilityManager.dispatch()` for an active "negate all `[On Play]`" effect. |
| Parser gaps | 213 empty abilities, 104 unknown words | `EffectParser` and the token tables; see [effect-grammar.md](documentation/effect-grammar.md). Fixed only for cards in the chosen decks. |

## Work order

The table under [In scope](#in-scope) lists *what* the MVP needs. This is the order to build it in, with what each step unblocks. Each step is one or more PRs against `main`, and the game stays playable after each.

| Step | Work | Item | Needs | Unblocks |
|---|---|---|---|---|
| 1 | **Controller layer** *(done)*, in the five PRs of [controller-layer.md §4](documentation/planning/controller-layer.md#4-build-order): types and card `instanceId`; one input reader; turn logic moved out of the CLI window by window; effects routed through `Decider`; `RandomController` and decision log. Also (done): `GameFactory` and `Main` pass a seed (`--seed`), and the 1 s pause after automatic phases belongs to `CliController`, so a game run without the CLI never sleeps. | 1 | — | Everything below |
| 2 | **Full-game test** *(done; invariant checks still to add, #21)*: two seeded `RandomController`s play synthetic decks to a winner, plus a turn cap that fails the test instead of hanging. Run it over many seeds. | 2 | 1 | Safe engine work: every later rules change is checked against whole games |
| 3 | **Choose the starter decks** *(done)*: five real decks as card-ID lists (Blue Yellow Nami, Green Zoro, Red Ace, Red Luffy, Yellow Luffy), every card checked with `CardReadinessReport` and by hand, and each gap written down in the [starter deck audit](documentation/planning/starter-deck-audit.md). | 4 (first half) | — (can run alongside 1) | Defines the exact scope of step 4 and which leaders get guides |
| 4 | **Engine completion for those decks** *(in progress)*: the [audit's order](documentation/planning/starter-deck-audit.md#order), starting with `[Main]` Event dispatch. Done when `CardReadinessReport` finds nothing in the starter decks (a test enforces it) and each card is played at least once by a `ScriptedController` test. | 3 | 2, 3 | Correct games with real cards |
| 5 | **Real decks in the game** *(mostly done)*: the step 3 decks are deck-list files read by `DeckListReader`, `GameFactory` deals them from `CardDatabase`, a plain start offers only them (`--test-decks` keeps the made-up decks for rules checks), and `PresetDeckGameTest` plays them. Still to do: ship the lists in the jar and fetch and compile card data on first run. | 4 (second half) | 4 | A product a learner can use; 13 |
| 6 | **`PlayerView` and `GameState` deep copy**: a copy can be played forward without touching the real game, with `RandomController`s for any choices inside effects. | design rules | 1 | Evaluator lookahead |
| 7 | **Evaluator + heuristic CPU**: score positions on board, life, DON and card advantage, returning reasons as data from day one. Greedy one-move lookahead using step 6. Measured by win rate against `RandomController` over many seeded games. | 5 | 2, 6 (can start on synthetic decks before 5) | 8, 9 |
| 8 | **Difficulty levels**: noise, aggression and lookahead depth. Done when win rates between levels differ measurably. | 6 | 7 | — |
| 9 | **Advisor**: commands in `CliPlayerController` that re-prompt without making a move: `suggest`, `why N`, `compare A B`, `explain <rule or card>`, and `what if N` (plays the move on a copy from step 6). Answers come from the evaluator's reasons and a rules glossary written in our own words, and are shown in the screen's advisor region (step 14). | 7 | 7, 14 | 10, 11 |
| 10 | **Walkthrough**: a fixed-seed game with scripted opponent moves, explaining each decision and using the advisor to say why. It ends by pointing the player to the leader guides. | 8 | 5, 9 | 11 |
| 11 | **Leader guides**: one per starter-deck leader, written as text in the repo (card IDs, no card text), reachable from the main menu, each ending in a practice game with the advisor on. | 9 | 5, 9 | 12 |
| 12 | **Release**: a self-contained runnable jar, and a workflow that runs the tests, builds it and attaches it to a GitHub Release when a `v*` tag is pushed. Checked on a clean machine: download, run, card data fetched, main menu reached. The v1 tag is pushed once every other done-check holds. | 10 | Packaging and the workflow: —. The v1 release: 1–11 and 13 | MVP done |
| 13 | **Custom decks**: `DeckValidator` (one Leader, exactly 50 cards and no Leaders among them, at most 4 of each card number, every card shares a color with the Leader, nothing on the banned list); custom lists read from `~/.optcg/decks/`; a `deck-check` command; and a per-card support status written into compiled data by `CardCompiler`, so the deck menu can warn about cards the engine doesn't fully support. Stretch: the `deck` command. | 11 | 5 | 12 |
| 14 | **Game screen**: a `BoardRenderer` that draws the board from a `PlayerView` (every line exactly 80 columns, measured without color codes, with an ASCII fallback for terminals without box-drawing characters), plus the log and advisor regions. It replaces the "Reveal" menu items, which leave the move list in step 1's main-phase PR. | 12 | 1 (the main-phase window) | 9, 10 |

Four changes from the item numbering above, and why:

- **Choosing the decks comes before engine completion.** Item 3 is scoped to "the cards in the MVP decks", so the decks have to be picked first. Picking them only needs the existing report, so it can happen during step 1.
- **Deep copy is its own step.** The design rules require it, and a CPU that looks even one move ahead needs it. Building it before the evaluator keeps it out of the AI's PR.
- **The game screen is step 14, and it comes early.** It needs only step 1's main-phase window, and the advisor and walkthrough print into it.
- **Custom decks are step 13, but they don't come last.** They were added after the other steps were numbered. They need only step 5's deck-list reader, so they can be built alongside steps 6–11, and the release needs them.

Steps 3 and 6–7 don't depend on step 4 or 5, so the AI work can start on synthetic decks while the engine catches up to the real ones. Guide drafting (step 11's writing) can start as soon as step 3 picks the leaders. The release packaging and workflow (step 12) don't depend on anything and can be built early, with test tags, so the v1 release is only a tag push.

## Design rules

Item 1 and all engine work hold to these. Each one is something the MVP itself depends on.

- **Numbered actions**: every legal move at a decision point is one entry in a list. The CPU, the advisor and scripted tests all pick by index.
- **Seeded, copyable state**: every shuffle takes a seed, and `GameState` can be deep-copied. A failing full-game test reruns exactly from its seed, and the CPU's lookahead tries moves on a copy.
- **Per-player views**: a player's view hides the opponent's hand, face-down life cards and deck order. The CPU and the advisor decide from this view, never from the full state, so the CPU can't cheat and the advisor never suggests a move based on cards the player can't see.
- **Loggable decisions**: every decision records its type, the options offered and the choice made. A failed game can be stepped through decision by decision, and difficulty levels are compared over logged games.

## Out of scope

| Not in the MVP | Why the MVP doesn't need it |
|---|---|
| A browser or graphical UI | Learning and practice work in a terminal. |
| Side-by-side terminal panels, or running the game across tmux panes | The stacked screen (item 12) fits any terminal at 80 columns. Panels side by side need about 110 columns and a terminal library; tmux isn't installed on most learners' machines, and separate panes would be separate programs. The browser in v2 gets real panels. |
| A player-facing replay viewer | The decision log covers testing and debugging. Practice doesn't need replays. |
| An interactive deck builder (`DeckEditor`): card search, filters, paged results, a deck summary | Custom decks are in (item 11): a learner writes a list by hand or exports one from a deck-building site, and `deck-check` says what's wrong with it. Most of an interactive builder is terminal screens that a browser builder would later replace. Planned for v1.5. |
| Online play, tournaments | The MVP is one player against the CPU. |
| Search-based or trained AI | A heuristic CPU with difficulty levels is enough to practice against. |
| LLM features, including rewording the advisor or chatting with it in your own words | The advisor's reasons come from the evaluator and work offline. An LLM stating rules risks teaching the wrong game. |
| Playstyle quiz and deck recommendations | With 4–6 decks there is little to recommend between, and the profile needs many logged games against the advisor. |
| Guides for leaders outside the starter decks | Each guide needs its leader's whole deck supported and tested first. |
| Full support for cards outside the starter decks | Engine completion is scoped to the starter decks. A custom deck can still use any card; the game warns which ones it doesn't fully support. |

When each of these is planned is in [ROADMAP.md](ROADMAP.md).

## Definition of done

MVP is complete when all of the following hold simultaneously, not individually. The [test plan](documentation/test-plan.md#mvp-definition-of-done--tests) says which test verifies each one.

- [x] Decisions go through `PlayerController`; human, AI and scripted players are interchangeable, and there is one stdin reader
- [x] An automated test plays a full game to completion via the actual engine entry points and asserts a winner is declared correctly
- [ ] `GameFactory` deals 4–6 real starter decks from card-ID lists, not synthetic test decks
- [ ] A learner can put a deck list in `~/.optcg/decks/`, see every rule it breaks (from `deck-check` or the deck menu), and play it once it's legal, with a warning naming any card the engine doesn't fully support. The deck menu and `deck-check` use the same `DeckValidator`
- [ ] `CardCompatibilityReport` shows **every card in those decks** with no failure flags (informational flags such as `COMPOUND_COST` are fine), re-run and confirmed (not just "the code looks done"), and each of those cards is played at least once by a scripted test
- [ ] A player can select an opponent difficulty and the AI's play measurably changes with it (not just a label)
- [ ] A player can ask for a move suggestion at any legal decision point and get a reasoned answer, not just a bare card name, and can ask `why`, `compare` and `explain` about the options
- [ ] Every decision shows the board from the deciding player's view, the recent log and the options, with every line within 80 columns
- [ ] A new player with no prior exposure to the CLI can get through their first game with the built-in walkthrough, without needing to read source code or ask someone else how the menus work
- [ ] Every starter-deck leader has a guide reachable from the main menu, and each guide's practice game starts with that leader's deck
- [ ] A learner can download the v1 release from GitHub and, with only Java 21 installed, run it, have card data fetched on first run, and reach the main menu. The release was built by the release workflow and contains no card text
