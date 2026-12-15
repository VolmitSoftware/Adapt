package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.nether.NetherWitherWard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Blocking leading Nether, third ability: a Bulwark Bash in netherite withers what it strikes. */
public final class WitheringBash extends ShieldAbility<WitheringBash.Config> {
  private static final Id WITHER = Id.minecraft("wither");

  public WitheringBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksPerPieceByLevel, level) * 50D, 1), 1);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, EntityDamageByEntityEvent hit) {
    if (NetherWitherWard.netheritePieces(striker) > 0) {
      fire(striker, target, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    int pieces = NetherWitherWard.netheritePieces(use.player());
    if (target == null || !target.isValid() || pieces <= 0) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().ticksPerPieceByLevel, use.level()) * pieces;
    target.addEffect(EffectInstance.of(WITHER, ticks, 0));
    GuardFx.layer(target, LayerSpec.of(BlockingDeclarations.LAYER_WITHER).forTicks(ticks));
    FxArgs args = FxArgs.builder().vector("direction", target.location().position().subtract(use.player().location().position()))
        .number("height", target.height()).build();
    GuardFx.cue(this, target, BlockingDeclarations.CUE_WITHER_BASH, args, FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.particle(Particles.SMOKE, 3, 0, target.height() * 0.6D, 0, 0.15D, 0.01D));
    return Outcome.lasting(target, ticks);
  }

  @ConfigDescription("A Bulwark Bash while you wear netherite gives the target Wither, longer for each piece.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of Wither I per netherite piece worn at levels 1, 2 and 3.", impact = "Higher values wither bashed targets longer.")
    int[] ticksPerPieceByLevel = {20, 30, 40};
  }
}
