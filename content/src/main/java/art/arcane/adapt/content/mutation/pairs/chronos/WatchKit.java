package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.content.adaptation.chronos.ChronosDriftKernel;
import art.arcane.adapt.content.adaptation.chronos.ChronosOvertime;
import art.arcane.adapt.content.adaptation.chronos.ChronosPocketWatch;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/** What the Pocket Watch, Deja Vu and Overtime abilities share. */
final class WatchKit {
  static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  static final Set<Id> HARMFUL = Set.of(Id.minecraft("poison"), Id.minecraft("wither"), Id.minecraft("slowness"),
      Id.minecraft("weakness"), Id.minecraft("mining_fatigue"), Id.minecraft("nausea"), Id.minecraft("blindness"),
      Id.minecraft("hunger"), Id.minecraft("darkness"), Id.minecraft("levitation"), Id.minecraft("instant_damage"),
      Id.minecraft("unluck"), Id.minecraft("infested"), Id.minecraft("oozing"), Id.minecraft("weaving"), Id.minecraft("freezing"));

  private WatchKit() {
  }

  static @Nullable ChronosPocketWatch pocketWatch() {
    ChronosPocketWatch watch = PairAbility.owned(ChronosPocketWatch.ID, ChronosPocketWatch.class);
    return watch == null || !watch.isEnabled() ? null : watch;
  }

  /** True while Pocket Watch holds the airborne player in its slow fall: its pulses are hidden, ambient slow falling. */
  static boolean drifting(PlayerRef player) {
    if (player.isOnGround()) {
      return false;
    }
    ChronosPocketWatch watch = pocketWatch();
    MotionPort motion = MotionLedger.port();
    if (motion.available()) {
      return watch != null && watch.getActiveLevel(player) > 0
          && motion.state(player, ChronosDriftKernel.ID).phase() == ChronosDriftKernel.DRIFTING;
    }
    EffectInstance slow = player.effect(SLOW_FALLING);
    return slow != null && pulse(player, slow);
  }

  /**
   * True when {@code slow} is a Pocket Watch pulse on a player who holds Pocket Watch: hidden, ambient slow falling,
   * unlike the slow falling of a potion, a tipped arrow or a beacon.
   */
  static boolean pulse(PlayerRef player, EffectInstance slow) {
    ChronosPocketWatch watch = pocketWatch();
    return watch != null && slow.ambient() && !slow.particles() && watch.getActiveLevel(player) > 0;
  }

  /**
   * The share of a beneficial effect's duration Overtime adds for the player, or Time Lord, which fuses Overtime once
   * Chronos is mutated; 0 when neither is active.
   */
  static double potionExtension(PlayerRef player) {
    ChronosOvertime overtime = PairAbility.owned(ChronosOvertime.ID, ChronosOvertime.class);
    int level = overtime == null || !overtime.isEnabled() ? 0 : overtime.getActiveLevel(player);
    if (level > 0) {
      return overtime.getExtensionPercent(level);
    }
    TimeLord lord = PairAbility.owned(TimeLord.ID, TimeLord.class);
    level = lord == null || !lord.isEnabled() ? 0 : lord.getActiveLevel(player);
    return level > 0 ? lord.getPotionExtension(level) : 0D;
  }
}
