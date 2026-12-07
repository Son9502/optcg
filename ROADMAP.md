# Roadmap

Phases 0–2 built the engine (see [CHANGELOG.md](CHANGELOG.md)). From here the roadmap is organised by **versions**, each one something a player can actually use.

| Version | What a player gets | Status |
|---|---|---|
| **v1 — MVP** | Learn and practice in the terminal: real decks, an AI opponent with difficulty levels, a move advisor and a short walkthrough | Not started; see [MVP.md](MVP.md) |
| **v1.5 — Find your playstyle** | A short beginner quiz, concept-focused teaching decks, and a playstyle profile that recommends colors, starter decks and matchups, with reasons | Planned; needs v1's advisor and decision log |
| **Leader guides** | One guide per leader: its win plan, key cards, how to pilot it, and practice games with the advisor. Rolls out leader by leader | Planned; from v1.5, each leader added once its deck is fully supported |
| **v2 — Play in the browser** | The same game against the AI in a web page, replacing the planned Tmux UI and JavaFX GUI | Planned |
| **v2.1 — Game recording** | Every game saved as a replayable log; the data the v4 AI learns from | Planned |
| **v3 — Deck builder & online play** | Build and rate decks; play friends online; tournaments | Planned |
| **v4 — Stronger AI** | Search- and learning-based opponents (OpenSpiel), and "play like this deck" simulation | Planned; needs v2.1 data |
| **ML track** | A card-text model for new sets, then learned models that improve the AI and deck ratings, all measured on a public bot ladder | Planned; step 0 can start now, steps 1–5 after v1. See [documentation/ml-track.md](documentation/ml-track.md) |

---

## v1 — MVP: learn and practice in the terminal

The full definition, build order, design rules and a checkable definition of done are in [MVP.md](MVP.md). In short:

1. **Player controller layer**: a `PlayerController` interface (human CLI, AI, scripted), an engine-generated legal-move list, and one stdin reader
2. **Full-game test**: plays a whole game through the real engine entry points to a declared winner
3. **Engine completion, scoped to the starter decks**: every card in the v1 decks passes `CardCompatibilityReport` *and* is played by a scripted test. The remaining engine items and the current coverage baseline are tracked in [documentation/planning/phase3.md](documentation/planning/phase3.md)
4. **Real-card decks**: 4–6 real starter decks shipped as card-ID lists only, covering the basic concepts between them
5. **Heuristic AI opponent**: greedy selection over the legal-move list
6. **Difficulty levels**
7. **Move advisor**: the AI's scoring exposed as "what's the best move here and why"; an optional LLM may reword the reasons but never picks the move or states a rule
8. **Short walkthrough**

## v1.5 — Find your playstyle

After learning the rules, a beginner's first real question is "which deck should I play?" This version answers it from how they actually play, and explains the answer. It runs in the terminal, so it doesn't wait for v2.

1. **A short quiz on first launch (about 2 minutes).**
   - *Card-game background:* which games they've played before (Magic: The Gathering, Pokémon, Yu-Gi-Oh!, Hearthstone, Lorcana, none). This only sets a starting guess, for example that players who liked aggressive decks elsewhere often enjoy Red, and real play data replaces it as it comes in.
   - *6–8 "what would you do?" positions*, the same for everyone and with no deck involved. Example: "Your opponent is at 1 life. Attack with everything, or keep a Blocker back?"
2. **A few teaching decks, not every starter deck.** 2–3 decks from v1's starter set, chosen so that together they cover the basic concepts: attacking and DON attachment, Blockers and counters, life and Triggers, drawing and card advantage, and trash and removal. Each concept is introduced in the deck where it matters most.
3. **Style measures, compared with the advisor.** Every decision is logged with its options (v1's loggable-decisions rule). Each measure compares the player's choice with the advisor's top move *in the same position*, so it describes the player rather than the deck they happen to hold:
   - attacking when it's optional, and hitting the leader versus characters
   - blocking and countering when not forced to
   - attaching DON versus playing cards
   - how many cards they keep in hand, and what they remove first
4. **Two separate signals.** *Style* is how the player consistently differs from the advisor. *Skill per deck* is how close their moves are to the advisor's best, plus their results against a fixed AI difficulty. What someone enjoys and what they're good at can differ, and the recommendation says so when they do. Profiles are built from individual decisions rather than only wins, show how confident they are, and weight recent games more, because beginners improve fast.
5. **Recommendations that explain themselves**, in the advisor's voice. Example: "You attack whenever you can and rarely save counters, which is closest to Red. Your best results so far are with Green, so try a Red/Green deck. Your Red struggles against Blue control because you commit too much into bounce effects." Matchup notes combine the player's own results with AI-vs-AI deck win rates.

v1.5 is rule-based and needs no trained model. ML track step 2 later replaces the hand-written measures with a learned player-style model. The starting point for each color's style is [documentation/color-identity.md](documentation/color-identity.md).

## Leader guides (rolling out from v1.5)

A concrete way to learn how to play each leader, not just which one to pick.

- **One guide per leader:** what the leader's ability does, its win plan, the key cards and lines in a sample deck, and common mistakes. Drafted from the engine's own data (the leader's ability, its deck archetype, AI-vs-AI games) and checked by hand.
- **Practice:** play the leader against the AI with the advisor explaining moves, then a few positions that test the leader's key decisions.
- **What to try next**, from the playstyle profile: for example, "you liked a Red aggro leader; try a Red/Green leader next."
- **Honest coverage:** a leader is added only when every card in its sample deck passes `CardCompatibilityReport` and is played by a scripted test. The list grows with engine coverage, with most, ideally all, leaders as the target.
- Card names and stats are shown as text only, with no card art.

## v2 — Play in the browser

Replaces the earlier Tmux UI (old Phase 2.5) and JavaFX GUI (old Phase 5) plans with one web client. It keeps their core idea: after every state change, the engine broadcasts a JSON snapshot of the game, and clients render it.

```
GameEngine ──► GameState ──► GameStateServer (WebSocket, JSON snapshots)
                                    │
                         ┌──────────┴──────────┐
                         ▼                     ▼
                  Browser board          Terminal client
                (React; plays vs AI)    (CLI, kept for debugging)
```

- Single-player against the v1 AI. The page stays on GitHub Pages; the game server runs on AWS (see [documentation/hosting-aws.md](documentation/hosting-aws.md))
- Card names, costs and power shown as text; **no card art**, keeping with the disclaimer in the README
- The old Tmux design notes stay in [documentation/planning/phase2.5.md](documentation/planning/phase2.5.md) for reference

## v2.1 — Game recording

- Save every game as an action log (seed + decks + each chosen action), which replays exactly through the engine
- Replay any previous match, pause it, and take over either side
- Opt-in, anonymous collection from the web client, stored in S3; this is the dataset v4 depends on. No public OPTCG game-log dataset exists, so starting early matters

## v3 — Deck builder & online play

- Deck builder with legality checks and a deck rating (curve, removal density, keyword density, DON ramp)
- Online play: vs friend (gamer tag), vs local (region matchmaking), vs global
- Tournament mode: bracket-style matchups
- Needs accounts and a hosted game server, so it's the largest jump in hosting cost. On AWS this adds Cognito (accounts), DynamoDB (players, matches, ratings) and autoscaling for the game servers

## v4 — Stronger AI and simulation

- **Search-based AI in Java first:** Information Set Monte Carlo Tree Search (ISMCTS), running directly on the v1 cloneable state. Plays hidden-information games well and needs no training data or Python.
- **OpenSpiel for training:** wrap the engine as an OpenSpiel game (a Python `pyspiel` game backed by the Java engine through the v2 server, or a JSON action protocol). Use it to train policies with self-play (e.g. PPO or NFSP) and with behavior cloning from v2.1 recordings, then export them back to Java (e.g. ONNX). Training runs offline; the game itself never depends on Python.
- **Deck-archetype simulation:** "play like a Red Zoro aggro list", trained on recorded games pooled by decklist
- **Take over a saved game:** load any point in a v2.1 recording and let the AI play the other side from there

**Data caveat:** behavior cloning and archetype simulation need real played games, which only exist once v2.1 has been collecting for a while. Simulating one specific person's style is data-starved enough that it isn't recommended at all.
