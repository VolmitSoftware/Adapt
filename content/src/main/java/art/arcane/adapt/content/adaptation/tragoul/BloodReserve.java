package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Soul Siphon, Will of Pain and Blood Pact: lifesteal past full health becomes absorption, up to a full row of hearts. */
public final class BloodReserve {
  public static final Id ID = Id.adapt("tragoul/blood_reserve");
  public static final List<Id> MEMBERS = List.of(TragoulSoulSiphon.ID, TragoulHealing.ID, TragoulBloodPact.ID);

  private BloodReserve() {
  }

  /** Banks {@code overflow}, the healing {@code source} gave past full health, as absorption. */
  static void bank(Adaptation<?> source, PlayerRef player, double overflow) {
    if (source.mastery(player, ID)
        && AdaptApi.content().adaptation(TragoulSoulSiphon.ID).orElse(null) instanceof TragoulSoulSiphon siphon) {
      siphon.bank(player, overflow);
    }
  }
}
