package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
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
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Architect, third ability: in a fight, a block placed from the off hand with a sword in the main hand
 * grows into a wall of real placed blocks from the same stack.
 */
public final class Bulwark extends PairAbility<Bulwark.Config> {
  private static final Set<Id> FLUIDS = Set.of(Id.minecraft("water"), Id.minecraft("lava"),
      Id.minecraft("bubble_column"));
  private static final Id AIR = Id.minecraft("air");
  /** Wall blocks Mason's Eraser may take back, by spot. */
  private static final Map<Spot, Laid> LAID = new ConcurrentHashMap<>();

  static {
    ArchitectDemolition.onEraseNatural(Bulwark::erase);
  }

  public Bulwark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level) + " x " + byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, Format.duration(getConfig().combatWindowMillis, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !e.canBuild() || e.hand() != Hand.OFF_HAND || getActiveLevel(player) <= 0
        || !SwordsKit.isSword(player.inventory().mainHand())
        || CombatTag.since(player, CombatTag.Side.EITHER, false) > getConfig().combatWindowMillis
        || !readyToFire(player)) {
      return;
    }
    BlockRef placed = e.block();
    Id type = placed.type();
    ItemRef unit = e.itemInHand().copyWithAmount(1);
    Vec3 facing = player.location().direction();
    // The wall is laid a tick later, once vanilla has taken the placed block from the stack.
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && placed.type().equals(type)) {
        fire(player, null, placed.center(), false, new Placed(placed, unit, facing));
      }
    }, 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    LAID.values().removeIf((Laid laid) -> laid.owner().equals(id));
  }

  @Override
  public Outcome run(BlockUse use) {
    Placed placed = context(Placed.class);
    ArchitectPlacement wand = ArchitectBuilds.find(ArchitectPlacement.ID, ArchitectPlacement.class);
    if (placed == null || wand == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int width = byLevel(getConfig().widthByLevel, use.level());
    int height = byLevel(getConfig().heightByLevel, use.level());
    Vec3 across = across(placed.facing());
    long until = System.currentTimeMillis() + getConfig().eraseWindowMillis;
    LAID.values().removeIf((Laid laid) -> laid.until() < System.currentTimeMillis());
    int laid = 0;
    for (int[] cell : cells(width, height, getConfig().maxBlocks - 1)) {
      if (!carries(player, placed.unit())) {
        break;
      }
      BlockRef spot = placed.block().relative((int) across.x() * cell[0], cell[1], (int) across.z() * cell[0]);
      if (FLUIDS.contains(spot.type()) || !wand.place(player, spot, placed.unit())) {
        continue;
      }
      LAID.put(Spot.of(spot), new Laid(player.uuid(), spot.type(), placed.unit().copy(), until));
      laid++;
    }
    if (laid == 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    show(player, placed, across, width, height);
    return Outcome.QUIET;
  }

  private void show(PlayerRef player, Placed placed, Vec3 across, int width, int height) {
    Id block = placed.block().type();
    Vec3 normal = new Vec3(across.z(), 0D, -across.x());
    cue(placed.block().center(), new FxCue(SwordsDeclarations.CUE_BULWARK, FxArgs.builder().vector("direction", normal)
            .integer("width", width).integer("height", height).id("block", block).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(block)), 12,
                across.x() * width * 0.25D, height * 0.4D, across.z() * width * 0.25D, width * 0.3D, 0D)
            .sound(Sounds.BLOCK_STONE_PLACE, 1F, 0.9F));
    SwordsPack.card(this, placed.block().center().add(0D, (height - 1) * 0.5D, 0D), player, PackLook.PLATE,
        SkillMaterial.ARCHITECT_CHALK, width, 6);
  }

  /** The level unit vector along the wall: across the player's horizontal facing, snapped to an axis. */
  static Vec3 across(Vec3 facing) {
    return Math.abs(facing.x()) >= Math.abs(facing.z()) ? new Vec3(0D, 0D, 1D) : new Vec3(1D, 0D, 0D);
  }

  /**
   * Offsets {along, up} of a {@code width} by {@code height} wall centred across the placed block and rising from it,
   * the placed block itself left out, nearest first, at most {@code cap}.
   */
  static List<int[]> cells(int width, int height, int cap) {
    List<int[]> cells = new ArrayList<>();
    int half = width / 2;
    for (int up = 0; up < height; up++) {
      for (int along = -half; along <= width - 1 - half; along++) {
        if (along != 0 || up != 0) {
          cells.add(new int[]{along, up});
        }
      }
    }
    cells.sort(Comparator.comparingInt((int[] cell) -> Math.abs(cell[0]) + cell[1]).thenComparingInt((int[] cell) -> cell[1]));
    return cells.size() > cap ? cells.subList(0, Math.max(0, cap)) : cells;
  }

  private static boolean carries(PlayerRef player, ItemRef unit) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef offHand = inventory.offHand();
    return (offHand != null && !offHand.isEmpty() && offHand.isSimilar(unit)) || inventory.containsAtLeast(unit, 1);
  }

  /** Mason's Eraser on a wall block its owner laid: the block comes back as the item it cost. */
  private static boolean erase(PlayerRef player, BlockRef block) {
    Spot spot = Spot.of(block);
    Laid laid = LAID.get(spot);
    if (laid == null || !laid.owner().equals(player.uuid())) {
      return false;
    }
    if (laid.until() < System.currentTimeMillis() || !laid.type().equals(block.type())) {
      LAID.remove(spot, laid);
      return false;
    }
    ArchitectDemolition eraser = ArchitectBuilds.find(ArchitectDemolition.ID, ArchitectDemolition.class);
    if (eraser == null || !eraser.canBlockBreak(player, block.location())) {
      return false;
    }
    LAID.remove(spot, laid);
    block.setType(AIR, true);
    for (ItemRef leftover : player.inventory().addItem(laid.item().copy())) {
      if (leftover != null && !leftover.isEmpty()) {
        player.world().dropItemNaturally(block.center().position(), leftover);
      }
    }
    return true;
  }

  /** The off-hand placement a wall grows from. */
  private record Placed(BlockRef block, ItemRef unit, Vec3 facing) {
  }

  private record Spot(UUID world, BlockPos pos) {
    static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.pos());
    }
  }

  private record Laid(UUID owner, Id type, ItemRef item, long until) {
  }

  @ConfigDescription("In a fight, a block you place from your off hand with a sword in hand grows into a wall from the same stack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width in blocks at levels 1, 2 and 3.", impact = "Higher values cover more of the front.")
    int[] widthByLevel = {3, 3, 5};
    @ConfigDoc(value = "Wall height in blocks at levels 1, 2 and 3.", impact = "Higher values stop more arrows and climbers.")
    int[] heightByLevel = {2, 3, 3};
    @ConfigDoc(value = "Most blocks one wall holds, the placed block included.", impact = "Higher values allow bigger walls.")
    int maxBlocks = 15;
    @ConfigDoc(value = "Milliseconds after a hit you dealt or took in which a placement still grows a wall.", impact = "Higher values let walls go up longer after a fight starts.")
    long combatWindowMillis = 8_000L;
    @ConfigDoc(value = "Milliseconds Mason's Eraser can take a wall block back.", impact = "Higher values let you clear old walls later.")
    long eraseWindowMillis = 120_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
