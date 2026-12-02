package art.arcane.adapt.content.mutation.pairs.chronos;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.NameplatePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Golemancy, second ability: a Second Chance rewind takes your nearby golems back with you, to where they
 * stood at the mark and part of the health they had. Golems are sampled while you move, a few times a second.
 */
public final class RecallRoster extends RecallKit<RecallRoster.Config> {
  private static final Id CUE = Id.adapt("chronos/recall_roster");

  private static final int MAX_GOLEMS = 16;
  private static final int MAX_LEGS = 6;
  private static final int RUNES = 10;
  private static final int RUNE_STEPS = 8;
  private static final int RUNE_HOLD_TICKS = 40;
  private static final int LEG_TICKS = 2;
  private static final long KEEP_MILLIS = 8_000L;
  private final Map<UUID, Deque<Sample>> samples = new ConcurrentHashMap<>();

  public RecallRoster(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  private record Golem(MobRef body, Loc at, double health) {
  }

  private record Sample(long at, List<Golem> golems) {
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().healthByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    long now = System.currentTimeMillis();
    Deque<Sample> history = samples.get(player.uuid());
    if (history != null && !history.isEmpty() && now - history.peekLast().at() < getConfig().sampleIntervalMillis) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0) {
      sample(player, byLevel(getConfig().radiusByLevel, level), now);
    }
  }

  @Override
  protected void arrived(PlayerRef player, Recall recall) {
    fire(player, null, player.location(), false, recall);
  }

  @Override
  protected void forget(UUID player) {
    samples.remove(player);
  }

  @Override
  public Outcome run(BlockUse use) {
    Recall recall = context(Recall.class);
    Sample mark = recall == null ? null : sampleAt(use.player().uuid(), recall.markAt());
    if (mark == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    double share = byLevel(getConfig().healthByLevel, use.level());
    int moved = 0;
    for (Golem golem : mark.golems()) {
      MobRef body = golem.body();
      if (!body.isValid() || body.isDead() || !body.location().sameWorld(recall.departure())
          || body.location().distanceSquared(recall.departure()) > radius * radius) {
        continue;
      }
      moved++;
      List<Loc> trail = trail(player.uuid(), body, recall.markAt());
      AdaptApi.scheduler().runEntity(body, () -> walkBack(player, golem, share, trail, 0));
    }
    return moved > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /**
   * Plays the golem's own reverse, one sampled leg every {@link #LEG_TICKS} ticks from where it is now back toward the
   * mark, before the one teleport. Vanilla viewers see only the teleport and its burst, as before.
   */
  private void walkBack(PlayerRef player, Golem golem, double share, List<Loc> trail, int leg) {
    MobRef body = golem.body();
    if (!body.isValid() || body.isDead()) {
      return;
    }
    if (leg + 1 >= trail.size()) {
      rewind(player, golem, share);
      return;
    }
    Loc from = trail.get(leg);
    Loc to = trail.get(leg + 1);
    ChronosFidelity.accent(this, from.add(0D, 0.5D, 0D), ChronosCues.REWIND, ChronosCues.path(from, to), player);
    if (!AdaptApi.scheduler().runEntity(body, () -> walkBack(player, golem, share, trail, leg + 1), LEG_TICKS)) {
      rewind(player, golem, share);
    }
  }

  /** Where the golem stood in each sample since the mark, newest first, starting at where it is now. */
  private List<Loc> trail(UUID player, MobRef body, long markAt) {
    List<Loc> trail = new ArrayList<>();
    trail.add(body.location());
    Deque<Sample> history = samples.get(player);
    if (history == null) {
      return trail;
    }
    synchronized (history) {
      Iterator<Sample> newestFirst = history.descendingIterator();
      while (newestFirst.hasNext() && trail.size() < MAX_LEGS + 1) {
        Sample sample = newestFirst.next();
        if (sample.at() < markAt) {
          break;
        }
        for (Golem seen : sample.golems()) {
          if (seen.body().uuid().equals(body.uuid())) {
            Loc last = trail.get(trail.size() - 1);
            if (!seen.at().sameWorld(last) || seen.at().distanceSquared(last) > 0.25D) {
              trail.add(seen.at());
            }
            break;
          }
        }
      }
    }
    return trail;
  }

  private void rewind(PlayerRef player, Golem golem, double share) {
    MobRef body = golem.body();
    if (!body.isValid() || body.isDead()) {
      return;
    }
    double lost = golem.health() - body.health();
    double before = body.maxHealth() <= 0D ? 1D : body.health() / body.maxHealth();
    if (lost > 0D) {
      body.setHealth(Math.min(body.maxHealth(), body.health() + (lost * share)));
    }
    double filled = body.maxHealth() <= 0D ? 1D : body.health() / body.maxHealth();
    cue(body.location().add(0D, 1D, 0D), new FxCue(CUE, FxArgs.builder().number("health", filled)
        .number("height", body.height()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 16, 0.3D, 0.6D, 0.3D, 0.05D, 0D));
    ChronosFidelity.accent(this, body.location().add(0D, 0.5D, 0D), ChronosCues.REWIND,
        ChronosCues.path(body.location(), golem.at()), player);
    body.teleport(golem.at(), TeleportCause.PLUGIN);
    if (NameplatePort.current().available()) {
      refillRunes(player, body, before, filled, 0);
    }
  }

  /** The golem's runes fill back up to its restored health over a few steps, shown to its owner only. */
  private void refillRunes(PlayerRef player, MobRef body, double from, double to, int step) {
    if (!body.isValid() || body.isDead() || !player.isOnline()) {
      return;
    }
    double shown = from + ((to - from) * Math.min(1D, step / (double) RUNE_STEPS));
    int lit = (int) Math.round(Math.max(0D, Math.min(1D, shown)) * RUNES);
    String plate = TextFormat.AQUA + "\u16B1".repeat(lit) + TextFormat.DARK_GRAY + "\u16B1".repeat(RUNES - lit);
    NameplatePort.current().show(body, plate, List.of(player), step >= RUNE_STEPS ? RUNE_HOLD_TICKS : 0);
    if (step < RUNE_STEPS) {
      AdaptApi.scheduler().runEntity(body, () -> refillRunes(player, body, from, to, step + 1), 2L);
    }
  }

  private void sample(PlayerRef player, double radius, long now) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return;
    }
    Loc center = player.location();
    List<Golem> golems = new ArrayList<>();
    for (GolemHandle handle : registry.get().loadedOf(player.uuid())) {
      MobRef body = handle.entity();
      if (handle.isRetired() || handle.isDormant() || body == null || !body.isValid()) {
        continue;
      }
      Loc at = body.location();
      if (at.sameWorld(center) && at.distanceSquared(center) <= radius * radius) {
        golems.add(new Golem(body, at, body.health()));
        if (golems.size() >= MAX_GOLEMS) {
          break;
        }
      }
    }
    Deque<Sample> history = samples.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>());
    synchronized (history) {
      history.addLast(new Sample(now, List.copyOf(golems)));
      while (now - history.peekFirst().at() > KEEP_MILLIS) {
        history.removeFirst();
      }
    }
  }

  /** The last sample taken at or before {@code at}, or the oldest one when all are newer. */
  private Sample sampleAt(UUID player, long at) {
    Deque<Sample> history = samples.get(player);
    if (history == null) {
      return null;
    }
    synchronized (history) {
      Sample found = history.peekFirst();
      for (Sample sample : history) {
        if (sample.at() > at) {
          break;
        }
        found = sample;
      }
      return found;
    }
  }

  @ConfigDescription("A Second Chance rewind takes nearby golems back to where they stood with part of their lost health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you a golem may be to come back with you, in blocks, at levels 1, 2 and 3.", impact = "Higher values bring golems from farther away.")
    double[] radiusByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Share of the health a golem lost since the mark that it gets back, at levels 1, 2 and 3.", impact = "Higher values heal returning golems more; 1 restores all of it.")
    double[] healthByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How often your nearby golems are sampled while you move, in milliseconds.", impact = "Lower values return golems to a more exact spot at a small cost.")
    long sampleIntervalMillis = 500L;
  }
}
