package art.arcane.adapt.content.mutation.pairs.kinetics;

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
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedGrapple;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Kinetics leading Unarmed, third ability: after a Windburst throws mobs, you can Grapple one out of the air from afar. */
public final class AirCatch extends PairAbility<AirCatch.Config> {
  private final Map<UUID, Thrown> thrown = playerState();

  public AirCatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fishing_rod"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().windowMillis, 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0 || KineticsKit.learned(KineticsWindburst.ID, p) <= 0
        || p.fallDistance() < getConfig().minFallDistance) {
      return;
    }
    Set<UUID> ids = new HashSet<>();
    for (LivingRef foe : KineticsKit.foes(this, p, p.location(), getConfig().burstRadius, KineticsKit.MAX_CREATURES)) {
      ids.add(foe.uuid());
    }
    if (!ids.isEmpty()) {
      thrown.put(p.uuid(), new Thrown(Set.copyOf(ids), System.currentTimeMillis() + getConfig().windowMillis));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (e.action() != InteractAction.LEFT_CLICK_AIR || thrown.isEmpty()) {
      return;
    }
    Thrown window = thrown.get(p.uuid());
    if (window == null || window.until() < System.currentTimeMillis() || getActiveLevel(p) <= 0
        || KineticsKit.learned(UnarmedGrapple.ID, p) <= 0) {
      return;
    }
    Loc eye = p.eyeLocation();
    RayHit ray = p.world().rayTrace(eye.position(), eye.direction(), byLevel(getConfig().reachByLevel, getActiveLevel(p)),
        false, 0.5D, (EntityRef entity) -> window.ids().contains(entity.uuid()));
    if (ray != null && ray.entity() instanceof LivingRef target) {
      fire(p, target, target.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null || !target.isValid() || !canDamageTarget(p, target)) {
      return Outcome.MISSED;
    }
    thrown.remove(p.uuid());
    Vec3 pull = p.location().position().subtract(target.location().position());
    if (pull.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    target.setVelocity(pull.normalize().multiply(getConfig().pull).withY(0.2D));
    fx(target.location().add(0D, target.height() * 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, p)
        .line(Particles.CRIT, pull.x(), pull.y() + 1D, pull.z(), 8);
    return Outcome.INSTANT;
  }

  private record Thrown(Set<UUID> ids, long until) {
  }

  @ConfigDescription("After a Windburst throws mobs, you can Grapple one out of the air from farther than arm's reach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the catch at levels 1, 2 and 3, in blocks.", impact = "Higher values catch mobs farther away.")
    double[] reachByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Time after the burst that thrown mobs can be caught, in milliseconds.", impact = "Higher values leave longer to catch one.")
    long windowMillis = 2000L;
    @ConfigDoc(value = "Reach of the burst that marks thrown mobs, in blocks; matches Windburst.", impact = "Higher values mark mobs farther from the smash.")
    double burstRadius = 5D;
    @ConfigDoc(value = "Least fall distance for Windburst to throw, in blocks.", impact = "Higher values need a higher drop.")
    double minFallDistance = 3D;
    @ConfigDoc(value = "Speed the caught mob is pulled to you at, in blocks per tick.", impact = "Higher values yank it in harder.")
    double pull = 0.9D;
  }
}
