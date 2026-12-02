package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Blocking leading Enchanting, first ability: a counter strike turns the attacker's own weapon enchantments on it.
 * Fire Aspect burns it, Knockback throws it, and Sharpness or Power add to the counter.
 */
public final class TurnedEnchant extends ShieldAbility<TurnedEnchant.Config> {
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id POWER = Id.minecraft("power");
  private static final Set<Id> TURNED = Set.of(FIRE_ASPECT, KNOCKBACK, SHARPNESS, POWER);

  public TurnedEnchant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"), Hook.COUNTER);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().enchantmentsByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().sharpnessShareByLevel, level), 0), 2);
  }

  @Override
  protected void onCounter(PlayerRef defender, LivingRef attacker, CounterSpend spend) {
    if (!turned(attacker).isEmpty()) {
      fire(defender, attacker, null, false, spend);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef p = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead()) {
      return Outcome.MISSED;
    }
    List<Map.Entry<Id, Integer>> enchantments = turned(attacker);
    int count = Math.min(enchantments.size(), byLevel(getConfig().enchantmentsByLevel, use.level()));
    if (count <= 0) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().sharpnessShareByLevel, use.level());
    double extra = 0D;
    for (Map.Entry<Id, Integer> enchantment : enchantments.subList(0, count)) {
      int strength = enchantment.getValue();
      if (FIRE_ASPECT.equals(enchantment.getKey())) {
        attacker.setFireTicks(Math.max(attacker.fireTicks(), strength * getConfig().burnTicksPerLevel));
      } else if (KNOCKBACK.equals(enchantment.getKey())) {
        Vec3 push = attacker.location().position().subtract(p.location().position()).withY(0);
        Vec3 along = push.lengthSquared() < 1.0E-6D ? p.location().direction().withY(0) : push.normalize();
        attacker.setVelocity(attacker.velocity().add(along.multiply(strength * getConfig().knockbackPerLevel)).withY(0.3D));
      } else if (SHARPNESS.equals(enchantment.getKey())) {
        extra += (0.5D + (0.5D * strength)) * share;
      } else {
        extra += 0.5D * (strength + 1) * share;
      }
    }
    if (extra > 0D) {
      attacker.setNoDamageTicks(0);
      AbilityDamage.deal(attacker, extra, p);
    }
    GuardFx.cue(this, attacker.location().add(0, 1D, 0), BlockingDeclarations.CUE_GLINT_FLOW,
        FxArgs.builder().vector("to", p.eyeLocation().position()).build(), FxPriority.COMBAT, p,
        (FxEmitter emitter) -> emitter.particle(Particles.ENCHANT, 12, 0, 0.3D, 0.5D, 0.3D, 0.5D));
    return Outcome.INSTANT;
  }

  private static List<Map.Entry<Id, Integer>> turned(LivingRef attacker) {
    ItemRef weapon = attacker.equipment(EquipmentSlot.MAIN_HAND);
    List<Map.Entry<Id, Integer>> found = new ArrayList<>();
    if (weapon == null || weapon.isEmpty()) {
      return found;
    }
    for (Map.Entry<Id, Integer> enchantment : weapon.enchantments().entrySet()) {
      if (TURNED.contains(enchantment.getKey()) && enchantment.getValue() > 0) {
        found.add(enchantment);
      }
    }
    found.sort(Map.Entry.<Id, Integer>comparingByValue().reversed());
    return found;
  }

  @ConfigDescription("Counter strikes turn the attacker's weapon enchantments on it, strongest first.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Enchantments of the attacker's weapon used at levels 1, 2 and 3.", impact = "Higher values turn more of the weapon.")
    int[] enchantmentsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of Sharpness or Power damage added to the counter at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] sharpnessShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Burn ticks per Fire Aspect level.", impact = "Higher values burn longer.")
    int burnTicksPerLevel = 80;
    @ConfigDoc(value = "Push per Knockback level.", impact = "Higher values throw the attacker farther.")
    double knockbackPerLevel = 0.5D;
  }
}
