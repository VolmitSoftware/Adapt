/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.RunsWithoutLearnedAdaptation;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.mutation.pairs.architect.WandFace;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.Nullable;

public class ArchitectPlacement extends SimpleAdaptation<ArchitectPlacement.Config> {
  private static final String MARK_CHANNEL = "adapt:architect/placement";
  private static final long MIN_INTERVAL_MILLIS = 50L;
  public static final Id ID = Id.adapt("architect/placement");
  public static final PlayerPreference<Control> CONTROL = PlayerPreference.of("control", Control.class, Control.SNEAK, List.of(
          new PlayerPreference.Choice<>(Control.SNEAK, Text.key("adapt.architectplacement.preferences.preference_control_sneak"), Id.minecraft("leather_boots"), 1),
          new PlayerPreference.Choice<>(Control.ARMED, Text.key("adapt.architectplacement.preferences.preference_control_armed"), Id.minecraft("bricks"), 1))).labelled(Text.key("adapt.architectplacement.preferences.preference_control"));
  public static final PlayerPreference<CommonPreferences.Toggle> PREVIEW = CommonPreferences.toggle("preview", Text.key("adapt.architectplacement.preferences.preference_preview"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Scale> LIMIT = CommonPreferences.scale("limit", Text.key("adapt.architectplacement.preferences.preference_limit"));
  public static final PlayerPreference<Materials> MATERIALS = PlayerPreference.of("materials", Materials.class, Materials.ALL, List.of(
          new PlayerPreference.Choice<>(Materials.ALL, Text.key("adapt.architectplacement.preferences.preference_materials_all"), Id.minecraft("stone"), 1),
          new PlayerPreference.Choice<>(Materials.WOOD, Text.key("adapt.architectplacement.preferences.preference_materials_wood"), Id.minecraft("oak_planks"), 1),
          new PlayerPreference.Choice<>(Materials.STONE, Text.key("adapt.architectplacement.preferences.preference_materials_stone"), Id.minecraft("stone_bricks"), 1),
          new PlayerPreference.Choice<>(Materials.GLASS, Text.key("adapt.architectplacement.preferences.preference_materials_glass"), Id.minecraft("glass"), 1))).labelled(Text.key("adapt.architectplacement.preferences.preference_materials"));

  private static final int MAX_PREVIEW_OWNERS_PER_TICK = 64;
  private static final int MAX_DISPLAY_WORK_PER_TICK = 256;
  private static final int MAX_DISPLAY_REMOVALS_PER_TICK = 256;
  private static final int MAX_ACTIVE_PREVIEW_DISPLAYS = 2048;
  private static final long PREVIEW_CYCLE_MILLIS = 500L;
  private static final long VIEWPORT_DEBOUNCE_MILLIS = 150L;
  private static final int MAX_FACE_REACH = 3;
  private static final int FACE_BATCH_PACE = 64;
  private static final List<PlanExtender> PLAN_EXTENDERS = new CopyOnWriteArrayList<>();
  private final Map<UUID, Map<BlockRef, BlockFace>> totalMap = new ConcurrentHashMap<>();
  private final Map<UUID, List<BlockRef>> extraPlans = new ConcurrentHashMap<>();
  private final Map<UUID, Id> waterPlans = new ConcurrentHashMap<>();
  private static final Id WATER = Id.minecraft("water");
  private final Map<UUID, Map<PreviewKey, BlockDisplayRef>> previewDisplays = new ConcurrentHashMap<>();
  private final Map<UUID, ViewportSignature> viewportSignatures = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lastViewportCheck = new ConcurrentHashMap<>();
  private final Set<UUID> pendingViewportRefresh = ConcurrentHashMap.newKeySet();
  private final Set<PreviewOwnerKey> pendingPreviewSpawns = ConcurrentHashMap.newKeySet();
  private final Map<Long, Boolean> pendingSneakPreviews = new ConcurrentHashMap<>();
  private Subscription placementKey = Subscription.NONE;
  private final Queue<EntityRef> displayRemovalQueue = new ConcurrentLinkedQueue<>();
  private final PreviewWorkBudget previewWorkBudget = new PreviewWorkBudget(MAX_DISPLAY_WORK_PER_TICK);
  private final PreviewCapacity previewCapacity = new PreviewCapacity(MAX_ACTIVE_PREVIEW_DISPLAYS);
  private List<UUID> previewOwners = List.of();
  private int previewOwnerIndex;
  private long nextPreviewCycleAt;

  public ArchitectPlacement() {
    super(ID);
    registerConfiguration(ArchitectPlacement.Config.class);
    setIcon(Id.minecraft("scaffolding"));
    setInterval(PREVIEW_CYCLE_MILLIS);
    nextPreviewCycleAt = System.currentTimeMillis() + PREVIEW_CYCLE_MILLIS;
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bricks"))
        .key("challenge_architect_placement_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("bricks"))
            .key("challenge_architect_placement_25k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_architect_placement_1k", "architect.placement.blocks-placed", 1000, 300);
    registerMilestone("challenge_architect_placement_25k", "architect.placement.blocks-placed", 25000, 1500);
  }

  private boolean acceptsMaterial(PlayerRef player, Id material) {
    String name = material.path().toUpperCase(Locale.ROOT);
    return switch (preference(player, MATERIALS)) {
      case ALL -> true;
      case WOOD -> name.endsWith("_PLANKS") || name.endsWith("_LOG") || name.endsWith("_WOOD") || name.endsWith("_STEM") || name.endsWith("_HYPHAE");
      case STONE -> name.contains("STONE") || name.contains("BRICK") || name.contains("DEEPSLATE");
      case GLASS -> name.contains("GLASS");
    };
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CONTROL, PREVIEW, LIMIT, MATERIALS);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    clearPlayerPreview(player.player().uuid());
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.architect.placement.lore3").resolve());
  }

  private boolean buildingArmed(PlayerRef player) {
    return holding(player) || preference(player, CONTROL) == Control.ARMED;
  }

  /** Whether the player holds the wand ready: its binding where keys are reported, else sneaking. */
  public static boolean holding(PlayerRef player) {
    return !BindingRoute.vanilla(player, ArchitectDeclarations.BIND_PLACEMENT) ? BindingRoute.down(player, ArchitectDeclarations.BIND_PLACEMENT) : player.isSneaking();
  }

  @Override
  protected void onRuntimeActivated() {
    placementKey = BindingRoute.hold(this, ArchitectDeclarations.BIND_PLACEMENT, this::placementDown, this::placementUp);
  }

  private void placementUp(PlayerRef player) {
    if (preference(player, CONTROL) == Control.SNEAK) {
      clearPlayerPreview(player.uuid());
    }
  }

  private void placementDown(PlayerRef player) {
    if (items().isBlock(player.inventory().mainHand().type())
        && !AdaptApi.scheduler().runEntity(player, () -> showPreview(player, false), 1)) {
      clearPlayerPreview(player.uuid());
    }
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  private BlockFace getBlockFace(PlayerRef player) {
    List<BlockRef> lastTwoTargetBlocks = player.lastTwoTargetBlocks(aimReach(player));
    if (lastTwoTargetBlocks.size() != 2 || !items().isOccluding(lastTwoTargetBlocks.get(1).type())) {
      return null;
    }
    BlockRef targetBlock = lastTwoTargetBlocks.get(1);
    BlockRef adjacentBlock = lastTwoTargetBlocks.get(0);
    return faceBetween(targetBlock, adjacentBlock);
  }

  static BlockFace faceBetween(BlockRef from, BlockRef to) {
    int dx = to.x() - from.x();
    int dy = to.y() - from.y();
    int dz = to.z() - from.z();
    for (BlockFace face : BlockFace.values()) {
      if (face.dx() == dx && face.dy() == dy && face.dz() == dz) {
        return face;
      }
    }
    return null;
  }

  private BlockRef targetBlock(PlayerRef player) {
    List<BlockRef> blocks = player.lastTwoTargetBlocks(aimReach(player));
    return blocks.isEmpty() ? null : blocks.getLast();
  }

  private int aimReach(PlayerRef player) {
    return (int) Math.round(ArchitectReach.reach(player, masterworked(player) ? getConfig().masterworkAimReach : 5));
  }

  /** Adds cells beside a wand face's own: asked for each source block and the face side, its cells placed too. */
  @FunctionalInterface
  public interface PlanExtender {
    List<BlockRef> extra(PlayerRef player, BlockRef cell, BlockFace face);
  }

  /** Adds a plan extender; its cells join the wand's preview and placement under the same protection and payment. */
  public static Subscription extendPlan(Id key, PlanExtender ext) {
    PLAN_EXTENDERS.add(ext);
    return () -> PLAN_EXTENDERS.remove(ext);
  }

  /** Whether {@code item} is a full block the Builder's Wand would place. */
  public static boolean placeable(ItemRef item) {
    return ArchitectBuilds.placedState(item) != null && items().isOccluding(item.type());
  }

  /**
   * The spots the Builder's Wand would fill in front of {@code face} of {@code against} with {@code material}: the face
   * blocks of that material within the player's wand reach, each empty spot in front of one, at most {@code maxBlocks}
   * and the wand's own cap, only where the player's thread owns the blocks.
   */
  public List<BlockRef> faceCells(PlayerRef player, BlockRef against, BlockFace face, Id material, int maxBlocks) {
    int reach = faceReach(player);
    int cap = Math.min(Math.max(0, maxBlocks), clampPreviewBlocks(getConfig().maxBlocks, reach));
    List<BlockRef> cells = new ArrayList<>();
    if (cap <= 0 || !acceptsMaterial(player, material)) {
      return cells;
    }
    for (BlockRef source : faceSources(against, face, material, reach, Integer.MAX_VALUE).keySet()) {
      BlockRef spot = source.relative(face);
      if (cells.size() >= cap) {
        break;
      }
      if (spot.type().isAir() && ownsBlock(player, source) && ownsBlock(player, spot)) {
        cells.add(spot);
      }
    }
    return cells;
  }

  /**
   * Places one block of {@code from} at {@code at} as the player: only into an empty or replaceable spot they may build
   * in, paid from hands, inventory and Supply Line sources (free in creative), recorded as player-placed. False when
   * nothing was placed.
   */
  public boolean place(PlayerRef player, BlockRef at, ItemRef from) {
    BlockStateRef state = ArchitectBuilds.placedState(from);
    if (state == null || !ArchitectChalkLine.isGuideSpaceDrawable(at) || !canBlockPlace(player, at.location())
        || !ProtectionProbes.attemptBlockPlaceProbe(player, at)) {
      return false;
    }
    if (player.gameMode() != GameMode.CREATIVE && new ArchitectSupplyPayment(player,
        ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)).take(from.copyWithAmount(1)) == null) {
      return false;
    }
    at.setState(state, true);
    XpProvenance.recordPlacement(at, player);
    return true;
  }



  @Handle
  public void on(PlayerQuitEvent e) {
    clearPlayerPreview(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef p = e.player();
    withPlayerThread(p, e, () -> {
      if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(p)) {
        return;
      }

      UUID id = p.uuid();
      if (getActiveLevel(p, this::buildingArmed) <= 0) {
        return;
      }

      if (waterPlans.containsKey(id)) {
        return;
      }
      // The aim plan lags behind small turns, so the face the block really went on decides.
      BlockFace side = e.against() == null ? null : faceBetween(e.against(), e.block());
      if (side != null && side != BlockFace.SELF && e.hand() == Hand.MAIN_HAND) {
        runPlayerViewport(side, e.against(), e.itemInHand().type(), p);
      }
      Map<BlockRef, BlockFace> blocks = totalMap.get(id);
      if (blocks == null || blocks.isEmpty()) {
        return;
      }
      if (!ownsPlacementFootprint(p, e.block(), blocks)) {
        return;
      }

      ItemRef hand = e.itemInHand();
      BlockRef first = null;
      for (BlockRef candidate : blocks.keySet()) {
        first = candidate;
        break;
      }
      if (ArchitectBuilds.placedState(hand) == null || first == null || !first.type().equals(hand.type())) {
        return;
      }

      if (hand.amount() < blocks.size()) {
        p.sendMessage(TextFormat.GRAY + "[" + TextFormat.DARK_RED + "Adapt" + TextFormat.GRAY + "]: " + TextFormat.RED + Text.key("adapt.architect.placement.requirement").withMarkup("count", TextFormat.GREEN + String.valueOf(blocks.size()) + TextFormat.RED).resolve());
        fx(p.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p).sound(Sounds.BLOCK_DISPENSER_FAIL, 0.4f, 1.0f);
        return;
      }

      placeFaceBatch(p, e.block(), blocks, hand, getValue(e.block()));
      clearPlayerPreview(id);
    });
  }

  /**
   * One build batch of real, paid placements of the single-item state beside the block the player placed, which
   * Wrecking Hand can undo. It pays no skill XP, so placing and undoing farms nothing.
   */
  private void placeFaceBatch(PlayerRef p, BlockRef placed, Map<BlockRef, BlockFace> blocks, ItemRef hand, double value) {
    BuildBatch.Builder batch = BuildBatch.of(this, p)
        .pace(FACE_BATCH_PACE)
        .undoable(WreckingHand.kept(p));
    int planned = 0;
    for (Map.Entry<BlockRef, BlockFace> entry : blocks.entrySet()) {
      BlockRef source = entry.getKey();
      BlockFace face = entry.getValue();
      if (source == null || face == null) {
        continue;
      }
      BlockRef relative = source.relative(face);
      if (relative.equals(placed) || !relative.type().isAir() || !source.type().equals(hand.type())) {
        continue;
      }
      batch.place(relative, ArchitectPattern.single(source.state()), hand.copyWithAmount(1));
      planned++;
    }
    BlockStateRef extraState = ArchitectBuilds.placedState(hand);
    for (BlockRef extra : extraPlans.getOrDefault(p.uuid(), List.of())) {
      if (extraState != null && !extra.equals(placed) && extra.type().isAir() && ownsBlock(p, extra)) {
        batch.place(extra, extraState, hand.copyWithAmount(1));
        planned++;
      }
    }
    if (planned == 0) {
      return;
    }
    batch.onDone((BuildResult result) -> {
      if (result.placed() <= 0) {
        return;
      }
      addStat(p, "blocks.placed", result.placed());
      addStat(p, "blocks.placed.value", value * result.placed());
      addStat(p, "architect.placement.blocks-placed", result.placed());
      Mutations.landed(this, p);
      WreckingHand.site(p, result.blocks());
      cue(placed.location().add(0.5, 0.5, 0.5), new FxCue(ArchitectDeclarations.Cues.PLACEMENT_LAND, FxArgs.builder().number("pitch", 1.2D + Math.min(0.6D, result.placed() * 0.05D)).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
        TradeLooks.frameRig(this, placed.location().add(0.5D, 1.02D, 0.5D), Vec3.UP, TradeLooks.Frame.BLUEPRINT, 0.85D,
            0.5D, 0D, 8, fallback.color(), FxKind.AESTHETIC, p);
        fallback.sound(Sounds.BLOCK_AMETHYST_BLOCK_PLACE, 0.5f, 1.2f + Math.min(0.6f, result.placed() * 0.05f));
      });
    });
    BuildBatches.start(batch.build());
  }

  private boolean ownsPlacementFootprint(PlayerRef player, BlockRef placed,
                                         Map<BlockRef, BlockFace> blocks) {
    if (!ownsBlock(player, placed)) {
      return false;
    }
    for (Map.Entry<BlockRef, BlockFace> entry : blocks.entrySet()) {
      BlockRef source = entry.getKey();
      BlockFace face = entry.getValue();
      if (source == null || face == null) {
        continue;
      }
      if (!ownsBlock(player, source) || !ownsBlock(player, source.relative(face))) {
        return false;
      }
    }
    return true;
  }

  private boolean ownsBlock(PlayerRef player, BlockRef block) {
    return !AdaptApi.scheduler().isRegionized()
        || (AdaptApi.scheduler().owns(player) && AdaptApi.scheduler().owns(block.location()));
  }


  @Handle
  public void on(PlayerToggleSneakEvent e) {
    if (!BindingRoute.vanilla(e.player(), ArchitectDeclarations.BIND_PLACEMENT)) {
      return;
    }
    PlayerRef p = e.player();
    UUID id = p.uuid();
    if (!e.isSneaking() && preference(p, CONTROL) == Control.SNEAK) {
      clearPlayerPreview(id);
      return;
    }
    if (!items().isBlock(p.inventory().mainHand().type())) {
      return;
    }

    long dispatch = e.dispatchId();
    pendingSneakPreviews.put(dispatch, Boolean.FALSE);
    if (!AdaptApi.scheduler().runEntity(p, () -> startSneakingPreview(p, e), 1)) {
      pendingSneakPreviews.remove(dispatch);
      clearPlayerPreview(id);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void onSettled(PlayerToggleSneakEvent e) {
    pendingSneakPreviews.computeIfPresent(e.dispatchId(), (Long dispatch, Boolean cancelled) -> e.isCancelled());
  }

  private void startSneakingPreview(PlayerRef player, PlayerToggleSneakEvent event) {
    boolean cancelled = event.isCancelled() || Boolean.TRUE.equals(pendingSneakPreviews.remove(event.dispatchId()));
    showPreview(player, cancelled);
  }

  private void showPreview(PlayerRef player, boolean cancelled) {
    if (!isRuntimeRegistered() || cancelled || !player.isOnline() || !buildingArmed(player)
        || getActiveLevel(player) <= 0) {
      clearPlayerPreview(player.uuid());
      return;
    }
    Id handMaterial = player.inventory().mainHand().type();
    if (!items().isBlock(handMaterial) || handMaterial.isAir()) {
      clearPlayerPreview(player.uuid());
      return;
    }
    aimViewport(player, handMaterial);
  }

  /** A face plan when the aim meets a solid face, otherwise a water plan when it meets water or a block under it. */
  private void aimViewport(PlayerRef player, Id handMaterial) {
    BlockFace face = getBlockFace(player);
    if (face == null) {
      BlockRef spot = waterSpot(player);
      if (spot != null) {
        runWaterViewport(player, spot, handMaterial);
        return;
      }
    }
    runPlayerViewport(face, targetBlock(player), handMaterial, player);
  }

  /** The water cell in front of a submerged block the player aims at, else the water cell the look ray meets. */
  private @Nullable BlockRef waterSpot(PlayerRef player) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    double reach = aimReach(player);
    BlockHit solid = player.world().rayTraceBlockHit(eye.position(), look, reach, false);
    if (solid != null && solid.face() != null && water(solid.block().relative(solid.face()))) {
      return solid.block().relative(solid.face());
    }
    BlockHit wet = player.world().rayTraceBlockHit(eye.position(), look, reach, true);
    return wet != null && water(wet.block()) ? wet.block() : null;
  }

  static boolean water(BlockRef block) {
    return block.type().equals(WATER);
  }

  /**
   * The wand's spots on water: the water cells in the level plane through {@code spot} within the face reach, nearest
   * first, under the wand's caps. Each is keyed by the cell under it with face UP, the shape plan extenders are asked.
   */
  Map<BlockRef, BlockFace> waterSources(PlayerRef player, BlockRef spot, Id material) {
    Map<BlockRef, BlockFace> sources = new LinkedHashMap<>();
    if (!placeable(material) || !acceptsMaterial(player, material)) {
      return sources;
    }
    int reach = faceReach(player);
    int maxBlocks = clampPreviewBlocks(getConfig().maxBlocks, reach);
    int limit = Math.max(1, (int) (maxBlocks * preference(player, LIMIT).multiplier()));
    List<BlockRef> cells = new ArrayList<>();
    for (int dz = -reach; dz <= reach; dz++) {
      for (int dx = -reach; dx <= reach; dx++) {
        BlockRef cell = spot.world().blockAt(spot.x() + dx, spot.y(), spot.z() + dz);
        if (water(cell) && ownsBlock(player, cell)) {
          cells.add(cell);
        }
      }
    }
    cells.sort(Comparator.comparingInt((BlockRef cell) -> (cell.x() - spot.x()) * (cell.x() - spot.x())
        + (cell.z() - spot.z()) * (cell.z() - spot.z())));
    for (BlockRef cell : cells) {
      if (sources.size() >= limit) {
        break;
      }
      sources.put(cell.relative(BlockFace.DOWN), BlockFace.UP);
    }
    return sources;
  }

  private static boolean placeable(Id material) {
    return items().isBlock(material) && items().isOccluding(material);
  }

  void runWaterViewport(PlayerRef p, BlockRef spot, Id handMaterial) {
    UUID id = p.uuid();
    ViewportSignature signature = ViewportSignature.of(spot, BlockFace.UP, handMaterial);
    if (signature.equals(viewportSignatures.get(id)) && waterPlans.containsKey(id)) {
      return;
    }
    Map<BlockRef, BlockFace> sources = waterSources(p, spot, handMaterial);
    if (sources.isEmpty()) {
      clearPlayerPreview(id);
      return;
    }
    clearPreviewDisplays(id);
    MarkPort.current().clearViewer(MARK_CHANNEL, id);
    totalMap.put(id, sources);
    extraPlans.put(id, extraCells(p, sources));
    waterPlans.put(id, handMaterial);
    viewportSignatures.put(id, signature);
    renderPreview(p);
  }

  /**
   * Lays the player's live water plan with {@code hand}: its spots and extender cells, into water or air only, paid
   * through Supply Line, undoable with Wrecking Hand. False when no water plan of that block is live.
   */
  boolean placeWaterPlan(PlayerRef p, ItemRef hand) {
    UUID id = p.uuid();
    Map<BlockRef, BlockFace> sources = totalMap.get(id);
    BlockStateRef state = ArchitectBuilds.placedState(hand);
    if (state == null || sources == null || !hand.type().equals(waterPlans.get(id))) {
      return false;
    }
    BuildBatch.Builder batch = BuildBatch.of(this, p)
        .pace(FACE_BATCH_PACE)
        .undoable(WreckingHand.kept(p))
        .payFrom(new ArchitectSupplyPayment(p, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)));
    int planned = 0;
    BlockRef first = null;
    for (Map.Entry<BlockRef, BlockFace> entry : sources.entrySet()) {
      BlockRef spot = entry.getKey().relative(entry.getValue());
      if (water(spot) && ownsBlock(p, spot)) {
        batch.place(spot, state, hand.copyWithAmount(1));
        first = first == null ? spot : first;
        planned++;
      }
    }
    for (BlockRef extra : extraPlans.getOrDefault(id, List.of())) {
      if ((extra.type().isAir() || water(extra)) && ownsBlock(p, extra)) {
        batch.place(extra, state, hand.copyWithAmount(1));
        planned++;
      }
    }
    clearPlayerPreview(id);
    if (planned == 0 || first == null) {
      return false;
    }
    double value = getValue(first);
    BlockRef landed = first;
    batch.onDone((BuildResult result) -> {
      if (result.placed() <= 0) {
        return;
      }
      addStat(p, "blocks.placed", result.placed());
      addStat(p, "blocks.placed.value", value * result.placed());
      addStat(p, "architect.placement.blocks-placed", result.placed());
      Mutations.landed(this, p);
      WreckingHand.site(p, result.blocks());
      fx(landed.location().add(0.5, 0.5, 0.5), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p)
          .sound(Sounds.BLOCK_STONE_PLACE, 0.6f, 0.8f);
    });
    BuildBatches.start(batch.build());
    return true;
  }

  @Handle
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (e.hand() != Hand.MAIN_HAND || !waterPlans.containsKey(p.uuid())
        || (e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || getActiveLevel(p, this::buildingArmed) <= 0) {
      return;
    }
    ItemRef hand = p.inventory().mainHand();
    if (!hand.type().equals(waterPlans.get(p.uuid()))) {
      return;
    }
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && (e.clickedBlock() == null || e.clickedFace() == null
        || !water(e.clickedBlock().relative(e.clickedFace())))) {
      return;
    }
    e.setCancelled(true);
    withPlayerThread(p, () -> placeWaterPlan(p, hand));
  }


  @Handle(priority = EventPriority.MONITOR)
  @RunsWithoutLearnedAdaptation
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (!buildingArmed(p) || !items().isBlock(p.inventory().mainHand().type())) {
      clearResidualPreview(p);
      return;
    }

    UUID id = p.uuid();
    long now = System.currentTimeMillis();
    Long previousCheck = lastViewportCheck.put(id, now);
    if (previousCheck != null && now - previousCheck < VIEWPORT_DEBOUNCE_MILLIS) {
      scheduleViewportRefresh(p);
      return;
    }

    withPlayerThread(p, e, () -> refreshViewport(p));
  }

  /** Re-reads the aim once the debounce window closes, so a move swallowed by it still lands in the preview. */
  private void scheduleViewportRefresh(PlayerRef p) {
    UUID id = p.uuid();
    if (pendingViewportRefresh.add(id) && !AdaptApi.scheduler().runEntity(p, () -> runViewportRefresh(p),
        VIEWPORT_DEBOUNCE_MILLIS / MIN_INTERVAL_MILLIS, () -> pendingViewportRefresh.remove(id))) {
      pendingViewportRefresh.remove(id);
    }
  }

  private void runViewportRefresh(PlayerRef p) {
    pendingViewportRefresh.remove(p.uuid());
    if (!isRuntimeRegistered()) {
      return;
    }
    if (!buildingArmed(p) || !items().isBlock(p.inventory().mainHand().type())) {
      clearResidualPreview(p);
      return;
    }
    refreshViewport(p);
  }

  private void refreshViewport(PlayerRef p) {
    if (getActiveLevel(p) <= 0) {
      clearPlayerPreview(p.uuid());
      return;
    }

    if (buildingArmed(p) && items().isBlock(p.inventory().mainHand().type())) {
      Id currentHandMaterial = p.inventory().mainHand().type();
      if (currentHandMaterial.isAir()) {
        return;
      }
      aimViewport(p, currentHandMaterial);
    }
  }

  public void runPlayerViewport(BlockFace viewPortBlock, BlockRef block, Id handMaterial, PlayerRef p) {
    UUID id = p.uuid();
    if (viewPortBlock == null || block == null || handMaterial == null || handMaterial.isAir() || !acceptsMaterial(p, handMaterial)) {
      clearPlayerPreview(id);
      return;
    }

    ViewportSignature signature = ViewportSignature.of(block, viewPortBlock, handMaterial);
    if (signature.equals(viewportSignatures.get(id)) && totalMap.containsKey(id)) {
      return;
    }

    int reach = faceReach(p);
    int maxBlocks = clampPreviewBlocks(getConfig().maxBlocks, reach);
    Map<BlockRef, BlockFace> map = faceSources(block, viewPortBlock, handMaterial, reach, maxBlocks);

    int personalLimit = Math.max(1, (int) (maxBlocks * preference(p, LIMIT).multiplier()));
    while (map.size() > personalLimit) {
      map.remove(map.keySet().iterator().next());
    }
    if (map.isEmpty()) {
      clearPlayerPreview(id);
      return;
    }

    totalMap.put(id, map);
    extraPlans.put(id, extraCells(p, map));
    waterPlans.remove(id);
    viewportSignatures.put(id, signature);
    renderPreview(p);
  }

  private int faceReach(PlayerRef p) {
    int own = masterworked(p) ? MAX_FACE_REACH : Math.min(MAX_FACE_REACH, Math.max(1, (int) Mutations.strength(this, p)));
    return WandFace.scaled(p, MasterBuilder.scaledFaceReach(p, own));
  }

  /** The face blocks of {@code material} in {@code face}'s plane through {@code block}, within {@code reach}. */
  private static Map<BlockRef, BlockFace> faceSources(BlockRef block, BlockFace face, Id material, int reach, int maxBlocks) {
    Map<BlockRef, BlockFace> map = new LinkedHashMap<>();
    WorldRef world = block.world();
    if (face == BlockFace.NORTH || face == BlockFace.SOUTH) {
      for (int x = block.x() - reach; x <= block.x() + reach; x++) {
        for (int y = block.y() - reach; y <= block.y() + reach; y++) {
          addViewportEntry(map, maxBlocks, world.blockAt(x, y, block.z()), face, material);
        }
      }
    } else if (face == BlockFace.EAST || face == BlockFace.WEST) {
      for (int z = block.z() - reach; z <= block.z() + reach; z++) {
        for (int y = block.y() - reach; y <= block.y() + reach; y++) {
          addViewportEntry(map, maxBlocks, world.blockAt(block.x(), y, z), face, material);
        }
      }
    } else if (face == BlockFace.UP || face == BlockFace.DOWN) {
      for (int z = block.z() - reach; z <= block.z() + reach; z++) {
        for (int x = block.x() - reach; x <= block.x() + reach; x++) {
          addViewportEntry(map, maxBlocks, world.blockAt(x, block.y(), z), face, material);
        }
      }
    }
    return map;
  }

  static List<BlockRef> extraCells(PlayerRef player, Map<BlockRef, BlockFace> sources) {
    if (PLAN_EXTENDERS.isEmpty()) {
      return List.of();
    }
    Set<BlockRef> extras = new LinkedHashSet<>();
    for (Map.Entry<BlockRef, BlockFace> entry : sources.entrySet()) {
      for (PlanExtender extender : PLAN_EXTENDERS) {
        extras.addAll(extender.extra(player, entry.getKey(), entry.getValue()));
      }
    }
    for (Map.Entry<BlockRef, BlockFace> entry : sources.entrySet()) {
      extras.remove(entry.getKey().relative(entry.getValue()));
    }
    return List.copyOf(extras);
  }

  private static void addViewportEntry(Map<BlockRef, BlockFace> map, int maxBlocks, BlockRef target, BlockFace viewPortBlock,
                                Id handMaterial) {
    if (target == null || viewPortBlock == null || handMaterial == null) {
      return;
    }

    if (map.size() >= maxBlocks) {
      return;
    }

    if (target.type().equals(handMaterial)) {
      map.put(target, viewPortBlock);
    }
  }


  @Override
  public boolean hasTickDemand() {
    return !totalMap.isEmpty()
        || !previewDisplays.isEmpty()
        || !pendingPreviewSpawns.isEmpty()
        || !displayRemovalQueue.isEmpty();
  }

  @Override
  public void onTick() {
    drainDisplayRemovals();
    if (previewDisplays.isEmpty() && totalMap.isEmpty() && displayRemovalQueue.isEmpty()) {
      previewOwners = List.of();
      previewOwnerIndex = 0;
      setInterval(PREVIEW_CYCLE_MILLIS);
      return;
    }

    if (totalMap.isEmpty()) {
      setInterval(displayRemovalQueue.isEmpty() ? PREVIEW_CYCLE_MILLIS : MIN_INTERVAL_MILLIS);
      return;
    }

    long now = System.currentTimeMillis();
    if (previewOwnerIndex >= previewOwners.size()) {
      if (now < nextPreviewCycleAt) {
        setInterval(nextPreviewCycleAt - now);
        return;
      }
      previewOwners = new ArrayList<>(totalMap.keySet());
      previewOwnerIndex = 0;
      nextPreviewCycleAt = now + PREVIEW_CYCLE_MILLIS;
    }

    int endIndex = previewBatchEnd(previewOwnerIndex, previewOwners.size());
    while (previewOwnerIndex < endIndex) {
      UUID playerId = previewOwners.get(previewOwnerIndex++);
      PlayerRef player = AdaptApi.platform().host().player(playerId);
      if (player == null) {
        clearPlayerPreview(playerId);
        continue;
      }
      withPlayerThread(player, () -> renderPreview(player));
    }
    setInterval(previewOwnerIndex < previewOwners.size()
        ? MIN_INTERVAL_MILLIS
        : Math.max(MIN_INTERVAL_MILLIS, nextPreviewCycleAt - now));
  }

  private void renderPreview(PlayerRef p) {
    UUID id = p.uuid();
    Map<BlockRef, BlockFace> blockRender = totalMap.get(id);
    if (getActiveLevel(p, this::buildingArmed) <= 0 || blockRender == null || blockRender.isEmpty()) {
      clearPlayerPreview(id);
      return;
    }

    if (!preferenceEnabled(p, PREVIEW)) {
      clearPreviewDisplays(id);
      return;
    }

    if (waterPlans.containsKey(id)) {
      for (Map.Entry<BlockRef, BlockFace> entry : blockRender.entrySet()) {
        BlockRef spot = entry.getKey().relative(entry.getValue());
        fx(spot.location().add(0.5, 0.5, 0.5), FxPriority.TRAIL, FxKind.FUNCTIONAL, p).dustBurst(1, 0D, 0.6F);
      }
      for (BlockRef extra : extraPlans.getOrDefault(id, List.of())) {
        fx(extra.location().add(0.5, 0.5, 0.5), FxPriority.TRAIL, FxKind.FUNCTIONAL, p).dustBurst(1, 0D, 0.6F);
      }
      return;
    }

    if (ArchitectMarks.ghosts(p, MARK_CHANNEL, blockRender)) {
      clearPreviewDisplays(id);
      return;
    }

    Set<PreviewKey> activePreviews = new HashSet<>(blockRender.size());
    boolean displayPreview = getConfig().useDisplayEntities;

    for (Map.Entry<BlockRef, BlockFace> entry : blockRender.entrySet()) {
      BlockRef b = entry.getKey();
      BlockFace bf = entry.getValue();
      if (b == null || bf == null) {
        continue;
      }

      BlockRef transposedBlock = b.relative(bf);
      if (displayPreview) {
        if (!transposedBlock.type().isAir()) {
          continue;
        }

        PreviewKey key = PreviewKey.of(transposedBlock);
        activePreviews.add(key);
        if (!ensurePreviewDisplay(id, key, b.state())) {
          fx(transposedBlock.location().add(0.5, 0.5, 0.5), FxPriority.TRAIL, FxKind.FUNCTIONAL, p)
              .dustBurst(1, 0D, 0.6F);
        }
      } else {
        fx(transposedBlock.location().add(0.5, 0.5, 0.5), FxPriority.TRAIL, FxKind.FUNCTIONAL, p)
            .dustBurst(1, 0D, 0.6F);
      }
    }

    for (BlockRef extra : extraPlans.getOrDefault(id, List.of())) {
      if (extra.type().isAir()) {
        fx(extra.location().add(0.5, 0.5, 0.5), FxPriority.TRAIL, FxKind.FUNCTIONAL, p).dustBurst(1, 0D, 0.6F);
      }
    }

    if (displayPreview) {
      clearStalePreviewDisplays(id, activePreviews);
    } else {
      clearPreviewDisplays(id);
    }
  }

  private boolean ensurePreviewDisplay(UUID playerId, PreviewKey key, BlockStateRef sourceData) {
    if (key == null || sourceData == null) {
      return false;
    }

    Map<PreviewKey, BlockDisplayRef> displays = previewDisplays.computeIfAbsent(playerId, unused -> new ConcurrentHashMap<>());
    BlockDisplayRef existing = displays.get(key);
    if (existing != null) {
      if (previewWorkBudget.tryReserve(System.currentTimeMillis())) {
        refreshPreviewDisplay(displays, key, existing, sourceData);
      }
      return true;
    }

    PreviewOwnerKey ownerKey = new PreviewOwnerKey(playerId, key);
    if (pendingPreviewSpawns.contains(ownerKey)) {
      return true;
    }
    if (!previewWorkBudget.tryReserve(System.currentTimeMillis()) || !previewCapacity.tryAcquire()) {
      return false;
    }
    if (!pendingPreviewSpawns.add(ownerKey)) {
      previewCapacity.release();
      return true;
    }

    WorldRef world = AdaptApi.platform().host().world(key.worldId());
    if (world == null) {
      pendingPreviewSpawns.remove(ownerKey);
      previewCapacity.release();
      return false;
    }

    Runnable spawnTask = () -> {
      boolean retainedCapacity = false;
      try {
        if (!pendingPreviewSpawns.contains(ownerKey) || !totalMap.containsKey(playerId)) {
          return;
        }

        BlockRef targetBlock = world.blockAt(key.x(), key.y(), key.z());
        BlockDisplayRef live = displays.get(key);
        if (live != null) {
          if (live.isValid()) {
            if (!live.block().equals(sourceData)) {
              live.setBlock(sourceData);
            }
            return;
          }
          if (displays.remove(key, live)) {
            previewCapacity.release();
          }
        }

        BlockDisplayRef spawned = world.spawnBlockDisplay(targetBlock.location(), sourceData, (BlockDisplayRef display) -> {
          display.setPersistent(false);
          display.setInvulnerable(true);
          display.setGravity(false);
          display.setSilent(true);
          display.setVisibleByDefault(false);
          display.setInterpolationDuration(2);
          display.setTeleportDuration(1);
          display.setViewRange((float) clampDisplayViewRange(getConfig().displayEntityViewRange));
          display.setShadowRadius(0f);
          display.setBrightness(new Brightness(15, 15));
        });
        if (spawned == null) {
          return;
        }
        if (!totalMap.containsKey(playerId)) {
          spawned.remove();
          return;
        }
        BlockDisplayRef raced = displays.putIfAbsent(key, spawned);
        if (raced != null) {
          spawned.remove();
          refreshPreviewDisplay(displays, key, raced, sourceData);
          return;
        }
        retainedCapacity = true;
        showPreviewToOwner(playerId, spawned);
      } finally {
        boolean heldReservation = pendingPreviewSpawns.remove(ownerKey);
        if (!retainedCapacity && heldReservation) {
          previewCapacity.release();
        }
      }
    };

    Loc location = new Loc(world, key.x() + 0.5, key.y(), key.z() + 0.5);
    if (!AdaptApi.scheduler().runAt(location, spawnTask)) {
      pendingPreviewSpawns.remove(ownerKey);
      previewCapacity.release();
      return false;
    }
    AdaptApi.scheduler().runGlobal(() -> {
      if (pendingPreviewSpawns.remove(ownerKey) && !displays.containsKey(key)) {
        previewCapacity.release();
      }
    }, 20);
    return true;
  }

  private void refreshPreviewDisplay(Map<PreviewKey, BlockDisplayRef> displays, PreviewKey key,
                                     BlockDisplayRef display, BlockStateRef sourceData) {
    if (!AdaptApi.scheduler().runEntity(display, () -> {
      if (!display.isValid()) {
        if (displays.remove(key, display)) {
          previewCapacity.release();
        }
        return;
      }
      if (!display.block().equals(sourceData)) {
        display.setBlock(sourceData);
      }
    })) {
      if (displays.remove(key, display)) {
        previewCapacity.release();
      }
    }
  }

  private void clearStalePreviewDisplays(UUID playerId, Set<PreviewKey> activePreviews) {
    Map<PreviewKey, BlockDisplayRef> displays = previewDisplays.get(playerId);
    if (displays == null || displays.isEmpty()) {
      return;
    }

    for (Map.Entry<PreviewKey, BlockDisplayRef> entry : displays.entrySet()) {
      PreviewKey key = entry.getKey();
      if (key == null || activePreviews.contains(key)) {
        continue;
      }

      BlockDisplayRef removed = entry.getValue();
      if (removed != null && displays.remove(key, removed)) {
        previewCapacity.release();
        removeDisplayEntity(removed);
      }
    }

    if (displays.isEmpty()) {
      previewDisplays.remove(playerId, displays);
    }
  }

  private void clearPreviewDisplays(UUID playerId) {
    Map<PreviewKey, BlockDisplayRef> displays = previewDisplays.remove(playerId);
    clearPreviewDisplays(displays);
  }

  private void clearResidualPreview(PlayerRef p) {
    if (totalMap.isEmpty() && previewDisplays.isEmpty()) {
      return;
    }

    UUID playerId = p.uuid();
    if (totalMap.containsKey(playerId) || previewDisplays.containsKey(playerId)) {
      clearPlayerPreview(playerId);
    }
  }

  private void clearPlayerPreview(UUID playerId) {
    MarkPort.current().clearViewer(MARK_CHANNEL, playerId);
    totalMap.remove(playerId);
    extraPlans.remove(playerId);
    waterPlans.remove(playerId);
    viewportSignatures.remove(playerId);
    lastViewportCheck.remove(playerId);
    clearPreviewDisplays(playerId);
  }

  private void clearPreviewDisplays(Map<PreviewKey, BlockDisplayRef> displays) {
    if (displays == null || displays.isEmpty()) {
      return;
    }

    for (Map.Entry<PreviewKey, BlockDisplayRef> entry : displays.entrySet()) {
      BlockDisplayRef display = entry.getValue();
      if (display != null && displays.remove(entry.getKey(), display)) {
        previewCapacity.release();
        removeDisplayEntity(display);
      }
    }
  }

  private void removeDisplayEntity(EntityRef entity) {
    if (entity == null) {
      return;
    }
    displayRemovalQueue.add(entity);
    setInterval(MIN_INTERVAL_MILLIS);
    if (!isBursting()) {
      retick();
    }
  }

  private void drainDisplayRemovals() {
    EntityRef entity;
    int dispatched = 0;
    while (dispatched < MAX_DISPLAY_REMOVALS_PER_TICK && (entity = displayRemovalQueue.poll()) != null) {
      removeDisplayEntityNow(entity);
      dispatched++;
    }
  }

  private void removeDisplayEntityNow(EntityRef entity) {
    AdaptApi.scheduler().runEntity(entity, () -> {
      if (entity.isValid()) {
        entity.remove();
      }
    });
  }

  private void showPreviewToOwner(UUID playerId, EntityRef entity) {
    if (entity == null) {
      return;
    }

    PlayerRef owner = AdaptApi.platform().host().player(playerId);
    if (owner == null) {
      return;
    }

    AdaptApi.scheduler().runEntity(owner, () -> {
      if (owner.isOnline()) {
        AdaptApi.platform().viewers().showEntity(owner, entity);
      }
    });
  }

  static int previewBatchEnd(int startIndex, int ownerCount) {
    return Math.min(Math.max(0, ownerCount), Math.max(0, startIndex) + MAX_PREVIEW_OWNERS_PER_TICK);
  }

  static int clampPreviewBlocks(int configured, int reach) {
    int side = (reach * 2) + 1;
    return Math.max(1, Math.min(side * side, configured * reach * reach));
  }

  static double clampDisplayViewRange(double configured) {
    return Math.max(0.25D, Math.min(2D, configured));
  }

  @Override
  public void unregister() {
    placementKey.cancel();
    placementKey = Subscription.NONE;
    super.unregister();
    totalMap.clear();
    viewportSignatures.clear();
    lastViewportCheck.clear();
    pendingPreviewSpawns.clear();
    pendingSneakPreviews.clear();
    for (Map<PreviewKey, BlockDisplayRef> displays : previewDisplays.values()) {
      for (BlockDisplayRef display : displays.values()) {
        removeDisplayEntityNow(display);
      }
    }
    previewDisplays.clear();
    previewCapacity.reset();
    EntityRef queuedRemoval;
    while ((queuedRemoval = displayRemovalQueue.poll()) != null) {
      removeDisplayEntityNow(queuedRemoval);
    }
    previewOwners = List.of();
    previewOwnerIndex = 0;
  }

  private record PreviewKey(UUID worldId, int x, int y, int z) {
    private static PreviewKey of(BlockRef block) {
      return new PreviewKey(block.world().uid(), block.x(), block.y(), block.z());
    }
  }

  private record PreviewOwnerKey(UUID playerId, PreviewKey previewKey) {
  }

  private record ViewportSignature(UUID worldId, int x, int y, int z, BlockFace face, Id material) {
    private static ViewportSignature of(BlockRef block, BlockFace face, Id material) {
      return new ViewportSignature(block.world().uid(), block.x(), block.y(), block.z(), face, material);
    }
  }

  static final class PreviewWorkBudget {
    private final int limit;
    private final AtomicLong state = new AtomicLong();

    PreviewWorkBudget(int limit) {
      this.limit = Math.max(0, limit);
    }

    boolean tryReserve(long nowMillis) {
      int tick = (int) (Math.max(0L, nowMillis) / MIN_INTERVAL_MILLIS);
      while (true) {
        long current = state.get();
        int currentTick = (int) (current >>> 32);
        int used = (int) current;
        if (currentTick == tick && used >= limit) {
          return false;
        }
        int nextUsed = currentTick == tick ? used + 1 : 1;
        long next = (Integer.toUnsignedLong(tick) << 32) | Integer.toUnsignedLong(nextUsed);
        if (state.compareAndSet(current, next)) {
          return nextUsed <= limit;
        }
      }
    }
  }

  static final class PreviewCapacity {
    private final int limit;
    private final AtomicInteger active = new AtomicInteger();

    PreviewCapacity(int limit) {
      this.limit = Math.max(0, limit);
    }

    boolean tryAcquire() {
      while (true) {
        int current = active.get();
        if (current >= limit) {
          return false;
        }
        if (active.compareAndSet(current, current + 1)) {
          return true;
        }
      }
    }

    void release() {
      int current = active.get();
      while (current > 0 && !active.compareAndSet(current, current - 1)) {
        current = active.get();
      }
    }

    int active() {
      return active.get();
    }

    void reset() {
      active.set(0);
    }
  }

  @ConfigDescription("Place multiple blocks at once while sneaking with a matching block.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Max Blocks for the Architect Placement adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public int maxBlocks = 20;
    @ConfigDoc(value = "Use owner-only block display previews instead of particles for the wand guide.", impact = "True shows ghost blocks only to the wand user; false keeps particle outlines.")
    boolean useDisplayEntities = true;
    @ConfigDoc(value = "View range used for wand preview display entities.", impact = "Lower values hide previews sooner; higher values keep them visible from farther away.")
    double displayEntityViewRange = 0.75;
    @ConfigDoc(value = "How far a masterworked wand aims at a face, in blocks.", impact = "Higher values let the wand fill faces from farther away.")
    int masterworkAimReach = 12;

    public Config() {
      baseCost = 5;
      costFactor = 1;
      maxLevel = 1;
      initialCost = 6;
    }
  }

  public enum Control { SNEAK, ARMED }

  public enum Materials { ALL, WOOD, STONE, GLASS }
}
