package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Agility, second ability: sprinting fast on Wind Up or Slipstream leaves a trail of your blood.
 * Hostile mobs standing on it lose health each second, damage credited to you, so Soul Siphon heals you for it.
 */
public final class BleedingPath extends PairAbility<BleedingPath.Config> {
  private static final long TICK_MILLIS = 500L;
  private static final long PULSE_MILLIS = 1000L;
  private static final Rgb BLOOD = new Rgb(130, 0, 10);
  private static final Id TRAIL_CHANNEL = Id.adapt("tragoul/bleeding_path");

  private final OverflowHealWindow window = new OverflowHealWindow();
  private final Map<UUID, Trail> trails = new ConcurrentHashMap<>();

  public BleedingPath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_roots"));
    setInterval(TICK_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerSecondByLevel, level), 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().trailMillisByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> step(player, System.currentTimeMillis()));
      }
    }
  }

  /** Marks the ground behind a fast sprint and, once a second, bleeds the mobs on the trail. */
  void step(PlayerRef player, long now) {
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isOnline()) {
      trails.remove(player.uuid());
      return;
    }
    Trail trail = trails.computeIfAbsent(player.uuid(), (UUID ignored) -> new Trail());
    trail.prune(now);
    if (player.isSprinting() && runBonus(player) >= getConfig().minimumRunBonus) {
      long millis = byLevel(getConfig().trailMillisByLevel, level);
      trail.mark(player.location(), now + millis, getConfig().maxPoints);
      if (!decal(player, millis)) {
        fx(player.location().add(0D, 0.1D, 0D), FxPriority.TRAIL, FxKind.AESTHETIC, player).dustBurst(BLOOD, 3, 0.2D, 1F);
      }
    }
    if (trail.points.isEmpty()) {
      trails.remove(player.uuid());
      return;
    }
    if (now - trail.pulsedAt < PULSE_MILLIS) {
      return;
    }
    trail.pulsedAt = now;
    List<LivingRef> standing = standing(player, trail);
    if (standing.isEmpty()) {
      return;
    }
    if (window.open(player.uuid())) {
      bleed(player, level, standing);
      return;
    }
    fire(player, null, player.location(), false, new Standing(standing));
  }

  @Override
  public Outcome run(BlockUse use) {
    Standing standing = context(Standing.class);
    PlayerRef player = use.player();
    if (standing == null || standing.mobs().isEmpty()) {
      return Outcome.MISSED;
    }
    bleed(player, use.level(), standing.mobs());
    window.start(player.uuid(), getConfig().quietTicks);
    return Outcome.lasting(player, getConfig().quietTicks);
  }

  @Override
  public void unregister() {
    trails.clear();
    window.clear();
    super.unregister();
  }

  private void bleed(PlayerRef player, int level, List<LivingRef> mobs) {
    double damage = byLevel(getConfig().damagePerSecondByLevel, level);
    for (LivingRef mob : mobs) {
      AdaptApi.scheduler().runEntity(mob, () -> {
        if (mob.isValid() && !mob.isDead() && canDamageTarget(player, mob)) {
          PeriodicDamage.repeat(mob, damage, player);
          TragoulCues.play(this, mob.location(), TragOulDeclarations.CUE_BLEED_DRIPS,
              FxArgs.builder().number("h", mob.height() * 0.6D).build(), FxPriority.TRAIL, player,
              (FxEmitter fx) -> fx.dustBurst(BLOOD, 4, 0.3D, 1F));
        }
      });
    }
  }

  /** A fading blood decal on the block under the player, held where it was laid; false where anchors do not exist. */
  private static boolean decal(PlayerRef player, long millis) {
    AnchorPort anchors = AnchorPort.current();
    if (!anchors.available()) {
      return false;
    }
    Loc at = player.location();
    String key = player.uuid() + ":" + at.blockX() + "," + at.blockY() + "," + at.blockZ();
    int ticks = (int) Math.max(1L, millis / 50L);
    FxCue cue = new FxCue(TragOulDeclarations.CUE_BLOOD_TRAIL, FxArgs.builder().integer("ticks", ticks).build());
    return anchors.place(at.add(0D, 0.05D, 0D), new AnchorSpec(TRAIL_CHANNEL, key, cue, ticks, false)).isPresent();
  }

  private List<LivingRef> standing(PlayerRef player, Trail trail) {
    List<LivingRef> mobs = new ArrayList<>();
    Set<UUID> seen = new HashSet<>();
    for (Point point : trail.points) {
      for (EntityRef entity : player.world().nearbyEntities(point.at().position(), 0.8D, 1D, 0.8D)) {
        if (entity instanceof LivingRef mob && !(mob instanceof PlayerRef) && !mob.isDead()
            && (mob.has(EntityTrait.ENEMY) || mob.has(EntityTrait.MONSTER)) && seen.add(mob.uuid())
            && mobs.size() < getConfig().maxMobs) {
          mobs.add(mob);
        }
      }
    }
    return mobs;
  }

  /** The run speed bonus Wind Up or Slipstream gives the player now, as a share of walking speed. */
  static double runBonus(PlayerRef player) {
    double bonus = 0D;
    AgilityWindUp windUp = PairAbility.owned(AgilityWindUp.ID, AgilityWindUp.class);
    if (windUp != null) {
      bonus = windUp.runRamp.bonus(player.uuid());
    }
    Slipstream stream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    if (stream != null) {
      bonus = Math.max(bonus, stream.runRamp.bonus(player.uuid()));
    }
    return bonus;
  }

  private record Point(Loc at, BlockPos block, long until) {
  }

  private record Standing(List<LivingRef> mobs) {
  }

  private static final class Trail {
    private final Deque<Point> points = new ArrayDeque<>();
    private long pulsedAt;

    private void prune(long now) {
      points.removeIf((Point point) -> point.until() < now);
    }

    private void mark(Loc at, long until, int maxPoints) {
      Point last = points.peekLast();
      BlockPos block = at.blockPos();
      if (last != null && last.block().equals(block)) {
        points.pollLast();
      }
      points.addLast(new Point(at, block, until));
      while (points.size() > Math.max(1, maxPoints)) {
        points.pollFirst();
      }
    }
  }

  @ConfigDescription("Sprinting fast leaves a blood trail that hurts hostile mobs standing on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health a hostile mob on the trail loses each second at levels 1, 2 and 3.", impact = "Higher values make the trail deadlier.")
    double[] damagePerSecondByLevel = {0.5D, 1D, 1.5D};
    @ConfigDoc(value = "How long each stretch of trail lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave a longer trail.")
    long[] trailMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Run speed bonus, as a share of walking speed, from which the trail starts; about half of Wind Up's top bonus.", impact = "Lower values bleed at slower sprints.")
    double minimumRunBonus = 0.15D;
    @ConfigDoc(value = "Most trail points kept per player.", impact = "Lower values cap the trail's length and its cost.")
    int maxPoints = 12;
    @ConfigDoc(value = "Most mobs the trail hurts each second.", impact = "Lower values cap work in large crowds.")
    int maxMobs = 8;
    @ConfigDoc(value = "Ticks after the trail first bleeds a mob in which further bleeding plays no new cue.", impact = "Higher values keep a long run quieter.")
    int quietTicks = 60;
  }
}
