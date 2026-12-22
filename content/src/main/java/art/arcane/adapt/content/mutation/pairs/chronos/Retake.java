package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewindTrail;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Agility, second ability: swap hands in the air soon after leaving the ground and you are back on the
 * block you jumped from, facing as you did, with Slipstream's speed kept and no fall to pay.
 */
public final class Retake extends PairAbility<Retake.Config> {
  static final Id CUE = Id.adapt("chronos/retake");
  static final Id EDGE_CUE = Id.adapt("chronos/retake_edge");
  private static final int TRAIL_POINTS = 4;
  private static final double FLOOR_PROBE = 0.05D;

  private final Map<UUID, Loc> standing = new ConcurrentHashMap<>();
  private final Map<UUID, Takeoff> takeoffs = new ConcurrentHashMap<>();

  public Retake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("powered_rail"));
  }

  /** Where this airtime began, when, the path flown since, and the afterimage standing there. */
  private record Takeoff(Loc edge, long at, ChronosRewindTrail path, FxAttach image) {
    void end() {
      image.end();
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(windowMillis(level), 1), 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
  }

  private long windowMillis(int level) {
    return Math.max(0L, byLevel(getConfig().windowMillisByLevel, level));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (RecentStep.grounded(player)) {
      if (!takeoffs.isEmpty()) {
        drop(player.uuid());
      }
      if (getActiveLevel(player) > 0) {
        standing.put(player.uuid(), e.to() == null ? player.location() : e.to());
      }
      return;
    }
    Takeoff takeoff = takeoffs.get(player.uuid());
    long now = AdaptApi.clock().millis();
    if (takeoff != null) {
      if (now - takeoff.at() > windowMillis(getActiveLevel(player))) {
        drop(player.uuid());
      } else {
        Loc at = player.location();
        takeoff.path().record(new ChronosRewindTrail.Sample(now, at.world().key().toString(), at.x(), at.y(), at.z(),
            at.yaw(), at.pitch(), 0D), windowMillis(getActiveLevel(player)));
      }
      return;
    }
    Loc edge = standing.remove(player.uuid());
    if (edge == null || !mayRetake(player) || getActiveLevel(player) <= 0) {
      return;
    }
    FxAttach image = Fx.attach(this, player, new FxCue(EDGE_CUE, FxArgs.builder().vector("edge", edge.position()).build()), FxKind.AESTHETIC, player);
    ChronosRewindTrail path = new ChronosRewindTrail();
    path.record(new ChronosRewindTrail.Sample(now, edge.world().key().toString(), edge.x(), edge.y(), edge.z(),
        edge.yaw(), edge.pitch(), 0D), windowMillis(getActiveLevel(player)));
    takeoffs.put(player.uuid(), new Takeoff(edge, now, path, image));
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || player.isSneaking() || takeoffs.isEmpty() || RecentStep.grounded(player)) {
      return;
    }
    Takeoff takeoff = takeoffs.get(player.uuid());
    int level = getActiveLevel(player);
    if (takeoff == null || level <= 0 || !mayRetake(player)
        || AdaptApi.clock().millis() - takeoff.at() > windowMillis(level)) {
      return;
    }
    if (fire(player, null, takeoff.edge(), false, takeoff)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Takeoff takeoff = context(Takeoff.class);
    PlayerRef player = use.player();
    if (takeoff == null || takeoffs.get(player.uuid()) != takeoff) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    Loc edge = takeoff.edge();
    if (!edge.sameWorld(from) || !RiftBlinkPath.isSafeDestination(edge, player.height())
        || !edge.world().blockAt(edge.add(0D, -FLOOR_PROBE, 0D)).isSolid()) {
      return Outcome.MISSED;
    }
    List<Vec3> path = takeoff.path().reversePath(from.position(), AdaptApi.clock().millis(), TRAIL_POINTS);
    drop(player.uuid());
    if (!SafeTeleport.moveEntity(this, player, player, edge)) {
      return Outcome.MISSED;
    }
    player.setFallDistance(0F);
    Skyrunner skyrunner = owned(Skyrunner.ID, Skyrunner.class);
    int skyLevel = skyrunner == null || !skyrunner.isEnabled() ? 0 : skyrunner.getActiveLevel(player);
    if (skyLevel > 0) {
      int full = skyrunner.getMidAirCharges(skyLevel);
      skyrunner.setCharges(player, full, full);
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    arrive(player, edge, path);
    return Outcome.QUIET;
  }

  /** The image and the runner merge at the edge in a reverse swirl, with the way back drawn in brass. */
  private void arrive(PlayerRef player, Loc edge, List<Vec3> path) {
    Vec3 home = edge.position();
    Vec3 fell = path.isEmpty() ? home : path.get(0);
    Vec3 middle = path.size() > 2 ? path.get(1) : fell;
    Vec3 near = path.size() > 3 ? path.get(2) : middle;
    FxArgs args = FxArgs.builder()
        .vector("from", fell.subtract(home))
        .vector("middle", middle.subtract(home))
        .vector("near", near.subtract(home))
        .build();
    cue(edge, new FxCue(CUE, args), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.CLOUD, 8, 0D, 0.9D, 0D, 0.35D, -0.03D)
        .particle(Particles.dust(SkillMaterial.CHRONOS_AMETHYST, 0.7F), 6, 0D, 1D, 0D, 0.4D, 0D)
        .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), 3, 0D, 0.2D, 0D, 0.2D, 0D)
        .sound(Sounds.BLOCK_AMETHYST_CLUSTER_BREAK, 0.35F, 1.1F)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 0.7F));
    ChronosCues.packCard(this, edge.add(0D, 0.05D, 0D), player, PackLook.TIME_HAND, SkillMaterial.CHRONOS_BRASS, 0.7D,
        Quat.IDENTITY, 8);
  }

  /** On foot in survival or adventure: no flight, glide, swim or ride. */
  private static boolean mayRetake(PlayerRef player) {
    GameMode mode = player.gameMode();
    return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !player.isFlying() && !player.isGliding()
        && !player.isSwimming() && player.vehicle() == null;
  }

  private void drop(UUID player) {
    Takeoff takeoff = takeoffs.remove(player);
    if (takeoff != null) {
      takeoff.end();
    }
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    drop(e.player().uuid());
    standing.remove(e.player().uuid());
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    drop(e.player().uuid());
    standing.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    drop(e.player().uuid());
    standing.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (UUID player : List.copyOf(takeoffs.keySet())) {
      drop(player);
    }
    standing.clear();
    super.unregister();
  }

  @ConfigDescription("Swap hands in the air to return to the block you jumped from, keeping your Slipstream speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after leaving the ground the return still works, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values rescue longer falls.")
    long[] windowMillisByLevel = {4000L, 5000L, 6000L};

    public Config() {
      cooldownMillisByLevel = new long[]{10000L, 7000L, 5000L};
    }
  }
}
