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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Agility, first ability: after a second of sprinting your path burns behind you. Every half second a
 * wake point of soul fire is left at your feet; a creature that runs into one is seared and slowed for a moment. Points
 * are particles only and a box query over them runs a few times a second while the owner sprints or points remain.
 */
public final class CinderWake extends PairAbility<CinderWake.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id BLAZE_BURN = Id.minecraft("entity.blaze.burn");
  /** How far below and above a wake point a creature's feet may be and still stand in it. */
  private static final double BELOW = 0.5D;
  private static final double ABOVE = 1.5D;

  private final Map<UUID, Wake> wakes = new ConcurrentHashMap<>();

  public CinderWake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_campfire"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().wakePointMillisByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().searDpsByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!wakes.containsKey(player.uuid()) && running(player) && getActiveLevel(player) > 0) {
      start(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stop(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    stop(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (UUID owner : List.copyOf(wakes.keySet())) {
      stop(owner);
    }
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = context(LivingRef.class);
    PlayerRef player = use.player();
    if (target == null || !NetherBurn.sear(this, target, byLevel(getConfig().searDpsByLevel, use.level()),
        getConfig().searTicks, player)) {
      return Outcome.MISSED;
    }
    if (!(target instanceof PlayerRef)) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, 0));
    }
    cue(target, new FxCue(NetherDeclarations.Cues.CINDER_WAKE, FxArgs.builder()
            .integer("ticks", getConfig().searTicks)
            .flag("seared", true)
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.SOUL_FIRE_FLAME, 4, 0D, target.height() * 0.5D, 0D, 0.25D, 0.02D)
            .sound(BLAZE_BURN, 0.5F, 1.1F));
    return Outcome.QUIET;
  }

  private void start(PlayerRef player) {
    Wake wake = new Wake(player, Math.max(1L, getConfig().dropMillis / 50L));
    if (wakes.putIfAbsent(player.uuid(), wake) != null) {
      return;
    }
    long period = Math.max(1L, getConfig().checkTicks);
    wake.task = AdaptApi.scheduler().repeatEntity(player, () -> tick(wake), period, period,
        () -> wakes.remove(player.uuid(), wake));
  }

  private void stop(UUID owner) {
    Wake wake = wakes.remove(owner);
    if (wake != null) {
      wake.end();
    }
  }

  private void tick(Wake wake) {
    PlayerRef player = wake.owner;
    int level = getActiveLevel(player);
    long period = Math.max(1L, getConfig().checkTicks);
    wake.age += period;
    if (!player.isOnline() || level <= 0) {
      stop(player.uuid());
      return;
    }
    if (running(player)) {
      wake.sprinted += period;
      wake.sinceDrop += period;
    } else {
      wake.sprinted = 0L;
    }
    long dropTicks = Math.max(1L, getConfig().dropMillis / 50L);
    if (wake.sprinted >= getConfig().warmMillis / 50L && wake.sinceDrop >= dropTicks) {
      wake.sinceDrop = 0L;
      drop(wake, player, level);
    }
    while (!wake.points.isEmpty() && wake.points.peekFirst().expires() <= wake.age) {
      wake.points.removeFirst();
    }
    if (wake.points.isEmpty()) {
      if (wake.sprinted <= 0L) {
        stop(player.uuid());
      }
      return;
    }
    burn(wake, player);
  }

  private void drop(Wake wake, PlayerRef player, int level) {
    Loc at = player.location();
    long life = Math.max(1L, byLevel(getConfig().wakePointMillisByLevel, level) / 50L);
    wake.points.addLast(new Point(at, wake.age + life));
    while (wake.points.size() > Math.max(1, getConfig().maxPoints)) {
      wake.points.removeFirst();
    }
    double radius = getConfig().pointRadius;
    cue(at, new FxCue(NetherDeclarations.Cues.CINDER_WAKE, FxArgs.builder()
            .integer("ticks", (int) life)
            .number("radius", radius)
            .build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.SOUL_FIRE_FLAME, 3, 0D, 0.1D, 0D, radius * 0.4D, 0.01D)
            .particle(Particles.SMOKE, 2, 0D, 0.2D, 0D, radius * 0.3D, 0.01D)
            .particle(Particles.LAVA, 1, 0D, 0.1D, 0D, 0.1D, 0D)
            .sound(Sounds.BLOCK_FIRE_AMBIENT, 0.25F, 1.2F));
    lane(at, (int) life, radius, player);
  }

  /** Pack tier: a soul-tinted ember disc on the ground and a low soul flame for the point's life. */
  private void lane(Loc at, int life, double radius, PlayerRef player) {
    PackScene disc = PackScene.open(this, at.add(0D, 0.05D, 0D), 32D, life + 6, FxKind.AESTHETIC, player, 0.3D);
    if (disc == null) {
      return;
    }
    disc.part(PackLook.EMBER_RING, SkillMaterial.NETHER_SOUL, Vec3.ZERO, new Vec3(radius * 1.6D, 0.05D, radius * 1.6D),
        Quat.IDENTITY, 0D);
    disc.part(PackLook.SOUL_FLAME, SkillMaterial.NETHER_SOUL, new Vec3(0D, 0.2D, 0D), new Vec3(0.4D, 0.4D, 0.4D),
        Quat.IDENTITY, 0D);
    disc.start(3, life);
    disc.later(Math.max(1, life - 5), () -> disc.end(5, 0.3D));
  }

  /** Sears each creature standing in a live point, at most once per sear gap. */
  private void burn(Wake wake, PlayerRef player) {
    Box bounds = null;
    for (Point point : wake.points) {
      Vec3 at = point.at().position();
      Box box = new Box(at.x(), at.y() - BELOW, at.z(), at.x(), at.y() + ABOVE, at.z()).expand(getConfig().pointRadius);
      bounds = bounds == null ? box : new Box(Math.min(bounds.minX(), box.minX()), Math.min(bounds.minY(), box.minY()),
          Math.min(bounds.minZ(), box.minZ()), Math.max(bounds.maxX(), box.maxX()), Math.max(bounds.maxY(), box.maxY()),
          Math.max(bounds.maxZ(), box.maxZ()));
    }
    if (bounds == null) {
      return;
    }
    Loc first = wake.points.peekFirst().at();
    if (!first.sameWorld(player.location())) {
      return;
    }
    long gap = Math.max(1L, getConfig().searGapMillis / 50L);
    wake.seared.values().removeIf((Long at) -> wake.age - at >= gap);
    for (EntityRef entity : first.world().entitiesIn(bounds,
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead())) {
      LivingRef living = (LivingRef) entity;
      if (living.uuid().equals(player.uuid()) || wake.seared.containsKey(living.uuid()) || !inPoint(wake, living)
          || isProtectedFriendly(player, living) || !canDamageTarget(player, living)) {
        continue;
      }
      wake.seared.put(living.uuid(), wake.age);
      fire(player, living, living.location(), Mutations.farmed(player, living), living);
    }
  }

  private boolean inPoint(Wake wake, LivingRef living) {
    Vec3 feet = living.location().position();
    double radius = getConfig().pointRadius;
    for (Point point : wake.points) {
      Vec3 at = point.at().position();
      double dx = feet.x() - at.x();
      double dz = feet.z() - at.z();
      if (feet.y() >= at.y() - BELOW && feet.y() <= at.y() + ABOVE && (dx * dx) + (dz * dz) <= radius * radius) {
        return true;
      }
    }
    return false;
  }

  /** Sprinting on foot: riding, flying, gliding and swimming do not count. */
  static boolean running(PlayerRef player) {
    return player.isSprinting() && player.vehicle() == null && !player.isFlying() && !player.isGliding()
        && !player.isSwimming();
  }

  private record Point(Loc at, long expires) {
  }

  private static final class Wake {
    private final PlayerRef owner;
    private final Deque<Point> points = new ArrayDeque<>();
    private final Map<UUID, Long> seared = new ConcurrentHashMap<>();
    private long age;
    private long sprinted;
    private long sinceDrop;
    private volatile TaskHandle task;

    private Wake(PlayerRef owner, long sinceDrop) {
      this.owner = owner;
      this.sinceDrop = sinceDrop;
    }

    private void end() {
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("After a second of sprinting your path burns; creatures that cross it are seared and slowed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long each wake point burns, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values leave a longer burning lane.")
    long[] wakePointMillisByLevel = {2000L, 2500L, 3000L};
    @ConfigDoc(value = "Sear damage per second a creature takes after stepping into the wake, at levels 1, 2 and 3.", impact = "Higher values burn chasers harder.")
    double[] searDpsByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How long a sear burns, in ticks.", impact = "Higher values keep chasers burning longer.")
    int searTicks = 60;
    @ConfigDoc(value = "How long a seared mob is slowed, in ticks. Players are never slowed.", impact = "Higher values hold chasers back longer.")
    int slowTicks = 20;
    @ConfigDoc(value = "Shortest time between two sears of one creature, in milliseconds.", impact = "Lower values refresh the sear more often.")
    long searGapMillis = 1000L;
    @ConfigDoc(value = "How long you must sprint before the wake starts, in milliseconds.", impact = "Lower values start burning sooner.")
    long warmMillis = 1000L;
    @ConfigDoc(value = "Time between wake points while you sprint, in milliseconds.", impact = "Lower values leave a denser lane.")
    long dropMillis = 500L;
    @ConfigDoc(value = "Radius of each wake point, in blocks.", impact = "Higher values make the lane wider.")
    double pointRadius = 1D;
    @ConfigDoc(value = "Most live wake points per player.", impact = "Higher values keep more of the lane burning at a small cost.")
    int maxPoints = 12;
    @ConfigDoc(value = "Ticks between wake checks.", impact = "Lower values catch chasers sooner at a small cost.")
    int checkTicks = 5;
  }
}
