package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Crafting leading Excavation, third ability: natural earth dug with a shovel, while wearing at least two armor pieces
 * you crafted, is tamped into a layer of absorption that holds until it is hit away. Landshaper's face blocks count.
 */
public final class PackedEarth extends PairAbility<PackedEarth.Config> {
  private final Map<UUID, Integer> dug = playerState();
  private final Map<UUID, Layer> layers = playerState();

  public PackedEarth(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level) / 2D, 0), 1);
    statLore(v, Format.f(getConfig().blocksPerPoint), 2);
    statLore(v, Format.f(getConfig().fullSetBlocksPerPoint), 3);
  }

  @Override
  public void unregister() {
    for (Layer layer : List.copyOf(layers.values())) {
      layer.task().cancel();
    }
    layers.clear();
    super.unregister();
  }

  /**
   * Counts the player's own shovel digs of natural soft ground, Landshaper's face blocks among them; pistons,
   * explosions and other players post no break for this player, and placed blocks never count. A tamp a face block
   * earns lands a tick later, since abilities do not fire inside another ability's bonus breaks.
   */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.protectionProbe() || !ItemKinds.isShovel(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !ExcavationBlocks.isShovelable(block.type()) || XpProvenance.wasPlaced(block) || Mutations.farmed(block)) {
      return;
    }
    int pieces = Forging.markedArmor(player).size();
    if (pieces < getConfig().minPieces) {
      return;
    }
    int per = Math.max(1, pieces >= getConfig().fullSetPieces ? getConfig().fullSetBlocksPerPoint : getConfig().blocksPerPoint);
    int count = dug.getOrDefault(player.uuid(), 0) + 1;
    if (count < per) {
      dug.put(player.uuid(), count);
      return;
    }
    dug.put(player.uuid(), count - per);
    Tamp tamp = new Tamp(block.type());
    if (BonusBreaks.isActive(player)) {
      AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false, tamp), 1);
    } else {
      fire(player, null, block.location(), false, tamp);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Tamp tamp = context(Tamp.class);
    if (tamp == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double cap = byLevel(getConfig().capByLevel, use.level());
    double current = Math.max(0D, player.absorption());
    if (current >= cap) {
      return Outcome.MISSED;
    }
    double next = Math.min(cap, current + getConfig().pointsPerTamp);
    PairAbsorption.set(this, player, next);
    Layer layer = layers.get(player.uuid());
    double ours = (layer == null ? 0D : layer.points()) + (next - current);
    layers.put(player.uuid(), new Layer(ours, layer == null ? watch(player) : layer.task(), 0));
    BlockStateRef soil = AdaptApi.platform().host().items().blockState(tamp.type());
    cue(player.location().add(0D, getConfig().chestHeight, 0D), new FxCue(CraftingPairCues.PACKED_EARTH, FxArgs.builder()
            .id("block", tamp.type()).number("points", next).number("cap", cap).build()), FxPriority.AMBIENT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(soil), getConfig().fallbackCrumbs, 0.25D, 0.3D, 0.25D, 0D, 0D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_PLACE, 0.45F, 1.2F));
    return Outcome.QUIET;
  }

  /**
   * Keeps the layer while two marked pieces stay on: it never drains, its ceiling is renewed before it lapses, and it
   * is taken back the moment fewer pieces are worn.
   */
  private TaskHandle watch(PlayerRef player) {
    int period = Math.max(1, getConfig().checkTicks);
    return AdaptApi.scheduler().repeatEntity(player, () -> check(player), period, period, () -> layers.remove(player.uuid()));
  }

  private void check(PlayerRef player) {
    Layer layer = layers.get(player.uuid());
    if (layer == null) {
      return;
    }
    double absorption = Math.max(0D, player.absorption());
    boolean worn = player.isOnline() && getActiveLevel(player) > 0
        && Forging.markedArmor(player).size() >= getConfig().minPieces;
    if (!worn) {
      PairAbsorption.set(this, player, Math.max(0D, absorption - Math.min(absorption, layer.points())));
      stop(player, layer);
      return;
    }
    if (absorption <= 0D) {
      stop(player, layer);
      return;
    }
    int age = layer.age() + Math.max(1, getConfig().checkTicks);
    if (age >= getConfig().renewTicks) {
      PairAbsorption.set(this, player, absorption);
      age = 0;
    }
    layers.put(player.uuid(), new Layer(Math.min(layer.points(), absorption), layer.task(), age));
  }

  private void stop(PlayerRef player, Layer layer) {
    layers.remove(player.uuid());
    layer.task().cancel();
  }

  /** The points this ability holds on the player, the watch keeping them, and ticks since the ceiling was renewed. */
  private record Layer(double points, TaskHandle task, int age) {
  }

  private record Tamp(Id type) {
  }

  @ConfigDescription("Natural earth dug with a shovel, in two or more armor pieces you crafted, builds a layer of absorption that stays until hit away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most absorption points the layer holds at levels 1, 2 and 3; two points are one heart.", impact = "Higher values build a thicker layer.")
    double[] capByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Natural blocks dug per absorption point.", impact = "Lower values build the layer faster.")
    int blocksPerPoint = 4;
    @ConfigDoc(value = "Natural blocks dug per absorption point with a full set of marked armor.", impact = "Lower values reward the full set more.")
    int fullSetBlocksPerPoint = 2;
    @ConfigDoc(value = "Marked armor pieces needed to build and keep the layer.", impact = "Higher values ask for more crafted armor.")
    int minPieces = 2;
    @ConfigDoc(value = "Marked armor pieces that count as a full set.", impact = "Lower values give the faster rate sooner.")
    int fullSetPieces = 4;
    @ConfigDoc(value = "Absorption points each tamp adds.", impact = "Higher values fill the layer in fewer tamps.")
    double pointsPerTamp = 1D;
    @ConfigDoc(value = "Ticks between checks that the marked armor is still worn.", impact = "Lower values take the layer back sooner after armor comes off.")
    int checkTicks = 20;
    @ConfigDoc(value = "Ticks between renewals of the absorption ceiling while the layer stands.", impact = "Keep it below the ceiling's own life so the layer never lapses.")
    int renewTicks = 1200;
    @ConfigDoc(value = "Height above the feet where the crumbs settle.", impact = "Moves the crumbs up or down the body.")
    double chestHeight = 1.2D;
    @ConfigDoc(value = "Crumbs of the dug block a plain viewer sees per point.", impact = "Higher values show more earth settling.")
    int fallbackCrumbs = 5;
  }
}
