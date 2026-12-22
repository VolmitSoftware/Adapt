package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingAscension;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Blocking leading Enchanting, second ability: every melee hit your raised shield blocks, parries too, is answered by
 * the enchantments on your main-hand weapon as if you had struck the attacker. Damage enchantments deal their bonus,
 * Fire Aspect sets it alight and Knockback throws it back.
 */
public final class RunicRiposte extends ShieldAbility<RunicRiposte.Config> {
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final List<Id> DAMAGE = List.of(EnchantBoost.SHARPNESS, EnchantBoost.SMITE, EnchantBoost.BANE_OF_ARTHROPODS,
      EnchantBoost.IMPALING);
  private static final List<Id> ARMORED = List.of(EnchantBoost.DENSITY, EnchantBoost.BREACH);

  public RunicRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"), Hook.BLOCK, Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.f(byLevel(c.damageMultiplierByLevel, level), 1), 1);
    statLore(v, Format.duration(c.fireTicksPerLevel * 50D, 0), 2);
    statLore(v, Format.f(c.knockbackBlocksPerLevel, 0), 3);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    answer(defender, attacker, hit);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    answer(defender, attacker, hit);
  }

  private void answer(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && hit.damager() instanceof LivingRef && hit.cause() == DamageCause.ENTITY_ATTACK
        && !levels(defender.inventory().mainHand()).isEmpty()) {
      fire(defender, attacker, null, Mutations.farmed(defender, attacker));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null || !target.isValid() || target.isDead() || !TargetRules.harmable(this, p, target)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    Map<Id, Integer> levels = levels(p.inventory().mainHand());
    boolean player = target instanceof PlayerRef;
    double bonus = EnchantBoost.damageBonus(levels, target, null, player) + armored(levels, target);
    double damage = bonus * byLevel(c.damageMultiplierByLevel, use.level()) * (player ? c.playerShare : 1D);
    int fire = levels.getOrDefault(FIRE_ASPECT, 0);
    int knockback = levels.getOrDefault(KNOCKBACK, 0);
    if (damage <= 0D && fire <= 0 && knockback <= 0) {
      return Outcome.MISSED;
    }
    Vec3 away = target.location().position().subtract(p.location().position()).withY(0D);
    if (damage > 0D) {
      AbilityDamage.deal(target, damage, p);
    }
    if (fire > 0) {
      target.setFireTicks(Math.max(target.fireTicks(), fire * (player ? c.playerFireTicksPerLevel : c.fireTicksPerLevel)));
    }
    if (knockback > 0) {
      EarthShove.shove(target, away, knockback * c.knockbackBlocksPerLevel * c.speedPerBlock, c.knockbackLift);
    }
    answered(p, away, fire > 0, knockback > 0);
    return Outcome.QUIET;
  }

  /** The glyph ring from the shield rim to the attacker, with a flame flick or a gust for the parts that fired. */
  private void answered(PlayerRef p, Vec3 away, boolean fire, boolean gust) {
    Vec3 offset = GuardFx.shieldOffset(p);
    GuardFx.cue(this, p, BlockingDeclarations.CUE_RUNIC_RIPOSTE, FxArgs.builder().vector("to", away).flag("fire", fire)
            .flag("gust", gust).build(), FxPriority.COMBAT, p,
        (FxEmitter fallback) -> {
          fallback.line(Particles.ENCHANT, away.x(), offset.y(), away.z(), 8)
              .sound(Id.minecraft("enchant.thorns.hit"), 0.5F, 1.2F);
          if (fire) {
            fallback.particle(Particles.FLAME, 3, away.x(), 1.2D, away.z(), 0.2D, 0.02D);
          }
          if (gust) {
            fallback.particle(Particles.POOF, 4, away.x(), 1.0D, away.z(), 0.2D, 0.05D);
          }
        });
    GuardFx.packFlight(this, p.location(), p, PackLook.GLYPH, SkillMaterial.ENCHANTING_INK, 0.25D, GuardFx.facing(away),
        getConfig().packLegTicks, GuardFx.others(p), offset, away.add(0D, 1.2D, 0D));
  }

  /** The weapon's combat enchantments at the levels they work at, Soulforged raises included. */
  private static Map<Id, Integer> levels(@Nullable ItemRef weapon) {
    Map<Id, Integer> levels = new HashMap<>();
    if (weapon == null || weapon.isEmpty()) {
      return levels;
    }
    for (Id enchantment : weapon.enchantments().keySet()) {
      if (DAMAGE.contains(enchantment) || ARMORED.contains(enchantment) || FIRE_ASPECT.equals(enchantment)
          || KNOCKBACK.equals(enchantment)) {
        int level = EnchantingAscension.effectiveLevel(weapon, enchantment);
        if (level > 0) {
          levels.put(enchantment, level);
        }
      }
    }
    return levels;
  }

  /** Density and Breach as a flat bonus per level, against creatures that wear armor. */
  private double armored(Map<Id, Integer> levels, LivingRef target) {
    if (!target.hasAttribute(Attributes.ARMOR) || !(target.attributeValue(Attributes.ARMOR) > 0D)) {
      return 0D;
    }
    int total = 0;
    for (Id enchantment : ARMORED) {
      total += levels.getOrDefault(enchantment, 0);
    }
    return total * getConfig().armoredBonusPerLevel;
  }

  @ConfigDescription("Every melee hit your raised shield blocks fires your main-hand weapon's enchantments at the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Multiplier on the weapon's enchantment damage bonus at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageMultiplierByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Ticks of fire per Fire Aspect level on a creature.", impact = "Higher values burn longer.")
    int fireTicksPerLevel = 80;
    @ConfigDoc(value = "Ticks of fire per Fire Aspect level on a player.", impact = "Higher values burn players longer.")
    int playerFireTicksPerLevel = 40;
    @ConfigDoc(value = "Blocks of shove per Knockback level.", impact = "Higher values throw the attacker farther.")
    double knockbackBlocksPerLevel = 3D;
    @ConfigDoc(value = "Shove speed per block of push.", impact = "Higher values throw harder.")
    double speedPerBlock = 0.2D;
    @ConfigDoc(value = "Upward push of the shove.", impact = "Higher values lift the attacker off its feet.")
    double knockbackLift = 0.25D;
    @ConfigDoc(value = "Flat damage per Density or Breach level against creatures wearing armor.", impact = "Higher values make mace enchantments hit harder.")
    double armoredBonusPerLevel = 1D;
    @ConfigDoc(value = "Share of the enchantment damage dealt to players.", impact = "Higher values hit players harder.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Ticks per leg of the glyph's flight for resource pack viewers.", impact = "Higher values slow the glyph.")
    int packLegTicks = 3;
  }
}
