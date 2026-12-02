package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Axes, first ability: with an axe in hand, a blocked hit sunders the attacker's armor, and a parry
 * also knocks the attacker's shield out.
 */
public final class SplittingGuard extends ShieldAbility<SplittingGuard.Config> {
  private final AxeSunderMarks sunder = new AxeSunderMarks(this, Id.adapt("splitting-guard-sunder"),
      (LivingRef target) -> {
      }, (PlayerRef attacker) -> {
      });

  public SplittingGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"), Hook.BLOCK, Hook.PARRY);
  }

  @Override
  public void unregister() {
    sunder.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().armorPerBlockByLevel, level), 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().shieldOutTicksByLevel, level) * 50D, 0), 2);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && ItemKinds.isAxe(defender.inventory().mainHand())) {
      fire(defender, attacker, null, false, Boolean.FALSE);
    }
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && ItemKinds.isAxe(defender.inventory().mainHand())) {
      fire(defender, attacker, null, false, Boolean.TRUE);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef defender = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead()) {
      return Outcome.MISSED;
    }
    sunder.apply(defender, attacker, getConfig().maxStacks, byLevel(getConfig().armorPerBlockByLevel, use.level()),
        getConfig().toughnessRatio, getConfig().sunderTicks);
    GuardFx.layer(attacker, LayerSpec.of(BlockingDeclarations.LAYER_ARMOR_CRACK).forTicks((int) getConfig().sunderTicks));
    if (Boolean.TRUE.equals(context(Boolean.class)) && attacker instanceof PlayerRef other && BlockingShields.held(this, other)) {
      int ticks = byLevel(getConfig().shieldOutTicksByLevel, use.level());
      other.setCooldown(BlockingShields.SHIELD, Math.max(other.cooldownTicks(BlockingShields.SHIELD), ticks));
      fx(other.location().add(0, 1D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, defender)
          .sound(Sounds.ITEM_SHIELD_BREAK, 0.8F, 0.9F);
    }
    cue(attacker.location().add(0, attacker.height() * 0.6D, 0), new FxCue(BlockingDeclarations.CUE_SUNDER, FxArgs.builder().vector("direction", attacker.location().position().subtract(defender.location().position())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fallback) -> fallback
        .burst(Particles.CRIT, 5, 0.3D)
        .sound(Sounds.ITEM_AXE_STRIP, 0.5F, 0.8F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("With an axe in hand, blocked hits sunder the attacker's armor and a parry knocks out its shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor each sunder stack strips at levels 1, 2 and 3.", impact = "Higher values strip armor faster.")
    double[] armorPerBlockByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most sunder stacks on one attacker.", impact = "Higher values strip more armor from a long fight.")
    int maxStacks = 5;
    @ConfigDoc(value = "Share of the armor strip also taken from armor toughness.", impact = "Higher values cut toughness too.")
    double toughnessRatio = 0.5D;
    @ConfigDoc(value = "Ticks a sunder stack lasts.", impact = "Higher values keep armor stripped longer.")
    int sunderTicks = 100;
    @ConfigDoc(value = "Ticks a parried player's shield is knocked out at levels 1, 2 and 3.", impact = "Higher values leave the attacker open longer.")
    int[] shieldOutTicksByLevel = {60, 80, 120};
  }
}
