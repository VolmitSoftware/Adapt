package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * TragOul leading Unarmed, second ability: a bare hand kill mid combo fires a Corpse Lance that carries your Combo
 * Chain, hitting harder for each stack.
 */
public final class FistLances extends LanceAbility<FistLances.Config> {
  public FistLances(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    requires(UnbrokenCombo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerStackByLevel, level), 2), 1);
  }

  @Override
  protected boolean accepts(PlayerRef player, EntityDeathEvent death) {
    return !ItemKinds.isMelee(player.inventory().mainHand()) && stacks(player) > 0;
  }

  @Override
  protected double damage(PlayerRef player, int level, EntityDeathEvent death, double base) {
    return base + (stacks(player) * byLevel(getConfig().damagePerStackByLevel, level));
  }

  @Override
  protected LayerSpec stuck(PlayerRef player, int level) {
    return LayerSpec.of(TragOulDeclarations.LAYER_STUCK_LANCE).value(stacks(player));
  }

  @Override
  protected boolean wrapped() {
    return true;
  }

  @Override
  protected void flight(PlayerRef player, int level, Bolt lance, LivingRef target) {
    Fx.attach(this, lance.entity(), new FxCue(TragOulDeclarations.CUE_FIST_LANCE,
        FxArgs.builder().integer("stacks", Math.max(1, stacks(player))).build()), FxKind.AESTHETIC, player);
  }

  /** Unbroken Combo's live stacks: on a mutated Unarmed line Combo Chain only builds through it. */
  private int stacks(PlayerRef player) {
    UnbrokenCombo combo = PairAbility.owned(UnbrokenCombo.ID, UnbrokenCombo.class);
    if (combo == null || !combo.isEnabled() || combo.getActiveLevel(player) <= 0) {
      return 0;
    }
    return combo.combo.stacks(player, getConfig().comboWindowMillis, System.currentTimeMillis());
  }

  @ConfigDescription("A bare hand kill mid combo fires a lance that hits harder for each Combo Chain stack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Lance damage added for each Combo Chain stack at levels 1, 2 and 3.", impact = "Higher values reward long combos more.")
    double[] damagePerStackByLevel = {0.75D, 1D, 1.25D};
    @ConfigDoc(value = "How recent your last combo hit must be for the stacks to count, in milliseconds.", impact = "Higher values let a slower combo still count.")
    long comboWindowMillis = 3_000L;

    public Config() {
      cooldownMillisByLevel = chainSpacing();
    }
  }
}
