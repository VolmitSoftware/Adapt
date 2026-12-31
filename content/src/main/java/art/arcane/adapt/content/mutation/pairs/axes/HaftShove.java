package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Axes leading Unarmed, first ability: Cleave's side hits shove each creature back and up as Shockwave Clap does, and
 * the main target, when it is a mob, can lose its weapon as from Disarm.
 */
public final class HaftShove extends PairAbility<HaftShove.Config> {
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);

  public HaftShove(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stick"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shoveShareByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().disarmChanceByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef primary = use.target();
    if (primary == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<LivingRef> side = AxesKit.cleaveTargets(arc, player, primary);
    double share = byLevel(getConfig().shoveShareByLevel, use.level());
    for (LivingRef target : side) {
      Vec3 away = target.location().position().subtract(player.location().position());
      Vec3 flat = new Vec3(away.x(), 0D, away.z());
      Vec3 push = (flat.lengthSquared() < 1.0E-6D ? flat : flat.normalize().multiply(getConfig().shove * share))
          .add(0D, getConfig().lift * share, 0D);
      target.setVelocity(target.velocity().add(push));
    }
    boolean disarmed = disarm(primary, use.level());
    return side.isEmpty() && !disarmed ? Outcome.MISSED : Outcome.INSTANT;
  }

  private boolean disarm(LivingRef target, int level) {
    if (!(target instanceof MobRef) || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().disarmChanceByLevel, level)) {
      return false;
    }
    if (!UnarmedDisarm.droppable(target, EquipmentSlot.MAIN_HAND)) {
      return false;
    }
    ItemRef weapon = target.equipment(EquipmentSlot.MAIN_HAND);
    boolean drops = UnarmedDisarm.dropsTaken(target, EquipmentSlot.MAIN_HAND);
    target.setEquipment(EquipmentSlot.MAIN_HAND, AdaptApi.platform().host().items().empty());
    if (!drops) {
      return true;
    }
    ThrownPort thrown = ThrownPort.current();
    if (thrown.available()) {
      ItemRef flung = weapon.copy();
      double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2D);
      AtomicBoolean landed = new AtomicBoolean();
      if (thrown.throwItem(target, flung, target.location().add(0D, target.height() * 0.6D, 0D),
          new Vec3(Math.cos(angle) * 0.3D, 0.4D, Math.sin(angle) * 0.3D),
          ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM).spin(36D).gravity(0.06D).lifetimeTicks(40)
              .onHit((ThrownHit hit) -> {
                if (hit.block() != null && landed.compareAndSet(false, true)) {
                  hit.thrown().remove();
                  hit.at().world().dropItem(hit.at().position().add(0D, 0.2D, 0D), flung);
                }
              }).build()).isPresent()) {
        AdaptApi.scheduler().runEntity(target, () -> {
          if (landed.compareAndSet(false, true)) {
            target.world().dropItemNaturally(target.location().position(), flung);
          }
        }, 40);
        return true;
      }
    }
    target.world().dropItemNaturally(target.location().position().add(0D, target.height() * 0.5D, 0D), weapon.copy());
    return true;
  }

  @ConfigDescription("Cleave's side hits shove creatures back and up, and the main target can be disarmed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Shockwave Clap's shove at levels 1, 2 and 3.", impact = "Higher values throw side targets farther.")
    double[] shoveShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Chance the main target drops its weapon at levels 1, 2 and 3.", impact = "Higher values disarm more often.")
    double[] disarmChanceByLevel = {0.25D, 0.4D, 0.6D};
    @ConfigDoc(value = "Outward shove at full strength, in blocks per tick.", impact = "Higher values push harder.")
    double shove = 0.9D;
    @ConfigDoc(value = "Upward shove at full strength, in blocks per tick.", impact = "Higher values lift side targets more.")
    double lift = 0.4D;
  }
}
