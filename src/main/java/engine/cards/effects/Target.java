package engine.cards.effects;

import engine.cards.types.CardType;
import engine.zones.ZoneType;
import engine.cards.types.Attribute;
import engine.cards.types.Color;
import java.util.List;

/**
 * Which cards an effect may choose. Numeric bounds use 0 for "no bound".
 *
 * @param subtype     a type the card must have; {@code "A|B"} means either
 * @param nameFilter  text the card's name must contain
 * @param excludeName a name the card must not have ("other than [Name]"); null for none
 * @param rested      only rested cards
 * @param baseCost    compare the printed cost; otherwise the cost after changes
 * @param basePower   compare the printed power; otherwise the power after changes
 * @param noEffect    only cards with no effect text ("no base effect")
 * @param maxCostOf   a cost bound counted when the effect resolves ("cost equal to or less than the
 *                    number of your opponent's Life cards"); null for none. Checked with maxCost.
 * @param anyOf       alternative filters ("a (Slash) attribute card or a green Event"): a card must
 *                    pass this target's own filters and at least one of these. Null or empty for none.
 *                    Each alternative's filters are checked as a target's are; its player, zone, max
 *                    and counted cost bound are not used.
 */
public record Target(
    TargetPlayer player,
    ZoneType zone,
    CardType cardType,
    int max,
    int maxCost,
    int minCost,
    int maxPower,
    int minPower,
    String subtype,
    String nameFilter,
    Attribute attribute,
    List<Color> colors,
    String excludeName,
    boolean rested,
    boolean baseCost,
    boolean basePower,
    boolean noEffect,
    CostBound maxCostOf,
    List<Target> anyOf){

        /** {@code maxPower} for "0 power or less", since 0 means no bound. */
        public static final int ZERO_OR_LESS = -1;

        /** What a cost bound counts, read when the effect resolves. */
        public enum CostBound {
            LIFE, OPPONENT_LIFE, DON_FIELD, OPPONENT_DON_FIELD
        }

        /** A target with no alternative filters: the shape every target had before "or" was stored. */
        public Target(TargetPlayer player, ZoneType zone, CardType cardType, int max, int maxCost, int minCost,
                      int maxPower, int minPower, String subtype, String nameFilter, Attribute attribute,
                      List<Color> colors, String excludeName, boolean rested, boolean baseCost,
                      boolean basePower, boolean noEffect, CostBound maxCostOf) {
            this(player, zone, cardType, max, maxCost, minCost, maxPower, minPower, subtype, nameFilter,
                    attribute, colors, excludeName, rested, baseCost, basePower, noEffect, maxCostOf, null);
        }

        /** A target with no counted cost bound: the shape every target had before one was stored. */
        public Target(TargetPlayer player, ZoneType zone, CardType cardType, int max, int maxCost, int minCost,
                      int maxPower, int minPower, String subtype, String nameFilter, Attribute attribute,
                      List<Color> colors, String excludeName, boolean rested, boolean baseCost,
                      boolean basePower, boolean noEffect) {
            this(player, zone, cardType, max, maxCost, minCost, maxPower, minPower, subtype, nameFilter,
                    attribute, colors, excludeName, rested, baseCost, basePower, noEffect, null);
        }

        /** A target with no excluded name: the shape every effect used before "other than" was stored. */
        public Target(TargetPlayer player, ZoneType zone, CardType cardType, int max, int maxCost, int minCost,
                      int maxPower, int minPower, String subtype, String nameFilter, Attribute attribute,
                      List<Color> colors) {
            this(player, zone, cardType, max, maxCost, minCost, maxPower, minPower, subtype, nameFilter,
                    attribute, colors, null);
        }

        /** A target with only the filters stored before rested, base and "no base effect" were. */
        public Target(TargetPlayer player, ZoneType zone, CardType cardType, int max, int maxCost, int minCost,
                      int maxPower, int minPower, String subtype, String nameFilter, Attribute attribute,
                      List<Color> colors, String excludeName) {
            this(player, zone, cardType, max, maxCost, minCost, maxPower, minPower, subtype, nameFilter,
                    attribute, colors, excludeName, false, false, false, false);
        }

        public enum TargetPlayer {
            SELF,OPPONENT,ALL,THIS_CARD
        }

}
