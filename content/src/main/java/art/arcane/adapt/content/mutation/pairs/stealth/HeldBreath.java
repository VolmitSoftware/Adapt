package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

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
    PlayerRef killer = StealthKit.crouchedKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0 || !killer.isInWater()) {
      return;
    }
    fire(killer, null, e.entity().location().add(0, 0.8D, 0), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int air = player.remainingAir();
    int maximum = player.maximumAir();
    if (air >= maximum) {
      return Outcome.MISSED;
    }
    int filled = Math.min(maximum, air + (byLevel(getConfig().bubblesByLevel, use.level()) * AIR_PER_BUBBLE));
    player.setRemainingAir(filled);
    ScreenPort.current().hud(player, HudWidgets.AIR_ROW, FxArgs.builder()
        .number(HudWidgets.FROM, air / (double) maximum).number(HudWidgets.VALUE, filled / (double) maximum)
        .integer(HudWidgets.TICKS, AIR_ROW_TICKS).flag(HudWidgets.PULSE, true).build());
    Loc eye = player.eyeLocation();
    cue(eye, new FxCue(StealthDeclarations.cue("held_breath"), StealthFx.toward(eye, use.at() == null ? eye : use.at())
            .build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.BUBBLE, 8, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A crouched kill made underwater gives back air.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Air bubbles given back per crouched kill underwater at levels 1, 2 and 3; a full bar is 10.", impact = "Higher values let you stay down longer.")
    int[] bubblesByLevel = {3, 5, 8};
  }
}
