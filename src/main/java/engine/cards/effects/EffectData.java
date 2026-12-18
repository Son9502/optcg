package engine.cards.effects;
import engine.cards.keywords.Keyword;

import com.fasterxml.jackson.annotation.JsonProperty;
import engine.cards.abilities.Condition;
import engine.cards.abilities.Requirement;
import java.util.List;

/**
 * One compiled effect.
 *
 * @param requirements what must hold for the effect to happen, all of them. Left out (as the
 *                     compiler writes it), it's built from the old {@code condition},
 *                     {@code conditionValue} and {@code subtype}; given, those are ignored for it
 */
public record EffectData(
    @JsonProperty("type")      EffectType type,
    @JsonProperty("value")     int        value,
    @JsonProperty("target")    Target     target,
    @JsonProperty("subtype")   String     subtype,
    @JsonProperty("condition") Condition  condition,
    @JsonProperty("duration")  Duration   duration,
    @JsonProperty("keyword")   Keyword    keyword,
    @JsonProperty("choices")   List<List<EffectData>> choices,
    @JsonProperty("conditionValue") int conditionValue,
    @JsonProperty("requirements") List<Requirement> requirements
) {
    public EffectData {
        requirements = requirements == null
                ? Requirement.fromCondition(condition, conditionValue, subtype)
                : List.copyOf(requirements);
    }

    /** An effect whose requirements come from its condition fields: the shape before requirements. */
    public EffectData(EffectType type, int value, Target target, String subtype, Condition condition,
                      Duration duration, Keyword keyword, List<List<EffectData>> choices, int conditionValue) {
        this(type, value, target, subtype, condition, duration, keyword, choices, conditionValue, null);
    }
}
