# Player controller layer: design

Design for [#20](https://github.com/Son9502/optcg/issues/20), item 1 of [MVP.md](../../MVP.md). Status: **agreed: option A (§3); open questions resolved (§6).**

## Goal

Today every decision in a game is read from the keyboard inside [`CliController`](../../src/main/java/engine/ui/cli/CliController.java), and much of the turn's rules logic lives there with it. After this change:

- the engine asks every question through **one interface**, `PlayerController`, so human, scripted, random and (later) AI players are interchangeable;
- at each decision point the **engine** produces the list of legal moves, and a controller only picks one by index;
- there is **one** reader on `System.in`.

It must hold to the four v1 design rules in MVP.md: numbered actions, cloneable and seeded state, per-player views, loggable decisions.

---

## 1. Every decision point

Line numbers refer to `CliController.java` at the time of writing unless another file is named.

| # | Decision | Where now | Chooser | Options today | Notes |
|---|---|---|---|---|---|
| 1 | Mulligan | **Done:** `GameSetup.offerMulligan`, through `Decider` | each player | Keep / Mulligan (`Confirm(false)`, `Confirm(true)`) | Sees own hand only. `CliController` only shows the hand before and after |
| 2 | Main-phase action | **Done:** `MainPhase`, options from `LegalMoves.mainPhase` | active player | One flat list: play, give DON!!, attack, activate, end phase | The "Reveal" items are now local commands in `CliPlayerController` (h, f, o, t, i N, ?), not moves. The terminal shows the list as grouped menus from each option's `path` (§2.2). No attacks before turn 3 is a rule in `LegalMoves` |
| 3 | Attacker | **Done:** part of #2 (`Attack(attacker, target)`) | active player | every valid attacker × every valid target | Targets now respect `RUSH_CHARACTER` (no Leader target); the old menu ignored it |
| 4 | Attack target | **Done:** part of #2 | active player | — | |
| 5 | Blocker | **Done:** `Battle`, options from `LegalMoves.block` | **defender** | each active [Blocker] Character (`PickCard`), then `Pass` | One question instead of y/n then a list. The engine rests the blocker. Not asked when there's no blocker or the attacker is `UNBLOCKABLE` |
| 6 | Counter | **Done:** `Battle`, options from `LegalMoves.counter` | **defender** | each counter card in hand, one entry per distinct card (`PickCard`), then `Pass` | Asked again after each counter until the defender passes or has none left. The question shows both powers with counters so far |
| 7 | Activate trigger | **Done:** `Battle`, options from `LegalMoves.trigger` | life card's owner | `Confirm(true)` activate, `Confirm(false)` keep in hand | Only asked for a life card with a [Trigger]; the old code asked for every life card taken |
| 8 | Activate ability | **Done:** part of #2 (`ActivateAbility(card, index)`) | active player | usable, affordable `[Activate: Main]` abilities | Fires only the chosen ability (`AbilityManager.activate`); the old path fired every `[Activate: Main]` on the card. Abilities whose [DON!! xX] isn't met, used up this turn, or negated aren't offered |
| 9 | Play card | **Done:** part of #2 (`PlayCard(card)`) | active player | hand cards the player can afford, one entry per distinct card | Filtered by effective cost against active DON!! |
| 10 | Replace a Character (field full) | **Done:** `MainPhase`, `REPLACE_CHARACTER` | active player | the 5 field Characters (`PickCard`) | No Cancel: choosing to play into a full field is the choice to trash one, and the play option's label says so |
| 11 | Replace the Stage | **Done:** no longer a decision | — | — | Choosing to play the Stage is the choice to replace the old one (the label says "replaces …"), so the y/n only offered a cancel, which a flat move list doesn't need |
| 12 | Attach DON!! to | **Done:** part of #2 (`AttachDon(target)`) | active player | field Characters and the Leader, rested or not, if an active DON!! exists | The first active DON!! is given (§6). The old menu refused a rested Leader |
| 13 | Effect targets, up to N | **Done:** `EffectChoices.targets`, installed as the `TargetSelector` | effect's controller | the candidates (`PickCard`), then `Pass` ("Choose none" / "Stop here"), asked once per card up to N | The selector now gets the chooser: `EffectFactory` passes the player whose effect it is. All three call sites (targeting, deck search, life flip) use it. Every target choice is treated as "up to N", since the compiled data doesn't mark which aren't. Face-down life cards and the other player's hand are labelled by position, never by name |
| 14 | Modal branch | **Done:** `EffectChoices.branch`, installed as the `ModalSelector` | effect's controller | one entry per branch (`PickBranch`), labelled by `EffectText.branch` | |

**Choices made silently today.** Each one has to become a decision, or be documented as making no difference to the game:

| Choice | Where | Today |
|---|---|---|
| Which DON!! card to attach | `CliController` L899 | first active one: **stays automatic**, active DON!! cards are interchangeable (§6) |
| Which hand cards pay a `TRASH` cost | `GameState.payActivationCost` | **Done:** a `COST_TRASH` decision through the `CostSelector`, one card at a time, no pass |
| Which cards pay a `REST_CHARACTER` / `REST_ANY` / `REST_NAMED` cost | `GameState.payActivationCost` | **Done:** a `COST_REST` decision among active field Characters, no pass. `REST_NAMED` doesn't check the name yet, as before |

Deck selection in [`Main`](../../src/main/java/engine/Main.java) happens before the game starts. It stays outside `PlayerController` but moves onto the shared input reader.

---

## 2. Proposed interfaces

New package `engine.control`. These are sketches, so names can change.

### 2.1 The controller

```java
public interface PlayerController {
    /** Pick one option. Must return an index into decision.options(). */
    int choose(Decision decision, PlayerView view);
}
```

One method covers every decision, not one per decision type. The engine never asks for anything a controller has to parse, so a scripted test, a random player, the heuristic AI and a future network client all implement the same thing.

### 2.2 Decisions and moves

```java
public record Decision(
        DecisionType type,      // MULLIGAN, MAIN_ACTION, BLOCK, COUNTER, TRIGGER,
                                // REPLACE_CHARACTER, REPLACE_STAGE, EFFECT_TARGET,
                                // MODAL, COST_TRASH, COST_REST
        Player chooser,
        String prompt,
        List<Option> options) {}  // never empty; order is deterministic

public record Option(Move move, String label, List<String> path) {}  // path: display only, see below

public sealed interface Move {
    // main phase: fully specified, so one decision = one move. Every int naming a card is its instanceId
    record PlayCard(int card)                           implements Move {}
    record AttachDon(int target)                        implements Move {}
    record Attack(int attacker, int target)             implements Move {}
    record ActivateAbility(int card, int abilityIndex)  implements Move {} // index into getAbilities()
    record EndPhase()                                   implements Move {}
    // everything else
    record PickCard(int card)                           implements Move {}
    record PickBranch(int index)                        implements Move {}
    record Confirm(boolean yes)                         implements Move {}
    record Pass()                                       implements Move {}
}
```

Four shape decisions follow from this:

- **The main phase is flat.** The current menu, then attacker, then target, then Cancel becomes one list of complete moves: "Play Nami", "Attach DON!! to Zoro", "Attack: Zoro → Leader", "End phase". There is nothing to back out of, so Cancel disappears, and the AI scores complete moves instead of menu paths. *Built:* the terminal groups the list. Each option carries a `path`, the same option as menu steps (`["Attack", "Zoro [Leader] (6000 power)", "Nami [Character 1] (3000 power)"]`), and `CliPlayerController` turns options sharing a first step into a group with a Back entry. Back stays inside the terminal: the engine still gets one complete move, and other controllers ignore the path.
- **Pass is an option, not a flag.** Blocker (#5), counter (#6) and "up to N" targets (#13) include a `Pass` entry. The two-prompt blocker and counter flows each become one decision.
- **"Up to N" means N single picks.** Target selection asks one `PickCard` decision at a time, removing what was already picked and offering `Pass` to stop early. Every decision is then "pick one index", which is the form ISMCTS and OpenSpiel expect.
- **Moves name cards by instance id, not by object reference.** A reference to a `Card` breaks as soon as the state is cloned, and it can't be written to a log. `Card` doesn't have a unique per-game id yet: `card_id` is the set number (`OP01-001`), which all four copies share. Adding an `int instanceId` assigned at game creation is part of this work: `GameState` numbers the cards before any shuffle, and `getCardByInstanceId` turns a move back into a card.

### 2.3 The player's view

```java
public record PlayerView(List<Card> hand, Side self, Side opponent) {
    // Side: name, leader, field, stage, trash, face-up life cards,
    //       and counts: hand, deck, life, active and rested DON!!, DON!! deck
    public static PlayerView of(GameState state, Player viewer) { ... }
}
```

A snapshot built for each decision that leaves hidden information out: the opponent's hand, face-down life cards, and the order of both decks (your own included). The rule that matters: **the AI and the advisor get only this, never `GameState`.** Until the deep copy (#41), the cards in a view are the live objects, and `card.getOwner()` leads back to the full `Player`. Controllers must not follow it.

### 2.4 Where things live after the change

| Piece | Lives in | Responsibility |
|---|---|---|
| `LegalMoves` | engine | builds the option list for each decision type (filters playable cards by cost, hides Attack before turn 3, etc.) |
| `TurnRunner` (or extend `GameEngine`) | engine | runs the turn: asks, applies the chosen move, runs battle windows (block, counter, trigger), pays costs. Everything currently in `runMainPhases`, `battle`, `defend`, `trigger`, `addCardToField`, `attachDon`, `activateAbility` except printing |
| `Decider.ask(Decision)` | engine | **the only call site** of `controller.choose()`. Routes to the chooser's controller, validates the returned index, writes the decision log |
| `CliPlayerController` | `engine.ui.cli` | reads through the game's **only** reader, the shared `InputHandler`; prints the view and the options. "Show hand / my field / opponent's field" are local commands that re-prompt without returning a move |
| `ScriptedController` | test or engine | plays a queue of expected moves. Fails loudly if the next scripted move isn't legal |
| `RandomController` | engine | seeded `Random`, picks uniformly. Used for the full-game test (#21) and as the easiest AI |
| `TargetSelector`, `ModalSelector` | engine | become adapters that build a `Decision` and call `Decider`. They gain a chooser parameter, which `EffectFactory` fills with the effect's controller |

`CliController` keeps its display and `announce*` methods. The engine calls those through a small listener interface, and AI-only or test games get a no-op listener.

### 2.5 Decision log

`Decider` writes one record per decision:

```java
record DecisionRecord(int turn, Phase phase, DecisionType type, int chooser,
                      List<Move> options, int chosen, long seed, int decisionIndex) {}
```

Seed + decks + the sequence of `chosen` indices is enough to replay a game, which is the v2.1 format. Option order must therefore be deterministic: built from zone order, never from hash-set iteration. Keeping `options` in the record is what v1.5 needs to compare the player's choice with the advisor's.

---

## 3. Decided: the engine calls the controller (option A)

**Option A: the engine calls the controller.** `TurnRunner` runs the game loop and calls `Decider.ask(...)` whenever it needs a choice, blocking until it gets an answer. This is how `CliController` works today.

- Smallest change from the current code. Effects that need a choice halfway through resolving (#13, #14) keep working as they do now.
- v2's WebSocket server still fits: run the game on its own thread with a controller that blocks on a queue the socket fills.
- ISMCTS fits once state is cloneable: clone, then play the rest of the game out with `RandomController`s.

**Option B: the engine yields decisions.** The engine becomes a step function: `Decision pending()` and `apply(int choice)`. The caller drives the loop.

- This is OpenSpiel's model, and it makes "pause here, clone, try each option" trivial for search.
- Every place that asks mid-resolution (effects inside effects, the counter loop) has to become resumable state instead of a call stack. That is much more work, done before anything plays a game.

**Decision: A for v1**, with three rules that keep B reachable:

1. `Decider.ask` is the only way any code gets a choice: no `Scanner`, no callbacks that skip it.
2. Controllers contain no rules logic. They pick from the list they are given.
3. Controllers decide from `PlayerView` only.

If v4 needs B, the change is then limited to `TurnRunner` and `Decider`.

---

## 4. Build order

Each step is its own PR targeting `main`, and the game stays playable after each one.

1. **Types only:** `Decision`, `Option`, `Move`, `PlayerController`, `PlayerView`, card `instanceId`. No behavior change. *Done: package `engine.control`. `GameState` numbers every card at game creation in a fixed zone order, so the same decks get the same ids whatever the seed.*
2. **One input reader:** `InputHandler`'s static `Scanner` and `Main`'s `Scanner` both go, and deck selection uses the shared reader. *Done: the reader is one `InputHandler` instance that `Main` creates and passes to deck selection, `CliController` and every `CliPlayerController`. It isn't owned by `CliPlayerController`, because two people at one terminal are two controllers on one stdin. Running out of input stops the game with a message instead of a stack trace.*
3. **Move the turn out of the UI,** one window at a time, each with `ScriptedController` tests:
   1. mulligan (#1). *Done, with `Decider` and `ScriptedController` in `engine.control`. `GameEngine` takes a controller per player (two `CliPlayerController`s by default), and `GameSetup` builds the `MULLIGAN` decision and applies the answer.*
   2. main-phase actions (#2–4, #8–12), with `LegalMoves`, the cost filter on play, and DON!! allowed onto a rested Leader. *Done: `LegalMoves.mainPhase` builds the list and `MainPhase` applies the chosen move. The block, counter and trigger windows after an attack still run in `CliController.defend`.*
   3. block, counter, trigger windows (#5–7). *Done: `Battle` runs an attack after it is declared and asks each window through `Decider`, with options from `LegalMoves`. `CliController` no longer has a `BattleSystem`.*
4. **Effects:** route `TargetSelector` and `ModalSelector` through `Decider` with a chooser (#13–14), and turn the silent cost choices into decisions. *Done: `EffectChoices` answers all three selectors through `Decider`; `GameEngine` installs it. When no engine is running (unit tests), `GameState` keeps its no-input defaults. `CliController` no longer reads input at all.*
5. **`RandomController` + decision log**, then hand over to the full-game test (#21). *Done: `RandomController` picks uniformly with its own seed; `Decider.log()` records every answer as a `DecisionRecord` (index, turn, phase, type, chooser, options offered, index chosen). `GameEngine` has a controllers-only constructor that reads no input and doesn't pause. `RandomGameTest` plays whole games: to a winner, under a decision cap, the same log twice from the same seeds, and the same log again when the chosen indices are replayed.*

## 5. Done when

- [x] Every row in the §1 tables goes through `Decider.ask`, or is written down as making no difference to the game
- [x] `grep -rF "System.in" src/main/java` finds exactly one place, `Main` (checked by `SharedInputTest`)
- [x] `CliController` has no calls into `BattleSystem`, `GameState` mutators or `AbilityManager`
- [x] A test plays a full turn with two `ScriptedController`s and no stdin (main phase and battle: `MainPhaseTest`, `BattleTest`; whole games with `RandomController`s: `RandomGameTest`)
- [x] Two `RandomController`s with the same seed produce the same decision log twice (`RandomGameTest`)

## 6. Resolved questions

- **Engine calls controller, or engine yields?** Option A for v1 (§3).
- **Can DON!! be given to a rested Leader?** Yes. The current code refuses (`CliController` L906); `LegalMoves` offers the Leader whether rested or not, the same as Characters.
- **Does it matter which DON!! card is given?** Normally no: active DON!! cards in the cost area are interchangeable, so the engine keeps picking one automatically and it is not a decision. The exception is card text that lets you give *rested* DON!!. That is part of the effect that says so, resolved by the effect, not by decision #12.
- **How is an ability identified?** By its index in `card.getAbilities()`, which follows the order of the card text. At runtime the list only grows by appending granted keywords at the end (`EffectFactory` L91–118 via `Card.addAbility`), so printed abilities keep their index. Cloning must preserve the order.
- **Advisor hook:** "suggest a move" (MVP item 7) is a local command in `CliPlayerController` that calls the advisor with the same `Decision` and `PlayerView`. It is never a move in the list, so the interface doesn't change when the advisor arrives.
