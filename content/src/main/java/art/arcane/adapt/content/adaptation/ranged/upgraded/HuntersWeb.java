package art.arcane.adapt.content.adaptation.ranged.upgraded;

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldEnd;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedHeartseeker;
import art.arcane.adapt.content.adaptation.ranged.RangedSnares;
import art.arcane.adapt.content.adaptation.ranged.RangedWebs;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/**
 * Web Snare, Pinning Shot and Floaters fused: a Snare Arrow hit wraps the target in temporary cobwebs, pins it and lifts
 * it, so it hangs in the web off the ground.
 */
public class HuntersWeb extends SkillUpgrade<HuntersWeb.Config> {
  public static final Id ID = Id.adapt("ranged/upgrade/hunters_web");

  public static final ProjectileMemo<Integer> WEB_LEVEL = ProjectileMemo.create();
  private static final Rgb WEB_WHITE = new Rgb(235, 235, 235);
  public final RangedWebs webs = new RangedWebs(this);
  private static final Id SHEARS = Id.minecraft("shears");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final List<BiPredicate<PlayerRef, LivingRef>> GROUND_OVERRIDES = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, LivingRef>> CAGE_LISTENERS = new CopyOnWriteArrayList<>();
  private final Map<UUID, Long> cagedUntil = new ConcurrentHashMap<>();
  private final Map<UUID, Long> cageEnds = new ConcurrentHashMap<>();
  private final Map<UUID, Hold> webbed = new ConcurrentHashMap<>();
  private final SnareArrow snareArrow;

  public HuntersWeb() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("cobweb"));
    snareArrow = registerTool(new SnareArrow(this));
  }

  @Override
  protected void onRuntimeActivated() {
    webs.queueLoadedChunkRecovery();
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getDurationTicks(level) * 50D, 1), 1);
    statLore(v, getConfig().liftAmplifier + 1, 2);
    statLore(v, Format.duration(getConfig().recageMillis, 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    int level = snareArrow.spentBy(e);
    if (level > 0 && ShotFilter.launcher(getConfig().launchers, e.bow()) && e.projectile() instanceof ProjectileRef projectile
        && !RangedHeartseeker.isSeekingProjectile(projectile)) {
      WEB_LEVEL.set(projectile, level);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (cut(e)) {
      return;
    }
    if (!(e.damager() instanceof ProjectileRef projectile)
        || !(projectile.shooter() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target)
        || target.uuid().equals(player.uuid())
        || isProtectedFriendly(null, target)
        || player.uuid().equals(target.tameOwner())) {
      return;
    }

    int level = WEB_LEVEL.getOrDefault(projectile, 0);
    long now = System.currentTimeMillis();
    if (level <= 0 || cagedUntil.getOrDefault(target.uuid(), 0L) > now) {
      return;
    }

    cagedUntil.values().removeIf((Long until) -> until <= now);
    cageEnds.values().removeIf((Long until) -> until <= now);
    cagedUntil.put(target.uuid(), now + getConfig().recageMillis);
    int durationTicks = getDurationTicks(level);
    boolean grounded = grounded(player, target);
    Loc anchor = grounded ? target.location() : target.location().add(0D, getConfig().cageLift, 0D);
    if (!holdAt(target, anchor, durationTicks)) {
      cage(player, target, now + (durationTicks * 50L));
      RangedSnares.pin(this, target, getConfig().pinAmplifier, durationTicks);
      RangedSnares.dampen(target, getConfig().horizontalVelocityFactor);
      if (!grounded) {
        RangedSnares.levitate(target, durationTicks, getConfig().liftAmplifier);
      }
    }
    cageEnds.put(target.uuid(), now + (durationTicks * 50L));
    for (BiConsumer<PlayerRef, LivingRef> listener : CAGE_LISTENERS) {
      listener.accept(player, target);
    }
    cue(target.location().add(0, target.height() * 0.5D, 0), new FxCue(RangedFidelity.CUE_HUNTERS_WEB, FxArgs.builder().integer("ticks", durationTicks).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> {
          GearRigs.stroke(BrushPath.WISP, this, target.location().add(0, target.height() * 0.5D, 0), Vec3.UP, 0.3D, 0.9D, Id.minecraft("cobweb"), 12, FxKind.AESTHETIC,
              player, GearRigs.FALLBACK);
          emitter.burst(Particles.WHITE_ASH, 6, 0.5D);
        });
    LingeringSound lingering = linger(target);
    AdaptApi.scheduler().runEntity(target, lingering::stop, durationTicks);
    AdaptApi.scheduler().runEntity(player, () -> rewardCage(player, target));
  }

  /**
   * Marks an arrow the plugin spawned as a spent Snare Arrow at the shooter's Hunter's Web level, so its hit cages. False
   * when the shooter cannot use Snare Arrows.
   */
  public boolean armSnare(PlayerRef shooter, ProjectileRef arrow) {
    int level = snareArrow.level(shooter);
    if (level <= 0 || !arrow.isValid() || RangedHeartseeker.isSeekingProjectile(arrow)) {
      return false;
    }
    WEB_LEVEL.set(arrow, level);
    return true;
  }

  /**
   * Keeps a live cage on {@code target} {@code ticks} longer: the hold, or the pin and the lift, run on, and the target
   * cannot be caged again before it ends. Cobwebs already spun still clear at their own time. False with no live cage.
   */
  public boolean extend(LivingRef target, int ticks) {
    long now = System.currentTimeMillis();
    Long until = cageEnds.get(target.uuid());
    if (ticks <= 0 || until == null || until <= now || target.isDead()) {
      return false;
    }
    long next = until + (ticks * 50L);
    int remaining = (int) ((next - now) / 50L);
    Hold hold = webbed.get(target.uuid());
    if (hold != null) {
      Loc at = hold.fixedAt().orElse(null);
      if (at == null || !webbed.remove(target.uuid(), hold)) {
        return false;
      }
      hold.drop();
      if (!holdAt(target, at, remaining)) {
        cageEnds.remove(target.uuid());
        return false;
      }
    } else {
      RangedSnares.pin(this, target, getConfig().pinAmplifier, remaining);
      if (target.effect(LEVITATION) != null) {
        RangedSnares.levitate(target, remaining, getConfig().liftAmplifier);
      }
    }
    cageEnds.put(target.uuid(), next);
    cagedUntil.merge(target.uuid(), next, Math::max);
    return true;
  }

  /** Cages where {@code ground} accepts the shooter and target hold the target on the ground instead of lifting it. */
  public static Subscription groundOverride(BiPredicate<PlayerRef, LivingRef> ground) {
    GROUND_OVERRIDES.add(ground);
    return () -> GROUND_OVERRIDES.remove(ground);
  }

  /** Runs {@code listener} with the shooter and the creature each time a Snare Arrow cages one. */
  public static Subscription onCage(BiConsumer<PlayerRef, LivingRef> listener) {
    CAGE_LISTENERS.add(listener);
    return () -> CAGE_LISTENERS.remove(listener);
  }

  private static boolean grounded(PlayerRef player, LivingRef target) {
    for (BiPredicate<PlayerRef, LivingRef> ground : GROUND_OVERRIDES) {
      if (ground.test(player, target)) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    webs.onChunk(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    webs.onPiston(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    webs.onExplode(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    webs.onExplode(e);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBreakEvent e) {
    webs.onBreak(e);
  }

  @Override
  public void unregister() {
    super.unregister();
    cagedUntil.clear();
    cageEnds.clear();
    for (Hold hold : webbed.values()) {
      hold.drop();
    }
    webbed.clear();
    webs.clear();
  }

  /**
   * Wraps the target in a web cage on a hold anchor fixed at {@code anchor}, with strands to the blocks around it; false
   * where real holds do not exist, so the cobweb cage is spun instead.
   */
  private boolean holdAt(LivingRef target, Loc anchor, int durationTicks) {
    HoldPort holds = HoldPort.current();
    if (!holds.available()) {
      return false;
    }
    AtomicReference<Hold> started = new AtomicReference<>();
    HoldSpec spec = HoldSpec.builder(Double.MAX_VALUE).breakFree(HoldSpec.BreakFree.NEVER).maxTicks(durationTicks)
        .onEnd((HoldEnd end) -> {
          Hold held = started.get();
          if (held != null) {
            webbed.remove(target.uuid(), held);
          }
        }).build();
    Optional<Hold> hold = holds.beginFixed(target, anchor, spec);
    hold.ifPresent((Hold held) -> {
      started.set(held);
      webbed.put(target.uuid(), held);
    });
    return hold.isPresent();
  }

  /** A sword or shears hit on a caged creature cuts the cage open and drops it; true when it did. */
  private boolean cut(EntityDamageByEntityEvent e) {
    Hold hold = webbed.get(e.entity().uuid());
    if (hold == null || !(e.damager() instanceof PlayerRef cutter)) {
      return false;
    }
    ItemRef blade = cutter.inventory().mainHand();
    if (!ItemKinds.isSword(blade) && !SHEARS.equals(blade.type())) {
      return false;
    }
    webbed.remove(e.entity().uuid());
    cageEnds.remove(e.entity().uuid());
    hold.drop();
    cue(e.entity().location().add(0, e.entity().height() * 0.5D, 0), new FxCue(RangedFidelity.CUE_WEB_CUT, FxArgs.builder()
            .vector("direction", cutter.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, cutter,
        (FxEmitter fallback) -> fallback
            .burst(Particles.WHITE_ASH, 10, 0.4D)
            .sound(Sounds.ENTITY_SHEEP_SHEAR, 0.8F, 1.2F));
    return true;
  }

  private void cage(PlayerRef player, LivingRef target, long expiresAt) {
    Loc feet = target.location();
    for (RangedWebs.WebPlacement placement : RangedWebs.placementCandidates(feet.world(), feet.blockX(),
        feet.blockY() + 1, feet.blockZ())) {
      webs.place(player, placement, expiresAt,
          () -> AdaptApi.scheduler().runEntity(player, () -> addStat(player, "ranged.hunters-web.webs-spun", 1)));
    }
  }

  private void rewardCage(PlayerRef player, LivingRef target) {
    if (!player.isOnline()) {
      return;
    }
    xpOn(player, target, getConfig().xpPerCage);
    addStat(player, "ranged.hunters-web.targets-caged", 1);
    cue(player, MutationCue.FIGHT);
  }

  int getDurationTicks(int level) {
    return Math.max(20, getConfig().durationTicksBase + (level * getConfig().durationTicksPerLevel));
  }

  @ConfigDescription("A Snare Arrow hit cages the target in cobwebs, pins it and holds it off the ground.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Blocks above where it was hit that a caged creature hangs where real holds exist.", impact = "Higher values hang it higher.")
    double cageLift = 1.2D;
    @ConfigDoc(value = "Cage duration before level scaling, in ticks.", impact = "Higher values hold targets longer.")
    int durationTicksBase = 30;
    @ConfigDoc(value = "Cage duration added per level, in ticks.", impact = "Higher values reward higher levels more.")
    int durationTicksPerLevel = 20;
    @ConfigDoc(value = "Levitation amplifier that lifts the caged target.", impact = "Higher values lift targets faster.")
    int liftAmplifier = 0;
    @ConfigDoc(value = "Slowness strength of the pin; each step removes 15% movement speed.", impact = "Higher values hold targets more firmly.")
    int pinAmplifier = 4;
    @ConfigDoc(value = "Share of the target's horizontal speed kept when caged.", impact = "Lower values stop targets more sharply.")
    double horizontalVelocityFactor = 0.15;
    @ConfigDoc(value = "Time before the same target can be caged again, in milliseconds.", impact = "Lower values let you cage one target more often.")
    long recageMillis = 4000;
    @ConfigDoc(value = "Skill XP for each caged target.", impact = "Higher values reward caging.")
    double xpPerCage = 8;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
  }
}
