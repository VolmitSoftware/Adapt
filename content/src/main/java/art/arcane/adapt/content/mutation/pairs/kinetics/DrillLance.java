package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityLungeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Kinetics leading Pickaxe, first ability: a spear lunge into stone bores a tunnel along the heading, mined with the
 * hotbar pickaxe's tier and enchantments. It stops before fluids, chests and anything the pickaxe cannot mine.
 */
public final class DrillLance extends PairAbility<DrillLance.Config> {
  static final Id CUE = Id.adapt("kinetics/drill_lance");
  private static final Set<String> STONE = Set.of("stone", "cobblestone", "deepslate", "cobbled_deepslate", "tuff",
      "andesite", "diorite", "granite", "calcite", "netherrack", "blackstone", "basalt", "smooth_basalt");
  private static final int HOTBAR = 9;
  private static final int HEIGHT = 2;

  public DrillLance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate_bricks"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int width = byLevel(getConfig().widthByLevel, level);
    statLore(v, Format.f(byLevel(getConfig().lengthByLevel, level), 0), 1);
    statLore(v, width + " by " + HEIGHT, 2);
    statLore(v, Format.f(getConfig().wearPerBlock, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityLungeEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || getActiveLevel(p) <= 0 || hotbarPickaxe(p) < 0) {
      return;
    }
    fire(p, null, p.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Vec3 look = p.location().direction().withY(0D);
    int slot = hotbarPickaxe(p);
    if (look.lengthSquared() < 1.0E-6D || slot < 0) {
      return Outcome.MISSED;
    }
    Vec3 step = look.normalize();
    List<BlockRef> tunnel = plan(p, step, p.inventory().item(slot), use.level());
    if (tunnel.isEmpty()) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    AtomicBoolean halted = new AtomicBoolean();
    if (!(BreakWavePort.current().available() && BreakWavePort.current().start(p, tunnel,
        new BreakWaveSpec(c.perTick, 1, (BlockRef block) -> bore(p, block, halted), null)))) {
      for (int i = 0; i < tunnel.size(); i += c.perTick) {
        List<BlockRef> batch = tunnel.subList(i, Math.min(tunnel.size(), i + c.perTick));
        AdaptApi.scheduler().runEntity(p, () -> batch.forEach((BlockRef block) -> bore(p, block, halted)), 1L + i / c.perTick);
      }
    }
    show(p, step, tunnel, use.level());
    return Outcome.QUIET;
  }

  /** The blocks the lunge will cut, column by column from the player, ending before the first block it cannot take. */
  List<BlockRef> plan(PlayerRef p, Vec3 step, ItemRef pickaxe, int level) {
    Config c = getConfig();
    int length = byLevel(c.lengthByLevel, level);
    int width = byLevel(c.widthByLevel, level);
    Vec3 side = new Vec3(-step.z(), 0D, step.x());
    Loc feet = p.location();
    List<BlockRef> tunnel = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    for (int i = 1; i <= length; i++) {
      List<BlockRef> column = new ArrayList<>();
      for (int w = 0; w < width; w++) {
        BlockPos base = feet.add(step.multiply(i + 0.3D)).add(side.multiply(w)).blockPos();
        for (int dy = 0; dy < HEIGHT; dy++) {
          BlockPos pos = base.offset(0, dy, 0);
          if (!seen.add(pos)) {
            continue;
          }
          BlockRef block = p.world().blockAt(pos);
          if (block.isAir()) {
            continue;
          }
          if (!boreable(p, block, pickaxe) || wet(block)) {
            return tunnel;
          }
          column.add(block);
        }
      }
      tunnel.addAll(column);
    }
    return tunnel;
  }

  private boolean boreable(PlayerRef p, BlockRef block, ItemRef pickaxe) {
    return ((STONE.contains(block.type().path()) && block.type().isMinecraft()) || ItemKinds.isOre(block.state()))
        && block.isPreferredTool(pickaxe) && !Mutations.farmed(block) && canBlockBreak(p, block.location());
  }

  /** Whether any face of the block touches a fluid, which would flow into the tunnel. */
  private static boolean wet(BlockRef block) {
    return block.relative(1, 0, 0).isLiquid() || block.relative(-1, 0, 0).isLiquid() || block.relative(0, 1, 0).isLiquid()
        || block.relative(0, -1, 0).isLiquid() || block.relative(0, 0, 1).isLiquid() || block.relative(0, 0, -1).isLiquid();
  }

  private void bore(PlayerRef p, BlockRef block, AtomicBoolean halted) {
    int slot = hotbarPickaxe(p);
    if (halted.get() || slot < 0 || block.isAir()) {
      return;
    }
    ItemRef pickaxe = p.inventory().item(slot);
    int wear = getConfig().wearPerBlock;
    if (!BonusBreaks.canCharge(pickaxe, wear) || !boreable(p, block, pickaxe) || wet(block)) {
      halted.set(true);
      return;
    }
    if (BonusBreaks.breakBlockWith(p, block, pickaxe, wear, BonusBreaks.Drops.WORLD)) {
      p.inventory().setItem(slot, pickaxe);
    }
  }

  private void show(PlayerRef p, Vec3 step, List<BlockRef> tunnel, int level) {
    BlockRef first = tunnel.get(0);
    Loc mouth = p.location().add(0D, 1D, 0D);
    cue(mouth, new FxCue(CUE, KineticsKit.args(this).vector("direction", step).number("length", byLevel(getConfig().lengthByLevel, level))
            .integer("width", byLevel(getConfig().widthByLevel, level)).id("block", first.type()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(first.state()), 14, -step.x(), 0.2D, -step.z(), 0.4D, 0.15D)
            .sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.8F));
  }

  /** The hotbar slot of the first pickaxe there, else -1. */
  static int hotbarPickaxe(PlayerRef p) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = p.inventory().item(slot);
      if (item != null && !item.isEmpty() && ItemKinds.isPickaxe(item)) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("A spear lunge into stone, deepslate, netherrack or ore bores a tunnel ahead, mined with your hotbar pickaxe and its enchantments.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tunnel length at levels 1, 2 and 3, in blocks.", impact = "Higher values bore deeper per lunge.")
    int[] lengthByLevel = {6, 9, 12};
    @ConfigDoc(value = "Tunnel width at levels 1, 2 and 3, in blocks; it is always 2 tall.", impact = "Higher values cut a wider tunnel.")
    int[] widthByLevel = {1, 1, 2};
    @ConfigDoc(value = "Blocks cut each tick.", impact = "Higher values bore faster and cost more server time per tick.")
    int perTick = 4;
    @ConfigDoc(value = "Pickaxe durability spent per block cut.", impact = "Higher values wear the pickaxe faster.")
    int wearPerBlock = 1;
  }
}
