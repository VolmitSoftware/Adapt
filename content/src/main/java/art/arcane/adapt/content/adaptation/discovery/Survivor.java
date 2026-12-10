package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of World Armor, Experimental Resistance, Better Mending and Villager Attraction: World Armor gives more
 * armor and holds it a while after the player leaves cover.
 */
public final class Survivor {
  public static final Id ID = Id.adapt("discovery/survivor");
  public static final List<Id> MEMBERS = List.of(DiscoveryArmor.ID, DiscoveryXpResist.ID, DiscoveryBetterMending.ID,
      DiscoveryVillagerAtt.ID);

  private Survivor() {
  }

  /**
   * The armor World Armor moves towards: {@code cover} plus {@code extra} while the blocks around give any, the armor
   * last {@code applied} for {@code holdMillis} after they last did, then nothing.
   */
  static double target(double cover, double applied, long sinceCoverMillis, double extra, long holdMillis) {
    if (cover > 0D) {
      return cover + extra;
    }
    return sinceCoverMillis <= holdMillis ? applied : 0D;
  }
}
