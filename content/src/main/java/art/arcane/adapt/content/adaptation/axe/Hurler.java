package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Throwing Axe and Shield Splitter: a thrown axe that splits a raised shield also deals Shield Splitter's
 * bonus damage, which a thrown axe otherwise leaves to a swing.
 */
public final class Hurler {
  public static final Id ID = Id.adapt("axes/hurler");
  public static final List<Id> MEMBERS = List.of(AxeThrowingAxe.ID, AxeShieldSplitter.ID);

  private Hurler() {
  }

  /** Whether a thrown axe of {@code player} that splits a shield deals Shield Splitter's bonus damage. */
  static boolean bonus(AxeShieldSplitter splitter, PlayerRef player) {
    return splitter.mastery(player, ID);
  }
}
