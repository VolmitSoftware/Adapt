package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Blade Flow, Lunge Strike, Crimson Cyclone and Dual Wield Stance: a lunge or cyclone hit builds a
 * second Blade Flow stack, and taking damage costs one stack.
 */
public final class Bladedance {
  public static final Id ID = Id.adapt("swords/bladedance");
  public static final List<Id> MEMBERS = List.of(SwordsBladeFlow.ID, SwordsLungeStrike.ID, SwordsCrimsonCyclone.ID, SwordsDualWield.ID);

  private Bladedance() {
  }

  /** Builds the second stack of a lunge or cyclone hit by {@code source}. */
  static void surge(Adaptation<?> source, PlayerRef player) {
    if (source.mastery(player, ID)
        && AdaptApi.content().adaptation(SwordsBladeFlow.ID).orElse(null) instanceof SwordsBladeFlow flow) {
      flow.surge(player);
    }
  }

  /** The stacks left of {@code held} after damage: one fewer, where the masterwork alone leaves half. */
  static int kept(SwordsBladeFlow flow, PlayerRef player, int held) {
    return flow.mastery(player, ID) ? held - 1 : held / 2;
  }
}
