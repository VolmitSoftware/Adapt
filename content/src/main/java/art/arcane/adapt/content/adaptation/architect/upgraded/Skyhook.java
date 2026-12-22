package art.arcane.adapt.content.adaptation.architect.upgraded;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;


/**
 * Magic Foundation, Scaffolder and Steady Hands fused, one level lighter: footing while you build. Hands out the
 * Mason's Template, which copies a small build and stamps it elsewhere, turned or mirrored, or repeats it along a
 * chalk guide; every block is a real placement paid from your inventory and carried containers.
 */
public class Skyhook extends SkillUpgrade<Skyhook.Config> {
  public static final Id ID = Id.adapt("architect/upgrade/skyhook");
  public static final PlayerPreference<Gap> GAP = PlayerPreference.of("gap", Gap.class, Gap.ONE, List.of(
          new PlayerPreference.Choice<>(Gap.NONE, Text.key("adapt.upgrade.architect.skyhook.gap_none"), Id.minecraft("stone_bricks"), 1),
          new PlayerPreference.Choice<>(Gap.ONE, Text.key("adapt.upgrade.architect.skyhook.gap_one"), Id.minecraft("oak_fence"), 1),
          new PlayerPreference.Choice<>(Gap.TWO, Text.key("adapt.upgrade.architect.skyhook.gap_two"), Id.minecraft("oak_fence"), 2),
          new PlayerPreference.Choice<>(Gap.FOUR, Text.key("adapt.upgrade.architect.skyhook.gap_four"), Id.minecraft("oak_fence"), 4))).labelled(Text.key("adapt.upgrade.architect.skyhook.gap"));
  private static final Rgb GHOST = new Rgb(170, 230, 255);
  private static final Rgb SHORT = new Rgb(255, 60, 60);
  public static final int MAX_GHOSTS = 256;
  public static final int MAX_SHORT_LISTED = 4;
  private static final List<Predicate<BlockRef>> CAPTURE_SKIPS = new CopyOnWriteArrayList<>();
  private static final List<TemplateHook> TEMPLATE_HOOKS = new CopyOnWriteArrayList<>();
  private final MasonsTemplate template;
  private Subscription modeKey = Subscription.NONE;
  private final Map<UUID, Preview> previews = playerState();

  public Skyhook() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("scaffolding"));
    declareOvercharge();
    template = registerTool(new MasonsTemplate(this));
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, GAP);
  }

  @Override
  public void addStats(int level, StatLines v) {
    grantedLore(v, level);
    int side = getCaptureSize(level);
    statLore(v, TextFormat.GREEN, "", side, 1);
    statLore(v, TextFormat.GREEN, "", side * side * side, 2);
    statLore(v, TextFormat.GREEN, "", getRepeats(level), 3);
    if (level >= getConfig().mirrorLevel) {
      statLore(v, TextFormat.GREEN, "+ ", "", 4);
    }
  }

  @Override
  public int lend(Adaptation<?> original, int level) {
    return level <= 0 ? 0 : Math.max(1, super.lend(original, level) - getConfig().lighterLoanLevels);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_TEMPLATE_MODE)) {
      if (holdsTemplate(player) && BindingRoute.down(player, ArchitectDeclarations.BIND_TEMPLATE_MODE)) {
        e.setCancelled(true);
      }
      return;
    }
    if (player.isSneaking() || !holdsTemplate(player)) {
      return;
    }
    e.setCancelled(true);
    toggleMode(player);
  }

  @Override
  protected void onRuntimeActivated() {
    modeKey = BindingRoute.on(this, ArchitectDeclarations.BIND_TEMPLATE_MODE, (PlayerRef player) -> {
      if (holdsTemplate(player)) {
        toggleMode(player);
      }
    });
  }

  @Override
  public void unregister() {
    modeKey.cancel();
    modeKey = Subscription.NONE;
    super.unregister();
  }

  private boolean holdsTemplate(PlayerRef player) {
    return template.is(player.inventory().mainHand()) && getActiveLevel(player) > 0;
  }

  private void toggleMode(PlayerRef player) {
    ItemRef held = player.inventory().mainHand();
    MasonsTemplate.Data data = template.read(held).orElse(null);
    if (data == null) {
      return;
    }
    WreckingHand wrecking = WreckingHand.find();
    if (!data.replace && (wrecking == null || wrecking.getActiveLevel(player) <= 0)) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.architect.masons_template.replace_locked").withMarkup("upgrade", String.valueOf(wrecking == null ? WreckingHand.ID : wrecking.getDisplayName())).resolve());
      return;
    }
    data.replace = !data.replace;
    save(player, held, data);
    HudStatus.show(player, TextFormat.AQUA + (data.replace ? Text.key("adapt.tool.architect.masons_template.mode_replace") : Text.key("adapt.tool.architect.masons_template.mode_stamp")).resolve());
  }

  /** A main-hand use of the template by a holder. */
  public void use(ToolUse use, MasonsTemplate.Data data) {
    PlayerRef player = use.player();
    BlockRef block = use.block();
    if (use.rightClick() && (!BindingRoute.vanilla(use.player(), ArchitectDeclarations.BIND_TEMPLATE_ALT) ? BindingRoute.down(use.player(), ArchitectDeclarations.BIND_TEMPLATE_ALT) : use.sneaking()) && block == null) {
      WreckingHand wrecking = WreckingHand.find();
      if (wrecking != null) {
        wrecking.undo(player, Set.of(ID, WreckingHand.ID));
      }
      return;
    }
    if (!data.hasPattern()) {
      if (block != null) {
        corner(use, data, block);
      }
      return;
    }
    if (use.leftClick()) {
      turn(use, data, block);
    } else if (use.rightClick() && block != null && use.face() != null) {
      if (!BindingRoute.vanilla(use.player(), ArchitectDeclarations.BIND_TEMPLATE_ALT) ? BindingRoute.down(use.player(), ArchitectDeclarations.BIND_TEMPLATE_ALT) : use.sneaking()) {
        repeat(player, data, use.level());
      } else {
        stamp(player, data, block.relative(use.face()), use.level());
      }
    }
  }

  private void corner(ToolUse use, MasonsTemplate.Data data, BlockRef block) {
    PlayerRef player = use.player();
    String world = block.world().uid().toString();
    if (data.corner == null || data.corner.length != 3 || !world.equals(data.cornerWorld)) {
      data.cornerWorld = world;
      data.corner = new int[]{block.x(), block.y(), block.z()};
      save(player, use.item(), data);
      bindClick(use);
      HudStatus.show(player, TextFormat.AQUA + Text.key("adapt.tool.architect.masons_template.corner").resolve());
      return;
    }
    int[] first = data.corner;
    int size = getCaptureSize(use.level());
    if (Math.abs(first[0] - block.x()) >= size || Math.abs(first[1] - block.y()) >= size
        || Math.abs(first[2] - block.z()) >= size) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.architect.masons_template.too_large").withMarkup("size", String.valueOf(size)).resolve());
      return;
    }
    ArchitectPattern pattern = ArchitectPattern.copy(block.world(), first[0], first[1], first[2], block.x(), block.y(),
        block.z(), Skyhook::skipped, Skyhook::living);
    data.corner = null;
    data.cornerWorld = null;
    if (pattern == null) {
      save(player, use.item(), data);
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.architect.masons_template.empty").resolve());
      return;
    }
    data.pattern = pattern;
    data.turns = 0;
    data.mirror = false;
    save(player, use.item(), data);
    bindClick(use);
    cue(player, MutationCue.WORK);
    HudStatus.show(player, TextFormat.AQUA + Text.key("adapt.tool.architect.masons_template.copied").withMarkup("count", String.valueOf(pattern.count())).resolve());
  }

  /** Template copies leave out every block {@code skip} claims, so journaled temporary blocks are never copied. */
  public static Subscription ignoreCaptured(Predicate<BlockRef> skip) {
    CAPTURE_SKIPS.add(skip);
    return () -> CAPTURE_SKIPS.remove(skip);
  }

  private static boolean skipped(BlockRef block) {
    for (Predicate<BlockRef> skip : CAPTURE_SKIPS) {
      if (skip.test(block)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Lets template copies keep the living blocks {@code hook} allows, and lets it grow a stamp's living blocks the
   * player does not carry: for each such cell the hook is asked, in stamp order, for the state to lay and what it took
   * as payment. Grown cells are laid after the paid ones through the same place checks, recorded in
   * {@link GrownLedger}, and journaled with Wrecking Hand so its undo clears them and returns the payment, never the
   * block. A cell that cannot be laid gets its payment back.
   */
  public static Subscription templateHook(TemplateHook hook) {
    TEMPLATE_HOOKS.add(hook);
    return () -> TEMPLATE_HOOKS.remove(hook);
  }

  static boolean living(Id type) {
    for (TemplateHook hook : TEMPLATE_HOOKS) {
      if (hook.allow(type)) {
        return true;
      }
    }
    return false;
  }

  private static @Nullable Supply supplied(PlayerRef player, Id type, BlockRef at) {
    for (TemplateHook hook : TEMPLATE_HOOKS) {
      if (hook.allow(type)) {
        Supply supply = hook.supply(player, type, at);
        if (supply != null) {
          return supply;
        }
      }
    }
    return null;
  }

  /**
   * Copies {@code box} in the player's world into {@code template} under the template's copy rules, as two corner
   * clicks would; false when the item is not a Mason's Template, a side is longer than {@code sideCap}, or nothing in
   * the box can be copied. The copy is written onto {@code template}, and into the main hand when it is held there.
   */
  public boolean captureBox(PlayerRef player, ItemRef template, Box box, int sideCap) {
    int ax = (int) Math.floor(box.minX());
    int ay = (int) Math.floor(box.minY());
    int az = (int) Math.floor(box.minZ());
    int bx = (int) Math.ceil(box.maxX()) - 1;
    int by = (int) Math.ceil(box.maxY()) - 1;
    int bz = (int) Math.ceil(box.maxZ()) - 1;
    if (bx < ax || by < ay || bz < az || bx - ax >= sideCap || by - ay >= sideCap || bz - az >= sideCap) {
      return false;
    }
    ArchitectPattern pattern = ArchitectPattern.copy(player.world(), ax, ay, az, bx, by, bz, Skyhook::skipped, Skyhook::living);
    return pattern != null && loadCopy(player, template, pattern);
  }

  /**
   * Writes {@code pattern} into {@code template} as its copy, unturned and unmirrored, as a finished corner copy does;
   * false when the item is not a Mason's Template or the pattern is unusable.
   */
  public boolean loadCopy(PlayerRef player, ItemRef template, ArchitectPattern pattern) {
    MasonsTemplate.Data data = this.template.read(template).orElse(null);
    if (data == null || !pattern.isValid()) {
      return false;
    }
    data.pattern = pattern;
    data.corner = null;
    data.cornerWorld = null;
    data.turns = 0;
    data.mirror = false;
    boolean held = template.equals(player.inventory().mainHand());
    if (!this.template.write(template, data)) {
      return false;
    }
    if (held) {
      player.inventory().setMainHand(template);
    }
    return true;
  }

  /**
   * Where a stamp of {@code data}'s copy at {@code origin} lays its blocks, turned and mirrored as the template is set,
   * bottom layer first, at most {@code cap}; none without a copy. Protection and payment are the caller's.
   */
  public static List<BlockPos> cells(MasonsTemplate.Data data, BlockRef origin, int cap) {
    if (data == null || !data.hasPattern() || cap <= 0) {
      return List.of();
    }
    List<ArchitectPattern.Placement> placements = data.pattern.placements(origin, data.turns, data.mirror);
    List<BlockPos> cells = new ArrayList<>(Math.min(cap, placements.size()));
    for (ArchitectPattern.Placement placement : placements) {
      if (cells.size() >= cap) {
        break;
      }
      cells.add(placement.block().pos());
    }
    return cells;
  }

  /** A corner set by a right click keeps that click's repeats from setting the next corner or stamping the copy. */
  private static void bindClick(ToolUse use) {
    if (use.rightClick()) {
      UseDebounce.bound(use.player(), UseDebounce.Target.of(use.block()));
    }
  }

  private void turn(ToolUse use, MasonsTemplate.Data data, BlockRef block) {
    PlayerRef player = use.player();
    if (!BindingRoute.vanilla(use.player(), ArchitectDeclarations.BIND_TEMPLATE_ALT) ? BindingRoute.down(use.player(), ArchitectDeclarations.BIND_TEMPLATE_ALT) : use.sneaking()) {
      if (block == null) {
        return;
      }
      if (use.level() < getConfig().mirrorLevel) {
        HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.architect.masons_template.mirror_locked").withMarkup("level", String.valueOf(getConfig().mirrorLevel)).resolve());
        return;
      }
      data.mirror = !data.mirror;
      HudStatus.show(player, TextFormat.AQUA + (data.mirror ? Text.key("adapt.tool.architect.masons_template.mirrored") : Text.key("adapt.tool.architect.masons_template.unmirrored")).resolve());
    } else {
      data.turns = Math.floorMod(data.turns + 1, 4);
      HudStatus.show(player, TextFormat.AQUA + Text.key("adapt.tool.architect.masons_template.turned").withMarkup("degrees", String.valueOf(data.turns * 90)).resolve());
    }
    save(player, use.item(), data);
    Preview shown = previews.get(player.uuid());
    BlockRef anchor = shown == null || !shown.isLive() ? null : shown.anchor();
    if (anchor != null) {
      preview(player, data, anchor);
    }
  }

  /** The first right-click on a spot shows the stamp to you alone; the second on the same spot builds it. */
  void stamp(PlayerRef player, MasonsTemplate.Data data, BlockRef anchor, int level) {
    Preview shown = previews.get(player.uuid());
    if (shown == null || !shown.isLive() || !shown.matches(anchor, data)) {
      preview(player, data, anchor);
      return;
    }
    previews.remove(player.uuid());
    MarkPort.current().clearViewer(getId().toString(), player.uuid());
    displays().clearViewer(getId().toString(), player.uuid());
    List<ArchitectPattern.Placement> placements = data.pattern.placements(anchor, data.turns, data.mirror);
    build(player, placements, getStampBlocks(level));
  }

  private void preview(PlayerRef player, MasonsTemplate.Data data, BlockRef anchor) {
    List<ArchitectPattern.Placement> placements = open(data.pattern.placements(anchor, data.turns, data.mirror));
    previews.put(player.uuid(), new Preview(anchor.world().uid(), anchor.x(), anchor.y(), anchor.z(), data.pattern.fingerprint(), data.turns, data.mirror,
        System.currentTimeMillis() + (long) (getConfig().previewSeconds * 1000D)));
    ViewerDisplayPort displays = displays();
    MarkPort.current().clearViewer(getId().toString(), player.uuid());
    displays.clearViewer(getId().toString(), player.uuid());
    Map<Id, Integer> needed = new LinkedHashMap<>();
    for (ArchitectPattern.Placement placement : placements) {
      needed.merge(placement.state().placementItem(), 1, Integer::sum);
    }
    ArchitectSupplyLine supply = ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class);
    Map<Id, Integer> missing = new LinkedHashMap<>();
    for (Map.Entry<Id, Integer> need : needed.entrySet()) {
      ItemRef unit = AdaptApi.platform().host().items().create(need.getKey(), 1);
      int carried = supply == null ? 0 : supply.carried(player, unit);
      if (carried < need.getValue()) {
        missing.put(need.getKey(), need.getValue() - carried);
      }
    }
    int ticks = (int) Math.max(20L, Math.round(getConfig().previewSeconds * 20D));
    boolean marks = ArchitectMarks.renders(player);
    for (int index = 0; index < (marks ? placements.size() : Math.min(MAX_GHOSTS, placements.size())); index++) {
      ArchitectPattern.Placement placement = placements.get(index);
      Rgb glow = missing.containsKey(placement.state().placementItem()) ? SHORT : GHOST;
      if (marks) {
        ArchitectMarks.ghost(player, getId().toString(), "ghost:" + index, placement.block().location(), placement.state(), glow, ticks);
        continue;
      }
      displays.showBlock(getId().toString(), "ghost:" + index, player, placement.block().location(), placement.state(), glow, ticks);
    }
    if (missing.isEmpty()) {
      HudStatus.show(player, TextFormat.AQUA + Text.key("adapt.tool.architect.masons_template.ready").withMarkup("count", String.valueOf(placements.size())).resolve());
      return;
    }
    List<String> parts = new ArrayList<>();
    for (Map.Entry<Id, Integer> entry : missing.entrySet()) {
      if (parts.size() == MAX_SHORT_LISTED) {
        parts.add("...");
        break;
      }
      parts.add(entry.getValue() + " " + entry.getKey().path().replace('_', ' '));
    }
    HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.architect.masons_template.short").withMarkup("items", String.join(", ", parts)).resolve());
  }

  /** Stamps the copy at points along the carried chalk guide, spaced by its footprint and the chosen gap. */
  void repeat(PlayerRef player, MasonsTemplate.Data data, int level) {
    WandData wand = ArchitectChalkLine.plannedWand(player);
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    if (wand == null || chalk == null || chalk.guide(player, wand).isEmpty()) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.architect.masons_template.no_guide").resolve());
      return;
    }
    List<Point> path = ArchitectChalkFill.path(wand.mode(), wand.plan(), chalk.arcRadiusLimit());
    int spacing = Math.max(data.pattern.width(), data.pattern.depth()) + preference(player, GAP).blocks();
    if (BuildBatches.isRunning(player)) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.upgrade.architect.master_builder.busy").resolve());
      return;
    }
    List<Point> anchors = anchors(path, spacing, (int) Math.round(getRepeats(level) * overcharge(player)));
    WorldRef world = player.world();
    Map<BlockRef, ArchitectPattern.Placement> placements = new LinkedHashMap<>();
    for (Point anchor : anchors) {
      for (ArchitectPattern.Placement placement : data.pattern.placements(world.blockAt(anchor.x(), anchor.y(), anchor.z()),
          data.turns, data.mirror)) {
        placements.putIfAbsent(placement.block(), placement);
      }
    }
    build(player, new ArrayList<>(placements.values()),
        Math.min(getConfig().maxBlocksPerRepeat, getStampBlocks(level) * Math.max(1, anchors.size())));
  }

  /** Points along the path at least {@code spacing} apart, starting at its first point, at most {@code count}. */
  static List<Point> anchors(List<Point> path, int spacing, int count) {
    List<Point> anchors = new ArrayList<>();
    Point last = null;
    double spacingSquared = (double) spacing * spacing;
    for (Point point : path) {
      if (anchors.size() >= count) {
        break;
      }
      if (last == null || distanceSquared(last, point) >= spacingSquared) {
        anchors.add(point);
        last = point;
      }
    }
    return anchors;
  }

  private void build(PlayerRef player, List<ArchitectPattern.Placement> placements, int limit) {
    if (BuildBatches.isRunning(player)) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.upgrade.architect.master_builder.busy").resolve());
      return;
    }
    List<ArchitectPattern.Placement> open = paired(open(placements));
    if (open.isEmpty()) {
      HudStatus.show(player, TextFormat.GRAY + Text.key("adapt.upgrade.architect.master_builder.nothing").resolve());
      return;
    }
    ArchitectSupplyLine supply = ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class);
    List<ArchitectPattern.Placement> paid = new ArrayList<>(open.size());
    List<Grown> grown = new ArrayList<>();
    if (TEMPLATE_HOOKS.isEmpty()) {
      paid.addAll(open);
    } else {
      Map<Id, Integer> left = new HashMap<>();
      for (ArchitectPattern.Placement placement : open) {
        if (paid.size() + grown.size() >= limit) {
          break;
        }
        Id item = placement.state().placementItem();
        int carried = item == null ? 0 : left.computeIfAbsent(item, (Id key) -> carried(player, key, supply));
        if (carried > 0) {
          left.put(item, carried - 1);
          paid.add(placement);
          continue;
        }
        Supply grows = supplied(player, placement.state().type(), placement.block());
        if (grows == null) {
          paid.add(placement);
        } else {
          grown.add(new Grown(placement.block(), grows));
        }
      }
    }
    if (paid.isEmpty()) {
      grow(player, grown, List.of(), false);
      return;
    }
    List<ArchitectPattern.Placement> halves = new ArrayList<>();
    for (ArchitectPattern.Placement placement : paid) {
      if (ArchitectPattern.partner(placement) != null) {
        halves.add(placement);
      }
    }
    BuildBatch.Builder batch = BuildBatch.of(this, player)
        .limit(limit)
        .pace(getConfig().blocksPerTick)
        .payFrom(new ArchitectSupplyPayment(player, supply))
        .undoable(WreckingHand.kept(player))
        .onDone((BuildResult result) -> {
          HudStatus.show(player, ArchitectBuilds.report(result));
          WreckingHand.site(player, result.blocks());
          grow(player, grown, halves, result.placed() > 0);
        });
    for (ArchitectPattern.Placement placement : paid) {
      batch.place(placement.block(), placement.state());
    }
    if (BuildBatches.start(batch.build())) {
      cue(player, MutationCue.WORK);
    } else {
      refund(player, grown);
    }
  }

  /** How many of {@code item} the player can pay a stamp with. */
  private static int carried(PlayerRef player, Id item, @Nullable ArchitectSupplyLine supply) {
    ItemRef unit = AdaptApi.platform().host().items().create(item, 1);
    if (supply != null) {
      return supply.carried(player, unit);
    }
    int count = 0;
    for (ItemRef held : player.inventory().contents()) {
      count += held != null && held.isSimilar(unit) ? held.amount() : 0;
    }
    return count;
  }

  /**
   * Lays the grown cells of a stamp free of charge, their payment already taken, and the other half of every two-block
   * piece whose paid half stands, its one item already paid; journals what was laid with Wrecking Hand, together with
   * the stamp's paid batch when {@code withBatch}.
   */
  private void grow(PlayerRef player, List<Grown> grown, List<ArchitectPattern.Placement> halves, boolean withBatch) {
    List<ArchitectPattern.Placement> partners = new ArrayList<>(halves.size());
    for (ArchitectPattern.Placement half : halves) {
      ArchitectPattern.Placement partner = ArchitectPattern.partner(half);
      if (partner != null && stands(half)) {
        partners.add(partner);
      }
    }
    if (grown.isEmpty() && partners.isEmpty()) {
      return;
    }
    Map<Id, Integer> units = new HashMap<>();
    BuildBatch.Builder batch = BuildBatch.of(this, player)
        .free()
        .pace(getConfig().blocksPerTick)
        .payFrom(new GrownPayment(units))
        .onDone((BuildResult result) -> laid(player, grown, partners, withBatch));
    int steps = 0;
    for (ArchitectPattern.Placement partner : partners) {
      Id item = partner.state().placementItem();
      if (item == null) {
        continue;
      }
      units.merge(item, 1, Integer::sum);
      batch.place(partner.block(), partner.state(), AdaptApi.platform().host().items().create(item, 1));
      steps++;
    }
    for (Grown cell : grown) {
      Id item = cell.supply().state().placementItem();
      if (item == null) {
        continue;
      }
      units.merge(item, 1, Integer::sum);
      batch.place(cell.block(), cell.supply().state(), AdaptApi.platform().host().items().create(item, 1));
      steps++;
    }
    if (steps == 0 || !BuildBatches.startAfter(player, batch.build())) {
      refund(player, grown);
    }
  }

  /** Whether the paid half of a two-block piece is still the half the stamp laid. */
  private static boolean stands(ArchitectPattern.Placement half) {
    BlockStateRef now = half.block().state();
    BlockStateRef laid = half.state();
    return now.type().equals(laid.type()) && Objects.equals(now.property("half"), laid.property("half"))
        && Objects.equals(now.property("part"), laid.property("part"));
  }

  /**
   * Drops every lower or foot half whose other half has no open cell of its own, so a stamp never leaves half a piece
   * where the other half cannot follow.
   */
  private static List<ArchitectPattern.Placement> paired(List<ArchitectPattern.Placement> open) {
    Set<BlockRef> taken = new HashSet<>();
    for (ArchitectPattern.Placement placement : open) {
      taken.add(placement.block());
    }
    List<ArchitectPattern.Placement> kept = new ArrayList<>(open.size());
    for (ArchitectPattern.Placement placement : open) {
      ArchitectPattern.Placement partner = ArchitectPattern.partner(placement);
      if (partner == null || (!taken.contains(partner.block()) && !open(List.of(partner)).isEmpty())) {
        kept.add(placement);
      }
    }
    return kept;
  }

  private void laid(PlayerRef player, List<Grown> grown, List<ArchitectPattern.Placement> partners, boolean withBatch) {
    List<WreckingHand.Cell> cells = new ArrayList<>(grown.size() + partners.size());
    for (ArchitectPattern.Placement partner : partners) {
      BlockRef block = partner.block();
      if (block.state().type().equals(partner.state().type())) {
        cells.add(new WreckingHand.Cell(block, block.state(), null, false, List.of()));
      }
    }
    for (Grown cell : grown) {
      BlockRef block = cell.block();
      if (!block.state().type().equals(cell.supply().state().type())) {
        BuildPayment.give(player, cell.supply().paid());
        continue;
      }
      GrownLedger.recordBuild(block, player.uuid(), ID, cell.supply().paid());
      cells.add(new WreckingHand.Cell(block, block.state(), null, false, cell.supply().paid()));
    }
    WreckingHand hand = WreckingHand.find();
    if (hand != null && !cells.isEmpty()) {
      hand.journal(player, new WreckingHand.Change(ID, System.currentTimeMillis(), cells, List.of(), withBatch));
    }
  }

  private static void refund(PlayerRef player, List<Grown> grown) {
    for (Grown cell : grown) {
      BuildPayment.give(player, cell.supply().paid());
    }
  }

  private static List<ArchitectPattern.Placement> open(List<ArchitectPattern.Placement> placements) {
    List<ArchitectPattern.Placement> open = new ArrayList<>(placements.size());
    for (ArchitectPattern.Placement placement : placements) {
      BlockRef block = placement.block();
      WorldRef world = block.world();
      if (block.y() >= world.minHeight() && block.y() < world.maxHeight()
          && world.isChunkLoaded(block.x() >> 4, block.z() >> 4) && (block.isAir() || block.isReplaceable())) {
        open.add(placement);
      }
    }
    return open;
  }

  private void save(PlayerRef player, ItemRef held, MasonsTemplate.Data data) {
    template.write(held, data);
    player.inventory().setMainHand(held);
  }

  private static double distanceSquared(Point first, Point second) {
    double x = first.x() - second.x();
    double y = first.y() - second.y();
    double z = first.z() - second.z();
    return (x * x) + (y * y) + (z * z);
  }

  private static ViewerDisplayPort displays() {
    return ViewerDisplayPort.current();
  }

  int getCaptureSize(int level) {
    return Math.max(1, getConfig().templateSizeAtFirstLevel + ((level - 1) * getConfig().templateSizePerLevel));
  }

  int getStampBlocks(int level) {
    int side = getCaptureSize(level);
    return side * side * side;
  }

  int getRepeats(int level) {
    return (int) Math.max(1L, Math.round(getConfig().repeatsAtFirstLevel * Math.pow(2D, Math.max(0, level - 1))));
  }

  /** Copies and grows the living blocks of a Mason's Template stamp. */
  public interface TemplateHook {
    /** Whether template copies keep blocks of this type and stamps may ask {@link #supply} for them. */
    boolean allow(Id blockType);

    /**
     * Grows one block of {@code blockType} the player does not carry for the stamp cell {@code at}: takes its cost
     * from the player and returns the state to lay with what was taken, or null to leave the cell to the inventory.
     */
    @Nullable Supply supply(PlayerRef player, Id blockType, BlockRef at);
  }

  /** A grown stamp block: the state laid and exactly what the player paid for it, which is all an undo returns. */
  public record Supply(BlockStateRef state, List<ItemRef> paid) {
    public Supply {
      paid = List.copyOf(paid);
    }
  }

  private record Grown(BlockRef block, Supply supply) {
  }

  /** Pays grown cells from units their hook already charged for; nothing is taken from the player. */
  private record GrownPayment(Map<Id, Integer> units) implements BuildPayment {
    @Override
    public @Nullable ItemRef take(ItemRef unit) {
      Integer left = units.get(unit.type());
      if (left == null || left <= 0) {
        return null;
      }
      units.put(unit.type(), left - 1);
      return unit.copyWithAmount(1);
    }

    @Override
    public void giveBack(ItemRef taken) {
      units.merge(taken.type(), 1, Integer::sum);
    }
  }

  private record Preview(UUID world, int x, int y, int z, int pattern, int turns, boolean mirror, long until) {
    boolean isLive() {
      return System.currentTimeMillis() <= until;
    }

    BlockRef anchor() {
      WorldRef loaded = AdaptApi.platform().host().world(world);
      return loaded == null ? null : loaded.blockAt(x, y, z);
    }

    boolean matches(BlockRef spot, MasonsTemplate.Data data) {
      return world.equals(spot.world().uid()) && x == spot.x() && y == spot.y() && z == spot.z()
          && pattern == data.pattern.fingerprint() && turns == data.turns && mirror == data.mirror;
    }
  }

  public enum Gap {
    NONE(0), ONE(1), TWO(2), FOUR(4);

    private final int blocks;

    Gap(int blocks) {
      this.blocks = blocks;
    }

    public int blocks() {
      return blocks;
    }
  }

  @ConfigDescription("Footing while you build, and a template that copies, stamps and repeats small builds.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "Levels below the usual loan at which Magic Foundation, Scaffolder and Steady Hands work, never below 1.", impact = "Higher values make the footing originals weaker.")
    int lighterLoanLevels = 1;
    @ConfigDoc(value = "Blocks per side a template copies at level 1; one stamp lays at most this many cubed.", impact = "Higher values copy larger builds.")
    int templateSizeAtFirstLevel = 6;
    @ConfigDoc(value = "Blocks per side added per level after the first.", impact = "Higher values reward higher levels more.")
    int templateSizePerLevel = 4;
    @ConfigDoc(value = "Stamps one repeat lays along a chalk guide at level 1; doubles each level.", impact = "Higher values repeat further along a guide.")
    int repeatsAtFirstLevel = 4;
    @ConfigDoc(value = "Most blocks one repeat lays, however many stamps it makes.", impact = "Higher values allow longer repeats at more cost per run.")
    int maxBlocksPerRepeat = 4096;
    @ConfigDoc(value = "Level from which a template can be mirrored.", impact = "Lower values unlock mirroring sooner.")
    int mirrorLevel = 2;
    @ConfigDoc(value = "Seconds a stamp preview stays up waiting for the second right-click.", impact = "Higher values give more time to confirm.")
    double previewSeconds = 30;
    @ConfigDoc(value = "Blocks a stamp lays per tick, before the server-wide cap.", impact = "Higher values finish sooner but cost more per tick.")
    int blocksPerTick = 8;
  }
}
