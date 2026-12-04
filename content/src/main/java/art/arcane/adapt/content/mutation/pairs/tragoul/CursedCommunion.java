package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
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
 * TragOul leading Enchanting, first ability: each curse on the armor you wear makes Will of Pain drain more and Thorns
 * hit harder.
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
    statLore(v, Format.pc(byLevel(getConfig().drainPerCurseByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().thornsPerCurseByLevel, level), 2), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || curses(player) <= 0) {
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
    int curses = curses(player);
    if (attacker == null || curses <= 0 || !attacker.isValid() || attacker.isDead()
        || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    double drain = ThornsHits.drain(player) * byLevel(getConfig().drainPerCurseByLevel, use.level()) * curses;
    double thorns = byLevel(getConfig().thornsPerCurseByLevel, use.level()) * curses;
    ThornsHits.drain(this, player, attacker, drain);
    ThornsHits.strike(this, player, attacker, thorns);
    Loc hit = attacker.location().add(0, attacker.height() * 0.6D, 0);
    TragoulCues.play(this, hit, TragOulDeclarations.CUE_CURSE_GLYPHS,
        TragoulCues.toward(hit, player.location().add(0, 0.1D, 0)).integer("curses", curses)
            .build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.burst(Particles.SOUL, 4 + (curses * 2), 0.3D));
    return Outcome.INSTANT;
  }

  static int curses(PlayerRef player) {
    int count = 0;
    for (EquipmentSlot slot : WORN) {
      ItemRef worn = player.inventory().armor(slot);
      if (worn == null || worn.isEmpty()) {
        continue;
      }
      for (Id curse : CURSES) {
        if (worn.enchantmentLevel(curse) > 0) {
          count++;
        }
      }
    }
    return count;
  }

  @ConfigDescription("Each curse on the armor you wear adds to Will of Pain's drain and to Thorns damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Will of Pain drain added per worn curse, as a share of Crimson Tide's drain, at levels 1, 2 and 3.", impact = "Higher values make cursed armor drain attackers harder.")
    double[] drainPerCurseByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Thorns damage added per worn curse, at levels 1, 2 and 3.", impact = "Higher values make cursed armor hurt attackers more.")
    double[] thornsPerCurseByLevel = {0.5D, 0.75D, 1D};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
