package art.arcane.adapt.content.mutation.pairs.crafting;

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
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;

/**
 * Crafting leading Nether, third ability: with a blast furnace in hand, right-click lava or a magma block to smelt
 * the raw ore you carry on the spot.
 */
public final class FieldSmelter extends PairAbility<FieldSmelter.Config> {
  private static final Id BLAST_FURNACE = Id.minecraft("blast_furnace");
  private static final Set<Id> HEAT = Set.of(Id.minecraft("lava"), Id.minecraft("magma_block"));
  private static final Map<Id, Id> SMELTS = Map.of(
      Id.minecraft("raw_iron"), Id.minecraft("iron_ingot"),
      Id.minecraft("raw_gold"), Id.minecraft("gold_ingot"),
      Id.minecraft("raw_copper"), Id.minecraft("copper_ingot"),
      Id.minecraft("ancient_debris"), Id.minecraft("netherite_scrap"));

  public FieldSmelter(MutationSlot slot) {
    super(slot, Config.class, BLAST_FURNACE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().itemsByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef heat = e.clickedBlock() != null ? e.clickedBlock() : player.targetBlock(5);
    if (e.hand() != Hand.MAIN_HAND || !e.action().isRightClick() || heat == null || !HEAT.contains(heat.type())
        || !BLAST_FURNACE.equals(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    if (fire(player, null, heat.location(), Mutations.farmed(heat))) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int left = byLevel(getConfig().itemsByLevel, use.level());
    int smelted = 0;
    for (Map.Entry<Id, Id> smelt : SMELTS.entrySet()) {
      if (left <= 0) {
        break;
      }
      int taken = player.inventory().removeItem(smelt.getKey(), left);
      if (taken > 0) {
        Refunds.give(player, smelt.getValue(), taken);
        left -= taken;
        smelted += taken;
      }
    }
    if (smelted <= 0) {
      return Outcome.MISSED;
    }
    cue(use.center().add(0.5D, 1D, 0.5D), new FxCue(CraftingPairCues.FIELD_SMELTER, FxArgs.builder().integer("smelted", smelted)
            .build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.LAVA, 6, 0, 0.2D, 0, 0.3D, 0.05D)
            .sound(Sounds.BLOCK_FURNACE_FIRE_CRACKLE, 0.8F, 1.0F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A blast furnace in hand smelts carried raw ore on lava or a magma block.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Raw ore smelted per use at levels 1, 2 and 3.", impact = "Higher values smelt more at once.")
    int[] itemsByLevel = {8, 16, 32};

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 20_000L, 10_000L};
    }
  }
}
