package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Nether leading Crafting, first ability: Nether stone you mine drops already worked, at its recipe's one for one
 * yield: netherrack as nether bricks, then basalt as polished basalt, then blackstone as polished blackstone.
 */
public final class BrickMason extends DropSwapAbility<BrickMason.Config> {
  static final Id NETHERRACK = Id.minecraft("netherrack");
  static final Id BASALT = Id.minecraft("basalt");
  static final Id BLACKSTONE = Id.minecraft("blackstone");

  public BrickMason(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nether_brick"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, worked(level), 1);
  }

  private static int worked(int level) {
    return Math.max(1, Math.min(3, level));
  }

  @Override
  protected boolean applies(PlayerRef player, BlockRef block, Id broken, int level) {
    return !player.isSneaking() && swap(broken, broken, level) != null;
  }

  @Override
  protected @Nullable Id swap(Id broken, Id drop, int level) {
    if (!broken.equals(drop)) {
      return null;
    }
    if (NETHERRACK.equals(drop)) {
      return Id.minecraft("nether_brick");
    }
    if (BASALT.equals(drop) && level >= 2) {
      return Id.minecraft("polished_basalt");
    }
    if (BLACKSTONE.equals(drop) && level >= 3) {
      return Id.minecraft("polished_blackstone");
    }
    return null;
  }

  @Override
  protected Id cue() {
    return NetherDeclarations.Cues.BRICK_MASON_DROP;
  }

  @Override
  protected void fallback(FxEmitter fx, Id broken, Id result) {
    fx.particle(Particles.FLAME, 2, 0D, 0.1D, 0D, 0.15D, 0.02D)
        .particle(Particles.LAVA, 2, 0D, 0D, 0D, 0.1D, 0.0D)
        .sound(Sounds.BLOCK_FURNACE_FIRE_CRACKLE, 0.5F, 1.2F);
  }

  @Override
  protected double chance(int level) {
    return getConfig().chance;
  }

  @ConfigDescription("Mine netherrack for nether bricks. Higher ranks polish basalt and blackstone. Sneak while mining to keep the raw blocks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance each Nether stone drop comes out worked.", impact = "Lower values leave some drops raw; 1 works every drop.")
    double chance = 1D;
  }
}
