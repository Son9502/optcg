# Card overrides

Hand-written abilities for cards the compiler gets wrong. `CardCompiler` uses a card's override in place of the abilities it parsed, for every entry with that card ID. This is where the starter deck audit's per-card fixes go ([starter-deck-audit.md](../../../../documentation/planning/starter-deck-audit.md)).

## Format

One file per card, named by its ID:

```json
{
  "card_set_id": "ST21-017",
  "reason": "Why the compiled abilities are wrong, in our own words",
  "abilities": [ ... ]
}
```

- `abilities` has the same shape as a compiled card's `abilities`, and replaces all of them.
- No card text: only these three fields are allowed, and the reason describes the problem in our own words.

## Adding one

1. Start from the card's compiled abilities:
   ```bash
   mvn exec:java -Dexec.mainClass="tools.CardOverrides" -Dexec.args="ST21-017"
   ```
   This writes `ST21-017.json` here with an empty reason.
2. Fill in `reason` and edit `abilities`. The names you can use are the engine's enums: `Trigger`, `Condition`, `EffectType`, `Cost.CostType`, `Duration`, `Keyword`, and `Target`'s fields.
3. Recompile with `CardCompiler`. It prints how many cards use overrides, and warns if a file names no card.
4. Check the card with `mvn exec:java -Dexec.mainClass="tools.CardReadinessReport" -Dexec.args="--card ST21-017"`. Overridden cards skip the report's data checks, which compare the text with what the compiler wrote. The engine and play checks still run.

The compiler refuses to run while any override is invalid: a reason left empty, an ID that doesn't match the file name, an unknown field, or abilities that don't load. `CardOverridesTest` checks every file here the same way.

An override can only use what the engine supports. If a card needs something the engine can't express (two conditions on one ability, a filter of "this attribute or that color"), the engine needs that first.
