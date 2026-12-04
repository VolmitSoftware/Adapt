package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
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
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Ranged leading Unarmed, second ability: a Pinning Shot hit can knock the weapon out of a mob's hand, as Disarm does
 * with a punch. Players keep their weapons.
 */
public final class DisarmingShot extends PairAbility<DisarmingShot.Config> {
  public DisarmingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    requires(RangedPinningShot.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead() && ArrowShots.pinned(target) && UnarmedDisarm.heldSlot(target) != null) {
        fire(player, target, target.location(), false);
      }
    }, 1L);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || Minions.isMinion(target) || !canDamageTarget(use.player(), target)
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    EquipmentSlot slot = UnarmedDisarm.heldSlot(target);
    if (slot == null) {
      return Outcome.MISSED;
    }
    ItemRef knocked = target.equipment(slot).copy();
    target.setEquipment(slot, AdaptApi.platform().host().items().empty());
    if (UnarmedDisarm.dropsTaken(target, slot) && !throwWeapon(use.player(), target, knocked)) {
      ItemEntityRef dropped = target.world().dropItemNaturally(target.location().add(0D, 0.4D, 0D).position(), knocked);
      dropped.setPickupDelay(getConfig().pickupDelayTicks);
    }
    cue(target, FxCue.of(RangedPairCues.DISARMING_SHOT), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 8, 0.4D));
    return Outcome.INSTANT;
  }

  /** Spins the weapon out of the hand on a real arc; it lands as a pickup where it comes down. */
  private boolean throwWeapon(PlayerRef shooter, LivingRef target, ItemRef weapon) {
    ThrownPort thrown = ThrownPort.current();
    if (!thrown.available()) {
      return false;
    }
    Vec3 away = target.location().position().subtract(shooter.location().position()).withY(0D);
    Vec3 fling = (away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(0.3D)).add(0D, 0.35D, 0D);
    int delay = getConfig().pickupDelayTicks;
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM)
        .spin(30D)
        .onHit((ThrownHit hit) -> {
          if (hit.block() == null) {
            return;
          }
          hit.thrown().remove();
          hit.at().world().dropItem(hit.at().position(), weapon).setPickupDelay(delay);
        })
        .keeps(weapon)
        .build();
    return thrown.throwItem(target, weapon, target.location().add(0D, target.height() * 0.6D, 0D), fling, spec).isPresent();
  }

  @ConfigDescription("A Pinning Shot hit can knock the weapon out of a mob's hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Chance a pinning hit disarms at levels 1, 2 and 3.", impact = "Higher values disarm more often.")
    double[] chanceByLevel = {0.1D, 0.15D, 0.2D};
    @ConfigDoc(value = "Ticks before a knocked weapon can be picked up.", impact = "Higher values keep mobs from grabbing it back at once.")
    int pickupDelayTicks = 40;
  }
}
