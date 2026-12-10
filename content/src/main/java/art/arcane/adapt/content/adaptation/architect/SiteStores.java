package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Supply Line and Mason's Eraser: a masterworked erase takes the whole connected run of its owner's
 * fresh placements with it, whatever blocks they are, where it otherwise follows only the erased block's kind.
 */
public final class SiteStores {
  public static final Id ID = Id.adapt("architect/site_stores");
  public static final List<Id> MEMBERS = List.of(ArchitectSupplyLine.ID, ArchitectDemolition.ID);

  private SiteStores() {
  }

  /** Whether an erase by {@code player} takes the whole connected run. */
  static boolean wholeRow(ArchitectDemolition eraser, PlayerRef player) {
    return eraser.mastery(player, ID);
  }
}
