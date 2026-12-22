package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSecondWind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/** Unarmed leading Seaborne, third ability: a bare-hand kill in water refills your air and gives Dolphin's Grace. */
public final class BreathTaken extends PairAbility<BreathTaken.Config> {
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");

  public BreathTaken(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pufferfish"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().graceTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.entity() instanceof PlayerRef ? null : UnarmedSecondWind.directPlayerKiller(e);
    if (player != null && player.isInWater() && UnarmedKit.bareHanded(player) && getActiveLevel(player) > 0) {
      fire(player, e.entity(), e.entity().location(), Mutations.farmed(player, e.entity()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    player.setRemainingAir(player.maximumAir());
    player.addEffect(EffectInstance.of(DOLPHINS_GRACE, byLevel(getConfig().graceTicksByLevel, use.level()), 0));
    cue(player.location().add(0D, 1.5D, 0D), FxCue.of(UnarmedDeclarations.cue("breath_taken")), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.BUBBLE, 10, 0.3D, 0.3D, 0.3D, 0.1D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A bare-hand kill in water refills your air and gives you Dolphin's Grace.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of Dolphin's Grace at levels 1, 2 and 3.", impact = "Higher values keep you fast longer.")
    int[] graceTicksByLevel = {120, 240, 400};
  }
}
