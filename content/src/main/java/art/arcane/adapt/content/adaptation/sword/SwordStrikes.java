package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * Which melee hits Witherblade, Tempest Flow and Duelist's Verdict take as sword hits: a sword in the main hand, or a
 * hit by a player an ability lets strike as if holding one (bare fists, a haft).
 */
public final class SwordStrikes {
  private static final List<Predicate<PlayerRef>> FISTS = new CopyOnWriteArrayList<>();

  private SwordStrikes() {
  }

  /** While {@code counts} holds for a player, their melee hits count as sword hits whatever they hold. */
  public static Subscription addFist(Predicate<PlayerRef> counts) {
    FISTS.add(counts);
    return () -> FISTS.remove(counts);
  }

  public static boolean countsAsSword(PlayerRef player, @Nullable ItemRef hand) {
    if (SwordsHits.countAsSword(player, hand)) {
      return true;
    }
    for (Predicate<PlayerRef> fist : FISTS) {
      if (fist.test(player)) {
        return true;
      }
    }
    return false;
  }
}
