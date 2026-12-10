package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The Mastery of Tidal Ward, Brine Skin, Ink Veil and Rain-Fed: wet regeneration and free hunger outlast drying off. */
public final class Tideguard {
  public static final Id ID = Id.adapt("seaborne/tideguard");
  public static final List<Id> MEMBERS = List.of(SeaborneTidalWard.ID, SeaborneBrineSkin.ID, SeaborneInkVeil.ID,
      SeaborneRainFed.ID);

  private Tideguard() {
  }

  /** Whether {@code source}'s wet effect still runs for {@code player}, last wet at {@code wetAt}, at {@code now}. */
  static boolean lingers(Adaptation<?> source, PlayerRef player, @Nullable Long wetAt, long now) {
    return wetAt != null && wetAt > 0L && source.mastery(player, ID) && source.getSkill() instanceof SkillSeaborne seaborne
        && now - wetAt <= seaborne.tideguardLingerMillis();
  }
}
