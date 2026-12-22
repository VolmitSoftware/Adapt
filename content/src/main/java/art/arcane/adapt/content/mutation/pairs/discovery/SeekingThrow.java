package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.adaptation.discovery.SpeciesBank;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Discovery leading Axes, third ability: a Worldsplitter throw curves toward the creature you just read, a kill of a
 * studied species refills the throw, and at level 3 the return strikes studied creatures beside its path.
 */
public final class SeekingThrow extends PairAbility<SeekingThrow.Config> {
  static final Id CUE = Id.adapt("discovery/seeking_throw");

  /** The creature each axe in flight seeks and the ticks it has turned so far, by axe. */
  private final Map<UUID, Seek> seeks = new ConcurrentHashMap<>();
  /** Each player's latest throw, by player. */
  private final Map<UUID, Throw> throwsByPlayer = playerState();
  private final List<Subscription> subscriptions;

  public SeekingThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(Worldsplitter.ID);
    AxeThrow.steer(getId(), new AxeThrow.Steer() {
      @Override
      public @Nullable EntityRef target(PlayerRef thrower, UUID axe) {
        return seekTarget(axe);
      }

      @Override
      public double degreesPerTick(PlayerRef thrower) {
        return getConfig().turnDegreesPerTick;
      }
    });
    subscriptions = List.of(
        Worldsplitter.onThrown(getId(), this::thrown),
        Worldsplitter.onHit(this::hit),
        Worldsplitter.onImpact(new Worldsplitter.ThrowListener() {
          @Override
          public void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
            Throw thrown = throwsByPlayer.get(owner.uuid());
            if (thrown != null) {
              thrown.impact = impact;
              seeks.remove(thrown.axe);
            }
          }
        }),
        Worldsplitter.extraReturnTargets(this::returnExtras));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(range(level), 0), 1);
    unlockLore(v, text("lore2"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  private void thrown(PlayerRef player, UUID axe, Vec3 direction, int sourceSlot) {
    int level = isRuntimeRegistered() ? getActiveLevel(player) : 0;
    if (level <= 0) {
      return;
    }
    throwsByPlayer.put(player.uuid(), new Throw(axe));
    LivingRef target = readTarget(player, level);
    if (target != null) {
      fire(player, target, target.location(), false, new Launch(axe, target));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Launch launch = context(Launch.class);
    if (launch == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int steps = seekTicks(use.level());
    seeks.put(launch.axe(), new Seek(launch.target(), steps, new AtomicInteger()));
    AxesKit.Launched flying = AxesKit.justThrown(player);
    if (flying != null && flying.id().equals(launch.axe())) {
      trail(player, flying.entity(), steps);
    }
    return Outcome.QUIET;
  }

  /** The newest creature the player read in the window that the axe may seek: a mob in range nobody else claims. */
  @Nullable LivingRef readTarget(PlayerRef player, int level) {
    double range = range(level);
    Loc at = player.location();
    for (LivingRef read : InsightReads.recent(player, getConfig().readWindowMillis)) {
      if (read instanceof PlayerRef || TargetRules.claimed(read) || !TargetRules.harmable(this, player, read)
          || !read.world().uid().equals(at.world().uid())
          || read.location().position().distanceSquared(at.position()) > range * range) {
        continue;
      }
      return read;
    }
    return null;
  }

  /** The creature the axe turns toward this tick, while its turning budget lasts. */
  private @Nullable EntityRef seekTarget(UUID axe) {
    Seek seek = seeks.get(axe);
    if (seek == null) {
      return null;
    }
    if (seek.turned().getAndIncrement() >= seek.steps() || !seek.target().isValid() || seek.target().isDead()) {
      seeks.remove(axe, seek);
      return null;
    }
    return seek.target();
  }

  private void hit(PlayerRef owner, LivingRef target, Worldsplitter.Phase phase, boolean killed) {
    if (!killed || !isRuntimeRegistered() || target instanceof PlayerRef || getActiveLevel(owner) <= 0) {
      return;
    }
    Throw thrown = throwsByPlayer.get(owner.uuid());
    if (thrown == null || thrown.refilled || !SpeciesBank.has(owner, target.type()) || Mutations.farmed(owner, target)) {
      return;
    }
    Worldsplitter splitter = PairAbility.owned(Worldsplitter.ID, Worldsplitter.class);
    if (splitter == null) {
      return;
    }
    thrown.refilled = true;
    AdaptApi.scheduler().runEntity(owner, () -> {
      splitter.clearCooldown(owner);
      refilled(owner);
    });
  }

  /** Level 3: studied creatures beside the line from the landing back to the thrower, up to the extra count. */
  private List<LivingRef> returnExtras(PlayerRef owner, List<LivingRef> path) {
    int level = isRuntimeRegistered() ? getActiveLevel(owner) : 0;
    Throw thrown = throwsByPlayer.get(owner.uuid());
    Loc impact = thrown == null ? null : thrown.impact;
    if (level < getConfig().returnExtraLevel || impact == null || !impact.world().uid().equals(owner.world().uid())) {
      return List.of();
    }
    Vec3 from = impact.position();
    Vec3 to = owner.location().position().add(0D, 1D, 0D);
    Vec3 middle = from.add(to).multiply(0.5D);
    double reach = to.subtract(from).length() * 0.5D + getConfig().returnReach;
    Set<UUID> struck = ConcurrentHashMap.newKeySet();
    for (LivingRef target : path) {
      struck.add(target.uuid());
    }
    List<LivingRef> extras = new ArrayList<>();
    for (LivingRef other : AxesKit.around(owner, new Loc(impact.world(), middle.x(), middle.y(), middle.z()), reach)) {
      if (!struck.contains(other.uuid()) && !(other instanceof PlayerRef) && !other.isDead() && !TargetRules.claimed(other)
          && TargetRules.harmable(this, owner, other) && SpeciesBank.has(owner, other.type())
          && distanceToLine(other.location().position(), from, to) <= getConfig().returnReach) {
        extras.add(other);
      }
    }
    extras.sort(Comparator.comparingDouble((LivingRef other) -> distanceToLine(other.location().position(), from, to)));
    return extras.size() > getConfig().returnExtra ? List.copyOf(extras.subList(0, getConfig().returnExtra)) : extras;
  }

  static double distanceToLine(Vec3 point, Vec3 from, Vec3 to) {
    Vec3 span = to.subtract(from);
    double length = span.lengthSquared();
    double t = length < 1.0E-9D ? 0D : Math.max(0D, Math.min(1D, point.subtract(from).dot(span) / length));
    return point.distance(from.add(span.multiply(t)));
  }

  /** The chalk trail behind the axe for the ticks it may turn. */
  private void trail(PlayerRef player, EntityRef axe, int ticks) {
    FxAttach trail = Fx.attach(this, axe, new FxCue(CUE, FxArgs.builder().integer("ticks", ticks).build()),
        FxKind.AESTHETIC, player);
    if (trail.active()) {
      AdaptApi.scheduler().runEntity(axe, trail::end, ticks, trail::end);
      return;
    }
    timeline(axe, FxKind.AESTHETIC, player)
        .duration(ticks)
        .priority(FxPriority.TRAIL)
        .cullRadius(40)
        .frame((f, tick, progress) -> f.particle(Particles.dust(SkillMaterial.DISCOVERY_GLINT, 0.5F), 1, 0D, 0D, 0D, 0D, 0D))
        .start();
  }

  /** A brass glint at the hand as the throw comes ready again. */
  private void refilled(PlayerRef player) {
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    cue(hand, new FxCue(CUE, FxArgs.builder().flag("ready", true).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.6F), 2, 0D, 0D, 0D, 0.05D, 0D)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.4F, 1.2F));
  }

  int seekTicks(int level) {
    double rate = Math.max(1.0E-3D, getConfig().turnDegreesPerTick);
    return Math.max(1, (int) Math.ceil(byLevel(getConfig().turnDegreesByLevel, level) / rate));
  }

  double range(int level) {
    return Math.max(0D, byLevel(getConfig().rangeByLevel, level));
  }

  @Override
  public void unregister() {
    AxeThrow.steer(getId(), null);
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    seeks.clear();
    super.unregister();
  }

  /** A throw leaving with a read creature to seek. */
  private record Launch(UUID axe, LivingRef target) {
  }

  /** What an axe seeks, how many ticks it may turn and how many it has. */
  private record Seek(LivingRef target, int steps, AtomicInteger turned) {
  }

  /** One throw: its axe, where it landed and whether a kill already refilled it. */
  private static final class Throw {
    final UUID axe;
    volatile @Nullable Loc impact;
    volatile boolean refilled;

    Throw(UUID axe) {
      this.axe = axe;
    }
  }

  @ConfigDescription("Your thrown axe curves toward the creature you are reading, and a killing throw on a studied species is ready again at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How recently you must have read a creature for the throw to seek it, in milliseconds.", impact = "Higher values let older reads steer the throw.")
    long readWindowMillis = 3000L;
    @ConfigDoc(value = "Farthest a read creature may be from you for the throw to seek it, in blocks, at levels 1, 2 and 3.", impact = "Higher values seek farther targets.")
    double[] rangeByLevel = {24D, 32D, 40D};
    @ConfigDoc(value = "Most degrees the axe turns over its flight at levels 1, 2 and 3.", impact = "Higher values catch targets that move farther aside.")
    double[] turnDegreesByLevel = {30D, 45D, 60D};
    @ConfigDoc(value = "Most degrees the axe turns in one tick.", impact = "Higher values turn sharper but spend the turn sooner.")
    double turnDegreesPerTick = 3D;
    @ConfigDoc(value = "Level from which the returning axe strikes studied creatures beside its path.", impact = "Lower values give the seeking return sooner.")
    int returnExtraLevel = 3;
    @ConfigDoc(value = "Most extra studied creatures the returning axe strikes.", impact = "Higher values clear more on the way back.")
    int returnExtra = 2;
    @ConfigDoc(value = "How far from the return line a studied creature may stand to be struck, in blocks.", impact = "Higher values widen the seeking return.")
    double returnReach = 3D;
  }
}
