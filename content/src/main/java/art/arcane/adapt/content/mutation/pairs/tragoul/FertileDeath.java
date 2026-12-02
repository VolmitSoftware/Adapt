package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

/**
 * TragOul leading Herbalism, first ability: each kill grows the crops around the corpse, and from level 2 the grass
 * under it turns to podzol with a mushroom on top.
 */
public final class FertileDeath extends PairAbility<FertileDeath.Config> {
  private static final Id GRASS = Id.minecraft("grass_block");
  private static final Id PODZOL = Id.minecraft("podzol");
  private static final Id MUSHROOM = Id.minecraft("brown_mushroom");

  public FertileDeath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat_seeds"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().stagesByLevel, level), 2);
    statLore(v, onOff(level >= getConfig().podzolLevel), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer != null && getActiveLevel(killer) > 0) {
      fire(killer, e.entity(), e.entity().location(), Mutations.farmed(killer, e.entity()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc corpse = use.at();
    if (corpse == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    int radius = (int) Math.round(byLevel(getConfig().radiusByLevel, level));
    int stages = byLevel(getConfig().stagesByLevel, level);
    WorldRef world = corpse.world();
    int grown = 0;
    for (int dx = -radius; dx <= radius && grown < getConfig().maxCrops; dx++) {
      for (int dz = -radius; dz <= radius && grown < getConfig().maxCrops; dz++) {
        for (int dy = -1; dy <= 1; dy++) {
          BlockRef block = world.blockAt(corpse.blockX() + dx, corpse.blockY() + dy, corpse.blockZ() + dz);
          if (grow(player, block, stages)) {
            grown++;
          }
        }
      }
    }
    boolean podzol = level >= getConfig().podzolLevel && podzol(player, world.blockAt(corpse.blockX(),
        corpse.blockY() - 1, corpse.blockZ()));
    if (grown == 0 && !podzol) {
      return Outcome.MISSED;
    }
    TragoulCues.play(this, corpse.add(0, 0.4D, 0), TragOulDeclarations.CUE_GROWTH_WAVE,
        FxArgs.builder().number("radius", radius).build(), FxPriority.GAMEPLAY, player, (FxEmitter fx) -> fx
            .burst(Particles.HAPPY_VILLAGER, 10, radius * 0.4D)
            .sound(Sounds.ITEM_BONE_MEAL_USE, 0.8F, 0.8F));
    return Outcome.INSTANT;
  }

  private boolean grow(PlayerRef player, BlockRef block, int stages) {
    if (!HerbalismGrowables.isCrop(block.type())) {
      return false;
    }
    BlockStateRef state = block.state();
    int max = state.maxAge();
    int age = state.age();
    if (max <= 0 || age >= max || !HerbalismGrowthPulses.mayGrow(this, player, block)) {
      return false;
    }
    block.setState(state.with("age", Integer.toString(Math.min(max, age + stages))), true);
    return true;
  }

  private boolean podzol(PlayerRef player, BlockRef ground) {
    BlockRef above = ground.relative(0, 1, 0);
    if (!ground.type().equals(GRASS) || !above.isAir() || !HerbalismGrowthPulses.mayGrow(this, player, ground)) {
      return false;
    }
    ground.setType(PODZOL, false);
    above.setType(MUSHROOM, false);
    return true;
  }

  @ConfigDescription("Kills grow the crops around the corpse; from level 2 grass under it turns to podzol with a mushroom.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the corpse whose crops grow, at levels 1, 2 and 3.", impact = "Higher values reach more of the field.")
    double[] radiusByLevel = {3D, 4D, 6D};
    @ConfigDoc(value = "Growth stages each crop gains at levels 1, 2 and 3.", impact = "Higher values ripen crops faster.")
    int[] stagesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Lowest level at which the grass under the corpse turns to podzol with a mushroom.", impact = "Lower values bring the podzol sooner.")
    int podzolLevel = 2;
    @ConfigDoc(value = "Most crops one kill grows.", impact = "Lower values cap the work in big fields.")
    int maxCrops = 48;
  }
}
