# Card Data Pipeline

How a card gets from the community API to a runtime object, and how to run each step. For *why* the pipeline is split from the engine, see [ARCHITECTURE.md](../ARCHITECTURE.md).

```
CardScraper ──► raw/data/ ──► CardCompiler ──► compiled/data/ ──► CardDatabase (engine)
                                   │
                                   └──► csv/card_checklist.csv
```

## Running it

```bash
mvn exec:java -Dexec.mainClass="tools.CardScraper"             # 1. fetch raw JSON into src/main/resources/raw/data/
mvn exec:java -Dexec.mainClass="tools.CardCompiler"            # 2. compile into src/main/resources/compiled/data/
mvn exec:java -Dexec.mainClass="tools.CardCompatibilityReport" # 3. check coverage; writes csv/card_compatibility_report.csv
```

Optional tools:

```bash
mvn exec:java -Dexec.mainClass="tools.CsvGenerator"               # rebuild csv/card_names_subtypes.csv
mvn exec:java -Dexec.mainClass="tools.EffectTemplateCsvGenerator" # rebuild effect_templates_{generic,unique}.csv
mvn exec:java -Dexec.mainClass="tools.LexerCoverageReport"        # lexer coverage + manual_overrides_*.csv
```

`LexerCoverageReport` writes two versions of each override file. `manual_overrides_{generic,unique}.csv` hold only the effect type, trigger and unknown tokens, and are committed. `manual_overrides_{generic,unique}_examples.csv` add the example ability text and stay on your machine.

`raw/`, `compiled/`, `csv/card_checklist.csv`, and `csv/effect_templates_{generic,unique}.csv` are gitignored and not shipped in this repo: they're large, regenerable outputs that reproduce most of the scraped card-text database in bulk. Nothing in `engine/` depends on them being present at build time, only on `CardDatabase`'s runtime load path finding data in `compiled/`.

> **Numbers look implausibly low?** Re-run `CardCompiler` before trusting `CardCompatibilityReport`. A stale `compiled/` directory written by an older compiler can make `CardDatabase` silently skip most cards on load.

## CardCompiler

`CardCompiler` deduplicates cards by `card_set_id` (keeping the base version over SP/Parallel variants), strips fields unused by the engine, appends a structured `abilities[]` array to each card using `Parser`, and populates each ability's `effects[]` array by running `EffectParser` on the effect body text. The lexer and grammar it relies on are documented in [effect-grammar.md](effect-grammar.md).

At the end of compilation it calls `CardChecklistCsvGenerator` to write `csv/card_checklist.csv`: a per-card checklist of unknown tokens and override flags for tracking parser coverage.

## CardDatabase

`CardDatabase` loads compiled JSON at startup. Cards are indexed by `card_set_id` (primary) and by `name` (secondary, case-insensitive, multi-result).

| Method | Returns | Notes |
|---|---|---|
| `getCardData(id)` | `CardData` | O(1); throws `IllegalArgumentException` if not found |
| `getByName(name)` | `List<CardData>` | O(1); case-insensitive; multiple results for reprints |
| `getBySubtype(subtype)` | `List<CardData>` | O(n) `contains()` scan (multi-word subtype names cannot be tokenised on whitespace) |
| `getAllCards()` | `Collection<CardData>` | Unmodifiable view of the full index |

Multi-color cards (e.g., `"Green Yellow"` in the API) are fully supported: `ColorDeserializer` parses all space-separated color tokens into a `List<Color>` on `CardData.colors`. The CLI alternates ANSI color codes per character when displaying multi-color card names.

## CardCompatibilityReport

An offline check of every card in `CardDatabase` against what the engine implements. It flags:

| Flag | Meaning |
|---|---|
| `UNIMPLEMENTED_TRIGGER` | The ability's trigger (e.g. `[Main]`, `[On Block]`) isn't dispatched by the engine yet |
| `UNIMPLEMENTED_EFFECT` / `UNIMPLEMENTED_CONDITION` / `UNIMPLEMENTED_COST` | The parsed ability uses a mechanic the engine doesn't support |
| `COMPOUND_COST` | An ability with more than one cost |
| `WHILE_IN_PLAY_DURATION` | A continuous effect that depends on its source staying in play (needs the recalculate-on-query layer) |
| `EMPTY_ABILITY` | The parser produced no effects for an ability (excluding pure keywords) |
| `UNKNOWN_TOKENS` | The lexer left words it couldn't classify |
| `NO_ABILITIES` | A card with text but no parsed abilities |

A card that passes has every parsed ability using only implemented mechanics. **That is a static check, not proof the card plays correctly**: no card is executed.

### Current baseline

Re-verified 2026-11-15, after the OP15–OP17 and EB05 rescrape.

| | Cards |
|---|---|
| Total | 2851 |
| Passing the static check | 2242 (78.6%) |
| `UNIMPLEMENTED_TRIGGER` | 366 (`[Main]` 298, `[On Your Opponent's Attack]` 56, `[On Block]` 12) |
| `EMPTY_ABILITY` | 213 |
| `UNKNOWN_TOKENS` | 104 |
| `COMPOUND_COST` | 6 |
| `UNIMPLEMENTED_COST` | 0 (`LIFE` was split into `LIFE_TO_HAND` / `LIFE_TO_TRASH`) |
| `NO_ABILITIES` | 0 (was 107 at the end of Phase 2) |

Update this table after each rescrape or parser change. Which of these gaps the MVP has to close is in [MVP.md](../MVP.md#engine-gaps).

**If the numbers look implausibly low** (for example, only a few hundred cards analyzed), regenerate `compiled/` with `CardCompiler` before trusting them. `compiled/` is gitignored and can go stale against the current schema. It has happened once already: a stale cache still used the old singular `"cost"` field instead of `"costs"`, so `CardDatabase` silently skipped most cards on load. The 1903/82% figure in `DEVLOG.md` is a real snapshot from Phase 2, measured with an older, looser version of the report.

## CsvGenerator

A standalone offline tool that rebuilds `card_names_subtypes.csv` from compiled data (or falls back to raw), strips parenthetical variant suffixes and trailing ` - SETID` patterns from card names, deduplicates on `(name, cardType)`, and writes a sorted CSV.
