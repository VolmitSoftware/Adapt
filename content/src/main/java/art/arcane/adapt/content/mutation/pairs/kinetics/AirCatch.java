package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.KineticsDeclarations;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldEnd;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.viewer.MarkPort;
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
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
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
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Kinetics leading Unarmed, third ability: after a Windburst throws mobs, you can Grapple one out of the air from afar. */
public final class AirCatch extends PairAbility<AirCatch.Config> {
  private static final Id CUE_CATCH = Id.adapt("kinetics/air_catch");
  private static final Rgb MARKED = new Rgb(214, 160, 72);
  private static final Vec3 HAND_OFFSET = new Vec3(0.0D, 1.1D, 0.9D);
  private final Map<UUID, Thrown> thrown = playerState();
  private final Map<UUID, Hold> held = playerState();
  private Subscription catchKey = Subscription.NONE;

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
    List<LivingRef> foes = KineticsKit.foes(this, p, p.location(), getConfig().burstRadius, KineticsKit.MAX_CREATURES);
    for (LivingRef foe : foes) {
      ids.add(foe.uuid());
    }
    if (!ids.isEmpty()) {
      thrown.put(p.uuid(), new Thrown(Set.copyOf(ids), System.currentTimeMillis() + getConfig().windowMillis));
      KineticsKit.outline(this, p, foes, MARKED, (int) (getConfig().windowMillis / 50L));
    }
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    catchKey.cancel();
    catchKey = BindingRoute.on(this, KineticsDeclarations.AIR_CATCH, (PlayerRef p) -> grab(p));
  }

  @Override
  public void unregister() {
    catchKey.cancel();
    catchKey = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (e.action() == InteractAction.LEFT_CLICK_AIR && BindingRoute.vanilla(e.player(), KineticsDeclarations.AIR_CATCH)) {
      grab(e.player());
    }
  }

  /** Throws a held mob, or grabs one Windburst threw from the air along the look. */
  private void grab(PlayerRef p) {
    if (thrown.isEmpty() && held.isEmpty()) {
      return;
    }
    Hold caught = held.get(p.uuid());
    if (caught != null && caught.active()) {
      held.remove(p.uuid());
      caught.release(UnarmedHolds.throwVelocity(p.location().direction(), getConfig().throwForce, getConfig().throwLift,
          caught.mass()));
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
    MarkPort.current().clearViewer(getId().toString(), p.uuid());
    if (HoldPort.current().available()) {
      Optional<Hold> hold = HoldPort.current().begin(p, target, HoldSpec.builder(getConfig().maxHoldMass)
          .handOffset(HAND_OFFSET).breakFree(HoldSpec.BreakFree.BY_MASS).holderSlow(0.3D)
          .maxTicks(getConfig().holdTicks)
          .onEnd((HoldEnd end) -> held.remove(p.uuid(), end.hold())).build());
      if (hold.isPresent()) {
        held.put(p.uuid(), hold.get());
        cue(target, KineticsKit.cue(CUE_CATCH, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
        return Outcome.INSTANT;
      }
    }
    Vec3 pull = p.location().position().subtract(target.location().position());
    if (pull.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    target.setVelocity(pull.normalize().multiply(getConfig().pull).withY(0.2D));
    cue(target.location().add(0D, target.height() * 0.5D, 0D), KineticsKit.cue(CUE_CATCH, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .line(Particles.CRIT, pull.x(), pull.y() + 1D, pull.z(), 8));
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
    @ConfigDoc(value = "Heaviest mob the catch can hold, where real holds exist.", impact = "Higher values catch bigger mobs.")
    double maxHoldMass = 60D;
    @ConfigDoc(value = "Ticks a caught mob stays in your hand before it drops, where real holds exist.", impact = "Higher values leave longer to aim the throw.")
    int holdTicks = 60;
    @ConfigDoc(value = "Force of the throw that the next empty-hand click gives a caught mob.", impact = "Higher values throw it farther.")
    double throwForce = 1.4D;
    @ConfigDoc(value = "Upward part of that throw.", impact = "Higher values arc it higher.")
    double throwLift = 0.35D;
  }
}
