package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The Mastery of Grindstone Recovery, Curse Cleansing and Anvil Savant: a recovery saves the highest-level
 * enchantment of the ground item instead of a random one.
 */
public final class GrindersArt {
  public static final Id ID = Id.adapt("enchanting/grinders_art");
  public static final List<Id> MEMBERS = List.of(EnchantingGrindstoneRecovery.ID, EnchantingCurseCleansing.ID,
      EnchantingAnvilSavant.ID);

  private GrindersArt() {
  }

  /** The enchantment of {@code entries} that {@code player}'s recovery saves; the first highest on a tie. */
  static Map.Entry<Id, Integer> pick(EnchantingGrindstoneRecovery recovery, PlayerRef player,
                                     List<Map.Entry<Id, Integer>> entries) {
    if (recovery.mastery(player, ID)) {
      return entries.stream().max(Comparator.comparingInt(Map.Entry::getValue)).orElseThrow();
    }
    return entries.get(ThreadLocalRandom.current().nextInt(entries.size()));
  }
}
