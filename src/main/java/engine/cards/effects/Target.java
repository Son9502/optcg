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
    boolean noEffect){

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
