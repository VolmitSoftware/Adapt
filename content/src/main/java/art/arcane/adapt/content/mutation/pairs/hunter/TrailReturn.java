package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.ranged.HeartseekerGuidance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Hunter leading Blocking, third ability: shots Mirror Guard sends back from your raised shield, the upgrade that
 * stands in for Mirror Block, bend toward the nearest mob on your blood trail instead of the shooter.
 */
public final class TrailReturn extends PairAbility<TrailReturn.Config> {
  public TrailReturn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spectral_arrow"));
    requires(MirrorGuard.ID, StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().seekByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && player.isBlocking() && e.damager() instanceof ProjectileRef projectile
        && getActiveLevel(player) > 0 && HunterKit.level(player, MirrorGuard.ID) > 0) {
      EntityRef prey = HunterKit.nearestTrailed(player);
      if (prey != null) {
        fire(player, null, null, false, projectile);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef projectile = context(ProjectileRef.class);
    PlayerRef player = use.player();
    EntityRef prey = HunterKit.nearestTrailed(player);
    double seek = byLevel(getConfig().seekByLevel, use.level());
    if (projectile == null || prey == null || !prey.location().sameWorld(player.location())
        || prey.location().distanceSquared(player.location()) > seek * seek) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(projectile, () -> bend(projectile, prey), 1L);
    return Outcome.INSTANT;
  }

  /** Points the sent-back shot itself at the prey, then keeps turning it onto the prey as it flies. */
  private void bend(ProjectileRef projectile, EntityRef prey) {
    if (!projectile.isValid() || !prey.isValid() || prey.isDead()) {
      return;
    }
    Vec3 to = prey.location().add(0D, prey.height() * 0.5D, 0D).position().subtract(projectile.location().position());
    if (to.lengthSquared() < 1.0E-6D) {
      return;
    }
    double speed = Math.max(getConfig().minSpeed, projectile.velocity().length());
    HeartseekerGuidance.fly(projectile, to, speed);
    HeartseekerGuidance.home(this, projectile, prey, getConfig().homeDegreesPerTick, getConfig().homeTicks, speed);
  }

  @ConfigDescription("Shots Mirror Guard sends back bend toward the nearest mob on your blood trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest trailed mob a sent-back shot seeks at levels 1, 2 and 3, in blocks.", impact = "Higher values bend shots toward prey farther away.")
    double[] seekByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Slowest speed a bent shot flies at.", impact = "Higher values keep slow shots dangerous.")
    double minSpeed = 1.2D;
    @ConfigDoc(value = "Degrees a sent-back shot turns toward the trailed mob each tick.", impact = "Higher values bend harder onto the prey.")
    double homeDegreesPerTick = 15D;
    @ConfigDoc(value = "Longest a sent-back shot keeps turning toward the trailed mob, in ticks.", impact = "Higher values chase moving prey longer.")
    int homeTicks = 60;
  }
}
