package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Architect, second ability: your blood trail is chalked on the ground as marks only you see, which
 * stay readable after the mob turns a corner and fade a while after the trail ends.
 */
public final class ChalkedTrail extends PairAbility<ChalkedTrail.Config> {
  private final Map<UUID, Deque<Mark>> marks = playerState();

  public ChalkedTrail(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("white_dye"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lastsMillisByLevel, level), 0), 1);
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
        AdaptApi.scheduler().runEntity(player, () -> chalk(player));
      }
    }
  }

  private void chalk(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      marks.remove(player.uuid());
      return;
    }
    EntityRef prey = HunterKit.nearestTrailed(player);
    if (prey != null) {
      fire(player, null, prey.location(), false);
    }
    Deque<Mark> trail = marks.get(player.uuid());
    if (trail == null) {
      return;
    }
    long now = System.currentTimeMillis();
    trail.removeIf((Mark mark) -> mark.until() < now || !mark.at().sameWorld(player.location()));
    for (Mark mark : trail) {
      fx(mark.at(), FxPriority.AMBIENT, FxKind.FUNCTIONAL, player).particle(Particles.WHITE_ASH, 3, 0.2D, 0.02D, 0.2D, 0D, 0D);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    if (at == null) {
      return Outcome.MISSED;
    }
    Deque<Mark> trail = marks.computeIfAbsent(use.player().uuid(), (UUID ignored) -> new ArrayDeque<>());
    Mark last = trail.peekLast();
    if (last != null && last.at().sameWorld(at) && last.at().distanceSquared(at) < getConfig().spacing * getConfig().spacing) {
      return Outcome.MISSED;
    }
    trail.addLast(new Mark(at.add(0D, 0.1D, 0D), System.currentTimeMillis() + byLevel(getConfig().lastsMillisByLevel, use.level())));
    while (trail.size() > getConfig().maxMarks) {
      trail.removeFirst();
    }
    return Outcome.INSTANT;
  }

  /** How many chalk marks the player has down. */
  int marks(UUID player) {
    Deque<Mark> trail = marks.get(player);
    return trail == null ? 0 : trail.size();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    marks.remove(e.player().uuid());
  }

  private record Mark(Loc at, long until) {
  }

  @ConfigDescription("Your blood trail is chalked on the ground, and the marks last a while after the trail ends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long each chalk mark lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep old trails readable longer.")
    long[] lastsMillisByLevel = {30_000L, 45_000L, 60_000L};
    @ConfigDoc(value = "Least distance between two chalk marks, in blocks.", impact = "Lower values chalk a finer trail.")
    double spacing = 1.5D;
    @ConfigDoc(value = "Most chalk marks one player has down at once.", impact = "Lower values bound the particles drawn each second.")
    int maxMarks = 48;
  }
}
