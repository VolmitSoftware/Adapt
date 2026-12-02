package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/** Blocking leading Rift, second ability: Interpose reaches a wounded ally you can see well beyond its usual range. */
public final class FarInterpose extends ShieldAbility<FarInterpose.Config> {
  private static final Rgb RIFT = Rgb.of(0x9B5DE5);
  public FarInterpose(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"), Hook.INTERPOSE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraRangeByLevel, level), 0), 1);
  }

  @Override
  protected double coverRange(PlayerRef guard, LivingRef ally) {
    double reach = Guard.COVER_RANGE + byLevel(getConfig().extraRangeByLevel, getActiveLevel(guard));
    return guard.hasLineOfSight(ally) ? reach : Guard.COVER_RANGE;
  }

  @Override
  protected void onInterpose(PlayerRef guard, PlayerRef ally, EntityDamageEvent hit, double redirected) {
    if (guard.location().distance(ally.location()) > Guard.COVER_RANGE) {
      fire(guard, ally, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef ally = use.target();
    if (ally == null) {
      return Outcome.MISSED;
    }
    Loc to = ally.location().add(0, 1D, 0);
    GuardFx.cue(this, use.player().eyeLocation(), BlockingDeclarations.CUE_INTERPOSE,
        FxArgs.builder().vector("to", to.position()).color("tint", RIFT).build(), FxPriority.COMBAT, use.player(),
        (FxEmitter emitter) -> GearRigs.streak(this, use.player().eyeLocation(), to.position(), GearRigs.VOID, 0.1D, 8, FxKind.AESTHETIC,
            use.player(), GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Interpose reaches a wounded ally you can see well beyond its usual range.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra blocks of Interpose reach at levels 1, 2 and 3.", impact = "Higher values cover allies farther away.")
    int[] extraRangeByLevel = {4, 8, 12};
  }
}
