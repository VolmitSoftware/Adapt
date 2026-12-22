package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Nether leading Agility, second ability: an Air Dash (Skyrunner's, once Agility is mutated) that runs into a creature
 * bursts on it like a fireball. The dash's path is sampled for a few ticks after it starts; the first creature within
 * reach takes a falloff blast that pushes and sears what stands close. The burst is a damage query, never an
 * explosion, and it needs a few seconds between bursts.
 */
public final class BrimstoneDash extends PairAbility<BrimstoneDash.Config> {
  private static final Id BLAZE_SHOOT = Sounds.ENTITY_BLAZE_SHOOT;
  private static final Id EXPLODE = Sounds.ENTITY_GENERIC_EXPLODE;
  private static final int BURST_TICKS = 10;

  private final Map<UUID, TaskHandle> sampling = new ConcurrentHashMap<>();
  private Subscription airDash = Subscription.NONE;
  private Subscription skyDash = Subscription.NONE;

  public BrimstoneDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  protected void onRuntimeActivated() {
    airDash = AgilityAirDash.onDash(this::dashed);
    skyDash = Skyrunner.onDash((PlayerRef player) -> dashed(player, Vec3.ZERO));
  }

  @Override
  public void unregister() {
    airDash.cancel();
    skyDash.cancel();
    for (TaskHandle task : sampling.values()) {
      task.cancel();
    }
    sampling.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().searTicksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    TaskHandle task = sampling.remove(e.player().uuid());
    if (task != null) {
      task.cancel();
    }
  }

  /** An Air Dash started: watch the next few ticks of its path for a creature to burst on. */
  private void dashed(PlayerRef player, Vec3 direction) {
    if (getActiveLevel(player) <= 0 || !readyToFire(player)) {
      return;
    }
    Vec3 heading = direction.lengthSquared() > 1.0E-6D ? direction
        : Vec3.fromRotation(player.location().yaw(), 0F).withY(0D).normalize();
    AtomicInteger left = new AtomicInteger(Math.max(1, getConfig().sampleTicks));
    AtomicReference<TaskHandle> handle = new AtomicReference<>();
    TaskHandle task = AdaptApi.scheduler().repeatEntity(player, () -> {
      LivingRef struck = struck(player);
      if (struck != null) {
        end(player, handle.get());
        fire(player, struck, struck.location(), Mutations.farmed(player, struck), new Strike(struck, heading));
      } else if (left.decrementAndGet() <= 0 || !player.isOnline()) {
        end(player, handle.get());
      }
    }, 0L, 1L, () -> sampling.remove(player.uuid(), handle.get()));
    handle.set(task);
    TaskHandle replaced = sampling.put(player.uuid(), task);
    if (replaced != null && replaced != task) {
      replaced.cancel();
    }
  }

  private void end(PlayerRef player, TaskHandle task) {
    if (task != null) {
      sampling.remove(player.uuid(), task);
      task.cancel();
    }
  }

  /** The nearest creature whose body is within reach of the dasher's, or null. */
  private LivingRef struck(PlayerRef player) {
    Vec3 body = player.location().position().add(0D, player.height() * 0.5D, 0D);
    double reach = getConfig().reachBlocks;
    LivingRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef entity : player.world().entitiesIn(Box.around(body, reach + 2D, reach + 2D, reach + 2D),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead())) {
      LivingRef living = (LivingRef) entity;
      if (living.uuid().equals(player.uuid())) {
        continue;
      }
      Vec3 centre = living.location().position().add(0D, living.height() * 0.5D, 0D);
      double gap = centre.distance(body) - (living.width() + player.width()) * 0.5D;
      if (gap <= reach && gap < best && !isProtectedFriendly(player, living) && canDamageTarget(player, living)) {
        best = gap;
        nearest = living;
      }
    }
    return nearest;
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    if (strike == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Loc at = strike.target().location();
    double radius = getConfig().radius;
    NetherKit.blast(this, player, at, radius, byLevel(getConfig().damageByLevel, level), getConfig().edgeShare,
        byLevel(getConfig().searTicksByLevel, level), getConfig().knockback, getConfig().playerShare,
        (LivingRef living) -> true);
    FallGuard.arm(player, this, getConfig().fallGuardMillis, false);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    Vec3 heading = strike.heading();
    cue(at, new FxCue(NetherDeclarations.Cues.BRIMSTONE_DASH, FxArgs.builder()
            .vector("direction", heading)
            .number("radius", radius)
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> burst(at, heading, radius, player, fallback));
    return Outcome.QUIET;
  }

  /** Plain and pack: an ember ring on the ground for pack holders, flame, smoke and soul sparks for everyone else. */
  private void burst(Loc at, Vec3 heading, double radius, PlayerRef player, FxEmitter fallback) {
    fallback.trail(Particles.FLAME, -heading.x(), 0.1D, -heading.z(), 2D, 6)
        .burst(Particles.FLAME, 10, radius * 0.3D)
        .particle(Particles.LARGE_SMOKE, 3, 0D, 0.6D, 0D, 0.4D, 0.02D)
        .particle(Particles.SOUL, 4, 0D, 0.8D, 0D, 0.5D, 0.05D)
        .chord(BLAZE_SHOOT, 0.6F, 1.1F, EXPLODE, 0.35F, 1.6F);
    PackScene ring = PackScene.open(this, at.add(0D, 0.05D, 0D), 48D, BURST_TICKS + 4, FxKind.AESTHETIC, player, 0.3D);
    if (ring != null) {
      ring.part(PackLook.EMBER_RING, SkillMaterial.NETHER_EMBER, Vec3.ZERO, new Vec3(radius * 2D, 0.05D, radius * 2D),
          Quat.IDENTITY, 0D);
      ring.start(4, BURST_TICKS);
      ring.later(BURST_TICKS - 4, () -> ring.end(5, 1.2D));
    }
  }

  private record Strike(LivingRef target, Vec3 heading) {
  }

  @ConfigDescription("An Air Dash that runs into a creature bursts on it, hurting, pushing and searing what is close.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Burst damage at the centre, at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {5D, 7D, 9D};
    @ConfigDoc(value = "Share of the centre damage dealt at the burst's edge.", impact = "Higher values hurt the outer ring more.")
    double edgeShare = 0.4D;
    @ConfigDoc(value = "Burst radius, in blocks.", impact = "Higher values catch more of a crowd.")
    double radius = 3D;
    @ConfigDoc(value = "How long creatures in the burst are seared, in ticks, at levels 1, 2 and 3.", impact = "Higher values burn longer.")
    int[] searTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Push away from the burst.", impact = "Higher values throw creatures farther.")
    double knockback = 0.8D;
    @ConfigDoc(value = "Share of the damage a player in the burst takes; players are never pushed or seared.", impact = "Higher values make the burst stronger in PvP.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "How close the dash must pass to a creature, body to body, in blocks.", impact = "Higher values make bursts easier to land.")
    double reachBlocks = 1.5D;
    @ConfigDoc(value = "Ticks of the dash's path watched for a creature after it starts.", impact = "Higher values catch creatures at the end of longer dashes.")
    int sampleTicks = 6;
    @ConfigDoc(value = "How long after a burst your next landing takes no fall damage, at most, in milliseconds.", impact = "Higher values cover longer falls after a burst.")
    long fallGuardMillis = 5000L;

    public Config() {
      cooldownMillisByLevel = new long[]{5000L, 4000L, 3000L};
    }
  }
}
