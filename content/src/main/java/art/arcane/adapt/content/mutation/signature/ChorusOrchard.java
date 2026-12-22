package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.chronos.ChronosServerSnap;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerHarvestBlockEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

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
 * Rift leading Herbalism, first ability: each mature crop or chorus stem you harvest grows the living chorus flowers
 * on nearby plants one step, recorded as forced growth, and chorus fruit sends you to the spot you look at instead of
 * a random one.
 */
public final class ChorusOrchard extends Signature<ChorusOrchard.Config> implements HarvestMoon.SweepHook {
  private static final Id CHORUS_FRUIT = Id.minecraft("chorus_fruit");
  private static final Id CHORUS_FLOWER = Id.minecraft("chorus_flower");
  private static final Id CHORUS_PLANT = Id.minecraft("chorus_plant");
  private static final Id END_STONE = Id.minecraft("end_stone");
  private static final int LAST_AGE = 5;
  private static final int PLANT_CAP = 64;
  private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};

  private final Map<UUID, PlayerTeleportEvent> eating = new ConcurrentHashMap<>();
  /** The plant being cut while its harvest ripens the others; its own flowers collapse with it and are skipped. */
  private final Map<UUID, Set<BlockPos>> cutting = new ConcurrentHashMap<>();
  private final Cooldowns aimed = cooldowns();
  private final Cooldowns ripened = cooldowns();
  /** The chorus jump as a predicted blink the client covers at once; the server confirms it in place. */
  private final ChronosServerSnap snap = new ChronosServerSnap(RiftDeclarations.KERNEL_SNAP,
      (PlayerRef player, MotionResult result) -> {
      });

  public ChorusOrchard(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("chorus_flower"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(range(level), 0), 1);
    statLore(v, flowersPerHarvest(level), 2);
  }

  @Override
  public long cooldownMillis(int level) {
    return 0L;
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    long cooldown = Math.max(0L, getConfig().aimCooldownMillis);
    if (e.cause() != TeleportCause.CHORUS_FRUIT || getActiveLevel(player) <= 0
        || !aimed.isReady(player.uuid(), cooldown)) {
      return;
    }
    eating.put(player.uuid(), e);
    try {
      if (fire(player, null, player.location(), false)) {
        aimed.mark(player.uuid(), cooldown);
      }
    } finally {
      eating.remove(player.uuid());
    }
  }

  /** Starting to eat a chorus fruit shows the owner a ghost of themselves where the fruit will put them. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    InteractAction action = e.action();
    if ((action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK) || e.hand() == null
        || !CHORUS_FRUIT.equals(player.inventory().hand(e.hand()).type()) || !MarkPort.current().renders(player)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !aimed.isReady(player.uuid(), Math.max(0L, getConfig().aimCooldownMillis))) {
      return;
    }
    Loc landing = landing(player, level);
    if (landing != null) {
      double width = player.width();
      MarkPort.current().box(RiftFidelity.MARKS, "chorus-" + player.uuid(), player,
          landing.add(-width / 2D, 0D, -width / 2D), new Vec3(width, player.height(), width),
          MarkStyle.outline(RiftFidelity.RIFT).filled(0.25F), 36);
    }
  }

  private @Nullable Loc landing(PlayerRef player, int level) {
    return RiftBlinkPath.find(player, player.eyeLocation().direction(), new RiftBlinkPath.Shape(range(level), 1.5D,
        (double vertical) -> false, RiftBlink.Targeting.DISTANCE, RiftBlink.Landing.SERVER, 3, 0));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.protectionProbe()) {
      harvested(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerHarvestBlockEvent e) {
    harvested(e.player(), e.harvestedBlock());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    eating.remove(e.player().uuid());
    snap.forget(e.player().uuid());
  }

  @Override
  public boolean takesProduce(PlayerRef p) {
    return false;
  }

  @Override
  public List<ItemRef> swept(PlayerRef p, BlockRef target, boolean farmed, List<ItemRef> produce) {
    if (getActiveLevel(p) > 0) {
      ripen(p, target, farmed);
    }
    return produce;
  }

  private void harvested(PlayerRef player, BlockRef crop) {
    if (crop == null || getActiveLevel(player) <= 0) {
      return;
    }
    if (crop.type().equals(CHORUS_PLANT)) {
      cutting.put(player.uuid(), connected(crop));
      try {
        ripen(player, crop, Mutations.farmedHarvest(crop));
      } finally {
        cutting.remove(player.uuid());
      }
      return;
    }
    if (HerbalismGrowables.isCrop(crop.type()) && HerbalismHarvest.isMature(crop)) {
      ripen(player, crop, Mutations.farmedHarvest(crop));
    }
  }

  /** The chorus stems and flowers joined to {@code stem} face to face, up to {@link #PLANT_CAP} blocks. */
  private static Set<BlockPos> connected(BlockRef stem) {
    Set<BlockPos> plant = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    plant.add(stem.pos());
    open.add(stem);
    while (!open.isEmpty() && plant.size() < PLANT_CAP) {
      BlockRef current = open.poll();
      for (BlockFace face : FACES) {
        BlockRef next = current.relative(face);
        if ((next.type().equals(CHORUS_PLANT) || next.type().equals(CHORUS_FLOWER)) && plant.size() < PLANT_CAP
            && plant.add(next.pos())) {
          open.add(next);
        }
      }
    }
    return plant;
  }

  private void ripen(PlayerRef player, BlockRef crop, boolean farmed) {
    long cooldown = Math.max(0L, getConfig().ripenCooldownMillis);
    if (ripened.isReady(player.uuid(), cooldown) && fire(player, null, crop.center(), farmed)) {
      ripened.mark(player.uuid(), cooldown);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent teleport = eating.get(use.player().uuid());
    return teleport != null ? aim(use, teleport) : ripen(use);
  }

  private Outcome aim(BlockUse use, PlayerTeleportEvent teleport) {
    PlayerRef player = use.player();
    Loc landing = landing(player, use.level());
    if (landing == null || !canInteract(player, landing) || !checkRegion(player, landing)) {
      return Outcome.MISSED;
    }
    Loc origin = player.location();
    Loc target = landing.withRotation(origin.yaw(), origin.pitch());
    if (snap.snap(player, target)) {
      teleport.setCancelled(true);
    } else {
      teleport.setTo(target);
    }
    cue(origin.add(0, 1, 0), FxCue.of(RiftCues.CHORUS_ORCHARD), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx.burst(Particles.PORTAL, 16, 0.4D));
    RiftCues.play(this, origin.add(0, 1, 0), RiftCues.BLINK, RiftCues.path(origin, landing), player,
        (FxEmitter unused) -> {
        });
    RiftFidelity.clearMark(player, "chorus-" + player.uuid());
    return Outcome.INSTANT;
  }

  private Outcome ripen(BlockUse use) {
    PlayerRef player = use.player();
    Loc center = use.at();
    if (center == null) {
      return Outcome.MISSED;
    }
    int reach = Math.max(1, Math.min(8, getConfig().reachBase + use.level()));
    int height = Math.max(0, Math.min(4, getConfig().reachHeight));
    BlockRef origin = center.world().blockAt(center);
    Set<BlockPos> skipped = cutting.getOrDefault(player.uuid(), Set.of());
    List<BlockRef> flowers = new ArrayList<>();
    for (int dy = -height; dy <= height; dy++) {
      for (int dx = -reach; dx <= reach; dx++) {
        for (int dz = -reach; dz <= reach; dz++) {
          BlockRef flower = origin.relative(dx, dy, dz);
          if (flower.type().equals(CHORUS_FLOWER) && !skipped.contains(flower.pos())) {
            flowers.add(flower);
          }
        }
      }
    }
    int left = flowersPerHarvest(use.level());
    int grown = 0;
    for (BlockRef flower : flowers) {
      if (left <= 0) {
        break;
      }
      if (grow(player, flower)) {
        grown++;
        left--;
      }
    }
    return grown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** One upward step, as a chorus flower grows on its own: the flower rises a block and leaves a stem. */
  private boolean grow(PlayerRef player, BlockRef flower) {
    BlockStateRef state = flower.state();
    BlockRef above = flower.relative(BlockFace.UP);
    if (state.age() < 0 || state.age() >= LAST_AGE || !above.isAir() || !above.relative(BlockFace.UP).isAir()
        || stemHeight(flower) >= getConfig().maxStemHeight
        || !canBlockPlace(player, flower.location()) || !canBlockPlace(player, above.location())
        || !ProtectionProbes.attemptBlockPlaceProbe(player, flower)
        || !ProtectionProbes.attemptBlockPlaceProbe(player, above)) {
      return false;
    }
    above.setState(state, false);
    BlockRef below = flower.relative(BlockFace.DOWN);
    boolean rooted = below.type().equals(CHORUS_PLANT) || below.type().equals(END_STONE);
    flower.setState(AdaptApi.platform().host().items().blockState(CHORUS_PLANT)
        .with("up", "true").with("down", String.valueOf(rooted)), false);
    XpProvenance.recordBonemeal(above);
    XpProvenance.recordBonemeal(flower);
    cue(above.center(), FxCue.of(RiftCues.CHORUS_ORCHARD), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx.burst(Particles.REVERSE_PORTAL, 6, 0.25D));
    return true;
  }

  private static int stemHeight(BlockRef flower) {
    int height = 0;
    BlockRef below = flower.relative(BlockFace.DOWN);
    while (height < 16 && below.type().equals(CHORUS_PLANT)) {
      height++;
      below = below.relative(BlockFace.DOWN);
    }
    return height;
  }

  double range(int level) {
    return getConfig().rangeBase + (level * getConfig().rangePerLevel);
  }

  int flowersPerHarvest(int level) {
    return Math.max(1, getConfig().flowersBase + level);
  }

  @ConfigDescription("Harvests of crops or chorus grow your chorus flowers, and chorus fruit sends you where you look.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Aimed chorus range before level scaling, in blocks.", impact = "Higher values send you farther.")
    double rangeBase = 4D;
    @ConfigDoc(value = "Aimed chorus range added per level, in blocks.", impact = "Higher values reward higher levels more.")
    double rangePerLevel = 4D;
    @ConfigDoc(value = "Chorus flowers one harvest grows, before adding the level.", impact = "Higher values grow more flowers at once.")
    int flowersBase = 0;
    @ConfigDoc(value = "Sideways reach from the harvested crop or chorus stem to the flowers, before adding the level, in blocks (at most 8).", impact = "Higher values reach flowers farther from the harvest.")
    int reachBase = 2;
    @ConfigDoc(value = "Reach above and below the harvested crop, in blocks (at most 4).", impact = "Higher values reach flowers on other levels of the farm.")
    int reachHeight = 2;
    @ConfigDoc(value = "Tallest straight stem a flower grows on before it stops rising.", impact = "Higher values grow taller plants.")
    int maxStemHeight = 4;
    @ConfigDoc(value = "Cooldown after an aimed landing, in milliseconds.", impact = "Higher values space aimed landings further apart.")
    long aimCooldownMillis = 1_000L;
    @ConfigDoc(value = "Cooldown after harvests grow flowers, in milliseconds.", impact = "Higher values space growth further apart.")
    long ripenCooldownMillis = 1_000L;
  }
}
