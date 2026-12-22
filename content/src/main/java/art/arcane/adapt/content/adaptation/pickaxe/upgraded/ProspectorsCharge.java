package art.arcane.adapt.content.adaptation.pickaxe.upgraded;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeSilkSpawner;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.item.ToolItems;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/**
 * Earthshaker's charge: pressed into stone, it opens a rough sphere around that block after a short fuse. Every block
 * is a real break with the pickaxe the player holds when it goes off, run through a build batch; without one in hand
 * the charge comes back. Ores just outside the sphere glow.
 * Placed blocks, spawners, containers and bedrock are never opened. Each player has one live charge at a time unless a
 * {@link #liveLimit} raises it; a charge whose fuse ends while another batch runs waits its turn.
 */
public final class ProspectorsCharge extends MutationTool<ProspectorsCharge.Data> {
  private static final int MAX_STACK = 16;
  static final Id ID = Id.adapt("pickaxe/tool/prospectors_charge");
  public static final CustomItem.Definition<Data> ITEM =
      ToolItems.builder(ID, Id.minecraft("firework_star"), Data.class, new Data()).maxStackSize(MAX_STACK).build();
  private static final int HOTBAR = 9;
  private static final int GLOW_SHELL = 2;
  private static final int MAX_GLOWS = 32;
  private static final double ROUGHNESS = 0.45D;
  private static final int CHARGE_LINGER_TICKS = 20;
  /** How long a held charge waits for its holder before it comes back, in ticks: five minutes. */
  private static final int HOLD_TICKS = 6000;
  private static final int QUEUE_TICKS = 5;
  private static final int MAX_QUEUE_WAITS = 40;
  private static final Id BEDROCK = Id.minecraft("bedrock");

  private static final List<PlanShaper> PLAN_SHAPERS = new CopyOnWriteArrayList<>();
  private static final List<PressShaper> PRESS_SHAPERS = new CopyOnWriteArrayList<>();
  private static final List<ChargeControl> CONTROLS = new CopyOnWriteArrayList<>();
  private static final List<ToIntFunction<PlayerRef>> LIVE_LIMITS = new CopyOnWriteArrayList<>();
  private static final List<Consumer<Detonation>> DETONATED = new CopyOnWriteArrayList<>();
  private static final List<BiPredicate<PlayerRef, Id>> OPENABLE = new CopyOnWriteArrayList<>();
  private static final Map<Id, BiFunction<PlayerRef, ItemRef, ItemRef>> CRAFTED = new ConcurrentHashMap<>();

  private final Earthshaker earthshaker;
  private final Map<UUID, List<Blast>> live = new ConcurrentHashMap<>();

  ProspectorsCharge(Earthshaker earthshaker) {
    super(ITEM, earthshaker, 1);
    this.earthshaker = earthshaker;
  }

  /** Whether the stone each charge opens is discarded instead of dropped, and the shaped-charge form, if any. */
  public static final class Data {
    boolean discardStone;
    /** A shaped charge's form (BORE, SEAM) that plans and recipes read; null for a plain charge. */
    public @Nullable String form;
  }

  @Override
  public List<RecipeSpec> recipes() {
    return List.of(RecipeSpec.shapeless(ID, List.of(Ingredient.of(Id.minecraft("gunpowder")),
        Ingredient.of(Id.minecraft("copper_ingot")), Ingredient.of(Id.minecraft("clay_ball"))), create(new Data())));
  }


  @Override
  public void applyLore(Data data, List<String> lines) {
    lines.add(TextFormat.GRAY + (data.discardStone ? Text.key("adapt.tool.pickaxe.prospectors_charge.stone_discard") : Text.key("adapt.tool.pickaxe.prospectors_charge.stone_drop")).resolve());
    lines.add(TextFormat.GRAY + Text.key("adapt.tool.pickaxe.prospectors_charge.usage").resolve());
  }

  @Override
  public void use(ToolUse use) {
    if (!use.rightClick()) {
      return;
    }
    PlayerRef player = use.player();
    Data data = read(use.item()).orElse(null);
    Data settings = data == null ? new Data() : data;
    if (use.sneaking()) {
      settings.discardStone = !settings.discardStone;
      ItemRef item = use.item();
      write(item, settings);
      player.inventory().setMainHand(item);
      HudStatus.show(player, TextFormat.GRAY + (settings.discardStone ? Text.key("adapt.tool.pickaxe.prospectors_charge.stone_discard") : Text.key("adapt.tool.pickaxe.prospectors_charge.stone_drop")).resolve());
      return;
    }

    BlockRef wall = use.block();
    if (wall == null) {
      return;
    }
    if (!roomFor(player)) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.pickaxe.prospectors_charge.busy").resolve());
      return;
    }
    int slot = pickaxeSlot(player.inventory());
    if (slot < 0) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.pickaxe.prospectors_charge.no_pickaxe").resolve());
      return;
    }
    if (!earthshaker.blastable(player, wall.type(), use.level(), player.inventory().item(slot))
        || Mutations.farmed(wall) || !earthshaker.canBlockBreak(player, wall.location())) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.pickaxe.prospectors_charge.stone_only").resolve());
      return;
    }

    ItemRef spent = takeOne(player);
    if (spent == null) {
      return;
    }
    if (arm(player, wall, use.face(), settings.discardStone, spent, 0) == null) {
      BuildPayment.give(player, List.of(spent));
    }
  }

  /**
   * Starts a charge's fuse and sphere at {@code at} as {@code player} without a crafted charge: the sphere is
   * {@code radiusBonus} wider, {@code pickaxe} decides what a charge may open, and the blast breaks with the pickaxe in
   * hand through the usual batch. False without Earthshaker, with no room for another live charge, or where the block
   * is not one a charge opens.
   */
  public boolean detonate(PlayerRef player, BlockRef at, int radiusBonus, ItemRef pickaxe) {
    int level = level(player);
    if (level <= 0 || !roomFor(player) || !ItemKinds.isPickaxe(pickaxe) || !earthshaker.blastable(player, at.type(), level, pickaxe)
        || Mutations.farmed(at) || !earthshaker.canBlockBreak(player, at.location())) {
      return false;
    }
    return arm(player, at, null, false, null, Math.max(0, radiusBonus)) != null;
  }

  /**
   * Presses a charge into {@code wall} on {@code face} without a crafted charge (a blood-set charge), with Earthshaker's
   * break rules; returns the charge's block, the wall itself where no charge block shows, or null when refused.
   */
  public static @Nullable BlockRef press(PlayerRef p, BlockRef wall, BlockFace face) {
    ProspectorsCharge charge = current();
    if (charge == null) {
      return null;
    }
    int level = charge.level(p);
    int slot = charge.pickaxeSlot(p.inventory());
    if (level <= 0 || slot < 0 || !charge.roomFor(p)
        || !charge.earthshaker.blastable(p, wall.type(), level, p.inventory().item(slot))
        || Mutations.farmed(wall) || !charge.earthshaker.canBlockBreak(p, wall.location())) {
      return null;
    }
    return charge.arm(p, wall, face, false, null, 0);
  }

  /**
   * Sets off a held charge of {@code p}'s at {@code charge}, the block {@link ChargeControl#hold} was asked about. With
   * {@code openRock} it opens the sphere by the usual rules; without, it bursts and opens nothing. False when no held
   * charge of the player's is there.
   */
  public static boolean detonate(PlayerRef p, BlockRef charge, boolean openRock) {
    ProspectorsCharge tool = current();
    return tool != null && tool.release(p, charge, openRock);
  }

  /** Whether the drops of {@code block}, broken by {@code player}'s live blast, are stone the charge discards. */
  boolean discards(PlayerRef player, BlockRef block, Id brokenType) {
    List<Blast> blasts = live.get(player.uuid());
    if (blasts == null || PickaxeVein.isOre(brokenType)) {
      return false;
    }
    long at = block.pos().asLong();
    for (Blast blast : blasts) {
      if (blast.discardStone && blast.opening.contains(at)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Presses the charge and starts its fuse, or holds it when a {@link ChargeControl} asks. Returns the charge's block
   * (the wall where no charge block shows), or null when the fuse could not be scheduled.
   */
  private @Nullable BlockRef arm(PlayerRef player, BlockRef wall, @Nullable BlockFace face, boolean discard,
                                 @Nullable ItemRef spent, int radiusBonus) {
    BlockRef spot = pressSpot(player, wall, face);
    BlockRef key = spot == null ? wall : spot;
    boolean held = holds(player, key);
    int fuse = fuseTicks(player, wall);
    BlockRef placed = spot != null && PickaxesDeclarations.CHARGE.place(spot, (held ? HOLD_TICKS : fuse) + CHARGE_LINGER_TICKS)
        ? spot : null;
    Blast blast = new Blast(wall, key, face, discard, spent, placed, radiusBonus);
    blast.held = held;
    live.computeIfAbsent(player.uuid(), (UUID id) -> new CopyOnWriteArrayList<>()).add(blast);
    boolean scheduled;
    if (held) {
      scheduled = AdaptApi.scheduler().runEntity(player, () -> expire(player, blast), HOLD_TICKS, () -> drop(player, blast));
    } else {
      earthshaker.fuseFx(player, wall, placed, fuse);
      scheduled = AdaptApi.scheduler().runEntity(player, () -> detonate(player, blast), fuse, () -> drop(player, blast));
    }
    if (!scheduled) {
      drop(player, blast);
      clearCharge(blast);
      return null;
    }
    return key;
  }

  /** The open spot on the clicked face where a charge block shows, or null where there is none to show. */
  private static @Nullable BlockRef pressSpot(PlayerRef player, BlockRef wall, @Nullable BlockFace face) {
    if (face == null || !Declarations.registered()) {
      return null;
    }
    BlockRef spot = wall.relative(face);
    boolean open = spot.isAir() || spot.isReplaceable() || (spot.isLiquid() && player.isInLava() && pressInLava(player));
    return open && AdaptApi.scheduler().owns(spot.location()) ? spot : null;
  }

  private static boolean holds(PlayerRef player, BlockRef charge) {
    for (ChargeControl control : CONTROLS) {
      if (control.hold(player, charge)) {
        return true;
      }
    }
    return false;
  }

  private int fuseTicks(PlayerRef player, BlockRef wall) {
    int fuse = Math.max(1, earthshaker.getConfig().chargeFuseTicks);
    for (PressShaper shaper : PRESS_SHAPERS) {
      fuse = Math.max(1, shaper.fuseTicks(player, wall, fuse));
    }
    return fuse;
  }

  private static boolean pressInLava(PlayerRef player) {
    for (PressShaper shaper : PRESS_SHAPERS) {
      if (shaper.pressInLava(player)) {
        return true;
      }
    }
    return false;
  }

  private boolean roomFor(PlayerRef player) {
    List<Blast> blasts = live.get(player.uuid());
    return blasts == null || blasts.size() < liveLimit(player);
  }

  private static int liveLimit(PlayerRef player) {
    int limit = 1;
    for (ToIntFunction<PlayerRef> provider : LIVE_LIMITS) {
      limit = Math.max(limit, provider.applyAsInt(player));
    }
    return limit;
  }

  private void drop(PlayerRef player, Blast blast) {
    List<Blast> blasts = live.get(player.uuid());
    if (blasts != null) {
      blasts.remove(blast);
      if (blasts.isEmpty()) {
        live.remove(player.uuid(), blasts);
      }
    }
  }

  private boolean listed(PlayerRef player, Blast blast) {
    List<Blast> blasts = live.get(player.uuid());
    return blasts != null && blasts.contains(blast);
  }

  private void expire(PlayerRef player, Blast blast) {
    if (blast.held && listed(player, blast)) {
      fizzle(player, blast, null);
    }
  }

  private boolean release(PlayerRef player, BlockRef charge, boolean openRock) {
    List<Blast> blasts = live.get(player.uuid());
    if (blasts == null) {
      return false;
    }
    for (Blast blast : blasts) {
      if (blast.held && blast.key.pos().equals(charge.pos()) && blast.key.world().uid().equals(charge.world().uid())) {
        blast.held = false;
        if (openRock) {
          detonate(player, blast);
        } else {
          drop(player, blast);
          clearCharge(blast);
          earthshaker.blastFx(player, blast.center);
        }
        return true;
      }
    }
    return false;
  }

  private static void clearCharge(Blast blast) {
    BlockRef placed = blast.charge;
    if (placed != null) {
      AdaptApi.scheduler().runAt(placed.location(), () -> PickaxesDeclarations.CHARGE.remove(placed));
    }
  }

  private void detonate(PlayerRef player, Blast blast) {
    if (!listed(player, blast)) {
      return;
    }
    if (BuildBatches.isRunning(player) && player.isOnline()) {
      if (++blast.waits > MAX_QUEUE_WAITS
          || !AdaptApi.scheduler().runEntity(player, () -> detonate(player, blast), QUEUE_TICKS, () -> drop(player, blast))) {
        fizzle(player, blast, Text.key("adapt.tool.pickaxe.prospectors_charge.busy"));
      }
      return;
    }
    clearCharge(blast);
    BlockRef center = blast.center;
    int level = level(player);
    ItemRef pickaxe = player.inventory().mainHand();
    if (level <= 0 || !ItemKinds.isPickaxe(pickaxe) || !player.isOnline()
        || !player.world().uid().equals(center.world().uid()) || !AdaptApi.scheduler().owns(center.location())) {
      fizzle(player, blast, pickaxeSlot(player.inventory()) < 0 ? Text.key("adapt.tool.pickaxe.prospectors_charge.no_pickaxe")
          : !ItemKinds.isPickaxe(pickaxe) ? Text.key("adapt.tool.pickaxe.prospectors_charge.hold_pickaxe") : null);
      return;
    }

    int radius = earthshaker.getChargeRadius(level) + blast.radiusBonus;
    List<BlockRef> targets = plan(player, blast, radius, level, pickaxe);
    if (targets.isEmpty()) {
      fizzle(player, blast, Text.key("adapt.tool.pickaxe.prospectors_charge.stone_only"));
      return;
    }
    for (BlockRef target : targets) {
      blast.opening.add(target.pos().asLong());
    }

    TaskHandle[] watch = new TaskHandle[1];
    boolean[] putAway = new boolean[1];
    BuildBatch.Builder batch = BuildBatch.of(earthshaker, player)
        .pace(Math.max(1, earthshaker.getConfig().chargeBlocksPerTick))
        .onDone((BuildResult result) -> {
          if (watch[0] != null) {
            watch[0].cancel();
          }
          drop(player, blast);
          if (result.broken() == 0 && blast.spent != null) {
            BuildPayment.give(player, List.of(blast.spent));
          }
          earthshaker.chargeDone(player, opened(targets), result,
              putAway[0] || !ItemKinds.isPickaxe(player.inventory().mainHand()));
        });
    int durability = Math.max(0, earthshaker.getConfig().durabilityPerBonusBlock);
    for (BlockRef target : targets) {
      batch.breakWith(target, durability, ItemKinds::isPickaxe);
    }
    if (!BuildBatches.start(batch.build())) {
      fizzle(player, blast, Text.key("adapt.tool.pickaxe.prospectors_charge.busy"));
      return;
    }
    watch[0] = AdaptApi.scheduler().repeatEntity(player, () -> {
      if (!ItemKinds.isPickaxe(player.inventory().mainHand())) {
        putAway[0] = true;
        BuildBatches.cancel(player);
      }
    }, 1, 1, () -> {
    });

    earthshaker.blastFx(player, center);
    glowNearbyOres(player, center, radius);
    Detonation detonation = new Detonation(player, center, radius, blast.spent);
    for (Consumer<Detonation> listener : DETONATED) {
      listener.accept(detonation);
    }
  }

  /** The blocks a blast opens: the first {@link PlanShaper} with an answer, else the rough sphere; never-open rules last. */
  private List<BlockRef> plan(PlayerRef player, Blast blast, int radius, int level, ItemRef pickaxe) {
    BlockRef center = blast.center;
    List<BlockRef> shaped = null;
    for (PlanShaper shaper : PLAN_SHAPERS) {
      shaped = shaper.plan(player, center, blast.pressed, radius, level, pickaxe, blast.spent);
      if (shaped != null) {
        break;
      }
    }
    List<BlockRef> targets = new ArrayList<>();
    if (shaped != null) {
      for (BlockRef block : shaped) {
        if (opens(player, block)) {
          targets.add(block);
        }
      }
    } else {
      ThreadLocalRandom random = ThreadLocalRandom.current();
      for (int dx = -radius; dx <= radius; dx++) {
        for (int dy = -radius; dy <= radius; dy++) {
          for (int dz = -radius; dz <= radius; dz++) {
            double edge = Math.max(0.5D, radius + random.nextDouble(-ROUGHNESS, ROUGHNESS));
            if ((dx * dx) + (dy * dy) + (dz * dz) > edge * edge) {
              continue;
            }
            BlockRef block = center.relative(dx, dy, dz);
            if (earthshaker.blastable(player, block.type(), level, pickaxe) && opens(player, block)) {
              targets.add(block);
            }
          }
        }
      }
    }
    targets.sort(Comparator.comparingInt((BlockRef block) -> distanceSquared(center, block)));
    return targets;
  }

  /** The rules no plan overrides: owned region, not air, not placed, not a spawner, container or bedrock, may break. */
  private boolean opens(PlayerRef player, BlockRef block) {
    Id type = block.type();
    return AdaptApi.scheduler().owns(block.location()) && !block.isAir() && !Mutations.farmed(block)
        && !BEDROCK.equals(type) && !PickaxeSilkSpawner.SPAWNER.equals(type) && block.blockInventory() == null
        && earthshaker.canBlockBreak(player, block.location());
  }

  private void glowNearbyOres(PlayerRef player, BlockRef center, int radius) {
    int outer = radius + GLOW_SHELL;
    int shown = 0;
    int glowTicks = Math.max(20, earthshaker.getConfig().chargeGlowTicks);
    for (int dx = -outer; dx <= outer && shown < MAX_GLOWS; dx++) {
      for (int dy = -outer; dy <= outer && shown < MAX_GLOWS; dy++) {
        for (int dz = -outer; dz <= outer && shown < MAX_GLOWS; dz++) {
          int distance = (dx * dx) + (dy * dy) + (dz * dz);
          if (distance <= radius * radius || distance > outer * outer) {
            continue;
          }
          BlockRef block = center.relative(dx, dy, dz);
          Id type = block.type();
          if (AdaptApi.scheduler().owns(block.location()) && PickaxeVein.isOre(type)
              && PickaxeQuarrySense.showOre(earthshaker, player, block.location(), type,
              PickaxeQuarrySense.oreColor(type), glowTicks)) {
            shown++;
          }
        }
      }
    }
  }

  private void fizzle(PlayerRef player, Blast blast, @Nullable Text reason) {
    drop(player, blast);
    clearCharge(blast);
    if (blast.spent != null) {
      BuildPayment.give(player, List.of(blast.spent));
    }
    if (reason != null) {
      HudStatus.show(player, TextFormat.RED + reason.resolve());
    }
  }

  private @Nullable ItemRef takeOne(PlayerRef player) {
    ItemRef hand = player.inventory().mainHand();
    if (!is(hand) || hand.amount() <= 0) {
      return null;
    }
    ItemRef spent = hand.copyWithAmount(1);
    hand.setAmount(hand.amount() - 1);
    player.inventory().setMainHand(hand);
    return spent;
  }

  private int pickaxeSlot(PlayerInventoryRef inventory) {
    if (ItemKinds.isPickaxe(inventory.mainHand())) {
      return inventory.heldSlot();
    }
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (ItemKinds.isPickaxe(inventory.item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  private static List<BlockRef> opened(List<BlockRef> targets) {
    List<BlockRef> opened = new ArrayList<>(targets.size());
    for (BlockRef target : targets) {
      if (target.isAir()) {
        opened.add(target);
      }
    }
    return opened;
  }

  private static int distanceSquared(BlockRef a, BlockRef b) {
    int dx = a.x() - b.x();
    int dy = a.y() - b.y();
    int dz = a.z() - b.z();
    return (dx * dx) + (dy * dy) + (dz * dz);
  }

  /** The registered Earthshaker's charge, for {@link #detonate(PlayerRef, BlockRef, int, ItemRef)}; null without it. */
  public static @Nullable ProspectorsCharge current() {
    return AdaptApi.content().adaptation(Earthshaker.ID).filter(Earthshaker.class::isInstance)
        .map((Object upgrade) -> ((Earthshaker) upgrade).charge).orElse(null);
  }

  /** Whether an {@link #addOpenable} rule lets {@code player}'s charges open {@code type}. */
  static boolean openable(PlayerRef player, Id type) {
    for (BiPredicate<PlayerRef, Id> extra : OPENABLE) {
      if (extra.test(player, type)) {
        return true;
      }
    }
    return false;
  }

  /** Runs the {@link #onCrafted} result hooks on a Prospector's Charge recipe. */
  static void crafted(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (CRAFTED.isEmpty() || !ID.equals(e.recipeKey()) || result == null || result.isEmpty()) {
      return;
    }
    for (BiFunction<PlayerRef, ItemRef, ItemRef> hook : CRAFTED.values()) {
      ItemRef next = hook.apply(e.player(), result);
      if (next != null) {
        result = next;
      }
    }
    e.setResult(result);
  }

  /** Replaces the sphere a charge opens; the first shaper with an answer wins, and the never-open rules still apply. */
  public static Subscription shapePlan(PlanShaper shaper) {
    return add(PLAN_SHAPERS, shaper);
  }

  /** Changes a charge's fuse and lets a press go through while the player swims in lava. */
  public static Subscription shapePress(PressShaper shaper) {
    return add(PRESS_SHAPERS, shaper);
  }

  /** Lets an ability hold a pressed charge instead of the fuse, to set it off later with {@link #detonate(PlayerRef, BlockRef, boolean)}. */
  public static Subscription control(ChargeControl control) {
    return add(CONTROLS, control);
  }

  /** Raises how many charges a player may have live at once; the highest answer wins, never below 1. */
  public static Subscription liveLimit(ToIntFunction<PlayerRef> limit) {
    return add(LIVE_LIMITS, limit);
  }

  /** Hears every blast once it is planned and started. */
  public static Subscription onDetonated(Consumer<Detonation> listener) {
    return add(DETONATED, listener);
  }

  /** Adds block types a player's charges open and break for real. */
  public static Subscription addOpenable(BiPredicate<PlayerRef, Id> extra) {
    return add(OPENABLE, extra);
  }

  /**
   * Changes a Prospector's Charge recipe's output for the crafting player under {@code source}; a later call with the
   * same source replaces it, a null result removes it.
   */
  public static void onCrafted(Id source, @Nullable BiFunction<PlayerRef, ItemRef, ItemRef> result) {
    if (result == null) {
      CRAFTED.remove(source);
    } else {
      CRAFTED.put(source, result);
    }
  }

  private static <T> Subscription add(List<T> list, T entry) {
    list.add(entry);
    return () -> list.remove(entry);
  }

  /** Answers the blocks one charge opens, or null to leave it to the next shaper or the sphere. */
  @FunctionalInterface
  public interface PlanShaper {
    @Nullable List<BlockRef> plan(PlayerRef player, BlockRef center, @Nullable BlockFace pressed, int radius, int level,
                                  ItemRef pickaxe, @Nullable ItemRef charge);
  }

  /** Shapes a press: the fuse it burns, and whether it may be pressed while the player swims in lava. */
  public interface PressShaper {
    int fuseTicks(PlayerRef player, BlockRef wall, int fuseTicks);

    boolean pressInLava(PlayerRef player);
  }

  /** True to hold the charge pressed at {@code charge} instead of starting its fuse. */
  @FunctionalInterface
  public interface ChargeControl {
    boolean hold(PlayerRef p, BlockRef charge);
  }

  /** A blast that went off: who set it, where, how wide, and the charge item spent, null for one set without an item. */
  public record Detonation(PlayerRef player, BlockRef center, int radius, @Nullable ItemRef spent) {
  }

  private static final class Blast {
    final BlockRef center;
    final BlockRef key;
    final @Nullable BlockFace pressed;
    final boolean discardStone;
    final @Nullable ItemRef spent;
    final @Nullable BlockRef charge;
    final int radiusBonus;
    final Set<Long> opening = ConcurrentHashMap.newKeySet();
    volatile boolean held;
    int waits;

    Blast(BlockRef center, BlockRef key, @Nullable BlockFace pressed, boolean discardStone, @Nullable ItemRef spent,
          @Nullable BlockRef charge, int radiusBonus) {
      this.center = center;
      this.key = key;
      this.pressed = pressed;
      this.discardStone = discardStone;
      this.spent = spent;
      this.charge = charge;
      this.radiusBonus = radiusBonus;
    }
  }
}
