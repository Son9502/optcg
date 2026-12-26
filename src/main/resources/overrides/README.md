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
2. Fill in `reason` and edit `abilities`. The names you can use are the engine's enums: `Trigger`, `Condition`, `EffectType`, `Cost.CostType`, `Duration`, `Keyword`, `Requirement.Kind` and `Requirement.Compare`, and `Target`'s fields. Write an effect's conditions as `requirements` (below).
3. Recompile with `CardCompiler`. It prints how many cards use overrides, and warns if a file names no card.
4. Check the card with `mvn exec:java -Dexec.mainClass="tools.CardReadinessReport" -Dexec.args="--card ST21-017"`. Overridden cards skip the report's data checks, which compare the text with what the compiler wrote. The engine and play checks still run.

The compiler refuses to run while any override is invalid: a reason left empty, an ID that doesn't match the file name, an unknown field, or abilities that don't load. `CardOverridesTest` checks every file here the same way.

## Requirements

What must be true for an effect to happen goes in the effect's `requirements`. All of them must hold:

```json
"requirements": [
  {"kind": "LIFE", "compare": "AT_MOST", "value": 2},
  {"kind": "CARDS", "compare": "AT_LEAST", "value": 2, "filter": {"minPower": 5000, "basePower": true}},
  {"kind": "LEADER", "filter": {"subtype": "Example Crew"}}
]
```

- `kind`: what is counted. `LIFE`, `HAND`, `TRASH`, `DECK`, `DON` (on the field) count cards. `CARDS` counts cards that pass `filter`, in the filter's `zone` (your Characters if left out; `"zone": "TRASH"` counts your trash). `LEADER` is 1 if the Leader passes `filter`. `LEADER_COLORS` is how many colors the Leader has. `RESTED` (this card), `BATTLED_CHARACTER` (this card, this turn) and `TURN` are 1 when true. `ATTACKER` is 1 if the attacking card passes `filter`, and is only checked by battle protection (below).
- `whose`: `SELF` (the default), `OPPONENT`, or `ALL` for both players added up. For `TURN`, whose turn it is.
- `compare` and `value`: `AT_LEAST`, `AT_MOST` or `EXACTLY` that number. Leave both out for "at least 1", which reads as "is" for `LEADER`, `RESTED` and `TURN`; "is not" is `"compare": "EXACTLY", "value": 0`.
- `filter`: `Target`'s fields. In a requirement, `nameFilter` is a whole card name, or names joined with `|` for any of them.

An effect written with `requirements` ignores its `condition`, `conditionValue` and `subtype` for this; an effect without them gets requirements built from those fields, as the compiler writes them. An ability's own `condition` is still only read for `YOUR_TURN` and `OPPONENTS_TURN`: put any other condition on its effects.

## Either of two filters

A target's `anyOf` lists alternative filters: a card must pass the target's own filters and at least one alternative. "Reveal up to 1 (Slash) attribute card or green Event":

```json
"target": {"player": "SELF", "zone": "DECK", "max": 1,
           "anyOf": [{"attribute": "Slash"}, {"cardType": "EVENT", "colors": ["Green"]}]}
```

An alternative uses `Target`'s filter fields (type, cost, power, attribute, color, name and so on); its `player`, `zone`, `max` and `maxCostOf` are not used.

## Passive restrictions

Two effects on a `PASSIVE` ability hold for as long as the ability is on:

- **"Cannot be K.O.'d in battle [by …]":** `PREVENT_KO` with `"subtype": "IN_BATTLE"`. Its target is the cards it covers (`THIS_CARD` for this Character). An `ATTACKER` requirement says which attackers it holds against; leave it out for all of them. "If your Leader has the (Slash) attribute, this Character cannot be K.O.'d in battle by (Slash) attribute cards":

  ```json
  {"type": "PREVENT_KO", "subtype": "IN_BATTLE", "target": {"player": "THIS_CARD"},
   "requirements": [{"kind": "LEADER", "filter": {"attribute": "Slash"}},
                    {"kind": "ATTACKER", "filter": {"attribute": "Slash"}}]}
  ```

  "By Characters without the (Special) attribute" is `{"kind": "ATTACKER", "compare": "EXACTLY", "value": 0, "filter": {"attribute": "Special"}}`. A `PREVENT_KO` without `IN_BATTLE` does nothing on a passive ability yet, because the compiler writes the same effect for "cannot be K.O.'d by effects".
- **"This card in your hand cannot be played by effects":** `{"type": "RESTRICT", "subtype": "NOT_PLAYED_BY_EFFECTS", "target": {"player": "THIS_CARD", "zone": "HAND"}}`. A "play a card from your hand" effect skips the card. Playing it from the hand yourself, or from the trash or deck by an effect, is still allowed.

An override can only use what the engine supports. If a card needs something the engine can't express, the engine needs that first.
