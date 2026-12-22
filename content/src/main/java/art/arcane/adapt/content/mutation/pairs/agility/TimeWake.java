package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasis;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Chronos, first ability: an air dash leaves a frozen wake along its path. The wake is a chain of
 * Frozen Moment fields, so it slows and grounds mobs, hangs enemy shots, softens what stands in it under Frozen
 * Moment's no-stack rule, and lets a melee hit root under Frozen Moment's once-per-3-s rule.
 */
public final class TimeWake extends PairAbility<TimeWake.Config> {
  private static final Id CUE = Id.adapt("agility/time_wake");
  private static final Id OWNER = Id.adapt("agility/time_wake");
  private final Map<UUID, Sweep> sweeping = playerState();
  private final Map<UUID, Deque<Wake>> wakes = playerState();
  private final Map<UUID, Long> rootReadyAt = new ConcurrentHashMap<>();

  public TimeWake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_cluster"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    AgilityDash.onDash(OWNER, this::dashed);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().widthByLevel, level), 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    if (!isRuntimeRegistered() || getActiveLevel(player) <= 0 || !readyToFire(player)) {
      return;
    }
    List<Loc> path = new ArrayList<>();
    path.add(player.location());
    Sweep sweep = new Sweep(player, path);
    sweeping.put(player.uuid(), sweep);
    AdaptApi.scheduler().runEntity(player, () -> sample(sweep), 1L);
  }

  /** Records where the dash carries the player each tick, up to the path cap, then lays the wake along it. */
  private void sample(Sweep sweep) {
    PlayerRef player = sweep.player;
    if (sweeping.get(player.uuid()) != sweep) {
      return;
    }
    Loc last = sweep.path.get(sweep.path.size() - 1);
    Loc here = player.location();
    boolean same = player.isOnline() && !player.isDead() && here.sameWorld(last);
    if (same) {
      double step = Math.sqrt(here.distanceSquared(last));
      double room = getConfig().maxPathBlocks - sweep.length;
      if (step > 1.0E-3D && room > 0D) {
        Vec3 delta = here.position().subtract(last.position());
        sweep.path.add(step > room ? last.withPosition(last.position().add(delta.multiply(room / step))) : here);
        sweep.length += Math.min(step, room);
      }
    }
    sweep.ticks++;
    if (same && sweep.ticks < getConfig().sampleTicks && sweep.length < getConfig().maxPathBlocks
        && !player.isOnGround()) {
      AdaptApi.scheduler().runEntity(player, () -> sample(sweep), 1L);
      return;
    }
    sweeping.remove(player.uuid(), sweep);
    if (same) {
      fire(player, null, sweep.path.get(0), false, new Path(List.copyOf(sweep.path)));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Path path = context(Path.class);
    FrozenMoment moment = PairAbility.owned(FrozenMoment.ID, FrozenMoment.class);
    PlayerRef player = use.player();
    if (path == null || moment == null) {
      return Outcome.MISSED;
    }
    List<Loc> centers = new ArrayList<>();
    for (Loc sample : path.points()) {
      if (!canInteract(player, sample)) {
        break;
      }
      centers.add(grounded(sample));
    }
    if (centers.isEmpty()) {
      return Outcome.MISSED;
    }
    double width = byLevel(getConfig().widthByLevel, use.level());
    // The centre line sits at body height, so the sphere must reach half the width at the feet.
    double radius = Math.hypot(width / 2D, getConfig().bodyLift);
    long ticks = byLevel(getConfig().ticksByLevel, use.level());
    long now = System.currentTimeMillis();
    Deque<Wake> standing = wakes.computeIfAbsent(player.uuid(), (UUID ignored) -> new ArrayDeque<>());
    standing.removeIf((Wake wake) -> wake.expiresAt() <= now);
    while (standing.size() >= getConfig().maxWakes) {
      retire(moment, standing.pollFirst());
    }
    List<ChronosStasis.StasisBubble> opened = moment.stasis.openPath(player, centers, radius, now, now + ticks * 50L);
    if (opened.isEmpty() && !standing.isEmpty()) {
      retire(moment, standing.pollFirst());
      opened = moment.stasis.openPath(player, centers, radius, now, now + ticks * 50L);
    }
    if (opened.isEmpty()) {
      return Outcome.MISSED;
    }
    standing.addLast(new Wake(opened, now + ticks * 50L));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    addStat(player, "agility.time-wake.wakes", 1);
    Loc from = centers.get(0);
    Vec3 span = centers.get(centers.size() - 1).position().subtract(from.position());
    FxCue cue = new FxCue(CUE, FxArgs.builder().number("dx", span.x()).number("dy", span.y()).number("dz", span.z())
        .number("width", width).integer("ticks", (int) ticks).build());
    cue(from, cue, FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .line(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.8F), span.x(), span.y(), span.z(),
            Math.max(2, (int) Math.ceil(span.length() * 2D)))
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.7F, 0.7F));
    return Outcome.QUIET;
  }

  /**
   * Frozen Moment roots only for players who hold it, so a runner without it gets the same root from their own wake,
   * once per target every {@link Config#rootCooldownMillis}.
   */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e);
    FrozenMoment moment = combat == null ? null : PairAbility.owned(FrozenMoment.ID, FrozenMoment.class);
    long now = System.currentTimeMillis();
    if (moment == null || moment.getActiveLevel(combat.attacker()) > 0
        || !moment.insideOwnField(combat.attacker(), combat.target())
        || rootReadyAt.getOrDefault(combat.target().uuid(), 0L) > now) {
      return;
    }
    rootReadyAt.values().removeIf((Long readyAt) -> readyAt <= now);
    rootReadyAt.put(combat.target().uuid(), now + getConfig().rootCooldownMillis);
    ChronosRoot.root(combat.target(), getConfig().rootTicks, getConfig().rootAmplifier);
    ChronosStasisField.freezeFx(this, combat.target().location(), combat.attacker(), StoppedTime.FROZEN);
  }

  /** The path sample lowered onto the ground below it when the ground is close, lifted to body height. */
  private Loc grounded(Loc sample) {
    int x = (int) Math.floor(sample.x());
    int z = (int) Math.floor(sample.z());
    int top = (int) Math.floor(sample.y());
    for (int down = 0; down <= getConfig().groundReach; down++) {
      BlockRef block = sample.world().blockAt(x, top - down - 1, z);
      if (!block.isPassable()) {
        return sample.withPosition(new Vec3(sample.x(), top - down + getConfig().bodyLift, sample.z()));
      }
    }
    return sample.add(0D, getConfig().bodyLift, 0D);
  }

  private static void retire(FrozenMoment moment, Wake wake) {
    if (wake != null) {
      for (ChronosStasis.StasisBubble bubble : wake.bubbles()) {
        moment.stasis.retire(bubble);
      }
    }
  }

  private static final class Sweep {
    private final PlayerRef player;
    private final List<Loc> path;
    private double length;
    private int ticks;

    private Sweep(PlayerRef player, List<Loc> path) {
      this.player = player;
      this.path = path;
    }
  }

  private record Path(List<Loc> points) {
  }

  private record Wake(List<ChronosStasis.StasisBubble> bubbles, long expiresAt) {
  }

  @ConfigDescription("Air dashes leave a frozen wake along their path that works like a Frozen Moment field.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the wake at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of what the dash passes.")
    double[] widthByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "How long a wake stands at levels 1, 2 and 3, in ticks.", impact = "Higher values hold the trap longer.")
    long[] ticksByLevel = {80L, 100L, 120L};
    @ConfigDoc(value = "Most wakes one player has standing; the oldest closes for a new one.", impact = "Higher values leave more trails at once.")
    int maxWakes = 2;
    @ConfigDoc(value = "Longest dash path a wake follows, in blocks.", impact = "Higher values lay longer wakes.")
    double maxPathBlocks = 12D;
    @ConfigDoc(value = "Ticks the dash path is followed before the wake is laid.", impact = "Higher values follow longer dashes.")
    int sampleTicks = 10;
    @ConfigDoc(value = "Blocks below the dash path searched for ground to sit the wake on.", impact = "Higher values keep high dashes reaching the ground.")
    int groundReach = 3;
    @ConfigDoc(value = "Height above the ground of the wake's centre line, in blocks.", impact = "Higher values reach taller mobs and higher shots.")
    double bodyLift = 0.9D;
    @ConfigDoc(value = "Root from a melee hit in the wake, in ticks, when you do not hold Frozen Moment.", impact = "Higher values hold the target longer.")
    int rootTicks = 40;
    @ConfigDoc(value = "Slowness amplifier of that root.", impact = "Higher values make the root firmer.")
    int rootAmplifier = 6;
    @ConfigDoc(value = "Time before the same target can be rooted again, in milliseconds.", impact = "Lower values allow chaining roots.")
    long rootCooldownMillis = 3_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
