package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/** The plant puff of bees conjured for a Herbalism ability, and the wax fleck each leaves when it goes. */
final class HerbalismBees {
  private static final ParticleSpec FALLING_SPORE = ParticleSpec.of(Id.minecraft("falling_spore_blossom"));
  private static final Id AZALEA_STEP = Id.minecraft("block.azalea_leaves.step");
  private static final double PLANT_TOP = 0.6D;

  private HerbalismBees() {
  }

  /**
   * One leaf puff at the plant per bee conjured from it; the first is heard unless {@code quiet}. Each conjured bee
   * settles a tick before its life ends.
   */
  static void rise(ContentComponent owner, PlayerRef player, BlockRef plant, List<MobRef> bees, boolean quiet,
                   int lifeTicks) {
    boolean heard = !quiet;
    for (MobRef bee : bees) {
      if (!SummonedBees.isSummoned(bee)) {
        continue;
      }
      boolean sound = heard;
      heard = false;
      HerbalismFidelity.cue(owner, top(plant), "bees_rise",
          FxArgs.builder().id("plant", plant.type()).flag("sound", sound).build(), FxPriority.AMBIENT,
          FxKind.AESTHETIC, player, (FxEmitter fx) -> {
            fx.particle(FALLING_SPORE, 2, 0D, 0D, 0D, 0.2D, 0D).particle(Particles.COMPOSTER, 2, 0D, 0D, 0D, 0.2D, 0D);
            if (sound) {
              fx.sound(AZALEA_STEP, 0.3F, 1.3F);
            }
          });
      AdaptApi.scheduler().runEntity(bee, () -> settle(owner, player, bee), Math.max(1, lifeTicks - 1));
    }
  }

  /** The top of a plant, or of the grass, moss or leaf block bees rise from. */
  static Loc top(BlockRef plant) {
    return ground(plant).add(0D, plant.isSolid() ? 0D : PLANT_TOP, 0D);
  }

  /** The ground surface at a plant: the top of a solid block, the foot of a plant standing on soil. */
  static Loc ground(BlockRef plant) {
    return plant.location().add(0.5D, plant.isSolid() ? 1D : 0D, 0.5D);
  }

  /** A conjured bee about to go leaves a fleck of wax where it hovers. */
  static void settle(ContentComponent owner, PlayerRef player, MobRef bee) {
    if (!bee.isValid() || bee.isDead() || !SummonedBees.isSummoned(bee)) {
      return;
    }
    HerbalismFidelity.cue(owner, bee.location().add(0D, bee.height() * 0.5D, 0D), "bees_settle", FxArgs.EMPTY,
        FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.WAX_ON, 2, 0D, 0D, 0D, 0.15D, 0D));
  }
}
