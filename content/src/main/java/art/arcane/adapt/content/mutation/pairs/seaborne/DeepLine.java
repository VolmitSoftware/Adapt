package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Pickaxe, first ability: fishing in natural cave water can bring up ores, smelted by Autosmelt. */
public final class DeepLine extends PairAbility<DeepLine.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final List<BlockFace> FACES = List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST,
      BlockFace.UP, BlockFace.DOWN);
  /** One bucket spreads over 113 blocks on flat ground; the rest covers a fall from a ledge into the pool. */
  private static final int CONNECTED_SEARCH = 256;
  private static final List<Id> ORES = List.of(Id.minecraft("raw_iron"), Id.minecraft("raw_iron"), Id.minecraft("raw_iron"),
      Id.minecraft("raw_copper"), Id.minecraft("raw_copper"), Id.minecraft("raw_copper"), Id.minecraft("raw_gold"),
      Id.minecraft("raw_gold"), Id.minecraft("lapis_lazuli"), Id.minecraft("lapis_lazuli"), Id.minecraft("diamond"));
  private static final Map<Id, Id> SMELTED = Map.of(Id.minecraft("raw_iron"), Id.minecraft("iron_ingot"),
      Id.minecraft("raw_copper"), Id.minecraft("copper_ingot"), Id.minecraft("raw_gold"), Id.minecraft("gold_ingot"));

  public DeepLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_gold"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().oreShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (SeaborneKit.caught(e) == null || e.hook().location().y() >= getConfig().belowY || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef water = e.hook().world().blockAt(e.hook().location());
    if (!WATER.equals(water.type())) {
      water = water.relative(BlockFace.DOWN);
    }
    fire(player, null, e.hook().location(), poured(water), e);
  }

  /**
   * Flowing water and sources formed between two pours carry no placement record, so the water connected to the hook
   * is searched for the poured source, nearest first, up to the reach of one bucket's spread and fall.
   */
  private static boolean poured(BlockRef hooked) {
    if (!WATER.equals(hooked.type())) {
      return Mutations.farmed(hooked);
    }
    Set<BlockPos> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    seen.add(hooked.pos());
    open.add(hooked);
    while (!open.isEmpty()) {
      BlockRef water = open.poll();
      if (Mutations.farmed(water)) {
        return true;
      }
      for (BlockFace face : FACES) {
        BlockRef next = water.relative(face);
        if (seen.size() < CONNECTED_SEARCH && WATER.equals(next.type()) && seen.add(next.pos())) {
          open.add(next);
        }
      }
    }
    return false;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (ThreadLocalRandom.current().nextDouble() >= getConfig().bonusChance * byLevel(getConfig().oreShareByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Id ore = ORES.get(ThreadLocalRandom.current().nextInt(ORES.size()));
    if (SMELTED.containsKey(ore) && SeaborneKit.level(player, PickaxeAutosmelt.ID) > 0) {
      ore = SMELTED.get(ore);
    }
    SeaborneKit.giveCatch(player, SeaborneKit.item(ore, 1));
    AxeFidelity.cue(this, use.at() == null ? player.location() : use.at(), SeaborneDeclarations.Cues.CATCH_FLY,
        FxArgs.builder().integer("kind", 1).entity("target", player.uuid()).build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0D, 0.5D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.CRIT, 8, 0D, 0.3D, 0D, 0.3D, 0.05D)
        .sound(Sounds.BLOCK_STONE_HIT, 0.7F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Fish in natural water below Y 48 to haul up metal, lapis or an occasional diamond. Every catch brings ore at rank III. Autosmelt refines it on the line.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of a bonus roll on each deep catch.", impact = "Higher values give more bonus rolls.")
    double bonusChance = 1D;
    @ConfigDoc(value = "Share of bonus rolls that come up as ore at levels 1, 2 and 3.", impact = "Higher values give more ore.")
    double[] oreShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Height the bobber must be below for ore to bite; sea level is 63.", impact = "Higher values let shallower fishing pull up ore.")
    double belowY = 48D;
  }
}
