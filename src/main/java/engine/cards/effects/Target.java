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
    String excludeName){

        /** A target with no excluded name: the shape every effect used before "other than" was stored. */
        public Target(TargetPlayer player, ZoneType zone, CardType cardType, int max, int maxCost, int minCost,
                      int maxPower, int minPower, String subtype, String nameFilter, Attribute attribute,
                      List<Color> colors) {
            this(player, zone, cardType, max, maxCost, minCost, maxPower, minPower, subtype, nameFilter,
                    attribute, colors, null);
        }

        public enum TargetPlayer {
            SELF,OPPONENT,ALL,THIS_CARD
        }

}
