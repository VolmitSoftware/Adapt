package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.adaptation.chronos.ChronosAura;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.FurnaceRef;

import java.util.List;

/**
 * Chronos leading Pickaxe, third ability: your time aura works harder on furnaces and blast furnaces that are
 * smelting ore.
 */
public final class OreFurnace extends AuraPulse<OreFurnace.Config> {
  private static final int PULSE_TICKS = 100;

  public OreFurnace(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blast_furnace"), PULSE_TICKS * 50L);
    requires(ChronosAccelerate.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedupByLevel, level), 1), 1);
    statLore(v, byLevel(getConfig().groupByLevel, level), 2);
    statLore(v, Format.duration(getConfig().restMillis, 1), 3);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent event) {
    PlayerRef player = event.player();
    if (event.clickedBlock() == null || !ChronosAccelerate.FURNACE_TYPES.contains(event.clickedBlock().type())
        || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0) {
      focus(event, byLevel(getConfig().groupByLevel, level), getConfig().restMillis,
          (BlockRef block) -> ChronosAccelerate.FURNACE_TYPES.contains(block.type()) && canInteract(player, block.location())
              && canAccessChest(player, block.location()) && ready(block));
    }
  }

  @Override
  protected void pulse(PlayerRef player, double radius) {
    List<BlockRef> furnaces = AuraKit.sample(player, radius, getConfig().samples, OreFurnace::smeltingOre);
    if (!furnaces.isEmpty()) {
      fire(player, null, player.location(), false, new Furnaces(furnaces));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Furnaces found = context(Furnaces.class);
    Focus focus = context(Focus.class);
    if (found == null && focus == null) {
      return Outcome.MISSED;
    }
    double boost = getConfig().cookShare * byLevel(getConfig().speedupByLevel, use.level());
    boolean worked = false;
    for (BlockRef block : focus == null ? found.blocks() : focus.group()) {
      if (!canInteract(use.player(), block.location()) || !canAccessChest(use.player(), block.location())) {
        continue;
      }
      FurnaceRef furnace = block.furnace().orElse(null);
      if (furnace == null || !smeltingOre(block)) {
        continue;
      }
      int jump = focus == null ? (int) Math.round(furnace.cookTimeTotal() * boost)
          : Math.max(0, furnace.cookTimeTotal() - 1 - furnace.cookTime());
      if ((focus == null && ChronosFidelity.accelerate(block, 1D + (jump / (double) PULSE_TICKS), PULSE_TICKS))
          || ChronosAura.advanceFurnace(this, use.player(), block, furnace, jump)) {
        ChronosAccelerate.stationFx(this, block.world(), block.x(), block.y(), block.z(), true, use.player());
        worked = true;
      }
    }
    return worked ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean ready(BlockRef block) {
    FurnaceRef furnace = block.furnace().orElse(null);
    return furnace != null && furnace.burnTime() > 0 && furnace.cookTime() < furnace.cookTimeTotal() - 1
        && smeltingOre(block);
  }

  private static boolean smeltingOre(BlockRef block) {
    if (!ChronosAccelerate.FURNACE_TYPES.contains(block.type())) {
      return false;
    }
    FurnaceRef furnace = block.furnace().orElse(null);
    if (furnace == null) {
      return false;
    }
    ItemRef smelting = furnace.smelting();
    String path = smelting.isEmpty() ? "" : smelting.type().path();
    return path.startsWith("raw_") || path.endsWith("_ore") || "ancient_debris".equals(path);
  }

  private record Furnaces(List<BlockRef> blocks) {
  }

  @ConfigDescription("Accelerate ore and bring a bank of working furnaces one tick from finishing with a pickaxe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times the aura's usual speedup ore smelting gets at levels 1, 2 and 3.", impact = "Higher values smelt ore faster.")
    double[] speedupByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Share of a smelt moved ahead per pulse at a speedup of 1.", impact = "Higher values smelt faster.")
    double cookShare = 0.1D;
    @ConfigDoc(value = "Blocks sampled around you per pulse.", impact = "Higher values find furnaces sooner but cost more work.")
    int samples = 24;
    @ConfigDoc(value = "Maximum connected targets in a focused pulse.", impact = "Higher values reach larger groups.")
    int[] groupByLevel = {6, 12, 24};
    @ConfigDoc(value = "Milliseconds between focused pulses.", impact = "A shorter delay lets you work more groups.")
    long restMillis = 6_000L;
  }
}
