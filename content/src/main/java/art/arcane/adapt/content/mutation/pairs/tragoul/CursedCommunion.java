package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/**
 * TragOul leading Enchanting, first ability: each enchanted armor piece you wear, and twice for a cursed one, makes Will
 * of Pain drain more and Thorns hit harder.
 */
public final class CursedCommunion extends PairAbility<CursedCommunion.Config> {
  private static final List<Id> CURSES = List.of(Id.minecraft("binding_curse"), Id.minecraft("vanishing_curse"));
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  public CursedCommunion(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
    requires(CrimsonTide.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().drainPerPieceByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().thornsPerPieceByLevel, level), 2), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || weight(player) <= 0) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker != null && ThornsHits.tideLevel(player) > 0) {
      fire(player, attacker, null, Mutations.farmed(player, attacker));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef attacker = use.target();
    int weight = weight(player);
    if (attacker == null || weight <= 0 || !attacker.isValid() || attacker.isDead()
        || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    double drain = ThornsHits.drain(player) * byLevel(getConfig().drainPerPieceByLevel, use.level()) * weight;
    double thorns = byLevel(getConfig().thornsPerPieceByLevel, use.level()) * weight;
    ThornsHits.drain(this, player, attacker, drain);
    ThornsHits.strike(this, player, attacker, thorns);
    Loc hit = attacker.location().add(0, attacker.height() * 0.6D, 0);
    Loc feet = player.location().add(0, 0.1D, 0);
    double fx0 = feet.x() - hit.x();
    double fy0 = feet.y() - hit.y();
    double fz0 = feet.z() - hit.z();
    TragoulCues.play(this, hit, TragOulDeclarations.CUE_CURSE_GLYPHS,
        TragoulCues.toward(hit, feet).integer("curses", weight).integer("cursed", cursed(player)).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 2 * weight, 0D, 0D, 0D, 0.3D, 0.6D)
            .particle(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 1F), 3, fx0, fy0, fz0, 0.2D, 0D)
            .particle(Particles.HAPPY_VILLAGER, 2, fx0, fy0, fz0, 0.2D, 0D));
    return Outcome.INSTANT;
  }

  /** One per enchanted armor piece worn, two for a piece that carries a curse. */
  static int weight(PlayerRef player) {
    int weight = 0;
    for (EquipmentSlot slot : WORN) {
      ItemRef worn = player.inventory().armor(slot);
      if (worn == null || worn.isEmpty() || worn.enchantments().isEmpty()) {
        continue;
      }
      weight++;
      for (Id curse : CURSES) {
        if (worn.enchantmentLevel(curse) > 0) {
          weight++;
          break;
        }
      }
    }
    return weight;
  }

  /** The armor pieces worn that carry a curse. */
  static int cursed(PlayerRef player) {
    int cursed = 0;
    for (EquipmentSlot slot : WORN) {
      ItemRef worn = player.inventory().armor(slot);
      if (worn == null || worn.isEmpty()) {
        continue;
      }
      for (Id curse : CURSES) {
        if (worn.enchantmentLevel(curse) > 0) {
          cursed++;
          break;
        }
      }
    }
    return cursed;
  }

  @ConfigDescription("Each enchanted armor piece you wear, and twice for a cursed one, adds to Crimson Tide's drain and thorns.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Will of Pain drain added per enchanted piece worn, as a share of Crimson Tide's drain, at levels 1, 2 and 3. A cursed piece counts twice.", impact = "Higher values make enchanted armor drain attackers harder.")
    double[] drainPerPieceByLevel = {0.1D, 0.175D, 0.25D};
    @ConfigDoc(value = "Thorns damage added per enchanted piece worn, at levels 1, 2 and 3. A cursed piece counts twice.", impact = "Higher values make enchanted armor hurt attackers more.")
    double[] thornsPerPieceByLevel = {0.25D, 0.4D, 0.5D};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
