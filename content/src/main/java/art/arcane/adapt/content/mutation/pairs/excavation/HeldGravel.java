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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Chronos, first ability: sand, gravel and concrete powder around a block you dig with a shovel
 * hang frozen for a while instead of falling, so you can tunnel under a dune before it caves in.
 */
public final class HeldGravel extends PairAbility<HeldGravel.Config> {
  private static final Id FALLING_BLOCK = Id.minecraft("falling_block");
  private static final List<BlockFace> AROUND = List.of(BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST,
      BlockFace.WEST);
  private static final int MAX_HELD = 2048;
  private final Map<String, Long> held = new ConcurrentHashMap<>();

  public HeldGravel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gravel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe() || !ItemKinds.isShovel(e.player().inventory().mainHand()) || getActiveLevel(e.player()) <= 0) {
      return;
    }
    List<BlockRef> loose = loose(e.block());
    if (!loose.isEmpty()) {
      fire(e.player(), null, e.block().location(), false, new Hold(loose));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityChangeBlockEvent e) {
    if (!FALLING_BLOCK.equals(e.entity().type()) && !e.to().isAir()) {
      return;
    }
    Long until = held.get(key(e.block()));
    if (until != null && until >= System.currentTimeMillis() && falls(e.block().type())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Hold hold = context(Hold.class);
    if (hold == null || held.size() >= MAX_HELD) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().holdTicksByLevel, use.level());
    long until = System.currentTimeMillis() + (ticks * 50L);
    for (BlockRef block : hold.blocks()) {
      String key = key(block);
      held.put(key, until);
      AdaptApi.scheduler().runAt(block.location(), () -> {
        held.remove(key);
        if (falls(block.type())) {
          block.setState(block.state(), true);
        }
      }, ticks + 1L);
    }
    for (BlockRef block : hold.blocks()) {
      TimePort.current().accelerate(block, 0D, ticks);
    }
    ExcavationFidelity.cue(this, hold.blocks().get(0).center(), "held_gravel", FxArgs.builder()
            .integer("ticks", ticks).integer("blocks", hold.blocks().size()).build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
            .particle(Particles.REVERSE_PORTAL, 6, 0, 0.3D, 0, 0.3D, 0.01D));
    return Outcome.INSTANT;
  }

  /** The gravity blocks that lose or lean on the dug block's support: the column above it and the blocks beside it. */
  private List<BlockRef> loose(BlockRef dug) {
    List<BlockRef> loose = new ArrayList<>();
    for (BlockFace face : AROUND) {
      BlockRef next = dug.relative(face);
      for (int up = 0; up < getConfig().columnHeight && falls(next.type()); up++) {
        loose.add(next);
        next = next.relative(BlockFace.UP);
      }
    }
    return loose;
  }

  static boolean falls(Id type) {
    return type.isMinecraft() && (Digging.is(type, "sand", "red_sand", "gravel", "suspicious_sand", "suspicious_gravel")
        || type.path().endsWith("_concrete_powder"));
  }

  private static String key(BlockRef block) {
    return block.world().uid() + ":" + block.x() + ":" + block.y() + ":" + block.z();
  }

  private record Hold(List<BlockRef> blocks) {
  }

  @ConfigDescription("Sand, gravel and concrete powder beside a shovel dig hang in place for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the loose blocks hang at levels 1, 2 and 3.", impact = "Higher values give you longer to tunnel.")
    int[] holdTicksByLevel = {40, 80, 120};
    @ConfigDoc(value = "Blocks up each column above and beside the dig that are held.", impact = "Higher values hold taller dunes.")
    int columnHeight = 8;
  }
}
