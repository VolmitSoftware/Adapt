package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Kinetics leading Seaborne, third ability: a smash in rain or water calls Storm Strike's lightning onto the target. */
public final class ThunderSmash extends PairAbility<ThunderSmash.Config> {
  private static final Id CUE_THUNDER = Id.adapt("kinetics/thunder_smash");
  private static final Id LIGHTNING = Id.minecraft("lightning_bolt");

  public ThunderSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("copper_block"));
    requires(SeaborneStormStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().damage, 1), 1);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0 && wet(p) && KineticsKit.learned(SeaborneStormStrike.ID, p) > 0) {
      fire(p, e.target(), e.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.isValid() || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    target.world().strikeLightningEffect(target.location().position());
    ShockPort.current().shock(target.location(), new ShockSpec(2.5D, 0.7D, 5, use.player()));
    cue(target.location(), KineticsKit.cue(CUE_THUNDER, this), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> { });
    target.damage(getConfig().damage, LIGHTNING, use.player());
    return Outcome.INSTANT;
  }

  private static boolean wet(PlayerRef p) {
    Loc at = p.location();
    return p.isInWater() || at.world().isRainingAt(at.blockX(), at.blockY(), at.blockZ());
  }

  @ConfigDescription("A mace smash in rain or water calls Storm Strike's lightning down on the target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lightning damage on the target.", impact = "Higher values make the strike hurt more.")
    double damage = 6D;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 20_000L, 15_000L};
    }
  }
}
