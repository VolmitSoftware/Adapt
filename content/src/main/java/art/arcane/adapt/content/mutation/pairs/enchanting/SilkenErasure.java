package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectFlyIns;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.architect.WandFace;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Architect, third ability: the Chalk Wand erases terrain at the speed of a Silk Touch tool on your
 * hotbar, a column or a 3x3 face at a time, into your inventory as Silk Touch drops, and Wrecking Hand can undo it.
 */
public final class SilkenErasure extends PairAbility<SilkenErasure.Config> {
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id AIR = Id.minecraft("air");
  private static final Id BOOKSHELF_PICKUP = Id.minecraft("block.chiseled_bookshelf.pickup");
  private static final String SLOT = "silken-erasure";
  private static final int HOTBAR = 9;
  private static final Map<String, Double> TIER_SPEED = Map.of("wooden", 2D, "stone", 4D, "copper", 5D, "iron", 6D,
      "diamond", 8D, "netherite", 9D, "golden", 12D);

  public SilkenErasure(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shears"));
  }

  /** A sneaking player still sets chalk points on the terrain the wand would erase. */
  @Override
  protected void onRuntimeActivated() {
    ArchitectChalkLine.yieldBreak(getId(), (PlayerRef player, BlockRef block) -> !player.isSneaking() && ready(player)
        && erasable(player, block));
  }

  @Override
  public void unregister() {
    ArchitectChalkLine.yieldBreak(getId(), (PlayerRef player, BlockRef block) -> false);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().faceByLevel, level), 1);
    statLore(v, getConfig().hardnessCap, 2);
  }

  /** A hotbar Silk Touch tool and the slot it sits in. */
  private record Tool(int slot, ItemRef item, double speed) {
  }

  /** The break the handler is carrying out. */
  private record Erase(BlockBreakEvent event) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    double factor = ready(player) && erasable(player, e.block()) ? speedFactor(player, e.block()) : 1D;
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (factor <= 1D || !(player.hasAttribute(Attributes.BLOCK_BREAK_SPEED) || attributes.isEmulated(Attributes.BLOCK_BREAK_SPEED))) {
      attributes.remove(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED);
      return;
    }
    attributes.applyTimed(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED, factor - 1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().speedTicks);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !ready(player) || !erasable(player, e.block())) {
      return;
    }
    fire(player, null, e.block().center(), false, new Erase(e));
  }

  @Override
  public Outcome run(BlockUse use) {
    Erase erase = context(Erase.class);
    if (erase == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef target = erase.event().block();
    AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED);
    Map<BlockRef, BlockStateRef> erased = new LinkedHashMap<>();
    for (BlockRef cell : cells(player, target, use.level())) {
      if (erased.size() >= getConfig().maxBlocks) {
        break;
      }
      BlockStateRef state = cell.state();
      if (eraseOne(player, cell, state)) {
        erased.put(cell, state);
      }
    }
    if (erased.isEmpty()) {
      return Outcome.MISSED;
    }
    erase.event().setCancelled(true);
    WreckingHand.record(player, ArchitectChalkLine.ID, erased);
    boolean voiced = true;
    for (BlockRef cell : erased.keySet()) {
      cue(player, cell, erased.get(cell).type(), voiced);
      voiced = false;
    }
    return Outcome.QUIET;
  }

  private boolean eraseOne(PlayerRef player, BlockRef cell, BlockStateRef state) {
    Tool tool = toolFor(player, cell);
    if (tool == null || !erasable(player, cell) || !ProtectionProbes.attemptBlockBreakProbe(player, cell)) {
      return false;
    }
    Id item = state.placementItem();
    cell.setType(AIR, true);
    if (!cell.isAir()) {
      return false;
    }
    wear(player, tool);
    ItemRef drop = AdaptApi.platform().host().items().create(item, 1);
    ArchitectFlyIns.toPlayer(drop, cell.center(), player);
    for (ItemRef overflow : player.inventory().addItem(drop)) {
      if (overflow != null && !overflow.isEmpty()) {
        cell.world().dropItemNaturally(cell.center().position(), overflow);
      }
    }
    return true;
  }

  /** One durability to the tool, Unbreaking applying; a tool one hit from breaking is never used up. */
  private void wear(PlayerRef player, Tool tool) {
    ItemRef item = tool.item();
    int unbreaking = item.enchantmentLevel(UNBREAKING);
    if (unbreaking > 0 && ThreadLocalRandom.current().nextInt(unbreaking + 1) != 0) {
      return;
    }
    item.setDamage(item.damage() + 1);
    player.inventory().setItem(tool.slot(), item);
  }

  /** The target and the blocks of the face its level takes, those the wand may erase. */
  private List<BlockRef> cells(PlayerRef player, BlockRef target, int level) {
    int width = byLevel(getConfig().faceByLevel, level);
    List<BlockRef> cells = new ArrayList<>();
    cells.add(target);
    if (width <= 1) {
      return cells;
    }
    if (width == 2) {
      BlockRef above = target.relative(BlockFace.UP);
      cells.add(erasable(player, above) ? above : target.relative(BlockFace.DOWN));
      return cells;
    }
    WandFace.Face face = WandFace.aimed(player, (int) Math.round((Math.sqrt(width) - 1D) / 2D), width,
        (BlockRef block) -> block.equals(target) || erasable(player, block));
    if (face != null && face.target().equals(target)) {
      return face.sources();
    }
    return cells;
  }

  /** Whether the player holds the Chalk Wand with the ability active and Wrecking Hand learned. */
  private boolean ready(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || ChalkWandItem.read(player.inventory().mainHand()) == null) {
      return false;
    }
    WreckingHand hand = WreckingHand.find();
    return hand != null && hand.getLevel(player) > 0;
  }

  /** Whether the block is terrain the wand may erase: soft, not an ore, holding nothing, with a Silk Touch tool for it. */
  boolean erasable(PlayerRef player, BlockRef block) {
    if (block.isAir() || block.isLiquid() || block.hardness() < 0F || block.hardness() > getConfig().hardnessCap) {
      return false;
    }
    BlockStateRef state = block.state();
    Id item = state.placementItem();
    if (ItemKinds.isOre(state) || keeps(block) || TemporaryBlocks.isHeld(block) || item == null || item.isAir()
        || !AdaptApi.platform().host().items().isItem(item) || !canBlockBreak(player, block.location())) {
      return false;
    }
    return toolFor(player, block) != null;
  }

  private static boolean keeps(BlockRef block) {
    return block.blockEntityData() != null || block.hasData() || block.container() != null
        || block.blockInventory() != null || block.campfire().isPresent();
  }

  /** The fastest hotbar Silk Touch pickaxe, shovel or axe that is right for the block and has a use left. */
  private @Nullable Tool toolFor(PlayerRef player, BlockRef block) {
    Tool best = null;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (!usable(item) || !block.isPreferredTool(item)) {
        continue;
      }
      double speed = toolSpeed(item);
      if (best == null || speed > best.speed()) {
        best = new Tool(slot, item, speed);
      }
    }
    return best;
  }

  private static boolean usable(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || item.enchantmentLevel(SILK_TOUCH) <= 0
        || !(ItemKinds.isPickaxe(item) || ItemKinds.isShovel(item) || ItemKinds.isAxe(item))) {
      return false;
    }
    return item.maxDamage() <= 0 || item.damage() < item.maxDamage() - 1;
  }

  /** The break speed the player's fastest Silk Touch tool gives against the wand's own speed of 1. */
  double speedFactor(PlayerRef player, BlockRef block) {
    Tool tool = toolFor(player, block);
    return tool == null ? 1D : tool.speed();
  }

  private static double toolSpeed(ItemRef tool) {
    String path = tool.type().path();
    double base = TIER_SPEED.getOrDefault(path.substring(0, Math.max(0, path.indexOf('_'))), 1D);
    int efficiency = tool.enchantmentLevel(Id.minecraft("efficiency"));
    return efficiency > 0 && base > 1D ? base + efficiency * efficiency + 1D : base;
  }

  private void cue(PlayerRef player, BlockRef cell, Id type, boolean voiced) {
    Loc at = cell.center();
    Vec3 toward = player.location().position().add(0D, 1D, 0D).subtract(at.position());
    EnchantingCues.play(this, at, EnchantingDeclarations.CUE_SILKEN_ERASURE,
        FxArgs.builder().id("block", type).vector("toward", toward).flag("voice", voiced).build(), FxPriority.TRANSITION,
        player, (FxEmitter fx) -> {
          fx.particle(Particles.blockCrack(cell.state()), 4, 0.3D, 0.3D, 0.3D, 0.1D, 0.02D);
          if (voiced) {
            fx.sound(BOOKSHELF_PICKUP, 0.6F, 1.1F);
          }
        });
  }

  @ConfigDescription("The Chalk Wand erases terrain at a Silk Touch tool's speed, into your inventory, and Wrecking Hand can undo it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one break erases at levels 1, 2 and 3: one, a column of two, a 3x3 face.", impact = "Higher values clear more per swing.")
    int[] faceByLevel = {1, 2, 9};
    @ConfigDoc(value = "Hardest block the wand erases; ores, containers and spawners are never erased.", impact = "Higher values let the wand erase harder terrain.")
    float hardnessCap = 3F;
    @ConfigDoc(value = "Most blocks erased by one break.", impact = "Higher values allow bigger faces.")
    int maxBlocks = 9;
    @ConfigDoc(value = "Ticks the wand's break speed lasts after you start on a block.", impact = "Longer values suit slower blocks.")
    int speedTicks = 100;
  }
}
