package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Borrowed Time, Hourglass Guard and Deja Vu: after a Hourglass Guard save, Deja Vu treats every damage
 * type as familiar for a while.
 */
public final class BorrowedHours {
  public static final Id ID = Id.adapt("chronos/borrowed_hours");
  public static final List<Id> MEMBERS = List.of(ChronosBorrowedTime.ID, ChronosHourglassGuard.ID, ChronosDejaVu.ID);

  private BorrowedHours() {
  }

  /** Opens Deja Vu's memory to every damage type after {@code guard} saved the life of {@code p}. */
  static void saved(ChronosHourglassGuard guard, PlayerRef p) {
    if (guard.mastery(p, ID) && guard.getSkill().getAdaptations().stream().filter(ChronosDejaVu.class::isInstance)
        .findFirst().orElse(null) instanceof ChronosDejaVu dejaVu) {
      dejaVu.rememberEverything(p);
    }
  }
}
