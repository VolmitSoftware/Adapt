package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.RunsWithoutLearnedAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsRubberSoul;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Kinetics, second ability: you and your teammates landing a drop inside a mist your brew left bounce
 * as with Rubber Soul, and take no fall damage there. A splash leaves a mist for a few seconds around where it broke and
 * around every creature it reached; a lingering cloud is a mist at its starting 3-block radius for its life. The
 * landing is read from movement, so a mace smash that resets fall distance still bounces.
 */
public final class SpringingMist extends PairAbility<SpringingMist.Config> {
  private static final double CLOUD_RADIUS = 3D;
  private static final double SPLASH_RADIUS = 4D;
  /** Creatures of one splash that carry a dripping mist disc with them. */
  static final int DRIPPING = 6;
  private static final double DRIP_RADIUS = 2D;
  private static final double PAD_ALPHA = 0.35D;
  private static final double CLING_RADIUS = 2D;
  private static final double MIST_HEIGHT = 2D;
  private static final double WATCH_RANGE = 8D;
  private static final double GRAVITY = 0.08D;
  private static final double MAX_BOUNCE = 1.6D;
  private static final int MAX_CLOUDS = 64;
  private static final int FIELD_TICKS = 600;
  private static final long GUARD_MILLIS = 1_000L;
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private final Map<UUID, Mist> mists = new ConcurrentHashMap<>();
  private final Map<UUID, Double> peakY = new ConcurrentHashMap<>();
  private final CloudFields clouds = new CloudFields();

  public SpringingMist(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bounceShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0 || Brews.carries(Brews.effects(e.item()), Set.of(JUMP_BOOST))) {
      return;
    }
    int level = getActiveLevel(thrower);
    if (room()) {
      mists.put(e.cloud().uuid(), new Mist(e.cloud(), e.cloud().location(), CLOUD_RADIUS, List.of(), Long.MAX_VALUE,
          thrower.uuid(), level));
      clouds.openMoving(e.cloud().location(), CLOUD_RADIUS, FIELD_TICKS, BrewFx.color(e.item()),
          BrewingDeclarations.Cues.SPRING_PAD, BrewingDeclarations.SPRINGING_MIST, Map.of("bounce", MAX_BOUNCE * byLevel(getConfig().bounceShareByLevel, level)));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0 || !room()) {
      return;
    }
    int level = getActiveLevel(thrower);
    long ticks = byLevel(getConfig().splashMistMillisByLevel, level) / 50L;
    List<LivingRef> reached = new ArrayList<>();
    for (LivingRef living : e.affected().keySet()) {
      if (!(living instanceof PlayerRef player && TargetRules.isAlly(thrower, player))) {
        reached.add(living);
      }
    }
    Loc at = e.potion().location();
    mists.put(e.potion().uuid(), new Mist(null, at, SPLASH_RADIUS, List.copyOf(reached),
        AdaptApi.platform().host().currentTick() + ticks, thrower.uuid(), level));
    Rgb color = BrewFx.color(e.item());
    clouds.open(at, SPLASH_RADIUS, (int) ticks, BrewingDeclarations.Cues.SPRING_PAD, color, PAD_ALPHA, false);
    for (int index = 0; index < Math.min(DRIPPING, reached.size()); index++) {
      drip(reached.get(index), (int) ticks, color, thrower);
    }
  }

  /** A mist disc that follows {@code creature} for {@code ticks}, brew dripping off its flank onto it. */
  private void drip(LivingRef creature, int ticks, Rgb color, PlayerRef thrower) {
    FxArgs args = FxArgs.builder().integer("ticks", ticks).color("color", color).number("radius", DRIP_RADIUS)
        .number("height", creature.height()).build();
    double middle = creature.height() * 0.5D;
    cue(creature, new FxCue(BrewingDeclarations.Cues.MIST_DRIP, args), FxPriority.AMBIENT, FxKind.AESTHETIC, thrower,
        (FxEmitter fallback) -> FxTimeline.follow(this, creature, FxKind.AESTHETIC, thrower).duration(ticks)
            .frame((FxEmitter fx, int tick, double progress) -> {
              if (tick % 8 == 0) {
                fx.particle(BrewFx.swirl(color), 1, 0D, middle, 0D, 0.2D, 0D);
              }
              if (tick % 20 == 0) {
                for (int point = 0; point < 6; point++) {
                  double angle = point * Math.PI / 3D;
                  fx.particle(BrewFx.swirl(color), 1, Math.cos(angle) * DRIP_RADIUS, 0.1D, Math.sin(angle) * DRIP_RADIUS, 0D, 0D);
                }
              }
            }).start());
  }

  /** Teammates land in the owner's mists too, so their moves are watched while a mist is live. */
  @RunsWithoutLearnedAdaptation
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (mists.isEmpty()) {
      return;
    }
    PlayerRef player = e.player();
    Loc to = e.to();
    if (!watched(to)) {
      peakY.remove(player.uuid());
      return;
    }
    if (!player.isOnGround()) {
      peakY.merge(player.uuid(), Math.max(e.from().y(), to.y()), Math::max);
      guardFall(player, to);
      return;
    }
    Double peak = peakY.remove(player.uuid());
    double drop = peak == null ? 0D : peak - to.y();
    Mist mist = drop >= getConfig().minDropBlocks ? mistAt(player, to) : null;
    PlayerRef owner = mist == null ? null : AdaptApi.platform().host().player(mist.owner());
    if (owner != null) {
      fire(owner, null, to, false, new Landing(player, mist, drop));
    }
  }

  /**
   * Re-armed on every airborne move above a mist the player may use, so the landing that follows takes no fall
   * damage when it ends inside that mist's reach.
   */
  private void guardFall(PlayerRef player, Loc at) {
    long now = AdaptApi.platform().host().currentTick();
    for (Mist mist : mists.values()) {
      if (!mist.live(now)) {
        continue;
      }
      Loc center = mist.center();
      Loc near = null;
      double reach = 0D;
      if (center.sameWorld(at) && Math.hypot(at.x() - center.x(), at.z() - center.z()) <= mist.radius()) {
        near = center;
        reach = Math.hypot(mist.radius(), MIST_HEIGHT);
      } else {
        for (LivingRef clung : mist.reached()) {
          Loc spot = clung.location();
          if (clung.isValid() && spot.sameWorld(at) && Math.hypot(at.x() - spot.x(), at.z() - spot.z()) <= CLING_RADIUS) {
            near = spot;
            reach = CLING_RADIUS;
            break;
          }
        }
      }
      PlayerRef owner = near == null ? null : AdaptApi.platform().host().player(mist.owner());
      if (owner != null && TargetRules.isAlly(owner, player)) {
        FallGuard.armNear(player, this, GUARD_MILLIS, near, reach);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    peakY.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    if (landing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = landing.player();
    double share = Math.min(1D, rubberSoul(player) * byLevel(getConfig().bounceShareByLevel, landing.mist().level()));
    double lift = Math.min(MAX_BOUNCE, Math.sqrt(2D * GRAVITY * landing.drop()) * share);
    if (!clouds.moves(player)) {
      Vec3 motion = player.velocity();
      player.setVelocity(new Vec3(motion.x(), Math.max(motion.y(), lift), motion.z()));
    }
    cue(player.location(), new FxCue(BrewingDeclarations.Cues.MIST_BOUNCE, FxArgs.builder().number("lift", lift).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.ITEM_SLIME, 8, 0.3D, 0.1D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  /** Drops dead mists and says whether another fits under the cap. */
  private boolean room() {
    long now = AdaptApi.platform().host().currentTick();
    mists.values().removeIf((Mist mist) -> !mist.live(now));
    return mists.size() < MAX_CLOUDS;
  }

  private boolean watched(Loc at) {
    long now = AdaptApi.platform().host().currentTick();
    for (Mist mist : mists.values()) {
      Loc center = mist.center();
      if (mist.live(now) && center.sameWorld(at) && center.distance(at) <= WATCH_RANGE + mist.radius()) {
        return true;
      }
      for (LivingRef clung : mist.reached()) {
        if (mist.live(now) && clung.isValid() && clung.location().sameWorld(at) && clung.location().distance(at) <= WATCH_RANGE) {
          return true;
        }
      }
    }
    return false;
  }

  private @Nullable Mist mistAt(PlayerRef player, Loc at) {
    long now = AdaptApi.platform().host().currentTick();
    for (Mist mist : mists.values()) {
      if (!mist.live(now) || !covers(mist, at)) {
        continue;
      }
      PlayerRef owner = AdaptApi.platform().host().player(mist.owner());
      if (owner != null && TargetRules.isAlly(owner, player)) {
        return mist;
      }
    }
    return null;
  }

  private static boolean covers(Mist mist, Loc at) {
    Loc center = mist.center();
    if (center.sameWorld(at) && Math.abs(at.y() - center.y()) <= MIST_HEIGHT
        && Math.hypot(at.x() - center.x(), at.z() - center.z()) <= mist.radius()) {
      return true;
    }
    for (LivingRef clung : mist.reached()) {
      if (clung.isValid() && clung.location().sameWorld(at) && clung.location().distance(at) <= CLING_RADIUS) {
        return true;
      }
    }
    return false;
  }

  private double rubberSoul(PlayerRef player) {
    KineticsRubberSoul soul = PairAbility.owned(KineticsRubberSoul.ID, KineticsRubberSoul.class);
    if (soul == null || !soul.isEnabled()) {
      return getConfig().fallbackBounciness;
    }
    return Math.max(getConfig().fallbackBounciness, soul.getBounciness(Math.max(1, Brews.parentLevel(soul, player))));
  }

  /**
   * A live mist: a lingering cloud that follows its entity, or a splash's fixed spot with the creatures it reached,
   * until a server tick.
   */
  private record Mist(@Nullable EntityRef cloud, Loc at, double radius, List<LivingRef> reached, long until, UUID owner,
                      int level) {
    Loc center() {
      return cloud == null ? at : cloud.location();
    }

    boolean live(long now) {
      return cloud == null ? now <= until : cloud.isValid();
    }
  }

  private record Landing(PlayerRef player, Mist mist, double drop) {
  }

  @ConfigDescription("You and your teammates bounce and take no fall damage when landing in a mist your splash or lingering brew left.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Rubber Soul's bounce at levels 1, 2 and 3.", impact = "Higher values bounce higher.")
    double[] bounceShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Least bounce used, and the bounce when Rubber Soul is disabled.", impact = "Higher values always bounce higher.")
    double fallbackBounciness = 0.5D;
    @ConfigDoc(value = "How long a splash's mist lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave more time to land a smash in it.")
    long[] splashMistMillisByLevel = {10_000L, 18_000L, 26_000L};
    @ConfigDoc(value = "Least drop, from the top of the jump to the landing, that bounces, in blocks.", impact = "Higher values need bigger drops.")
    double minDropBlocks = 3D;
  }
}
