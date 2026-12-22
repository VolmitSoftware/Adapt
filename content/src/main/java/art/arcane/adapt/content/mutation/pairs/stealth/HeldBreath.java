package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/** Stealth leading Seaborne, second ability: a crouched kill made underwater gives back air. */
public final class HeldBreath extends PairAbility<HeldBreath.Config> {
  private static final int AIR_ROW_TICKS = 30;
  static final int AIR_PER_BUBBLE = 30;

  public HeldBreath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pufferfish"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bubblesByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || e.platformCancelled() || getActiveLevel(killer) <= 0 || !killer.isInWater()
        || GolemKillCredit.isGolemKill(e.entity()) || Mutations.farmed(killer, e.entity())) {
      return;
    }
    fire(killer, null, e.entity().location().add(0, 0.8D, 0), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int air = player.remainingAir();
    int maximum = player.maximumAir();
    if (maximum <= 0) {
      return Outcome.MISSED;
    }
    int veil = byLevel(getConfig().veilTicksByLevel, use.level());
    boolean hidden = player.isSneaking() && veil > 0 && StealthVeil.apply(player, veil, 0);
    if (air >= maximum) {
      return hidden ? Outcome.INSTANT : Outcome.MISSED;
    }
    int filled = Math.min(maximum, air + (byLevel(getConfig().bubblesByLevel, use.level()) * AIR_PER_BUBBLE));
    player.setRemainingAir(filled);
    ScreenPort.current().hud(player, HudWidgets.AIR_ROW, FxArgs.builder()
        .number(HudWidgets.FROM, air / (double) maximum).number(HudWidgets.VALUE, filled / (double) maximum)
        .integer(HudWidgets.TICKS, AIR_ROW_TICKS).flag(HudWidgets.PULSE, true).build());
    return Outcome.INSTANT;
  }

  @ConfigDescription("Kill a wild creature in water to refill your air. Finish it while crouched to vanish even with full lungs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many ticks a crouched kill conceals the diver at each rank.", impact = "Longer durations allow more time to swim away.")
    int[] veilTicksByLevel = {40, 70, 100};
    @ConfigDoc(value = "Air bubbles given back per wild kill underwater at levels 1, 2 and 3; a full bar is 10.", impact = "Higher values let you stay down longer.")
    int[] bubblesByLevel = {3, 5, 8};
  }
}
