package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Swords, first ability: your arrows bleed what they hit as Bloody Blade does, and arrows on a target
 * under Executioner's Edge's health threshold get part of its bonus damage.
 */
public final class BarbedArrows extends PairAbility<BarbedArrows.Config> {
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef source, double damage) -> {
  });

  public BarbedArrows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().bleedMillisByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().executeShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(use.target() instanceof LivingRef target) || !TargetRules.harmable(this, use.player(), target)) {
      return Outcome.MISSED;
    }
    long bleedMillis = byLevel(getConfig().bleedMillisByLevel, use.level());
    boolean bled = bleed.start(target, use.player(), getConfig().damagePerPulse, SwordBleed.procCount(bleedMillis));
    boolean executed = false;
    if (target.maxHealth() > 0D && target.health() / target.maxHealth() <= getConfig().executeThreshold) {
      e.setDamage(e.damage() * (1D + (getConfig().executeBonus * byLevel(getConfig().executeShareByLevel, use.level()))));
      executed = true;
      if (!(target instanceof PlayerRef)) {
        int remaining = byLevel(getConfig().splinterTargetsByLevel, use.level());
        for (LivingRef near : TargetRules.hostiles(this, use.player(), target.location(), getConfig().splinterRadius, remaining + 1)) {
          if (!near.uuid().equals(target.uuid()) && remaining > 0
              && bleed.start(near, use.player(), getConfig().damagePerPulse, SwordBleed.procCount(bleedMillis))) {
            ArrowShots.layer(near, RangedFidelity.LAYER_LODGED_ARROW, 1, (int) (bleedMillis / 50L));
            remaining--;
          }
        }
      }
    }
    if (!bled && !executed) {
      return Outcome.MISSED;
    }
    if (bled) {
      ArrowShots.layer(target, RangedFidelity.LAYER_LODGED_ARROW, 1, (int) (bleedMillis / 50L));
    }
    cue(target, FxCue.of(RangedPairCues.BARBED_ARROWS), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.DAMAGE_INDICATOR, 3, 0.2D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Arrows leave bleeding wounds. A hit on a badly wounded monster deals extra damage and scatters barbs that make nearby monsters bleed too.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Monsters struck by splinters from a finishing shot.", impact = "Higher values spread bleeding to more monsters.")
    int[] splinterTargetsByLevel = {2, 4, 6};
    @ConfigDoc(value = "Maximum distance a barb travels from the target.", impact = "Higher values reach farther.")
    double splinterRadius = 5D;
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Milliseconds an arrow's bleed lasts at levels 1, 2 and 3.", impact = "Higher values bleed longer.")
    long[] bleedMillisByLevel = {1_000L, 1_500L, 2_000L};
    @ConfigDoc(value = "Share of Executioner's Edge's bonus arrows get at levels 1, 2 and 3.", impact = "Higher values finish low targets faster.")
    double[] executeShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Damage of each bleed pulse.", impact = "Higher values make bleeding hurt more.")
    double damagePerPulse = 0.5D;
    @ConfigDoc(value = "Health share at or under which Executioner's Edge's bonus applies.", impact = "Higher values give the bonus sooner.")
    double executeThreshold = 0.3D;
    @ConfigDoc(value = "Executioner's Edge's bonus damage the share applies to.", impact = "Higher values finish low targets harder.")
    double executeBonus = 0.5D;
  }
}
