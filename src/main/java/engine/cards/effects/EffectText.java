package engine.cards.effects;

import engine.cards.keywords.Keyword;

import java.util.List;

/**
 * Short descriptions of effects, built from their data (never from card text), for
 * labelling choices such as the branches of a "choose one" effect.
 */
public final class EffectText {

    private EffectText() {}

    /** A branch of a "choose one" effect: its effects joined with ", then ". */
    public static String branch(List<EffectData> branch) {
        if (branch == null || branch.isEmpty()) return "(no effect)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < branch.size(); i++) {
            if (i > 0) sb.append(", then ");
            sb.append(effect(branch.get(i)));
        }
        return sb.toString();
    }

    /** One effect, e.g. "Draw 2 cards" or "K.O. 1 character with cost 3 or less". */
    public static String effect(EffectData e) {
        if (e == null) return "?";
        EffectType type = e.type();
        int val = e.value();
        Target tgt = e.target();
        String player = (tgt != null && tgt.player() != null) ? tgt.player().name() : null;
        String cardType = (tgt != null && tgt.cardType() != null) ? tgt.cardType().name().toLowerCase() : "card";
        int max = (tgt != null) ? tgt.max() : 0;
        int maxCost = (tgt != null) ? tgt.maxCost() : 0;

        return switch (type) {
            case DRAW            -> "Draw " + val + " card" + (val == 1 ? "" : "s");
            case TRASH           -> "Trash " + val + " card" + (val == 1 ? "" : "s");
            case REST            -> "Rest " + (max > 0 ? "up to " + max : "1") + " "
                                    + (player != null ? player.toLowerCase() + "'s " : "") + cardType;
            case KO              -> "K.O. " + (max > 0 ? max : 1)
                                    + (maxCost > 0 ? " " + cardType + " with cost " + maxCost + " or less" : " " + cardType);
            case RETURN_TO_HAND  -> "Return " + (max > 0 ? max : 1)
                                    + (maxCost > 0 ? " " + cardType + " (cost ≤" + maxCost + ")" : " " + cardType)
                                    + " to hand";
            case POWER_BOOST     -> (val >= 0 ? "+" : "") + val + " power this turn";
            case COST_MODIFY     -> (val >= 0 ? "+" : "") + val + " cost";
            case SET_BASE_POWER  -> "Base power becomes " + val;
            case GRANT_KEYWORD   -> "Gain " + (e.keyword() != null ? keyword(e.keyword()) : "keyword");
            case ADD_DON         -> "Add " + val + " DON!!";
            case SET_DON_ACTIVE  -> "Set " + val + " DON!! active";
            case SHUFFLE_DECK    -> "Shuffle your deck";
            case SEARCH_DECK     -> "Look at top " + val + ", add " + (max > 0 ? max : 1) + " to hand";
            case PLAY_CARD       -> "Play 1 card for free";
            case MODAL           -> "Choose one";
            case ACTIVATE_MAIN   -> "Activate this card's [Main]";
            default              -> type.name().toLowerCase().replace('_', ' ');
        };
    }

    /** A keyword as a bracket tag: DOUBLE_ATTACK → "[Double attack]". */
    /** A trigger as cards print it, without brackets: "Main", "On Play", "Activate: Main". */
    public static String trigger(engine.cards.abilities.Trigger t) {
        if (t == null) return "Effect";
        return switch (t) {
            case ON_PLAY -> "On Play";
            case WHEN_ATTACKING -> "When Attacking";
            case ON_KO -> "On K.O.";
            case ON_BLOCK -> "On Block";
            case ACTIVATED_MAIN -> "Activate: Main";
            case MAIN -> "Main";
            case OPPONENTS_TURN -> "Opponent's Turn";
            case COUNTER -> "Counter";
            case TRIGGER -> "Trigger";
            case END_OF_YOUR_TURN -> "End of Your Turn";
            case END_OF_OPPONENTS_TURN -> "End of Your Opponent's Turn";
            case OPPONENTS_ATTACK -> "On Your Opponent's Attack";
            case LIFE_REMOVED, OPPONENT_LIFE_REMOVED -> "When a Life card is removed";
            case KO_BY_EFFECT, KO_BY_OPPONENT_EFFECT -> "When K.O.'d by an effect";
            case WOULD_BE_KO, WOULD_BE_KO_BY_EFFECT, WOULD_BE_KO_BY_OPPONENT_EFFECT, WOULD_BE_KO_IN_BATTLE,
                 WOULD_BE_REMOVED, WOULD_BE_REMOVED_BY_OPPONENT, WOULD_BE_REMOVED_BY_OPPONENT_EFFECT -> "Instead";
            case KEYWORD, PASSIVE -> "Effect";
        };
    }

    public static String keyword(Keyword k) {
        String raw = k.name().replace('_', ' ').toLowerCase();
        return "[" + Character.toUpperCase(raw.charAt(0)) + raw.substring(1) + "]";
    }
}
