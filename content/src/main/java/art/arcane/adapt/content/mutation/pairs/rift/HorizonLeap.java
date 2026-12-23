package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftPearls;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.ChunkStructures;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Rift leading Discovery, second ability: sneak and press Phase Step's blink while looking level and one long leap
 * carries you along your heading onto the surface. Omniscience tells you what waits at the landing while you sneak.
 */
public final class HorizonLeap extends PairAbility<HorizonLeap.Config> {
  private static final Id CUE = Id.adapt("rift/horizon_leap");
  private static final String PEARLS = "leap";
  private static final long MILLIS_PER_TICK = 50L;
  /** The client needs a moment to draw the far land the ring opens on. */
  private static final long LAND_CUE_TICKS = 5L;

  private final Map<UUID, Leap> pending = playerState();
  private final Map<UUID, Long> previewed = playerState();
  private Subscription intercept = Subscription.NONE;

  public HorizonLeap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    requires(PhaseStep.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    intercept.cancel();
    intercept = PhaseStep.intercept(getId(), new PhaseStep.Intercept() {
      @Override
      public boolean claims(PlayerRef p) {
        return pending.containsKey(p.uuid()) || ready(p);
      }

      @Override
      public PhaseStep.Outcome blink(PlayerRef p, Loc origin, @Nullable Loc aimed) {
        if (!pending.containsKey(p.uuid())) {
          if (!ready(p)) {
            return PhaseStep.Outcome.pass();
          }
          begin(p, origin);
        }
        return PhaseStep.Outcome.consumed();
      }
    });
  }

  @Override
  public void unregister() {
    intercept.cancel();
    intercept = Subscription.NONE;
    pending.clear();
    previewed.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pending.remove(e.player().uuid());
    previewed.remove(e.player().uuid());
  }

  /** The look at the landing, worked out once when the sneak starts. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking() || !ready(player)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Long last = previewed.get(player.uuid());
    if (last != null && now - last < getConfig().previewSpacingMillis) {
      return;
    }
    previewed.put(player.uuid(), now);
    Loc landing = column(player, player.location(), getActiveLevel(player));
    if (landing == null) {
      return;
    }
    landing.world().loadChunkAsync(landing.chunkX(), landing.chunkZ()).whenComplete((Void done, Throwable failure) -> {
      if (failure == null) {
        AdaptApi.scheduler().runAt(landing, () -> preview(player, landing));
      }
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!RiftPearls.payPlainPearls(this, player, PEARLS, getConfig().pearls)) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  private boolean ready(PlayerRef player) {
    return player.isSneaking() && getActiveLevel(player) > 0
        && Math.abs(player.eyeLocation().pitch()) <= getConfig().levelDegrees
        && RiftPearls.plainPearls(player) >= getConfig().pearls && readyToFire(player);
  }

  /** The column {@code range} blocks along the player's horizontal heading, at the player's height. */
  private @Nullable Loc column(PlayerRef player, Loc origin, int level) {
    Vec3 look = player.eyeLocation().direction();
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    if (flat.lengthSquared() < 1.0E-6D) {
      return null;
    }
    Vec3 step = flat.normalize().multiply(byLevel(getConfig().rangeByLevel, level));
    Loc column = origin.add(step.x(), 0D, step.z());
    return origin.world().isInsideBorder(column.position()) ? column : null;
  }

  private void begin(PlayerRef player, Loc origin) {
    int level = getActiveLevel(player);
    Loc column = column(player, origin, level);
    if (column == null) {
      return;
    }
    Leap leap = new Leap(UUID.randomUUID());
    pending.put(player.uuid(), leap);
    WorldRef world = column.world();
    CompletableFuture<Void> load = world.loadChunkAsync(column.chunkX(), column.chunkZ());
    load.whenComplete((Void done, Throwable failure) -> {
      if (failure != null || !AdaptApi.scheduler().runAt(column, () -> surface(player, leap, origin, column))) {
        AdaptApi.scheduler().runEntity(player, () -> giveUp(player, leap));
      }
    });
    AdaptApi.scheduler().runEntity(player, () -> giveUp(player, leap), getConfig().loadTimeoutMillis / MILLIS_PER_TICK);
  }

  private void giveUp(PlayerRef player, Leap leap) {
    if (pending.remove(player.uuid(), leap)) {
      HudStatus.show(player, TextFormat.GRAY + Text.key(key("failed")).resolve());
    }
  }

  /** Runs on the landing column's thread: finds the highest place to stand and hands the player to their own thread. */
  private void surface(PlayerRef player, Leap leap, Loc origin, Loc column) {
    if (pending.get(player.uuid()) != leap) {
      return;
    }
    Loc landing = standing(player, column);
    if (!AdaptApi.scheduler().runEntity(player, () -> land(player, leap, origin, landing))) {
      pending.remove(player.uuid(), leap);
    }
  }

  private @Nullable Loc standing(PlayerRef player, Loc column) {
    WorldRef world = column.world();
    int radius = Math.max(0, getConfig().landingSearch);
    List<int[]> offsets = new ArrayList<>();
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        offsets.add(new int[]{dx, dz});
      }
    }
    offsets.sort(Comparator.comparingInt((int[] o) -> o[0] * o[0] + o[1] * o[1]));
    for (int[] offset : offsets) {
      int x = column.blockX() + offset[0];
      int z = column.blockZ() + offset[1];
      int top = world.highestBlockY(x, z);
      BlockRef ground = world.blockAt(x, top, z);
      Loc feet = new Loc(world, x + 0.5D, top + 1D, z + 0.5D, column.yaw(), column.pitch());
      if (!ground.isPassable() && !ground.isLiquid() && RiftBlinkPath.isSafeDestination(feet, player.height())) {
        return feet;
      }
    }
    return null;
  }

  private void land(PlayerRef player, Leap leap, Loc origin, @Nullable Loc landing) {
    if (!pending.remove(player.uuid(), leap) || !player.isOnline() || player.isDead()) {
      return;
    }
    if (landing == null) {
      HudStatus.show(player, TextFormat.GRAY + Text.key(key("failed")).resolve());
      return;
    }
    Loc here = player.location();
    Loc admitted = RiftBlink.admitPredicted(this, player, here,
        landing.withRotation(here.yaw(), here.pitch()));
    if (admitted == null) {
      RiftBlink.fizzleFx(this, player);
      return;
    }
    departCue(here, player);
    RiftTeleports.phasing(player, admitted);
    CompletableFuture<Boolean> teleport = player.teleport(admitted, TeleportCause.PLUGIN);
    if (teleport == null) {
      return;
    }
    teleport.whenComplete((Boolean success, Throwable failure) -> {
      if (Boolean.TRUE.equals(success) && failure == null) {
        AdaptApi.scheduler().runEntity(player, () -> arrived(player, admitted));
      }
    });
  }

  private void arrived(PlayerRef player, Loc landing) {
    player.setFallDistance(0F);
    fire(player, null, landing, false);
    AdaptApi.scheduler().runEntity(player, () -> landCue(landing, player), LAND_CUE_TICKS);
  }

  private void departCue(Loc at, PlayerRef player) {
    FxArgs args = FxArgs.builder().flag("depart", true).build();
    cue(at, new FxCue(CUE, args), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.burst(Particles.REVERSE_PORTAL, 10, 0.4D)
          .chord(Sounds.ENTITY_ENDER_EYE_LAUNCH, 0.6F, 0.8F, Sounds.ENTITY_ENDERMAN_TELEPORT, 0.4F, 0.6F);
      RiftCues.riseRig(this, at, player, 6D);
    });
  }

  private void landCue(Loc at, PlayerRef player) {
    cue(at, FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.burst(Particles.END_ROD, 12, 0.5D).sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.3F);
      RiftCues.ringRig(this, at, player, 0.3D, 1.4D);
    });
  }

  /** The biome and the nearest structure at the landing, and whether the Atlas already holds it. */
  private void preview(PlayerRef player, Loc landing) {
    WorldRef world = landing.world();
    String biome = Format.capitalizeWords(world.blockAt(landing.blockX(), world.highestBlockY(landing.blockX(), landing.blockZ()),
        landing.blockZ()).biome().path().replace('_', ' '));
    int radius = (int) Math.ceil(getConfig().previewStructureRadius / 16D);
    List<GeneratedStructure> found = new CopyOnWriteArrayList<>();
    List<CompletableFuture<ChunkStructures>> reads = new ArrayList<>();
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        CompletableFuture<ChunkStructures> read = world.generatedStructures(landing.chunkX() + dx, landing.chunkZ() + dz);
        reads.add(read);
        read.thenAccept((ChunkStructures stored) -> {
          if (stored != null) {
            found.addAll(stored.starts());
          }
        });
      }
    }
    AtomicInteger left = new AtomicInteger(reads.size());
    Runnable done = () -> {
      if (left.decrementAndGet() == 0) {
        AdaptApi.scheduler().runEntity(player, () -> show(player, landing, biome, found));
      }
    };
    for (CompletableFuture<ChunkStructures> read : reads) {
      read.whenComplete((ChunkStructures stored, Throwable failure) -> done.run());
    }
  }

  private void show(PlayerRef player, Loc landing, String biome, List<GeneratedStructure> found) {
    if (!player.isOnline() || !player.isSneaking()) {
      return;
    }
    double limit = getConfig().previewStructureRadius;
    GeneratedStructure nearest = null;
    double best = Double.MAX_VALUE;
    for (GeneratedStructure structure : found) {
      double dx = (structure.bounds().minX() + structure.bounds().maxX()) / 2D - landing.x();
      double dz = (structure.bounds().minZ() + structure.bounds().maxZ()) / 2D - landing.z();
      double distance = Math.sqrt(dx * dx + dz * dz);
      if (distance <= limit && distance < best) {
        best = distance;
        nearest = structure;
      }
    }
    String line = TextFormat.LIGHT_PURPLE + Text.key(key("biome")).with("biome", biome).resolve();
    if (nearest != null) {
      String name = DiscoverySixthSense.structureName(nearest.structure(), nearest.type());
      String atlas = Text.key(key(known(player, landing, name, limit) ? "known" : "unknown")).resolve();
      line += TextFormat.GRAY + " | " + TextFormat.WHITE + Text.key(key("structure")).with("name", name)
          .with("distance", Math.round(best)).resolve() + TextFormat.GRAY + " (" + atlas + ")";
    }
    HudStatus.show(player, line);
  }

  private boolean known(PlayerRef player, Loc landing, String name, double limit) {
    Omniscience omniscience = owned(Omniscience.ID, Omniscience.class);
    if (omniscience == null) {
      return false;
    }
    for (Omniscience.Structure structure : omniscience.structures(player)) {
      double dx = structure.x() - landing.x();
      double dz = structure.z() - landing.z();
      if (structure.worldId().equals(landing.world().uid()) && structure.name().equals(name)
          && Math.sqrt(dx * dx + dz * dz) <= limit + 64D) {
        return true;
      }
    }
    return false;
  }

  private String key(String leaf) {
    return PairMessages.signatureKey(getSlot()) + "." + leaf;
  }

  private record Leap(UUID token) {
  }

  @ConfigDescription("Sneak and blink while looking level to leap far along your heading onto the surface.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the leap carries you at levels 1, 2 and 3, in blocks.", impact = "Higher values cross more ground in one leap.")
    double[] rangeByLevel = {192D, 320D, 512D};
    @ConfigDoc(value = "Plain ender pearls one leap costs, taken only after you land.", impact = "Higher values make each leap costlier.")
    int pearls = 3;
    @ConfigDoc(value = "How far from level your view may tilt for the leap to start, in degrees.", impact = "Higher values let you leap while looking more steeply up or down.")
    double levelDegrees = 20D;
    @ConfigDoc(value = "How long the landing chunk may take to load before the leap is dropped, in milliseconds.", impact = "Higher values wait longer for slow chunk loads; a dropped leap costs nothing.")
    long loadTimeoutMillis = 3_000L;
    @ConfigDoc(value = "Blocks around the target column searched for a safe place to stand.", impact = "Higher values find a landing in rougher ground but may land farther from the line.")
    int landingSearch = 3;
    @ConfigDoc(value = "Radius of the structure look at the landing, in blocks.", impact = "Higher values name structures farther from the landing.")
    double previewStructureRadius = 96D;
    @ConfigDoc(value = "Least time between two looks at the landing, in milliseconds.", impact = "Lower values load the landing chunk more often.")
    long previewSpacingMillis = 5_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{45_000L, 30_000L, 20_000L};
    }
  }
}
