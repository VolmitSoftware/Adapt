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
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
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
 * TragOul leading Agility, second ability: sprinting on Slipstream's speed leaves a trail of your blood. Hostile mobs,
 * and players where PvP is on, standing on it bleed, slow down and feed Crimson Tide.
 */
public final class BleedingPath extends PairAbility<BleedingPath.Config> {
  private static final long TICK_MILLIS = 250L;
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Rgb BLOOD = new Rgb(130, 0, 10);
  private static final Id TRAIL_CHANNEL = Id.adapt("tragoul/bleeding_path");

  private final Map<UUID, Trail> trails = new ConcurrentHashMap<>();

  public BleedingPath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_roots"));
    requires(Slipstream.ID, CrimsonTide.ID);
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

  /** Marks the ground behind a fast sprint and, every pulse, bleeds what stands on the trail. */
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
      boolean fresh = trail.mark(player.location(), now + millis, getConfig().maxPoints);
      decal(player, millis);
      if (fresh) {
        TragoulCues.play(this, player.location().add(0D, 0.1D, 0D), TragOulDeclarations.CUE_TRAIL_STEP,
            FxArgs.builder().integer("yaw", TragoulCues.headingYaw(player)).build(), FxPriority.TRAIL, player,
            (FxEmitter fx) -> fx.dustBurst(BLOOD, 3, 0.2D, 1F));
      }
    }
    if (trail.points.isEmpty()) {
      trails.remove(player.uuid());
      return;
    }
    if (now - trail.pulsedAt < getConfig().pulseMillis) {
      return;
    }
    trail.pulsedAt = now;
    List<LivingRef> standing = standing(player, trail);
    if (standing.isEmpty()) {
      return;
    }
    fire(player, null, player.location(), false, new Standing(standing));
  }

  @Override
  public Outcome run(BlockUse use) {
    Standing standing = context(Standing.class);
    PlayerRef player = use.player();
    if (standing == null || standing.targets().isEmpty()) {
      return Outcome.MISSED;
    }
    bleed(player, use.level(), standing.targets());
    return Outcome.QUIET;
  }

  @Override
  public void unregister() {
    trails.clear();
    super.unregister();
  }

  private void bleed(PlayerRef player, int level, List<LivingRef> targets) {
    double damage = byLevel(getConfig().damagePerSecondByLevel, level) * getConfig().pulseMillis / 1000D;
    int slowTicks = getConfig().slownessTicks;
    for (LivingRef target : targets) {
      boolean human = target instanceof PlayerRef;
      double dealt = human ? damage * getConfig().playerShare : damage;
      boolean farmed = Mutations.farmed(player, target);
      AdaptApi.scheduler().runEntity(target, () -> {
        if (!target.isValid() || target.isDead() || !TargetRules.harmable(this, player, target)) {
          return;
        }
        double before = target.health();
        PeriodicDamage.pulse(target, () -> AbilityDamage.dealAs(target, dealt, MAGIC, player));
        double lost = Math.max(0D, before - (target.isDead() ? 0D : target.health()));
        target.addEffect(EffectInstance.of(SLOWNESS, slowTicks, 0).withAmbient(true));
        TragoulCues.play(this, target.location(), TragOulDeclarations.CUE_BLEED_DRIPS,
            FxArgs.builder().number("h", target.height() * 0.6D).build(), FxPriority.TRAIL, player,
            (FxEmitter fx) -> fx.dustBurst(BLOOD, 4, 0.3D, 1F)
                .sound(Id.minecraft("block.honey_block.step"), 0.15F, 0.8F));
        feed(player, lost, farmed);
      });
    }
  }

  /** Crimson Tide's siphon share of what the trail took, which the siphon itself skips because it is ability damage. */
  private void feed(PlayerRef player, double lost, boolean farmed) {
    CrimsonTide tide = PairAbility.owned(CrimsonTide.ID, CrimsonTide.class);
    int tideLevel = tide == null ? 0 : tide.getActiveLevel(player);
    if (tideLevel > 0 && lost > 0D && !farmed) {
      AdaptApi.scheduler().runEntity(player, () -> tide.siphon(player, lost * tide.getHealPercent(tideLevel), false));
    }
  }

  /** A fading blood decal on the block under the player, held where it was laid, where anchors exist. */
  private static void decal(PlayerRef player, long millis) {
    AnchorPort anchors = AnchorPort.current();
    if (!anchors.available()) {
      return;
    }
    Loc at = player.location();
    String key = player.uuid() + ":" + at.blockX() + "," + at.blockY() + "," + at.blockZ();
    int ticks = (int) Math.max(1L, millis / 50L);
    FxCue cue = new FxCue(TragOulDeclarations.CUE_BLOOD_TRAIL, FxArgs.builder().integer("ticks", ticks).build());
    anchors.place(at.add(0D, 0.05D, 0D), new AnchorSpec(TRAIL_CHANNEL, key, cue, ticks, false));
  }

  private List<LivingRef> standing(PlayerRef player, Trail trail) {
    List<LivingRef> found = new ArrayList<>();
    Set<UUID> seen = new HashSet<>();
    for (Point point : trail.points) {
      for (EntityRef entity : player.world().nearbyEntities(point.at().position(), 0.8D, 1D, 0.8D)) {
        if (found.size() < getConfig().maxTargets && entity instanceof LivingRef target && !entity.uuid().equals(player.uuid())
            && !target.isDead() && (target instanceof PlayerRef || target.has(EntityTrait.ENEMY) || target.has(EntityTrait.MONSTER))
            && seen.add(target.uuid())) {
          found.add(target);
        }
      }
    }
    return found;
  }

  /** The run speed bonus Slipstream gives the player now, as a share of walking speed. */
  static double runBonus(PlayerRef player) {
    Slipstream stream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    return stream == null ? 0D : stream.bonus(player);
  }

  private record Point(Loc at, BlockPos block, long until) {
  }

  private record Standing(List<LivingRef> targets) {
  }

  private static final class Trail {
    private final Deque<Point> points = new ArrayDeque<>();
    private long pulsedAt;

    private void prune(long now) {
      points.removeIf((Point point) -> point.until() < now);
    }

    /** Marks the step; true when it is on a block the trail did not end on. */
    private boolean mark(Loc at, long until, int maxPoints) {
      Point last = points.peekLast();
      BlockPos block = at.blockPos();
      boolean fresh = last == null || !last.block().equals(block);
      if (!fresh) {
        points.pollLast();
      }
      points.addLast(new Point(at, block, until));
      while (points.size() > Math.max(1, maxPoints)) {
        points.pollFirst();
      }
      return fresh;
    }
  }

  @ConfigDescription("Sprinting on Slipstream's speed leaves a blood trail that bleeds and slows what stands on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor-ignoring health a creature on the trail loses each second at levels 1, 2 and 3.", impact = "Higher values make the trail deadlier.")
    double[] damagePerSecondByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How long each stretch of trail lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave a longer trail.")
    long[] trailMillisByLevel = {4_000L, 5_000L, 6_000L};
    @ConfigDoc(value = "Slipstream run bonus, as a share of walking speed, from which the trail starts.", impact = "Lower values bleed at slower sprints.")
    double minimumRunBonus = 0.15D;
    @ConfigDoc(value = "Most trail points kept per player.", impact = "Lower values cap the trail's length and its cost.")
    int maxPoints = 24;
    @ConfigDoc(value = "Most creatures the trail hurts at once.", impact = "Lower values cap work in large crowds.")
    int maxTargets = 10;
    @ConfigDoc(value = "Milliseconds between bleed pulses.", impact = "Lower values bleed in smaller, more frequent steps.")
    long pulseMillis = 500L;
    @ConfigDoc(value = "Share of the bleed a player takes.", impact = "Higher values make the trail hurt players more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Ticks the Slowness I from a pulse lasts, so it ends soon after leaving the trail.", impact = "Higher values keep chasers slowed longer.")
    int slownessTicks = 14;
  }
}
