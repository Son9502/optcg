# Roadmap

Phases 0–2 built the engine (see [CHANGELOG.md](CHANGELOG.md)). From here the roadmap is organised by **versions**, each one something a player can actually use. Machine-learning work is placed on the same timeline, at the earliest version whose data it needs; the full plan is in [documentation/ml-track.md](documentation/ml-track.md).

| Version | What a player gets | ML steps | Status |
|---|---|---|---|
| **v1 — MVP** | Learn and practice in the terminal: real starter decks or your own legal deck list, an AI opponent with difficulty levels, a move advisor, a short walkthrough and a guide for each starter-deck leader | Step 0 (card text → effects) and the LLM parser assistant can run alongside; neither is part of the MVP | Not started; see [MVP.md](MVP.md) |
| **v1.1 — Smarter opponent** | A stronger top difficulty and better-ranked advice, from models trained on AI-vs-AI games and measured on a bot ladder | 1 (deck strength), 3 (win probability) | Planned; needs v1's AI |
| **v1.5 — Find your playstyle** | A short beginner quiz, concept-focused teaching decks, a playstyle profile that recommends colors, starter decks and matchups, with reasons, and a deck editor in the terminal | — (rule-based) | Planned; needs v1's advisor and decision log |
| **More leader guides** | Guides for leaders beyond the starter decks, added one by one | — | Planned; each leader added once its deck is fully supported |
| **v2 — Play in the browser** | The same game against the AI in a web page | — | Planned |
| **v2.1 — Game recording** | Every game saved as a replayable log, and opt-in collection of anonymous games | 2 (player style) and 4 (behavior cloning), once enough games are collected | Planned |
| **v3 — Deck rating & online play** | Decks rated as you build them; play friends online; tournaments | Step 1's model rates decks | Planned |
| **v4 — Stronger AI** | Search- and learning-based opponents, and "play like this deck" simulation | 5 (self-play) | Planned; needs v2.1 data |

---

## Screens by version

How the game looks at each step. Every screen shows the whole board for both players: the Leader, the **Stage** (one slot each, empty or holding a Stage card), up to five Characters, Life, hand, deck, Trash and DON!!.

| Version | Screen | Why then |
|---|---|---|
| **v1** | A stacked game screen in 80 columns: both players' boards, the log, the advisor, then the options ([MVP.md](MVP.md) items 12 and 14). With piped input it prints a plain transcript instead | It fits any terminal, and a learner sees the whole position at once |
| **v1.5** | Optional: the board drawn as card boxes, with the advisor, log and hand in panels beside it, and cards picked with the arrow keys | Panels need about 110 columns and a terminal library, which the v1.5 deck editor needs anyway. v2 replaces this screen, so it can be skipped |
| **v2** | A browser table: cards as colored frames showing cost, power and keywords (no art), the advisor's suggested card and target marked on the board, and a coach panel beside it with the suggestion, the reason and the legal moves | v2 already moves play to the browser |
| **v3** | v2's table, plus chat between human players | There are no human opponents before online play |

Chatting with the CPU or the advisor in your own words isn't planned for any version: an LLM stating rules risks teaching the wrong game (see [MVP.md](MVP.md#out-of-scope)).

The mockups below show the same moment: Turn 4, your Main Phase, Red Luffy against Green Zoro. Card names, powers and costs are placeholders.

**v1: stacked, 80 columns**

```text
┌─ OPPONENT ───────────────────────────────────────────────────────────────────┐
│ Green Zoro · Life ■■■ · Hand 6 · Deck 34 · Trash 3 · DON!! ●●●●●             │
│ Leader  Roronoa Zoro    5000  active    Stage  (empty)                       │
│         1 Jinbe         4000  rested                                         │
│         2 Law           2000  active    [Blocker]                            │
└──────────────────────────────────────────────────────────────────────────────┘
┌─ YOU · Turn 4 · Main Phase ──────────────────────────────────────────────────┐
│ Red Luffy · Life ■■■■ · Hand 4 · Deck 33 · Trash 2 · DON!! ●●○○ (2 left)     │
│ Leader  Monkey.D.Luffy  5000  active    Stage  Thousand Sunny                │
│         1 Nami          2000  active                                         │
│         2 Zoro          5000  rested                                         │
│         3 Sanji         4000  active    [Rush]  played this turn             │
│ Hand    Chopper c1 · Nico Robin c3 · Guard Point c1 [Counter] · Usopp c2     │
└──────────────────────────────────────────────────────────────────────────────┘
┌─ LOG ────────────────────────────────────────────────────────────────────────┐
│ T4  You played Sanji (−2 DON!!)                                              │
│ T4  You drew Chopper                                                         │
│ T3  Zoro attacked your Leader: you lost 1 Life                               │
└──────────────────────────────────────────────────────────────────────────────┘
┌─ ADVISOR ────────────────────────────────────────────────────────────────────┐
│ Give Sanji 1 DON!! (5000) and attack Zoro. Then Luffy takes the              │
│ last DON!! (6000) and attacks too, so Law can block only one.                │
└──────────────────────────────────────────────────────────────────────────────┘
1 Sanji attacks         4 Play Chopper (cost 1)
2 Luffy attacks         5 Play Usopp (cost 2)
3 Attach DON!!          6 End turn            ? why   l log
> 
```

**v1.5: side by side, about 110 columns**

```text
CPU · Green Zoro   Life ■■■  Hand 6  Deck 34  Trash 3                 ┌─ ADVISOR ──────────────────────────────┐
┌──────────┐ ┌──────────┐ ┌┄┄┄┄┄┄┄┄┄┄┐ ┌┄┄┄┄┄┄┄┄┄┄┐ ┌┄┄┄┄┄┄┄┄┄┄┐      │ Give Sanji 1 DON!! (5000) and attack.  │
│ JINBE    │ │ LAW      │ ┆          ┆ ┆          ┆ ┆          ┆      │ Luffy takes the last DON!! (6000):     │
│ 4000     │ │ 2000     │ ┆          ┆ ┆          ┆ ┆          ┆      │ Law can block only one.                │
│ rested   │ │ Blocker  │ ┆          ┆ ┆          ┆ ┆          ┆      └────────────────────────────────────────┘
└──────────┘ └──────────┘ └┄┄┄┄┄┄┄┄┄┄┘ └┄┄┄┄┄┄┄┄┄┄┘ └┄┄┄┄┄┄┄┄┄┄┘      ┌─ LOG ──────────────────────────────────┐
             ┌──────────┐ ┌──────────┐                                │ T4  You played Sanji                   │
             │ ZORO     │ │ STAGE    │                                │ T4  You drew Chopper                   │
             │ LEADER   │ │ (empty)  │                                │ T3  You lost 1 Life                    │
             │ 5000     │ │          │                                └────────────────────────────────────────┘
             └──────────┘ └──────────┘                                ┌─ HAND ─────────────────────────────────┐
──────────────────────── TURN 4 · MAIN ─────────────────────────      │ 1 Chopper      c1  3000                │
             ┌──────────┐ ┌──────────┐                                │ 2 Nico Robin   c3  5000                │
             │ LUFFY    │ │ STAGE    │                                │ 3 Guard Point  c1  Counter             │
             │ LEADER   │ │ T. SUNNY │                                │ 4 Usopp        c2  2000  On Play       │
             │ 5000     │ │          │                                └────────────────────────────────────────┘
             └──────────┘ └──────────┘
┌──────────┐ ┌──────────┐ ┌──────────┐ ┌┄┄┄┄┄┄┄┄┄┄┐ ┌┄┄┄┄┄┄┄┄┄┄┐
│ NAMI     │ │ ZORO     │ │ SANJI    │ ┆          ┆ ┆          ┆
│ 2000     │ │ 5000     │ │ 4000     │ ┆          ┆ ┆          ┆
│ active   │ │ rested   │ │ Rush NEW │ ┆          ┆ ┆          ┆
└──────────┘ └──────────┘ └──────────┘ └┄┄┄┄┄┄┄┄┄┄┘ └┄┄┄┄┄┄┄┄┄┄┘
You · Red Luffy    Life ■■■■  Hand 4  Deck 33  DON!! ●●○○
←→ select   Enter play/attack   D attach DON!!   ? advisor   L log   E end turn
```

---

## v1 — MVP: learn and practice in the terminal

The full definition, build order, design rules and a checkable definition of done are in [MVP.md](MVP.md). In short:

1. **Player controller layer**: a `PlayerController` interface (human CLI, AI, scripted), an engine-generated legal-move list, and one stdin reader
2. **Full-game test**: plays a whole game through the real engine entry points to a declared winner
3. **Engine completion, scoped to the starter decks**: `CardReadinessReport` finds nothing in the MVP decks *and* every card is played by a scripted test
4. **Real-card decks**: 4–6 real starter decks shipped as card-ID lists only, covering the basic concepts between them
5. **Heuristic AI opponent**: greedy selection over the legal-move list
6. **Difficulty levels**
7. **Move advisor**: the AI's scoring exposed as "what's the best move here and why", with `why`, `compare`, `explain` and `what if` questions
8. **Short walkthrough**
9. **A guide for each starter-deck leader**, ending in a practice game with the advisor
10. **Downloadable release**: a runnable jar built by a workflow on each version tag
11. **Custom decks**: your own deck list, checked against the deck construction rules by one `DeckValidator` (also a `deck-check` command), and playable once legal, with a warning for cards the engine doesn't fully support. Stretch: a `deck` command to build a list one change at a time
12. **Game screen**: the board, a log of what happened and the advisor's answers, redrawn at every decision in 80 columns

**After v1 (v1.x), opt-in LLM features.** Each needs a model (a local one, or a hosted one with an API key), so each is opt-in and the game stays fully playable offline without it. The engine decides the rules; an LLM only explains.

- **Rules Q&A**, an upgrade to the advisor's `explain`: answers a rules question by retrieving the matching sections of the Comprehensive Rules and citing their § numbers, and says it doesn't know when the retrieved text doesn't support an answer. The rules document is fetched at runtime, never stored in this repo. It ships only after its retrieval and grounding scores are measured on a set of rules questions with known answers.
- **Asking the advisor in your own words** (not yet scheduled): an LLM maps a question onto the advisor's fixed questions (or says it can't answer) and rewords the evaluator's reasons, never inventing them.

**Alongside v1**, without touching the MVP's critical path:

- **ML step 0:** a model that turns card text into structured effects. It only needs the existing card pipeline, so it can start at any time.
- **LLM parser assistant:** for cards that `CardReadinessReport` flags, an LLM proposes the effect JSON, checked against a schema, the compiler, the report and a play test. A failed proposal is retried once with the error, then rejected. Accepted proposals go to a review file, and nothing reaches card data without a person approving it. It is a developer tool, not a player feature, and it becomes step 0's LLM baseline. The starter-deck overrides, written by hand, are part of its eval set.

## v1.1 — Smarter opponent

Once v1's heuristic AI exists, AI-vs-AI games are an unlimited source of training data. No human games are needed.

- **Bot ladder**: random → heuristic (each v1 difficulty) → learned models, with fixed decks, fixed seeds and swapped seats, reported as Elo with confidence intervals. Every "better" claim from here on is a ladder result.
- **Win probability from a position** (ML step 3): a classifier, then a small neural net, trained on positions from simulated games. It replaces the hand-tuned score behind the top difficulty and the advisor's ranking. The advisor still explains with the evaluator's reasons; a learned ranking that the reasons can't explain is shown without a made-up reason.
- **Deck strength** (ML step 1): predicts a deck's win rate from its features. Trained here on simulated games; used for v1.5's matchup notes and v3's deck rating. Limited to cards the engine supports, so it grows with coverage.
- Models are trained offline in Python and exported to Java (e.g. ONNX). The game never depends on Python.

## v1.5 — Find your playstyle

After learning the rules, a beginner's first real question is "which deck should I play?" This version answers it from how they actually play, and explains the answer. It runs in the terminal, so it doesn't wait for v2.

1. **A short quiz on first launch (about 2 minutes).**
   - *Card-game background:* which games they've played before (Magic: The Gathering, Pokémon, Yu-Gi-Oh!, Hearthstone, Lorcana, none). This only sets a starting guess, for example that players who liked aggressive decks elsewhere often enjoy Red, and real play data replaces it as it comes in.
   - *6–8 "what would you do?" positions*, the same for everyone and with no deck involved. Example: "Your opponent is at 1 life. Attack with everything, or keep a Blocker back?"
2. **A few teaching decks, not every starter deck.** 2–3 decks from v1's starter set, chosen so that together they cover the basic concepts: attacking and DON attachment, Blockers and counters, life and Triggers, drawing and card advantage, and trash and removal. Each concept is introduced in the deck where it matters most.
3. **Style measures, compared with the advisor.** Every decision is logged with its options (v1's decision log). Each measure compares the player's choice with the advisor's top move *in the same position*, so it describes the player rather than the deck they happen to hold:
   - attacking when it's optional, and hitting the leader versus characters
   - blocking and countering when not forced to
   - attaching DON versus playing cards
   - how many cards they keep in hand, and what they remove first
4. **Two separate signals.** *Style* is how the player consistently differs from the advisor. *Skill per deck* is how close their moves are to the advisor's best, plus their results against a fixed AI difficulty. What someone enjoys and what they're good at can differ, and the recommendation says so when they do. Profiles are built from individual decisions rather than only wins, show how confident they are, and weight recent games more, because beginners improve fast.
5. **Recommendations that explain themselves**, in the advisor's voice. Example: "You attack whenever you can and rarely save counters, which is closest to Red. Your best results so far are with Green, so try a Red/Green deck. Your Red struggles against Blue control because you commit too much into bounce effects." Matchup notes combine the player's own results with AI-vs-AI deck win rates and v1.1's deck-strength model.

6. **A deck editor (`DeckEditor`).** v1 plays custom deck lists and checks them; this adds the interactive builder in the terminal: pick a Leader, search and filter cards (name, color, cost, type, subtype, set), page through results, and see a deck summary (cost curve, colors, counters) with the validator's result after every change. It only offers cards that keep the deck legal, and it fits here because a player choosing a deck from their profile's recommendation will want to adjust it. It contains no rules of its own: it asks v1's `DeckValidator`, and its search and draft model carry over to v2's browser.

7. **Optional: a side-by-side game screen.** The board as card boxes, with the advisor, log and hand in panels beside it (see [Screens by version](#screens-by-version)). It shares a terminal library with the deck editor, and v2's browser replaces it.

v1.5 is rule-based and needs no trained model. ML step 2 later replaces the hand-written measures with a learned player-style model, once v2.1 has collected human games. The starting point for each color's style is [documentation/color-identity.md](documentation/color-identity.md).

## More leader guides

v1 ships a guide for each starter-deck leader. The rest follow the same format, as engine coverage grows.

- **One guide per leader:** what the leader's ability does, its win plan, the key cards and lines in a sample deck, and common mistakes. Drafted from the engine's own data (the leader's ability, its deck archetype, AI-vs-AI games) and checked by hand.
- **Practice:** play the leader against the AI with the advisor explaining moves, then a few positions that test the leader's key decisions.
- **What to try next**, from the v1.5 playstyle profile: for example, "you liked a Red aggro leader; try a Red/Green leader next."
- **Honest coverage:** a leader is added only when `CardReadinessReport` finds nothing in its sample deck and every card is played by a scripted test. Most, ideally all, leaders are the target.
- Card names and stats are shown as text only, with no card art.

## v2 — Play in the browser

One web client, replacing the earlier Tmux UI and JavaFX GUI plans. The game runs on a server; each browser is a player like any other.

```
TurnRunner ──► Decider ──► WebSocketController (one per browser)
     │                          │  sends: that player's PlayerView + the current Decision (JSON)
     │                          │  waits: for the chosen option index
     ▼                          ▼
 GameState                 Browser board (React; plays vs AI)
```

- **Each browser gets its own view, never the full `GameState`**, so the opponent's hand, face-down life and deck order never leave the server.
- The browser's player is a `PlayerController` that sends the decision over the socket and blocks until the answer comes back. This is the engine-calls-controller model from [controller-layer.md](documentation/planning/controller-layer.md#3-decided-the-engine-calls-the-controller-option-a), so the engine doesn't change.
- The terminal client stays, for debugging.
- Single-player against the v1 AI. The page stays on GitHub Pages; the game server runs on AWS (see [documentation/hosting-aws.md](documentation/hosting-aws.md))
- Card names, costs and power shown as text; **no card art**, keeping with the disclaimer in the README
- The table shows both players' Leader, Stage, Characters, Life, hand, deck, Trash and DON!!, with a coach panel beside it (see [Screens by version](#screens-by-version))

## v2.1 — Game recording

v1's decision log already is the recording format: seed + decks + each chosen option replays a game exactly. What v2.1 adds:

- A replay viewer: step through any previous match, pause it, and take over either side
- Opt-in, anonymous collection from the web client, stored in S3; this is the dataset ML steps 2, 4 and 5 depend on. No public OPTCG game-log dataset exists, so starting early matters
- Once enough games are collected: **player style** (ML step 2) replaces v1.5's hand-written measures, and **behavior cloning** (ML step 4) predicts the move a human would make

## v3 — Deck rating & online play

- Deck building in the browser, with legality from v1's `DeckValidator`, the search from v1.5's `DeckEditor`, and a deck rating from v1.1's deck-strength model, explained by its features (curve, removal density, keyword density, DON ramp)
- Online play: vs friend (gamer tag), vs local (region matchmaking), vs global. Each remote player is a `WebSocketController`, as in v2
- Chat between human players during a game
- Tournament mode: bracket-style matchups
- Needs accounts and a hosted game server, so it's the largest jump in hosting cost. On AWS this adds Cognito (accounts), DynamoDB (players, matches, ratings) and autoscaling for the game servers

## v4 — Stronger AI and simulation

- **Search-based AI in Java first:** Information Set Monte Carlo Tree Search (ISMCTS), running on v1's copyable state. Plays hidden-information games well and needs no training data or Python. If search needs to pause the engine mid-effect, this is when the engine switches to yielding decisions (option B in [controller-layer.md](documentation/planning/controller-layer.md#3-decided-the-engine-calls-the-controller-option-a)); v1's design rules keep that change inside `TurnRunner` and `Decider`.
- **Self-play training** (ML step 5): wrap the engine as an OpenSpiel game (a Python `pyspiel` game backed by the Java engine through the v2 server, or a JSON action protocol). Train policies with self-play (e.g. PPO or NFSP), starting from the v1.1 and v2.1 models, then export them back to Java (e.g. ONNX). Training runs offline; the game itself never depends on Python.
- **Deck-archetype simulation:** "play like a Red Zoro aggro list", trained on recorded games pooled by decklist
- **Take over a saved game:** load any point in a v2.1 recording and let the AI play the other side from there

**Data caveat:** behavior cloning and archetype simulation need real played games, which only exist once v2.1 has been collecting for a while. Simulating one specific person's style is data-starved enough that it isn't recommended at all.
