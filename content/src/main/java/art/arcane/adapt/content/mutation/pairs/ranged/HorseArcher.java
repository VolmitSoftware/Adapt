package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/**
 * Ranged leading Taming, second ability: arrows loosed while your own horse gallops take some of its speed and hit
 * harder the faster you ride.
 */
public final class HorseArcher extends PairAbility<HorseArcher.Config> {
  private static final Set<Id> MOUNTS = Set.of(Id.minecraft("horse"), Id.minecraft("donkey"), Id.minecraft("mule"),
      Id.minecraft("skeleton_horse"), Id.minecraft("zombie_horse"), Id.minecraft("camel"));
  private static final ProjectileMemo<Double> BONUS = ProjectileMemo.create();

  public HorseArcher(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().maxBonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef mount = player.vehicle();
    if (mount == null || !MOUNTS.contains(mount.type()) || !player.uuid().equals(mount.tameOwner())
        || horizontal(mount.velocity()) < getConfig().gallopSpeed) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Double bonus = BONUS.get(e.damager());
    if (bonus != null && ArrowShots.archer(e) != null) {
      e.setDamage(e.damage() * (1D + bonus));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    EntityRef mount = use.player().vehicle();
    if (shot == null || mount == null) {
      return Outcome.MISSED;
    }
    Vec3 ride = mount.velocity();
    double share = Math.min(1D, horizontal(ride) / Math.max(0.01D, getConfig().fullSpeed));
    BONUS.set(ArrowShots.arrow(shot), share * byLevel(getConfig().maxBonusByLevel, use.level()));
    ArrowShots.arrow(shot).setVelocity(ArrowShots.arrow(shot).velocity().add(ride.withY(0D).multiply(getConfig().carriedSpeed)));
    fx(use.player().location(), FxPriority.TRAIL, FxKind.AESTHETIC, use.player()).burst(Particles.CLOUD, 4, 0.3D);
    return Outcome.INSTANT;
  }

  private static double horizontal(Vec3 v) {
    return Math.sqrt((v.x() * v.x()) + (v.z() * v.z()));
  }

  @ConfigDescription("Arrows loosed while your own horse gallops take some of its speed and hit harder the faster you ride.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most extra damage, at full gallop, at levels 1, 2 and 3.", impact = "Higher values make mounted shots hit harder.")
    double[] maxBonusByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Least horizontal mount speed that counts as galloping, in blocks per tick.", impact = "Higher values need a faster ride before shots gain anything.")
    double gallopSpeed = 0.1D;
    @ConfigDoc(value = "Mount speed that gives the full bonus, in blocks per tick.", impact = "Lower values reach the full bonus at slower rides.")
    double fullSpeed = 0.5D;
    @ConfigDoc(value = "Share of the mount's speed added to the arrow.", impact = "Higher values make mounted arrows fly faster.")
    double carriedSpeed = 0.5D;
  }
}
