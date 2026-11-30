package art.arcane.adapt.content.mutation.pairs.chronos;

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
import art.arcane.adapt.api.text.Format;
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
  private static final int MAX_GOLEMS = 16;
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
      AdaptApi.scheduler().runEntity(body, () -> rewind(player, golem, share));
    }
    return moved > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private void rewind(PlayerRef player, Golem golem, double share) {
    MobRef body = golem.body();
    if (!body.isValid() || body.isDead()) {
      return;
    }
    double lost = golem.health() - body.health();
    if (lost > 0D) {
      body.setHealth(Math.min(body.maxHealth(), body.health() + (lost * share)));
    }
    fx(body.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.REVERSE_PORTAL, 16, 0.3D, 0.6D, 0.3D, 0.05D, 0D);
    body.teleport(golem.at(), TeleportCause.PLUGIN);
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
