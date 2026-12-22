package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Excavation leading Architect, third ability: sneak-right-click a wall with Grading Stakes below ground and, after a
 * short outlined preview, a room is cut into it. Soil is dug with the hotbar shovel, stone and ore with the hotbar
 * pickaxe, the spoil goes to the inventory, and a block in the off hand lines the floor, walls and ceiling while
 * lanterns or torches from the pack light it. A full pack pauses the cut; a room that would break into water, lava or
 * open sky, or through a placed block, is refused with the offending cells outlined.
 */
public final class RoomCut extends PairAbility<RoomCut.Config> {
  private static final Rgb PREVIEW = new Rgb(235, 230, 215);
  private static final Rgb REFUSED = new Rgb(230, 90, 70);
  private static final List<Id> LIGHTS = List.of(Id.minecraft("lantern"), Id.minecraft("soul_lantern"),
      Id.minecraft("torch"), Id.minecraft("soul_torch"));
  private static final int HOTBAR = 9;

  private final Map<UUID, Preview> previews = playerState();
  private Subscription route;

  /** The cells of one room: its box, which way it runs, what it digs and what it lines. */
  record Plan(WorldRef world, BlockFace into, int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ,
              List<BlockRef> volume, List<BlockRef> shell, Loc origin) {
  }

  private record Preview(Plan plan) {
  }

  public RoomCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate_bricks"));
    requires(Landshaper.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    route = StakeClicks.add(StakeClicks.ROOM, this::click);
  }

  @Override
  public void unregister() {
    if (route != null) {
      route.cancel();
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, side(level), 1);
    statLore(v, height(level), 2);
  }

  int side(int level) {
    return byLevel(getConfig().sideByLevel, level);
  }

  int height(int level) {
    return byLevel(getConfig().heightByLevel, level);
  }

  private boolean click(PlayerRef player, ToolUse use, @Nullable BlockRef first) {
    int level = getActiveLevel(player);
    if (level <= 0 || !use.rightClick() || !use.sneaking()) {
      return false;
    }
    if (previews.remove(player.uuid()) != null) {
      clearOutline(player);
      HudStatus.show(player, TextFormat.GRAY + text(player, "cancelled"));
      return true;
    }
    BlockRef block = use.block();
    BlockFace face = use.face();
    if (first != null || block == null || face == null || face.dy() != 0 || face == BlockFace.SELF
        || face.dx() * face.dz() != 0 || !underground(player)) {
      return false;
    }
    List<BlockRef> refused = new ArrayList<>();
    Plan plan = plan(player, block, face, level, refused);
    if (!refused.isEmpty() || plan == null || !hasTools(player, plan)) {
      refuse(player, refused, plan);
      return true;
    }
    Preview preview = new Preview(plan);
    previews.put(player.uuid(), preview);
    MarkPort marks = MarkPort.current();
    if (marks.renders(player)) {
      marks.box(getId().toString(), "room", player, new Loc(plan.world(), plan.minX(), plan.minY(), plan.minZ()),
          new Vec3(plan.sizeX(), plan.sizeY(), plan.sizeZ()), MarkStyle.outline(PREVIEW), getConfig().previewTicks);
    }
    AdaptApi.scheduler().runEntity(player, () -> start(player, preview), Math.max(1, getConfig().previewTicks),
        () -> previews.remove(player.uuid(), preview));
    return true;
  }

  private boolean underground(PlayerRef player) {
    return player.world().blockAt(player.location().blockX(), player.location().blockY(), player.location().blockZ())
        .skyLight() <= getConfig().maxSkyLightAtFeet;
  }

  private void start(PlayerRef player, Preview preview) {
    if (!previews.remove(player.uuid(), preview) || !player.isOnline()) {
      return;
    }
    List<BlockRef> refused = new ArrayList<>();
    Plan plan = plan(player, preview.plan().world().blockAt(preview.plan().origin().blockX(),
        preview.plan().origin().blockY(), preview.plan().origin().blockZ()), preview.plan().into().opposite(),
        getActiveLevel(player), refused);
    if (!refused.isEmpty() || plan == null || !hasTools(player, plan)) {
      refuse(player, refused, plan);
      return;
    }
    fire(player, null, plan.origin(), false, plan);
  }

  private void refuse(PlayerRef player, List<BlockRef> cells, @Nullable Plan plan) {
    for (int index = 0; index < cells.size() && index < getConfig().refusedOutlineCap; index++) {
      ExcavationFidelity.outline(getId().toString(), "refused-" + index, player, cells.get(index).location(), REFUSED,
          getConfig().previewTicks);
    }
    HudStatus.show(player, TextFormat.RED + text(player, cells.isEmpty() && plan != null ? "no_tool" : "refused"));
  }

  private void clearOutline(PlayerRef player) {
    MarkPort.current().clearViewer(getId().toString(), player.uuid());
  }

  private String text(PlayerRef player, String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key).resolve(player);
  }

  /**
   * The room cut into {@code face}'s wall at {@code clicked}: the near side at that wall, centred across the click, the
   * floor at the player's feet. Cells that make it unsafe are added to {@code refused}; null when the box cannot be
   * placed at all.
   */
  @Nullable Plan plan(PlayerRef player, BlockRef clicked, BlockFace face, int level, List<BlockRef> refused) {
    WorldRef world = clicked.world();
    BlockFace into = face.opposite();
    int side = side(level);
    int high = height(level);
    int reach = side / 2;
    int lx = Math.abs(into.dz());
    int lz = Math.abs(into.dx());
    int floor = Math.max(clicked.y() - (high - 1), Math.min(clicked.y(), player.location().blockY()));
    boolean lined = ArchitectBuilds.placedState(player.inventory().offHand()) != null;
    List<BlockRef> volume = new ArrayList<>();
    List<BlockRef> shell = new ArrayList<>();
    for (int depth = 0; depth < side; depth++) {
      for (int across = -reach; across <= reach; across++) {
        int x = clicked.x() + into.dx() * depth + lx * across;
        int z = clicked.z() + into.dz() * depth + lz * across;
        if (!world.isChunkLoaded(x >> 4, z >> 4)) {
          return null;
        }
        if (world.highestBlockY(x, z) <= floor + high - 1) {
          refused.add(world.blockAt(x, floor + high - 1, z));
        }
        for (int up = high - 1; up >= 0; up--) {
          volume.add(world.blockAt(x, floor + up, z));
        }
        if (lined) {
          shell.add(world.blockAt(x, floor - 1, z));
          shell.add(world.blockAt(x, floor + high, z));
        }
      }
    }
    if (lined) {
      for (int up = 0; up < high; up++) {
        for (int across = -reach; across <= reach; across++) {
          int x = clicked.x() + into.dx() * side + lx * across;
          int z = clicked.z() + into.dz() * side + lz * across;
          shell.add(world.blockAt(x, floor + up, z));
        }
        for (int depth = 0; depth < side; depth++) {
          for (int edge : new int[]{-reach - 1, reach + 1}) {
            shell.add(world.blockAt(clicked.x() + into.dx() * depth + lx * edge, floor + up,
                clicked.z() + into.dz() * depth + lz * edge));
          }
        }
      }
    }
    for (BlockRef cell : volume) {
      if (cell.isLiquid() || (!cell.isAir() && (XpProvenance.isPlayerPlaced(cell) || !canBlockBreak(player, cell.location())))) {
        refused.add(cell);
      }
    }
    for (BlockRef cell : shell) {
      if (cell.isLiquid() || (!cell.isAir() && !XpProvenance.isPlayerPlaced(cell) && !canBlockBreak(player, cell.location()))
          || (cell.isAir() && !canBlockPlace(player, cell.location()))) {
        refused.add(cell);
      }
    }
    int minX = Integer.MAX_VALUE;
    int minZ = Integer.MAX_VALUE;
    int maxX = Integer.MIN_VALUE;
    int maxZ = Integer.MIN_VALUE;
    for (BlockRef cell : volume) {
      minX = Math.min(minX, cell.x());
      maxX = Math.max(maxX, cell.x());
      minZ = Math.min(minZ, cell.z());
      maxZ = Math.max(maxZ, cell.z());
    }
    int sizeX = maxX - minX + 1;
    int sizeZ = maxZ - minZ + 1;
    return new Plan(world, into, minX, floor, minZ, sizeX, high, sizeZ, volume, shell, clicked.center());
  }

  private boolean hasTools(PlayerRef player, Plan plan) {
    boolean soft = false;
    boolean hard = false;
    for (List<BlockRef> cells : List.of(plan.volume(), plan.shell())) {
      for (BlockRef cell : cells) {
        if (cell.isAir() || cell.isLiquid()) {
          continue;
        }
        if (ExcavationBlocks.isShovelable(cell.type())) {
          soft = true;
        } else {
          hard = true;
        }
      }
    }
    PlayerInventoryRef inventory = player.inventory();
    boolean shovel = !soft;
    boolean pickaxe = !hard;
    for (int slot = 0; slot < HOTBAR; slot++) {
      shovel |= ItemKinds.isShovel(inventory.item(slot));
      pickaxe |= ItemKinds.isPickaxe(inventory.item(slot));
    }
    return shovel && pickaxe;
  }

  @Override
  public Outcome run(BlockUse use) {
    Plan plan = context(Plan.class);
    PlayerRef player = use.player();
    if (plan == null || BuildBatches.isRunning(player)) {
      return Outcome.MISSED;
    }
    BlockStateRef lining = ArchitectBuilds.placedState(player.inventory().offHand());
    List<BlockRef> cells = new ArrayList<>(plan.volume());
    cells.addAll(plan.shell());
    cutFx(player, plan, lining);
    Config config = getConfig();
    new SliceDig(this, player, plan.origin(), cells, new SliceDig.Tuning(config.sliceBlocks, config.durabilityPerBlock,
        config.pauseCheckTicks, config.maxPauseTicks, config.maxAwayBlocks),
        () -> HudStatus.show(player, TextFormat.RED + text(player, "pack_full")),
        (Boolean finished) -> {
          if (finished) {
            finish(player, plan, lining);
          }
        }).start();
    return Outcome.QUIET;
  }

  private void cutFx(PlayerRef player, Plan plan, @Nullable BlockStateRef lining) {
    Id block = lining == null ? Id.minecraft("stone") : lining.type();
    ExcavationFidelity.cue(this, plan.origin(), "room_cut", FxArgs.builder().id("block", block)
            .integer("width", plan.sizeX() > plan.sizeZ() ? plan.sizeZ() : plan.sizeX())
            .integer("height", plan.sizeY()).integer("depth", Math.max(plan.sizeX(), plan.sizeZ()))
            .vector("direction", new Vec3(plan.into().dx(), 0D, plan.into().dz())).build(), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.POOF, 8, 0D, 0.3D, 0D, 0.8D, 0.02D)
            .sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.6F));
  }

  private void finish(PlayerRef player, Plan plan, @Nullable BlockStateRef lining) {
    if (lining == null) {
      HudStatus.show(player, TextFormat.GRAY + text(player, "done"));
      return;
    }
    ItemRef unit = player.inventory().offHand().copyWithAmount(1);
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(Math.max(1, getConfig().sliceBlocks))
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)))
        .onDone((BuildResult result) -> HudStatus.show(player, ArchitectBuilds.report(result)));
    for (BlockRef cell : plan.shell()) {
      batch.place(cell, lining, unit);
    }
    lights(player, plan, batch);
    BuildBatches.start(batch.build());
  }

  private void lights(PlayerRef player, Plan plan, BuildBatch.Builder batch) {
    Id light = null;
    for (Id candidate : LIGHTS) {
      if (player.inventory().contains(candidate, 1)) {
        light = candidate;
        break;
      }
    }
    BlockStateRef state = light == null ? null : AdaptApi.platform().host().items().blockState(light);
    if (state == null) {
      return;
    }
    boolean hanging = light.path().endsWith("lantern");
    int spacing = Math.max(2, getConfig().lightSpacing);
    ItemRef unit = AdaptApi.platform().host().items().create(light, 1);
    for (int along = spacing / 2; along < plan.sizeX(); along += spacing) {
      for (int lateral = spacing / 2; lateral < plan.sizeZ(); lateral += spacing) {
        int y = hanging ? plan.minY() + plan.sizeY() - 1 : plan.minY();
        batch.place(plan.world().blockAt(plan.minX() + along, y, plan.minZ() + lateral),
            hanging ? state.with("hanging", "true") : state, unit);
      }
    }
  }

  @ConfigDescription("Sneak-right-click a wall below ground with Grading Stakes to cut a room into it, lined and lit from your pack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width and depth of the room at levels 1, 2 and 3, in blocks.", impact = "Higher values carve larger rooms.")
    int[] sideByLevel = {7, 11, 15};
    @ConfigDoc(value = "Height of the room at levels 1, 2 and 3, in blocks.", impact = "Higher values carve taller rooms.")
    int[] heightByLevel = {4, 5, 6};
    @ConfigDoc(value = "Blocks between lights on the ceiling.", impact = "Lower values light the room more densely.")
    int lightSpacing = 5;
    @ConfigDoc(value = "Ticks the outline shows before the room is cut.", impact = "Higher values leave more time to cancel.")
    int previewTicks = 60;
    @ConfigDoc(value = "Highest sky light at your feet that still counts as below ground.", impact = "Higher values allow cutting nearer the surface.")
    int maxSkyLightAtFeet = 0;
    @ConfigDoc(value = "Tool durability each dug block costs.", impact = "Higher values wear the shovel and pickaxe faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Blocks dug per slice before the pack is checked for room.", impact = "Higher values cut faster; lower values pause sooner when the pack fills.")
    int sliceBlocks = 64;
    @ConfigDoc(value = "Ticks between pack checks while the cut waits for room.", impact = "Lower values resume sooner after you make room.")
    int pauseCheckTicks = 20;
    @ConfigDoc(value = "Ticks a cut waits for room before it gives up.", impact = "Higher values wait longer for a full pack.")
    int maxPauseTicks = 1200;
    @ConfigDoc(value = "Farthest you may walk from the room while it is cut, in blocks.", impact = "Higher values let you wander farther from the cut.")
    int maxAwayBlocks = 32;
    @ConfigDoc(value = "Most refused cells outlined for the player.", impact = "Higher values show more cells but send more marks.")
    int refusedOutlineCap = 24;
  }
}
