package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Chronos, second ability: a hit that drops you below half health sets a mark from just before it
 * landed; your next Second Chance rewind, the upgrade that stands in for Rewind, takes you back there with that health,
 * whether the Chronos trigger came from the vanilla gesture or its own key.
 */
public final class HuntedMark extends PairAbility<HuntedMark.Config> {
  private static final long SAMPLE_MILLIS = 500L;
  private final Map<UUID, Deque<Sample>> history = playerState();
  private final Map<UUID, Mark> marks = playerState();
  private Subscription recallHook = Subscription.NONE;

  public HuntedMark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
    setInterval(SAMPLE_MILLIS);
    requires(SecondChance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().backMillisByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> sample(player));
      }
    }
  }

  void sample(PlayerRef player) {
    Deque<Sample> samples = history.computeIfAbsent(player.uuid(), (UUID ignored) -> new ArrayDeque<>());
    samples.addLast(new Sample(player.location(), player.health(), System.currentTimeMillis()));
    long keep = byLevel(getConfig().backMillisByLevel, 3) / SAMPLE_MILLIS + 2;
    while (samples.size() > keep) {
      samples.removeFirst();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && player.health() - e.finalDamage() > 0D
        && player.health() - e.finalDamage() < player.maxHealth() / 2D && HunterKit.level(player, SecondChance.ID) > 0) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Deque<Sample> samples = history.get(use.player().uuid());
    if (samples == null || samples.isEmpty()) {
      return Outcome.MISSED;
    }
    long wanted = System.currentTimeMillis() - byLevel(getConfig().backMillisByLevel, use.level());
    Sample chosen = samples.peekFirst();
    for (Sample sample : samples) {
      if (sample.at() <= wanted) {
        chosen = sample;
      }
    }
    marks.put(use.player().uuid(), new Mark(chosen.where(), chosen.health(), System.currentTimeMillis() + getConfig().markMillis));
    MarkPort ghosts = MarkPort.current();
    if (ghosts.renders(use.player())) {
      ghosts.box(HunterFidelity.MARKS, "hunted-mark", use.player(), chosen.where().add(-0.3D, 0D, -0.3D),
          new Vec3(0.6D, 1.8D, 0.6D), new MarkStyle(new Rgb(150, 200, 255), 0.35F, 1.5F, true, true),
          (int) (getConfig().markMillis / 50L));
    }
    return Outcome.INSTANT;
  }

  @Override
  protected void onRuntimeActivated() {
    recallHook = SecondChance.REWINDS.takeover(this, this::recall);
  }

  @Override
  public void unregister() {
    recallHook.cancel();
    super.unregister();
  }

  /** Takes a triggered Second Chance rewind back to the live mark instead. */
  boolean recall(PlayerRef player) {
    Mark mark = marks.get(player.uuid());
    if (mark == null || mark.until() < System.currentTimeMillis() || HunterKit.level(player, SecondChance.ID) <= 0
        || !mark.where().sameWorld(player.location())) {
      return false;
    }
    marks.remove(player.uuid());
    Vec3 left = player.location().add(0D, 1D, 0D).position();
    player.teleport(mark.where(), TeleportCause.PLUGIN);
    player.setHealth(Math.min(player.maxHealth(), Math.max(player.health(), mark.health())));
    cue(mark.where().add(0D, 1D, 0D), new FxCue(HunterPairCues.HUNTED_MARK, FxArgs.builder().vector("from", left).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.REVERSE_PORTAL, 12, 0.4D));
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    history.remove(e.player().uuid());
    marks.remove(e.player().uuid());
  }

  private record Sample(Loc where, double health, long at) {
  }

  private record Mark(Loc where, double health, long until) {
  }

  @ConfigDescription("A heavy hit marks where you stood just before; your next Second Chance rewind returns you there.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far back the mark reaches at levels 1, 2 and 3, in milliseconds.", impact = "Higher values return you to an older, safer spot.")
    long[] backMillisByLevel = {1_000L, 2_000L, 3_000L};
    @ConfigDoc(value = "How long the mark waits for your rewind, in milliseconds.", impact = "Higher values keep the mark longer.")
    long markMillis = 30_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{90_000L, 70_000L, 50_000L};
    }
  }
}
