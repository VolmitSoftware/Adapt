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
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;

/**
 * A carried blast furnace smelts a mixed load over natural heat. Crouching with raw ore
 * selects just that metal and also works on a running furnace.
 */
public final class FieldSmelter extends PairAbility<FieldSmelter.Config> {
  private static final Id BLAST_FURNACE = Id.minecraft("blast_furnace");
  private static final Set<Id> FURNACES = Set.of(BLAST_FURNACE, Id.minecraft("furnace"));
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

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !e.startsItemUse() || e.isUseDenied() || getActiveLevel(player) <= 0) {
      return;
    }
    Id held = player.inventory().mainHand().type();
    boolean selected = player.isSneaking() && SMELTS.containsKey(held);
    if (!selected && !BLAST_FURNACE.equals(held)) {
      return;
    }
    BlockRef heat = BlockClicks.aimed(e, 5);
    if (heat == null || !(HEAT.contains(heat.type()) || selected && FURNACES.contains(heat.type())
        && "true".equals(heat.state().property("lit")))) {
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
    Id held = player.inventory().mainHand().type();
    boolean selected = SMELTS.containsKey(held);
    int smelted = 0;
    for (Map.Entry<Id, Id> smelt : SMELTS.entrySet()) {
      if (left <= 0) {
        break;
      }
      if (selected && !held.equals(smelt.getKey())) {
        continue;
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

  @ConfigDescription("Smelt ore over lava or magma. A held blast furnace processes a mixed load. Sneak with raw ore or ancient debris to smelt just that material, also at a lit furnace or blast furnace.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Raw ore smelted per use at levels 1, 2 and 3.", impact = "Higher values smelt more at once.")
    int[] itemsByLevel = {16, 32, 64};

    public Config() {
      cooldownMillisByLevel = new long[]{16_000L, 10_000L, 6_000L};
    }
  }
}
