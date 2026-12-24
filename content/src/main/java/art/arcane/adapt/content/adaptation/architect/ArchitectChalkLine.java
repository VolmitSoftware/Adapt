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

import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.item.VanillaUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Plan;
import art.arcane.adapt.content.item.ChalkWandItem.Plane;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.crafting.SurveyorsReach;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.block.CrafterCraftEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerGameModeChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerRespawnEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

public class ArchitectChalkLine extends SimpleAdaptation<ArchitectChalkLine.Config> {
  private static final long MIN_INTERVAL_MILLIS = 50L;
  public static final CustomItem.Definition<CustomItem.Plain> ITEM = CustomItem.builder(Id.adapt("chalk"), ChalkWandItem.MATERIAL)
      .recognisedBy(ChalkWandItem::isChalkItem)
      .allow(VanillaUse.USE)
      .claimsGestures((ItemRef item) -> claimsGesture(AdaptEventBus.dispatching()))
      .build();
  public static final Id ID = Id.adapt("architect/chalk_line");
  public static final PlayerPreference<GuideColor> COLOR = PlayerPreference.of("color", GuideColor.class, GuideColor.SHAPE, List.of(
          new PlayerPreference.Choice<>(GuideColor.SHAPE, Text.key("adapt.architectchalkline.preferences.preference_color_shape"), Id.minecraft("white_stained_glass"), 1),
          new PlayerPreference.Choice<>(GuideColor.AQUA, Text.key("adapt.architectchalkline.preferences.preference_color_aqua"), Id.minecraft("cyan_stained_glass"), 1),
          new PlayerPreference.Choice<>(GuideColor.GOLD, Text.key("adapt.architectchalkline.preferences.preference_color_gold"), Id.minecraft("yellow_stained_glass"), 1),
          new PlayerPreference.Choice<>(GuideColor.PURPLE, Text.key("adapt.architectchalkline.preferences.preference_color_purple"), Id.minecraft("purple_stained_glass"), 1))).labelled(Text.key("adapt.architectchalkline.preferences.preference_color"));
  public static final PlayerPreference<CommonPreferences.Scale> DENSITY = CommonPreferences.scale("density", Text.key("adapt.architectchalkline.preferences.preference_density"));

  private static final int CHALK_LEVELS = 2;
  private static final int TAPE_LEVEL = 1;
  private static final String WAND_RECIPE = "architect-chalk-wand";
  private static final String TAPE_RECIPE = "architect-measuring-tape";
  private static final Set<String> RECIPES = Set.of(WAND_RECIPE, TAPE_RECIPE);
  private static final int HOTBAR_SLOTS = 9;
  private static final int MAX_PLAYERS_PER_TICK = 32;
  private static final int MARKERS_PER_RECONCILIATION = 8;
  private static final int HARD_MAX_GUIDE_BLOCKS = 128;
  private static final int LENT_MAX_GUIDE_BLOCKS = 512;
  private static final long HELD_WAND_SCAN_MILLIS = 250L;
  private static final long IDLE_SCAN_MILLIS = Long.MAX_VALUE;
  private static final Id AIR = Id.minecraft("air");
  private static final Id CAVE_AIR = Id.minecraft("cave_air");
  private static final Id VOID_AIR = Id.minecraft("void_air");
  private static final List<FillInterceptor> FILL_INTERCEPTORS = new CopyOnWriteArrayList<>();
  private static final Map<Id, Predicate<PlayerRef>> SWAP_YIELDS = new ConcurrentHashMap<>();
  private static final Map<Id, BiPredicate<PlayerRef, BlockRef>> BREAK_YIELDS = new ConcurrentHashMap<>();
  private final Map<UUID, VisiblePreview> visiblePreviews = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> markerCursors = playerState();
  private final Set<UUID> heldPlannedWands = ConcurrentHashMap.newKeySet();
  private final Set<UUID> pendingRefreshes = ConcurrentHashMap.newKeySet();
  private List<UUID> scanPlayers = List.of();
  private int scanIndex;
  private long nextScanAt;
  private Subscription modeKey = Subscription.NONE;

  public ArchitectChalkLine() {
    super(ID);
    needs(PlatformNeed.partialFeature(EngineFeature.ITEM_STACK_LIMITS, "chalk wands stack like sticks"));
    registerConfiguration(ArchitectChalkLine.Config.class);
    registerItem(ITEM);
    setIcon(Id.minecraft("string"));
    setInterval(IDLE_SCAN_MILLIS);
    nextScanAt = System.currentTimeMillis() + HELD_WAND_SCAN_MILLIS;
    registerRecipe(RecipeSpec.shaped(Id.adapt(WAND_RECIPE), List.of("S", "T"),
        Map.of('S', Ingredient.of(Id.minecraft("string")), 'T', Ingredient.of(Id.minecraft("stick"))),
        ChalkWandItem.create(Mode.LINE)).withRequiredLevel(Mode.LINE.requiredLevel()));
    registerRecipe(RecipeSpec.shaped(Id.adapt(TAPE_RECIPE), List.of("S", "P"),
        Map.of('S', Ingredient.of(Id.minecraft("string")), 'P', Ingredient.of(Id.minecraft("paper"))),
        ChalkWandItem.createTape()).withRequiredLevel(TAPE_LEVEL));
    registerGiveItem(Id.adapt("architect/chalk/wand"), () -> ChalkWandItem.create(Mode.LINE));
    registerGiveItem(Id.adapt("architect/chalk/measuring_tape"), ChalkWandItem::createTape);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("string"))
        .key("challenge_architect_chalk_line_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("string"))
            .key("challenge_architect_chalk_line_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_architect_chalk_line_50", "architect.chalk-line.guides-drafted", 50, 300);
    registerMilestone("challenge_architect_chalk_line_500", "architect.chalk-line.guides-drafted", 500, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, COLOR, DENSITY);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    clearPlayerState(player.player().uuid());
    refreshHeldState(player.player());
  }


  @Override
  protected void onRuntimeActivated() {
    modeKey = BindingRoute.on(this, ArchitectDeclarations.BIND_CHALK_MODE, (PlayerRef player) -> {
      if (ChalkWandItem.read(player.inventory().mainHand()) != null) {
        cycleMode(player, 1);
      }
    });
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      withPlayerThread(player, () -> refreshHeldState(player));
    }
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    for (Mode mode : Mode.values()) {
      if (mode.requiredLevel() == level) {
        v.addLore(TextFormat.GREEN + "+ " + mode.nameKey().resolve());
      }
    }
    if (level == TAPE_LEVEL) {
      v.addLore(TextFormat.GREEN + "+ " + Text.key("adapt.architect.chalk_line.tool.tape.name").resolve());
    }
  }




  @Handle(priority = EventPriority.HIGHEST)
  public void on(CraftItemEvent event) {
    PlayerRef player = event.player();
    Id recipeKey = event.recipeKey();
    if (player == null || recipeKey == null) {
      return;
    }
    if (!"adapt".equals(recipeKey.namespace())) {
      return;
    }

    if (!RECIPES.contains(recipeKey.path()) || getLevel(player) >= TAPE_LEVEL) {
      return;
    }

    event.setCancelled(true);
    HudStatus.show(player, TextFormat.RED + Text.key("adapt.architect.chalk_line.requires_level").resolve()
        + " " + TAPE_LEVEL);
    fx(player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player)
        .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.45F, 0.7F);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(CrafterCraftEvent event) {
    Id recipeKey = event.recipeKey();
    if (recipeKey != null && "adapt".equals(recipeKey.namespace())
        && RECIPES.contains(recipeKey.path())) {
      event.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent event) {
    Hand handSlot = event.hand();
    if (handSlot == Hand.OFF_HAND) {
      denyOffHandHalf(event);
      return;
    }
    if (handSlot != null && handSlot != Hand.MAIN_HAND) {
      return;
    }

    PlayerRef player = event.player();
    ItemRef hand = player.inventory().mainHand();
    if (ChalkWandItem.isTape(hand)) {
      measure(event, player, hand);
      return;
    }
    WandData wand = ChalkWandItem.read(hand);
    if (wand == null) {
      placeNext(event, player, hand);
      return;
    }
    if (wand.legacy()) {
      hand = ChalkWandItem.upgrade(hand);
      player.inventory().setMainHand(hand);
      wand = ChalkWandItem.read(hand);
    }
    InteractAction action = event.action();
    if (clearing(player) && (action == InteractAction.LEFT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_AIR)) {
      event.setUseItem(UseResult.DENY);
      ChalkWandItem.writePlan(hand, Plan.empty());
      player.inventory().setMainHand(hand);
      replacePreview(player, new Guide(wand.mode(), Plan.empty(), false), settings(player));
      HudStatus.show(player, TextFormat.GRAY + Text.key("adapt.architect.chalk_line.cleared").resolve());
      fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
          .sound(Sounds.BLOCK_AMETHYST_BLOCK_BREAK, 0.4F, 0.9F);
      return;
    }

    BlockRef clicked = event.clickedBlock();
    if (action == InteractAction.LEFT_CLICK_BLOCK && clicked != null && yieldsBreak(player, clicked)) {
      return;
    }
    BlockFace face = event.clickedFace();
    if (action == InteractAction.LEFT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_AIR) {
      BlockHit far = event.blockWithheld() ? null : farHit(player);
      if (far == null) {
        return;
      }
      clicked = far.block();
      face = far.face();
      action = action == InteractAction.LEFT_CLICK_AIR ? InteractAction.LEFT_CLICK_BLOCK : InteractAction.RIGHT_CLICK_BLOCK;
    } else if (action != InteractAction.LEFT_CLICK_BLOCK && action != InteractAction.RIGHT_CLICK_BLOCK) {
      return;
    }

    event.setUseItem(UseResult.DENY);
    event.setUseBlock(UseResult.DENY);
    event.setCancelled(true);
    if (clicked == null || face == null) {
      return;
    }

    setPoint(player, hand, wand, clicked, face, action == InteractAction.LEFT_CLICK_BLOCK, true);
  }

  /**
   * Sets the point a click on {@code face} of {@code clicked} picks: a new start, or the next point of the wand's guide.
   * The plan is written onto {@code hand}, and back into the main hand when {@code held}; false when refused.
   */
  private boolean setPoint(PlayerRef player, ItemRef hand, WandData wand, BlockRef clicked, BlockFace face, boolean start,
                           boolean held) {
    BlockRef target = clicked.relative(face);
    Loc targetLocation = target.location();
    int activeLevel = getActiveInteractLevel(player, targetLocation);
    if (activeLevel < wand.mode().requiredLevel()) {
      refuseLevel(player, wand.mode().requiredLevel());
      return false;
    }

    WorldRef world = target.world();
    if (target.y() < world.minHeight() || target.y() >= world.maxHeight()) {
      return false;
    }

    Point point = new Point(target.x(), target.y(), target.z());
    PreviewSettings previewSettings = settings(player);
    SelectionResult result = start
        ? selectStart(world.uid(), point, Plane.fromFace(face))
        : selectNext(wand.mode(), wand.plan(), world, point, previewSettings);
    if (!result.accepted()) {
      HudStatus.show(player, TextFormat.RED + result.messageKey().resolve());
      fx(targetLocation.add(0.5D, 0.5D, 0.5D), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player)
          .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.4F, 0.8F);
      return false;
    }

    if (!ChalkWandItem.writePlan(hand, result.plan())) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.architect.chalk_line.invalid_plan").resolve());
      return false;
    }
    if (held) {
      player.inventory().setMainHand(hand);
    }

    replacePreview(player, new Guide(wand.mode(), result.plan(), false), previewSettings);
    Text size = result.completed() ? ArchitectChalkMeasure.guide(wand.mode(), result.plan(), arcRadiusLimit()) : null;
    HudStatus.show(player, TextFormat.AQUA + result.messageKey().resolve()
        + (size == null ? "" : TextFormat.GRAY + "  " + size.resolve()));
    fx(target.location().add(0.5D, 0.5D, 0.5D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.45F, result.completed() ? 1.7F : 1.2F);
    SurveyorsReach.pointSet(player, clicked, face);
    if (result.completed()) {
      addStat(player, "architect.chalk-line.guides-drafted", 1);
      Mutations.landed(this, player);
      xp(player, getConfig().xpPerGuide);
    }
    return true;
  }

  /**
   * Adds the next guide point to {@code wand} as a right click on {@code face} of {@code block} does, or starts the guide
   * when it has none in this world, under the same level, distance and size rules. The plan is written onto
   * {@code wand}, and into the main hand when that is where the wand is; false when refused.
   */
  public boolean addPoint(PlayerRef player, ItemRef wand, BlockRef block, BlockFace face) {
    WandData data = ChalkWandItem.read(wand);
    if (data == null || data.legacy()) {
      return false;
    }
    boolean start = data.plan().isEmpty() || !block.world().uid().equals(data.plan().worldId());
    boolean held = wand.equals(player.inventory().mainHand());
    return setPoint(player, wand, data, block, face, start, held);
  }

  /** Hold the plan in the off hand. Any visible point, including an already filled one, advances the same outline. */
  private void placeNext(PlayerInteractEvent event, PlayerRef player, ItemRef hand) {
    if (event.action() != InteractAction.RIGHT_CLICK_BLOCK && event.action() != InteractAction.RIGHT_CLICK_AIR
        || event.isUseDenied() || event.useItem() == UseResult.DENY) {
      return;
    }
    WandData wand = ChalkWandItem.read(player.inventory().offHand());
    if (wand == null || wand.plan().isEmpty() || getActiveLevel(player) < wand.mode().requiredLevel()) {
      return;
    }
    BlockStateRef state = ArchitectBuilds.placedState(hand);
    if (state == null) {
      return;
    }
    List<Point> drawing = guide(player, wand);
    if (drawing.isEmpty() || !pointedAt(event, player, drawing)) {
      return;
    }
    List<Point> path = ArchitectChalkFill.fill(wand.mode(), wand.plan(), ArchitectChalkFill.Shape.OUTLINE,
        1, 1, arcRadiusLimit());
    if (path.isEmpty() || path.size() > settings(player).maxGuideBlocks()) {
      return;
    }
    event.setCancelled(true);
    if (BuildBatches.isRunning(player)) {
      return;
    }
    WorldRef world = player.world();
    for (Point point : path) {
      if (!world.isChunkLoaded(point.x() >> 4, point.z() >> 4)
          || !AdaptApi.scheduler().owns(world, point.x() >> 4, point.z() >> 4)) {
        continue;
      }
      BlockRef spot = world.blockAt(point.x(), point.y(), point.z());
      if (!isGuideSpaceDrawable(spot) || getActiveBlockPlaceLevel(player, spot.location()) <= 0) {
        continue;
      }
      BuildBatches.start(BuildBatch.of(this, player).limit(1).pace(1)
          .place(spot, state, hand.copyWithAmount(1))
          .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)))
          .undoable(WreckingHand.kept(player))
          .onDone(result -> {
            if (result.placed() > 0) {
              WreckingHand.site(player, result.blocks());
              clearMarker(player.uuid(), new Guide(wand.mode(), wand.plan(), false), GuidePoint.of(spot));
              VisiblePreview visible = visiblePreviews.get(player.uuid());
              if (visible != null) {
                visible.renderedPoints().remove(GuidePoint.of(spot));
              }
            } else {
              HudStatus.show(player, ArchitectBuilds.report(result));
            }
          }).build());
      return;
    }
    HudStatus.show(player, Text.key("adapt.upgrade.architect.master_builder.nothing").resolve());
  }

  private boolean pointedAt(PlayerInteractEvent event, PlayerRef player, List<Point> drawing) {
    BlockRef clicked = event.clickedBlock();
    if (clicked != null) {
      BlockRef beside = event.clickedFace() == null ? clicked : clicked.relative(event.clickedFace());
      return drawing.contains(new Point(clicked.x(), clicked.y(), clicked.z()))
          || drawing.contains(new Point(beside.x(), beside.y(), beside.z()));
    }
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    double range = ArchitectReach.reach(player, masterworked(player) ? getConfig().masterworkClickReach : 5);
    BlockHit wall = player.world().rayTraceBlockHit(eye.position(), look, range, false);
    if (wall != null) {
      range = Math.min(range, wall.position().distance(eye.position()));
    }
    Set<Point> cells = Set.copyOf(drawing);
    for (double step = 0.1; step <= range; step += 0.1) {
      Vec3 ray = eye.position().add(look.multiply(step));
      if (cells.contains(new Point((int) Math.floor(ray.x()), (int) Math.floor(ray.y()), (int) Math.floor(ray.z())))) {
        return true;
      }
    }
    return false;
  }

  /** The client repeats a chalk click with the off hand; denying that half keeps it from placing the off-hand block. */
  private void denyOffHandHalf(PlayerInteractEvent event) {
    PlayerRef player = event.player();
    ItemRef main = player.inventory().mainHand();
    if (!ChalkWandItem.isTape(main) && ChalkWandItem.read(main) == null) {
      return;
    }
    InteractAction action = event.action();
    boolean onBlock = action == InteractAction.LEFT_CLICK_BLOCK || action == InteractAction.RIGHT_CLICK_BLOCK;
    boolean reached = (action == InteractAction.LEFT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_AIR)
        && !event.blockWithheld() && farHit(player) != null;
    if (onBlock || reached) {
      event.setCancelled(true);
    }
  }

  /**
   * Swapping hands with a chalk wand held steps its mode forward, or back while sneaking, instead of swapping, unless
   * the player's client binds that to a key of its own.
   */
  @Handle(priority = EventPriority.HIGHEST)
  public void onModeSwap(PlayerSwapHandItemsEvent event) {
    PlayerRef player = event.player();
    if (ChalkWandItem.read(player.inventory().mainHand()) == null || getActiveLevel(player) <= 0 || yields(player)) {
      return;
    }
    if (!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_CHALK_MODE)) {
      if (BindingRoute.down(player, ArchitectDeclarations.BIND_CHALK_MODE)) {
        event.setCancelled(true);
      }
      return;
    }
    event.setCancelled(true);
    cycleMode(player, player.isSneaking() ? -1 : 1);
  }

  private boolean clearing(PlayerRef player) {
    return !BindingRoute.vanilla(player, ArchitectDeclarations.BIND_CHALK_CLEAR)
        ? BindingRoute.down(player, ArchitectDeclarations.BIND_CHALK_CLEAR)
        : player.isSneaking();
  }

  private void refuseLevel(PlayerRef player, int level) {
    HudStatus.show(player, TextFormat.RED + Text.key("adapt.architect.chalk_line.requires_level").resolve()
        + " " + level);
    fx(player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player)
        .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.45F, 0.7F);
  }

  /** Steps the held wand's mode, keeping as much of its guide as the new mode can draw. */
  private void cycleMode(PlayerRef player, int step) {
    ItemRef hand = player.inventory().mainHand();
    WandData wand = ChalkWandItem.read(hand);
    if (wand == null) {
      return;
    }
    if (wand.legacy()) {
      hand = ChalkWandItem.upgrade(hand);
      wand = ChalkWandItem.read(hand);
    }
    Mode mode = wand.mode().cycle(step, getActiveLevel(player));
    PreviewSettings previewSettings = settings(player);
    Plan plan = carryPlan(mode, wand.plan(), previewSettings);
    ChalkWandItem.setMode(hand, mode);
    ChalkWandItem.writePlan(hand, plan);
    player.inventory().setMainHand(hand);
    replacePreview(player, new Guide(mode, plan, false), previewSettings);
    Text size = ArchitectChalkMeasure.guide(mode, plan, arcRadiusLimit());
    HudStatus.show(player, TextFormat.AQUA + mode.nameKey().resolve()
        + (size == null ? "" : TextFormat.GRAY + "  " + size.resolve()));
    fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .sound(Sounds.UI_BUTTON_CLICK, 0.3F, step < 0 ? 1.2F : 1.5F);
  }

  /** The guide a wand keeps on turning to {@code mode}: its leading points while they still draw, else its start. */
  private Plan carryPlan(Mode mode, Plan plan, PreviewSettings settings) {
    if (plan == null || plan.isEmpty()) {
      return Plan.empty();
    }
    int keep = mode == Mode.POLYLINE ? settings.maxPolylineVertices() : mode.maxPoints();
    List<Point> points = plan.points();
    Plan carried = new Plan(plan.worldId(), points.subList(0, Math.min(keep, points.size())), plan.plane());
    if (carried.points().size() == 1) {
      return carried;
    }
    List<Point> geometry = buildGeometry(mode, carried, settings);
    WorldRef world = AdaptApi.platform().host().world(plan.worldId());
    if (geometry.isEmpty() || geometry.size() > settings.maxGuideBlocks() || world == null
        || !isWithinBuildHeight(geometry, world.minHeight(), world.maxHeight())) {
      return new Plan(plan.worldId(), List.of(points.getFirst()), plan.plane());
    }
    return carried;
  }

  /**
   * The measuring tape: a click on a block starts a measure, the next one reads it out and lays a guide between them,
   * and the one after starts over. Right-clicking the air reads out the chalk guide the player carries.
   */
  private void measure(PlayerInteractEvent event, PlayerRef player, ItemRef tape) {
    InteractAction action = event.action();
    if (getActiveInteractLevel(player, player.location()) < TAPE_LEVEL) {
      if (action == InteractAction.LEFT_CLICK_BLOCK || action == InteractAction.RIGHT_CLICK_BLOCK) {
        event.setCancelled(true);
        refuseLevel(player, TAPE_LEVEL);
      }
      return;
    }
    BlockRef clicked = event.clickedBlock();
    if (action == InteractAction.LEFT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_AIR) {
      event.setUseItem(UseResult.DENY);
      if (clearing(player)) {
        ChalkWandItem.writePlan(tape, Plan.empty());
        player.inventory().setMainHand(tape);
        hidePreview(player.uuid());
        HudStatus.show(player, TextFormat.GRAY + Text.key("adapt.architect.chalk_line.cleared").resolve());
        return;
      }
      BlockHit far = event.blockWithheld() ? null : farHit(player);
      if (far == null) {
        if (action == InteractAction.RIGHT_CLICK_AIR) {
          WandData wand = plannedWand(player);
          Text size = wand == null ? null : ArchitectChalkMeasure.guide(wand.mode(), wand.plan(), arcRadiusLimit());
          HudStatus.show(player, size == null
              ? TextFormat.GRAY + Text.key("adapt.architect.chalk_line.no_guide").resolve()
              : TextFormat.AQUA + wand.mode().nameKey().resolve() + TextFormat.GRAY + "  " + size.resolve());
        }
        return;
      }
      clicked = far.block();
    } else if (action != InteractAction.LEFT_CLICK_BLOCK && action != InteractAction.RIGHT_CLICK_BLOCK) {
      return;
    }
    event.setUseItem(UseResult.DENY);
    event.setUseBlock(UseResult.DENY);
    event.setCancelled(true);
    if (clicked == null) {
      return;
    }
    UUID worldId = clicked.world().uid();
    Point point = new Point(clicked.x(), clicked.y(), clicked.z());
    Plan current = ChalkWandItem.readTape(tape);
    boolean finishing = current != null && current.points().size() == 1 && worldId.equals(current.worldId());
    Plan plan = finishing
        ? new Plan(worldId, List.of(current.points().getFirst(), point), Plane.XZ)
        : new Plan(worldId, List.of(point), Plane.XZ);
    ChalkWandItem.writePlan(tape, plan);
    player.inventory().setMainHand(tape);
    replacePreview(player, new Guide(Mode.LINE, plan, true), settings(player));
    HudStatus.show(player, finishing
        ? TextFormat.AQUA + ArchitectChalkMeasure.tape(plan.points().getFirst(), point).resolve()
        : TextFormat.AQUA + Text.key("adapt.architect.chalk_line.tape_start").resolve());
    fx(clicked.location().add(0.5D, 0.5D, 0.5D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_TRIPWIRE_CLICK_ON, 0.4F, finishing ? 1.6F : 1.2F);
  }

  /** Masterwork: the block face the player aims at within the far click reach, so a click on the air picks it. */
  private @Nullable BlockHit farHit(PlayerRef player) {
    double reach = ArchitectReach.reach(player, masterworked(player) ? getConfig().masterworkClickReach : 0D);
    if (reach <= 0D) {
      return null;
    }
    Loc eye = player.eyeLocation();
    BlockHit hit = player.world().rayTraceBlockHit(eye.position(), eye.direction().normalize(), reach, false);
    return hit == null || hit.face() == null ? null : hit;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent event) {
    if (visiblePreviews.isEmpty()) {
      return;
    }
    GuidePoint placed = GuidePoint.of(event.block());
    for (Map.Entry<UUID, VisiblePreview> entry : visiblePreviews.entrySet()) {
      VisiblePreview preview = entry.getValue();
      if (preview.points().contains(placed)) {
        preview.renderedPoints().remove(placed);
        clearMarker(entry.getKey(), preview.guide(), placed);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent event) {
    clearPlayerState(event.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent event) {
    PlayerRef player = event.player();
    withPlayerThread(player, () -> refreshHeldState(player));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent event) {
    PlayerRef player = event.player();
    if (event.slot() != player.inventory().heldSlot()) {
      return;
    }
    refreshSoon(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerGameModeChangeEvent event) {
    refreshSoon(event.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerRespawnEvent event) {
    refreshSoon(event.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent event) {
    refreshSoon(event.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onSwapped(PlayerSwapHandItemsEvent event) {
    refreshSoon(event.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent event) {
    hidePreview(event.player().uuid());
    refreshSoon(event.player());
  }

  @Override
  public void onTick() {
    if (!hasPreviewRuntimeWork()) {
      parkPreviewRuntime();
      return;
    }

    long now = System.currentTimeMillis();
    if (scanIndex >= scanPlayers.size()) {
      if (now < nextScanAt) {
        setInterval(previewRuntimeInterval(true, nextScanAt - now));
        return;
      }
      LinkedHashSet<UUID> trackedPlayers = new LinkedHashSet<>(heldPlannedWands);
      trackedPlayers.addAll(visiblePreviews.keySet());
      scanPlayers = List.copyOf(trackedPlayers);
      scanIndex = 0;
      nextScanAt = now + HELD_WAND_SCAN_MILLIS;
    }

    int endIndex = scanBatchEnd(scanIndex, scanPlayers.size());
    while (scanIndex < endIndex) {
      UUID playerId = scanPlayers.get(scanIndex++);
      PlayerRef player = AdaptApi.platform().host().player(playerId);
      if (player == null) {
        clearPlayerState(playerId);
        continue;
      }
      withPlayerThread(player, () -> refreshHeldState(player));
    }
    if (!hasPreviewRuntimeWork()) {
      parkPreviewRuntime();
      return;
    }
    setInterval(scanIndex < scanPlayers.size()
        ? MIN_INTERVAL_MILLIS
        : previewRuntimeInterval(true, nextScanAt - now));
  }

  static int scanBatchEnd(int startIndex, int playerCount) {
    return Math.min(Math.max(0, playerCount), Math.max(0, startIndex) + MAX_PLAYERS_PER_TICK);
  }

  static long previewRuntimeInterval(boolean hasVisiblePreviews, long requestedDelay) {
    return hasVisiblePreviews
        ? Math.max(MIN_INTERVAL_MILLIS, requestedDelay)
        : IDLE_SCAN_MILLIS;
  }

  static int clampGuideBlocks(int configured) {
    return Math.max(16, Math.min(HARD_MAX_GUIDE_BLOCKS, configured));
  }

  static double clampSelectionDistance(double configured) {
    double value = Double.isFinite(configured) ? configured : 96D;
    return Math.max(8D, Math.min(128D, value));
  }

  static int clampPolylineVertices(int configured) {
    return Math.max(2, Math.min(32, configured));
  }

  static double clampCircleRadius(double configured) {
    double value = Double.isFinite(configured) ? configured : 15D;
    return Math.max(1D, Math.min(64D, value));
  }

  static double clampArcRadius(double configured) {
    double value = Double.isFinite(configured) ? configured : 64D;
    return Math.max(2D, Math.min(128D, value));
  }

  static double renderRangeSquared(double configured) {
    double value = Double.isFinite(configured) ? configured : 64D;
    double range = Math.max(8D, Math.min(96D, value));
    return range * range;
  }

  /**
   * The open spots of the guide drawn with the planned chalk wand the player carries in the off hand or hotbar, in the
   * player's world; none when they carry no planned wand. The player does not need Chalk Line to use a wand they hold.
   */
  public List<BlockRef> openGuideSpots(PlayerRef player) {
    WandData wand = ChalkWandItem.read(player.inventory().offHand());
    for (int slot = 0; slot < HOTBAR_SLOTS && (wand == null || wand.plan().isEmpty()); slot++) {
      wand = ChalkWandItem.read(player.inventory().item(slot));
    }
    List<Point> geometry = guide(player, wand);
    WorldRef world = player.world();
    List<BlockRef> open = new ArrayList<>(geometry.size());
    for (Point point : geometry) {
      if (point.y() >= world.minHeight() && point.y() < world.maxHeight()) {
        BlockRef spot = world.blockAt(point.x(), point.y(), point.z());
        if (isGuideSpaceDrawable(spot)) {
          open.add(spot);
        }
      }
    }
    return open;
  }

  /** Every point of the guide the wand holds, center included, when it lies in the player's world and within the player's limits; else none. */
  public List<Point> guide(PlayerRef player, WandData wand) {
    if (wand == null || wand.plan() == null || !player.world().uid().equals(wand.plan().worldId())) {
      return List.of();
    }
    PreviewSettings settings = settings(player);
    List<Point> geometry = buildGeometry(wand.mode(), wand.plan(), settings);
    WorldRef world = player.world();
    if (geometry.size() > settings.maxGuideBlocks() || !isWithinBuildHeight(geometry, world.minHeight(), world.maxHeight())) {
      return List.of();
    }
    return geometry;
  }

  /** The first chalk wand holding a guide in the off hand, then the hotbar; null when none does. */
  public static @Nullable WandData plannedWand(PlayerRef player) {
    WandData wand = ChalkWandItem.read(player.inventory().offHand());
    for (int slot = 0; slot < HOTBAR_SLOTS && (wand == null || wand.plan().isEmpty()); slot++) {
      wand = ChalkWandItem.read(player.inventory().item(slot));
    }
    return wand == null || wand.plan().isEmpty() ? null : wand;
  }

  /** Whether {@code block} is a cell of the guide the player's planned wand draws, in the player's world. */
  public boolean cellAt(PlayerRef player, BlockRef block) {
    return block.world().uid().equals(player.world().uid())
        && guide(player, plannedWand(player)).contains(new Point(block.x(), block.y(), block.z()));
  }

  /**
   * Replaces the guide on the player's chalk wand (main hand, then off hand, then hotbar) with {@code points} in
   * {@code mode} in the player's world, on the flat plane, under the same point, distance, size and height limits as a
   * drawn guide; false when they carry no wand or the guide does not fit.
   */
  public boolean setGuide(PlayerRef player, Mode mode, List<BlockPos> points) {
    if (points.isEmpty()) {
      return false;
    }
    List<Point> converted = new ArrayList<>(points.size());
    for (BlockPos pos : points) {
      converted.add(new Point(pos.x(), pos.y(), pos.z()));
    }
    Plan plan = new Plan(player.world().uid(), converted, Plane.XZ);
    PreviewSettings previewSettings = settings(player);
    List<Point> geometry = buildGeometry(mode, plan, previewSettings);
    WorldRef world = player.world();
    if (geometry.isEmpty() || geometry.size() > previewSettings.maxGuideBlocks()
        || !isWithinBuildHeight(geometry, world.minHeight(), world.maxHeight())) {
      return false;
    }
    int slot = wandSlot(player);
    if (slot == NO_SLOT) {
      return false;
    }
    ItemRef wand = slot == MAIN_HAND_SLOT ? player.inventory().mainHand()
        : slot == OFF_HAND_SLOT ? player.inventory().offHand() : player.inventory().item(slot);
    ChalkWandItem.setMode(wand, mode);
    if (!ChalkWandItem.writePlan(wand, plan)) {
      return false;
    }
    if (slot == MAIN_HAND_SLOT) {
      player.inventory().setMainHand(wand);
    } else if (slot == OFF_HAND_SLOT) {
      player.inventory().setOffHand(wand);
    } else {
      player.inventory().setItem(slot, wand);
    }
    refreshSoon(player);
    return true;
  }

  private static final int NO_SLOT = -3;
  private static final int MAIN_HAND_SLOT = -2;
  private static final int OFF_HAND_SLOT = -1;

  private static int wandSlot(PlayerRef player) {
    if (ChalkWandItem.read(player.inventory().mainHand()) != null) {
      return MAIN_HAND_SLOT;
    }
    if (ChalkWandItem.read(player.inventory().offHand()) != null) {
      return OFF_HAND_SLOT;
    }
    for (int slot = 0; slot < HOTBAR_SLOTS; slot++) {
      if (ChalkWandItem.read(player.inventory().item(slot)) != null) {
        return slot;
      }
    }
    return NO_SLOT;
  }

  /** The wand in the main hand when it holds a guide, else {@link #plannedWand}. */
  private static @Nullable WandData heldWand(PlayerRef player) {
    WandData held = ChalkWandItem.read(player.inventory().mainHand());
    return held != null && !held.plan().isEmpty() ? held : plannedWand(player);
  }

  /** A finished box guide's corners in its world. */
  public record Rect(WorldRef world, BlockPos min, BlockPos max) {
  }

  /** The finished box guide of the held or planned wand in the player's world, as its two corners; null when none. */
  public @Nullable Rect rectangle(PlayerRef player) {
    WandData wand = heldWand(player);
    if (wand == null || wand.mode() != Mode.CUBE || wand.plan().points().size() != 2
        || !player.world().uid().equals(wand.plan().worldId())) {
      return null;
    }
    Point a = wand.plan().points().getFirst();
    Point b = wand.plan().points().get(1);
    return new Rect(player.world(), new BlockPos(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z())),
        new BlockPos(Math.max(a.x(), b.x()), Math.max(a.y(), b.y()), Math.max(a.z(), b.z())));
  }

  /**
   * A finished circle, sphere or box guide as a shape test with its bounding box: a circle's disc in its plane, a
   * sphere's footprint (its widest circle, through its full height) and a box's volume.
   */
  public record Bounds(Mode mode, UUID worldId, Point center, double radius, Plane plane, BlockPos min, BlockPos max) {
    /** Whether the block at x, y, z lies inside the shape. */
    public boolean contains(int x, int y, int z) {
      if (x < min.x() || y < min.y() || z < min.z() || x > max.x() || y > max.y() || z > max.z()) {
        return false;
      }
      double limit = (radius + 0.5D) * (radius + 0.5D);
      return switch (mode) {
        case CIRCLE -> switch (plane) {
          case XY -> square(x - center.x()) + square(y - center.y()) <= limit;
          case XZ -> square(x - center.x()) + square(z - center.z()) <= limit;
          case YZ -> square(y - center.y()) + square(z - center.z()) <= limit;
        };
        case SPHERE -> square(x - center.x()) + square(z - center.z()) <= limit;
        default -> true;
      };
    }

    private static double square(double value) {
      return value * value;
    }
  }

  /** The held or planned wand's finished circle, sphere or box as {@link Bounds}; null for any other guide or none. */
  public static @Nullable Bounds guideBounds(PlayerRef player) {
    WandData wand = heldWand(player);
    if (wand == null || wand.plan().points().size() != 2) {
      return null;
    }
    Point first = wand.plan().points().getFirst();
    Point second = wand.plan().points().get(1);
    UUID worldId = wand.plan().worldId();
    Plane plane = wand.plan().plane();
    return switch (wand.mode()) {
      case CIRCLE -> {
        double radius = Math.sqrt(circleRadiusSquared(first, second, plane));
        int r = (int) Math.ceil(radius);
        yield new Bounds(Mode.CIRCLE, worldId, first, radius, plane,
            new BlockPos(first.x() - (plane == Plane.YZ ? 0 : r), first.y() - (plane == Plane.XZ ? 0 : r),
                first.z() - (plane == Plane.XY ? 0 : r)),
            new BlockPos(first.x() + (plane == Plane.YZ ? 0 : r), first.y() + (plane == Plane.XZ ? 0 : r),
                first.z() + (plane == Plane.XY ? 0 : r)));
      }
      case SPHERE -> {
        int r = ArchitectChalkGeometry.sphereRadius(first, second);
        yield new Bounds(Mode.SPHERE, worldId, first, r, Plane.XZ, new BlockPos(first.x() - r, first.y() - r, first.z() - r),
            new BlockPos(first.x() + r, first.y() + r, first.z() + r));
      }
      case CUBE -> new Bounds(Mode.CUBE, worldId, first, 0D, plane,
          new BlockPos(Math.min(first.x(), second.x()), Math.min(first.y(), second.y()), Math.min(first.z(), second.z())),
          new BlockPos(Math.max(first.x(), second.x()), Math.max(first.y(), second.y()), Math.max(first.z(), second.z())));
      default -> null;
    };
  }

  /** Asked before a chalk fill starts; returning true takes the fill over and the fill does not run. */
  @FunctionalInterface
  public interface FillInterceptor {
    boolean intercept(PlayerRef player, WandData guide, @Nullable ItemRef offHand);
  }

  /** Adds a pre-fill interceptor; the first that returns true consumes the fill. */
  public static Subscription onFill(FillInterceptor interceptor) {
    FILL_INTERCEPTORS.add(interceptor);
    return () -> FILL_INTERCEPTORS.remove(interceptor);
  }

  /** Runs the fill interceptors for a fill about to start; true when one consumed it. */
  public static boolean fillIntercepted(PlayerRef player, WandData guide, @Nullable ItemRef offHand) {
    for (FillInterceptor interceptor : FILL_INTERCEPTORS) {
      if (interceptor.intercept(player, guide, offHand)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Lets {@code owner} have sneak and swap-hands while a chalk wand is held and {@code when} holds: the wand then leaves
   * the swap alone instead of stepping its mode. {@code owner} replaces its earlier rule.
   */
  public static void yieldSwap(Id owner, Predicate<PlayerRef> when) {
    SWAP_YIELDS.put(owner, when);
  }

  /**
   * Lets {@code owner} break the block a held chalk wand left-clicks while {@code when} holds for it: the click then
   * starts the break instead of setting a point. {@code owner} replaces its earlier rule.
   */
  public static void yieldBreak(Id owner, BiPredicate<PlayerRef, BlockRef> when) {
    BREAK_YIELDS.put(owner, when);
  }

  private static boolean yieldsBreak(PlayerRef player, BlockRef block) {
    for (BiPredicate<PlayerRef, BlockRef> when : BREAK_YIELDS.values()) {
      if (when.test(player, block)) {
        return true;
      }
    }
    return false;
  }

  /** The wand claims every gesture except a swap or sneak toggle by a player a yield rule currently holds for. */
  static boolean claimsGesture(@Nullable AdaptEvent event) {
    if (event instanceof PlayerSwapHandItemsEvent swap) {
      return !yields(swap.player());
    }
    if (event instanceof PlayerToggleSneakEvent sneak) {
      return !yields(sneak.player());
    }
    return true;
  }

  static boolean yields(PlayerRef player) {
    for (Predicate<PlayerRef> when : SWAP_YIELDS.values()) {
      if (when.test(player)) {
        return true;
      }
    }
    return false;
  }

  /** The largest radius a three-point arc may have. */
  public double arcRadiusLimit() {
    return clampArcRadius(getConfig().maxArcRadius);
  }

  /** A guide marker draws wherever a normal placement would land: empty space or a replaceable occupant. */
  static boolean isGuideSpaceDrawable(BlockRef block) {
    if (block == null) {
      return true;
    }

    Id type = block.type();
    return AIR.equals(type)
        || CAVE_AIR.equals(type)
        || VOID_AIR.equals(type)
        || block.isReplaceable();
  }

  static boolean isWithinBuildHeight(List<Point> points, int minHeight, int maxHeight) {
    for (Point point : points) {
      if (point.y() < minHeight || point.y() >= maxHeight) {
        return false;
      }
    }
    return true;
  }

  private SelectionResult selectStart(UUID worldId, Point point, Plane plane) {
    Plan plan = new Plan(worldId, List.of(point), plane);
    return SelectionResult.accepted(plan, false, Text.key("adapt.architect.chalk_line.start_set"));
  }

  private SelectionResult selectNext(Mode mode, Plan current, WorldRef world, Point point,
                                     PreviewSettings settings) {
    UUID worldId = world.uid();
    if (current == null || current.isEmpty() || !worldId.equals(current.worldId())) {
      return SelectionResult.rejected(Text.key("adapt.architect.chalk_line.start_required"));
    }

    List<Point> controlPoints = current.points();
    Point distanceOrigin = mode == Mode.POLYLINE
        ? controlPoints.getLast()
        : controlPoints.getFirst();
    if (ArchitectChalkGeometry.squaredDistance(distanceOrigin, point) > settings.selectionDistanceSquared()) {
      return SelectionResult.rejected(Text.key("adapt.architect.chalk_line.too_far"));
    }
    if (point.equals(controlPoints.getLast())) {
      return SelectionResult.rejected(Text.key("adapt.architect.chalk_line.duplicate_point"));
    }

    Plan candidate;
    boolean completed;
    Text messageKey;
    switch (mode) {
      case LINE, CUBE -> {
        candidate = new Plan(worldId, List.of(controlPoints.getFirst(), point), current.plane());
        completed = true;
        messageKey = Text.key("adapt.architect.chalk_line.guide_ready");
      }
      case POLYLINE -> {
        if (controlPoints.size() >= settings.maxPolylineVertices()) {
          return SelectionResult.rejected(Text.key("adapt.architect.chalk_line.too_many_vertices"));
        }
        List<Point> vertices = new ArrayList<>(controlPoints);
        vertices.add(point);
        candidate = new Plan(worldId, vertices, current.plane());
        completed = true;
        messageKey = Text.key("adapt.architect.chalk_line.vertex_added");
      }
      case CIRCLE, SPHERE -> {
        double radiusSquared = mode == Mode.CIRCLE
            ? circleRadiusSquared(controlPoints.getFirst(), point, current.plane())
            : ArchitectChalkGeometry.squaredDistance(controlPoints.getFirst(), point);
        if (radiusSquared < 1D || radiusSquared > settings.circleRadiusSquared()) {
          return SelectionResult.rejected(Text.key("adapt.architect.chalk_line.invalid_radius"));
        }
        candidate = new Plan(worldId, List.of(controlPoints.getFirst(), point), current.plane());
        completed = true;
        messageKey = Text.key("adapt.architect.chalk_line.guide_ready");
      }
      case ARC -> {
        List<Point> arcPoints = new ArrayList<>(controlPoints.subList(0, Math.min(2, controlPoints.size())));
        arcPoints.add(point);
        candidate = new Plan(worldId, arcPoints, current.plane());
        completed = arcPoints.size() == 3;
        messageKey = completed
            ? Text.key("adapt.architect.chalk_line.guide_ready")
            : Text.key("adapt.architect.chalk_line.through_point_set");
      }
      default -> throw new IllegalStateException("Unsupported chalk mode " + mode);
    }

    List<Point> geometry = buildGeometry(mode, candidate, settings);
    if (geometry.isEmpty()) {
      return SelectionResult.rejected(Text.key("adapt.architect.chalk_line.invalid_shape"));
    }
    if (geometry.size() > settings.maxGuideBlocks()) {
      return SelectionResult.rejected(Text.key("adapt.architect.chalk_line.guide_too_large"));
    }
    if (!isWithinBuildHeight(geometry, world.minHeight(), world.maxHeight())) {
      return SelectionResult.rejected(Text.key("adapt.architect.chalk_line.guide_out_of_bounds"));
    }
    return SelectionResult.accepted(candidate, completed, messageKey);
  }

  private void refreshSoon(PlayerRef player) {
    UUID playerId = player.uuid();
    if (!pendingRefreshes.add(playerId)) {
      return;
    }

    if (!AdaptApi.scheduler().runEntity(player, () -> {
      pendingRefreshes.remove(playerId);
      if (!isRuntimeRegistered()) {
        return;
      }
      if (player.isOnline()) {
        refreshHeldState(player);
      } else {
        clearPlayerState(playerId);
      }
    }, 1)) {
      pendingRefreshes.remove(playerId);
      clearPlayerState(playerId);
    }
  }

  private void refreshHeldState(PlayerRef player) {
    ItemRef hand = player.inventory().mainHand();
    UUID playerId = player.uuid();
    WandData wand = ChalkWandItem.read(hand);
    if (wand != null && wand.legacy()) {
      hand = ChalkWandItem.upgrade(hand);
      player.inventory().setMainHand(hand);
      wand = ChalkWandItem.read(hand);
    }
    Plan tape = wand == null ? ChalkWandItem.readTape(hand) : null;
    if (wand == null && tape == null) {
      wand = ChalkWandItem.read(player.inventory().offHand());
    }
    Guide guide = wand != null ? new Guide(wand.mode(), wand.plan(), false)
        : tape != null ? new Guide(Mode.LINE, tape, true) : null;
    if (guide == null || guide.plan() == null || guide.plan().isEmpty()) {
      heldPlannedWands.remove(playerId);
      hidePreview(playerId);
      return;
    }

    heldPlannedWands.add(playerId);
    wakePreviewRuntime();
    if (getActiveLevel(player) < (guide.tape() ? TAPE_LEVEL : guide.mode().requiredLevel())) {
      hidePreview(player.uuid());
      return;
    }

    PreviewSettings previewSettings = settings(player);
    VisiblePreview current = visiblePreviews.get(player.uuid());
    if (current == null || !current.matches(guide, previewSettings)) {
      replacePreview(player, guide, previewSettings);
      return;
    }
    reconcilePreviewBatch(player, current);
  }

  private void replacePreview(PlayerRef player, Guide guide, PreviewSettings settings) {
    UUID playerId = player.uuid();
    Plan plan = guide.plan();
    List<Point> geometry = buildGeometry(guide.mode(), plan, settings);
    if (geometry.size() > settings.maxGuideBlocks()) {
      geometry = List.of();
    }
    WorldRef planWorld = plan == null || plan.worldId() == null ? null : AdaptApi.platform().host().world(plan.worldId());
    if (!geometry.isEmpty() && (planWorld == null
        || !isWithinBuildHeight(geometry, planWorld.minHeight(), planWorld.maxHeight()))) {
      geometry = List.of();
    }
    List<GuidePoint> guidePoints = toGuidePoints(plan, geometry);
    if (guidePoints.isEmpty()) {
      hidePreview(playerId);
      return;
    }
    VisiblePreview preview = VisiblePreview.create(guide, guidePoints, settings);
    visiblePreviews.put(playerId, preview);
    markerCursors.put(playerId, 0);
    wakePreviewRuntime();
    MarkPort.current().clearViewer(getId().toString(), playerId);
    displays().clearViewer(getId().toString(), playerId);
    Loc viewerLocation = player.location();
    for (GuidePoint point : guidePoints) {
      reconcileMarker(player, viewerLocation, preview, point);
    }
  }

  private void reconcilePreviewBatch(PlayerRef player, VisiblePreview preview) {
    List<GuidePoint> orderedPoints = preview.orderedPoints();
    if (orderedPoints.isEmpty()) {
      return;
    }

    UUID playerId = player.uuid();
    int start = Math.floorMod(markerCursors.getOrDefault(playerId, 0), orderedPoints.size());
    int count = Math.min(MARKERS_PER_RECONCILIATION, orderedPoints.size());
    Loc viewerLocation = player.location();
    for (int offset = 0; offset < count; offset++) {
      GuidePoint point = orderedPoints.get((start + offset) % orderedPoints.size());
      reconcileMarker(player, viewerLocation, preview, point);
    }
    markerCursors.put(playerId, (start + count) % orderedPoints.size());
  }

  private void reconcileMarker(PlayerRef player, Loc viewerLocation, VisiblePreview preview,
                               GuidePoint point) {
    UUID playerId = player.uuid();
    int stride = (int) Math.round(1D / preference(player, DENSITY).multiplier());
    if (Math.floorMod(point.x() + point.y() + point.z(), stride) != 0) {
      if (preview.renderedPoints().remove(point)) {
        clearMarker(playerId, preview.guide(), point);
      }
      return;
    }
    Rgb color = switch (preference(player, COLOR)) {
      case SHAPE -> displayColor(preview.guide());
      case AQUA -> new Rgb(0, 255, 255);
      case GOLD -> new Rgb(255, 255, 0);
      case PURPLE -> new Rgb(128, 0, 128);
    };
    WorldRef world = AdaptApi.platform().host().world(point.worldId());
    if (world == null
        || !world.equals(viewerLocation.world())
        || distanceSquared(viewerLocation, point) > preview.settings().renderRangeSquared()) {
      if (preview.renderedPoints().remove(point)) {
        clearMarker(playerId, preview.guide(), point);
      }
      return;
    }

    Loc markerLocation = new Loc(world, point.x(), point.y(), point.z());
    AdaptApi.scheduler().runAt(markerLocation, () -> {
      VisiblePreview current = visiblePreviews.get(playerId);
      if (current != preview || !current.points().contains(point)) {
        return;
      }
      if (!world.isChunkLoaded(point.x() >> 4, point.z() >> 4)) {
        if (preview.renderedPoints().remove(point)) {
          clearMarker(playerId, preview.guide(), point);
        }
        return;
      }
      if (!isGuideSpaceDrawable(world.blockAt(markerLocation))) {
        if (preview.renderedPoints().remove(point)) {
          clearMarker(playerId, preview.guide(), point);
        }
        return;
      }
      if (preview.renderedPoints().contains(point)
          && ArchitectMarks.renders(player) || preview.renderedPoints().contains(point) && displays().isShowing(
              getId().toString(), point.key(preview.guide()), playerId, markerLocation)) {
        return;
      }
      preview.renderedPoints().remove(point);
      if (!preview.renderedPoints().add(point)) {
        return;
      }

      Stroke stroke = stroke(preview, point, markerLocation);
      String key = point.key(preview.guide());
      if (ArchitectMarks.stroke(player, getId().toString(), key, stroke.start(), stroke.end(), color, 0)) {
        return;
      }
      BlockStateRef chalk = AdaptApi.platform().host().items().blockState(Id.minecraft("white_concrete_powder"));
      boolean scheduled = displays().showLine(getId().toString(), key, player, stroke.start(), stroke.end(),
          chalk, color, 0.035, 1200);
      if (!scheduled) {
        preview.renderedPoints().remove(point);
      }
    });
  }

  private static ViewerDisplayPort displays() {
    return ViewerDisplayPort.current();
  }

  private void clearMarker(UUID playerId, Guide guide, GuidePoint point) {
    MarkPort.current().clearViewerKey(getId().toString(), point.key(guide), playerId);
    displays().clearViewerKey(getId().toString(), point.key(guide), playerId);
  }

  private void hidePreview(UUID playerId) {
    VisiblePreview removed = visiblePreviews.remove(playerId);
    markerCursors.remove(playerId);
    if (removed != null) {
      MarkPort.current().clearViewer(getId().toString(), playerId);
      displays().clearViewer(getId().toString(), playerId);
    }
    parkPreviewRuntime();
  }

  private void clearPlayerState(UUID playerId) {
    pendingRefreshes.remove(playerId);
    heldPlannedWands.remove(playerId);
    visiblePreviews.remove(playerId);
    markerCursors.remove(playerId);
    MarkPort.current().clearViewer(getId().toString(), playerId);
    displays().clearViewer(getId().toString(), playerId);
    parkPreviewRuntime();
  }

  private void wakePreviewRuntime() {
    setInterval(HELD_WAND_SCAN_MILLIS);
    if (!isBursting()) {
      retick();
    }
  }

  private void parkPreviewRuntime() {
    if (hasPreviewRuntimeWork()) {
      return;
    }
    setInterval(IDLE_SCAN_MILLIS);
    if (hasPreviewRuntimeWork()) {
      wakePreviewRuntime();
    }
  }

  private boolean hasPreviewRuntimeWork() {
    return !heldPlannedWands.isEmpty() || !visiblePreviews.isEmpty();
  }

  private List<Point> buildGeometry(Mode mode, Plan plan, PreviewSettings settings) {
    if (plan == null || plan.isEmpty() || !isPlanWithinLimits(mode, plan, settings)) {
      return List.of();
    }

    List<Point> points = plan.points();
    if (points.size() == 1) {
      return List.of(points.getFirst());
    }
    return switch (mode) {
      case LINE -> ArchitectChalkGeometry.line(points.getFirst(), points.get(1));
      case POLYLINE -> ArchitectChalkGeometry.polyline(points);
      case CIRCLE -> circleWithCenter(points.getFirst(), points.get(1), plan.plane());
      case ARC -> points.size() == 2
          ? ArchitectChalkGeometry.line(points.getFirst(), points.get(1))
          : ArchitectChalkGeometry.arc(points.getFirst(), points.get(1), points.get(2), settings.maxArcRadius());
      case SPHERE -> ArchitectChalkGeometry.sphere(points.getFirst(), points.get(1));
      case CUBE -> ArchitectChalkGeometry.boxEdges(points.getFirst(), points.get(1));
    };
  }

  private boolean isPlanWithinLimits(Mode mode, Plan plan, PreviewSettings settings) {
    List<Point> points = plan.points();
    int maximumPoints = mode == Mode.POLYLINE ? settings.maxPolylineVertices() : mode.maxPoints();
    if (points.isEmpty() || points.size() > maximumPoints) {
      return false;
    }

    for (int index = 1; index < points.size(); index++) {
      Point origin = mode == Mode.POLYLINE ? points.get(index - 1) : points.getFirst();
      if (ArchitectChalkGeometry.squaredDistance(origin, points.get(index))
          > settings.selectionDistanceSquared()) {
        return false;
      }
    }
    if (points.size() == 2 && (mode == Mode.CIRCLE || mode == Mode.SPHERE)) {
      double radiusSquared = mode == Mode.CIRCLE
          ? circleRadiusSquared(points.getFirst(), points.get(1), plan.plane())
          : ArchitectChalkGeometry.squaredDistance(points.getFirst(), points.get(1));
      return radiusSquared >= 1D && radiusSquared <= settings.circleRadiusSquared();
    }
    return true;
  }

  private List<Point> circleWithCenter(Point center, Point radiusPoint, Plane plane) {
    Set<Point> points = new LinkedHashSet<>();
    points.add(center);
    points.addAll(ArchitectChalkGeometry.circle(center, radiusPoint, plane));
    return List.copyOf(points);
  }

  private List<GuidePoint> toGuidePoints(Plan plan, List<Point> geometry) {
    if (plan == null || plan.worldId() == null || geometry.isEmpty()) {
      return List.of();
    }
    List<GuidePoint> guidePoints = new ArrayList<>(geometry.size());
    for (Point point : geometry) {
      guidePoints.add(new GuidePoint(plan.worldId(), point.x(), point.y(), point.z()));
    }
    return List.copyOf(guidePoints);
  }

  private static double circleRadiusSquared(Point center, Point radiusPoint, Plane plane) {
    long first;
    long second;
    switch (plane) {
      case XY -> {
        first = (long) center.x() - radiusPoint.x();
        second = (long) center.y() - radiusPoint.y();
      }
      case XZ -> {
        first = (long) center.x() - radiusPoint.x();
        second = (long) center.z() - radiusPoint.z();
      }
      case YZ -> {
        first = (long) center.y() - radiusPoint.y();
        second = (long) center.z() - radiusPoint.z();
      }
      default -> throw new IllegalStateException("Unsupported chalk plane " + plane);
    }
    return (first * first) + (second * second);
  }

  private double distanceSquared(Loc location, GuidePoint point) {
    double deltaX = location.x() - (point.x() + 0.5D);
    double deltaY = location.y() - (point.y() + 0.5D);
    double deltaZ = location.z() - (point.z() + 0.5D);
    return (deltaX * deltaX) + (deltaY * deltaY) + (deltaZ * deltaZ);
  }

  private record Stroke(Loc start, Loc end) {
  }

  /** Follow the local tangent. A small break between dashes keeps individual build cells legible. */
  private static Stroke stroke(VisiblePreview preview, GuidePoint point, Loc at) {
    Plane plane = preview.guide().plan().plane();
    Vec3 tangent = Vec3.ZERO;
    for (int dx = -1; dx <= 1; dx++) {
      for (int dy = -1; dy <= 1; dy++) {
        for (int dz = -1; dz <= 1; dz++) {
          if (dx == 0 && dy == 0 && dz == 0 || !preview.points().contains(
              new GuidePoint(point.worldId(), point.x() + dx, point.y() + dy, point.z() + dz))) {
            continue;
          }
          Vec3 delta = new Vec3(dx, dy, dz);
          if (tangent.lengthSquared() == 0 || delta.lengthSquared() < tangent.lengthSquared()) {
            tangent = delta;
          }
        }
      }
    }
    if (tangent.lengthSquared() == 0) {
      tangent = plane == Plane.YZ ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
    }
    Vec3 center = new Vec3(0.5, 0.5, 0.5);
    for (BlockFace face : List.of(BlockFace.DOWN, BlockFace.NORTH, BlockFace.WEST, BlockFace.SOUTH, BlockFace.EAST, BlockFace.UP)) {
      BlockRef support = at.world().blockAt(at).relative(face);
      if (support.y() < at.world().minHeight() || support.y() >= at.world().maxHeight()
          || !at.world().isChunkLoaded(support.x() >> 4, support.z() >> 4) || !AdaptApi.scheduler().owns(support.location())) {
        continue;
      }
      Vec3 normal = support.location().position().subtract(at.position());
      if (tangent.dot(normal) == 0 && !isGuideSpaceDrawable(support)) {
        center = center.add(normal.multiply(0.475));
        break;
      }
    }
    return new Stroke(at.add(center.subtract(tangent.multiply(0.44))), at.add(center.add(tangent.multiply(0.44))));
  }

  private Rgb displayColor(Guide guide) {
    if (guide.tape()) {
      return new Rgb(255, 215, 40);
    }
    return switch (guide.mode()) {
      case LINE -> new Rgb(245, 245, 245);
      case POLYLINE -> new Rgb(100, 255, 100);
      case CIRCLE -> new Rgb(100, 210, 255);
      case ARC -> new Rgb(255, 100, 220);
      case SPHERE -> new Rgb(255, 160, 60);
      case CUBE -> new Rgb(120, 140, 255);
    };
  }

  /** The config's limits, with the circle radius a fusing upgrade lends the player and room for its markers. */
  private PreviewSettings settings(PlayerRef player) {
    Config config = getConfig();
    double selectionDistance = clampSelectionDistance(config.maxSelectionDistance);
    double circleRadius = clampCircleRadius(config.maxCircleRadius);
    int guideBlocks = clampGuideBlocks(config.maxGuideBlocks);
    double lentRadius = player == null ? 0D : clampCircleRadius(Mutations.strength(this, player));
    if (lentRadius > circleRadius) {
      circleRadius = lentRadius;
      guideBlocks = Math.max(guideBlocks, Math.min(LENT_MAX_GUIDE_BLOCKS, (int) Math.ceil(lentRadius * 10D)));
    }
    return new PreviewSettings(
        selectionDistance * selectionDistance,
        clampPolylineVertices(config.maxPolylineVertices),
        circleRadius * circleRadius,
        clampArcRadius(config.maxArcRadius),
        guideBlocks,
        renderRangeSquared(config.renderRangeBlocks)
    );
  }

  @Override
  public void unregister() {
    modeKey.cancel();
    modeKey = Subscription.NONE;
    super.unregister();
    MarkPort.current().clearChannel(getId().toString());
    displays().clearChannel(getId().toString());
    visiblePreviews.clear();
    markerCursors.clear();
    heldPlannedWands.clear();
    pendingRefreshes.clear();
    scanPlayers = List.of();
    scanIndex = 0;
  }

  private record GuidePoint(UUID worldId, int x, int y, int z) {
    private static GuidePoint of(BlockRef block) {
      return new GuidePoint(block.world().uid(), block.x(), block.y(), block.z());
    }

    private String key(Guide guide) {
      return (guide.tape() ? "tape" : guide.mode().id()) + ":" + worldId + ":" + x + ":" + y + ":" + z;
    }
  }

  private record PreviewSettings(double selectionDistanceSquared, int maxPolylineVertices,
                                 double circleRadiusSquared, double maxArcRadius,
                                 int maxGuideBlocks, double renderRangeSquared) {
  }

  /** What a preview draws: a wand's guide in its mode, or the line a measuring tape spans. */
  private record Guide(Mode mode, Plan plan, boolean tape) {
  }

  private record VisiblePreview(Guide guide, List<GuidePoint> orderedPoints,
                                Set<GuidePoint> points, Set<GuidePoint> renderedPoints,
                                PreviewSettings settings) {
    private static VisiblePreview create(Guide guide, List<GuidePoint> points, PreviewSettings settings) {
      return new VisiblePreview(
          guide,
          points,
          Set.copyOf(points),
          ConcurrentHashMap.newKeySet(),
          settings
      );
    }

    private boolean matches(Guide other, PreviewSettings previewSettings) {
      return guide.equals(other) && settings.equals(previewSettings);
    }
  }

  private record SelectionResult(Plan plan, boolean accepted, boolean completed, Text messageKey) {
    private static SelectionResult accepted(Plan plan, boolean completed, Text messageKey) {
      return new SelectionResult(plan, true, completed, messageKey);
    }

    private static SelectionResult rejected(Text messageKey) {
      return new SelectionResult(Plan.empty(), false, false, messageKey);
    }
  }

  @ConfigDescription("Craft a chalk wand that draws lines, polylines, circles, arcs, spheres and boxes, and a measuring tape.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Maximum distance in blocks between selected control points.", impact = "Higher values permit larger guide segments but increase potential display work.")
    double maxSelectionDistance = 96D;
    @ConfigDoc(value = "Maximum number of control vertices stored by a polyline wand.", impact = "Higher values permit more complex polylines before a new guide is required.")
    int maxPolylineVertices = 12;
    @ConfigDoc(value = "Maximum circle and sphere radius in blocks.", impact = "Higher values permit larger circle and sphere guides and may create more markers.")
    double maxCircleRadius = 15D;
    @ConfigDoc(value = "Maximum computed radius in blocks for a three-point arc.", impact = "Higher values accept broader arcs whose centers may lie farther from their selected points.")
    double maxArcRadius = 64D;
    @ConfigDoc(value = "Maximum block-display markers in one chalk guide.", impact = "Higher values allow larger guides at greater entity and reconciliation cost.")
    int maxGuideBlocks = 96;
    @ConfigDoc(value = "Maximum distance in blocks at which the held wand renders its private guide.", impact = "Higher values keep more distant markers active for the owner.")
    double renderRangeBlocks = 64D;
    @ConfigDoc(value = "Adaptation xp granted whenever a complete chalk guide is drafted or extended.", impact = "Higher values speed up progression while using the chalk wand.")
    double xpPerGuide = 3D;
    @ConfigDoc(value = "How far a masterworked Chalk Wand or Measuring Tape picks a block when the air is clicked, in blocks.", impact = "Higher values set points from farther away.")
    double masterworkClickReach = 48D;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = CHALK_LEVELS;
      initialCost = 1;
    }
  }

  public enum GuideColor { SHAPE, AQUA, GOLD, PURPLE }
}
