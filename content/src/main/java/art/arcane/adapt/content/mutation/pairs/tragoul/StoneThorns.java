package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeStoneSkin;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * TragOul leading Pickaxe, second ability: Thorns hits back harder for each Stone Skin stack. A stack is a step of the
 * resistance Stone Skin grants while you mine.
 */
public final class StoneThorns extends PairAbility<StoneThorns.Config> {
  private static final Id RESISTANCE = Id.minecraft("resistance");

  public StoneThorns(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pointed_dripstone"));
    requires(PickaxeStoneSkin.ID, CrimsonTide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().damagePerStack, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().maxBonusByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker != null && stacks(player) > 0 && ThornsHits.thorns(player) > 0D) {
      fire(player, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef attacker = use.target();
    int stacks = stacks(player);
    if (attacker == null || stacks <= 0 || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    double bonus = Math.min(byLevel(getConfig().maxBonusByLevel, use.level()), stacks * getConfig().damagePerStack);
    ThornsHits.strike(this, player, attacker, bonus);
    Loc hit = attacker.location().add(0, attacker.height() * 0.5D, 0);
    TragoulCues.play(this, hit, TragOulDeclarations.CUE_STONE_THORNS,
        TragoulCues.toward(hit, player.location().add(0, 1D, 0)).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  private static int stacks(PlayerRef player) {
    if (ThornsHits.level(player, PickaxeStoneSkin.ID) <= 0) {
      return 0;
    }
    EffectInstance resistance = player.effect(RESISTANCE);
    return resistance == null || resistance.ambient() ? 0 : resistance.amplifier() + 1;
  }

  @ConfigDescription("Thorns reflects more damage for each Stone Skin stack you hold.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Thorns damage added for each Stone Skin stack.", impact = "Higher values make mining before a fight pay off more.")
    double damagePerStack = 1D;
    @ConfigDoc(value = "Most Thorns damage the stacks add, at levels 1, 2 and 3.", impact = "Higher values let more stacks count.")
    double[] maxBonusByLevel = {2D, 3D, 4D};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
