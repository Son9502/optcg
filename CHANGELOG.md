# Changelog

What each finished phase delivered. For what's next, see [ROADMAP.md](ROADMAP.md). For how each piece was built (by hand vs. AI-assisted), see [DEVLOG.md](DEVLOG.md).

> Card-coverage figures recorded while these phases were underway came from an older, looser `CardCompatibilityReport` that called passing cards "fully playable". The report has since been made stricter and only claims a static check; the current figure is in the [README](README.md#current-status).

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
