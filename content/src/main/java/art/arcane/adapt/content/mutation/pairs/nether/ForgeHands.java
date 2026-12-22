package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherFireSources;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Nether leading Pickaxe, first ability: while kindled or mining beside lava, magma or fire, ore you mine comes out
 * smelted, and from the top level ancient debris comes out as netherite scrap.
 */
public final class ForgeHands extends DropSwapAbility<ForgeHands.Config> {
  static final Id ANCIENT_DEBRIS = Id.minecraft("ancient_debris");
  static final Id NETHERITE_SCRAP = Id.minecraft("netherite_scrap");

  public ForgeHands(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(chance(level), 0), 1);
  }

  @Override
  protected boolean applies(PlayerRef player, BlockRef block, Id broken, int level) {
    boolean ore = PickaxeAutosmelt.getIngotFor(broken) != null
        || (ANCIENT_DEBRIS.equals(broken) && level >= getConfig().debrisFromLevel);
    return ore && (NetherKit.kindled(player) || heated(block));
  }

  private boolean heated(BlockRef block) {
    int reach = getConfig().heatReach;
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dy = -reach; dy <= reach; dy++) {
        for (int dz = -reach; dz <= reach; dz++) {
          if (NetherFireSources.isSource(block.relative(dx, dy, dz).type())) {
            return true;
          }
        }
      }
    }
    return false;
  }

  @Override
  protected @Nullable Id swap(Id broken, Id drop, int level) {
    if (ANCIENT_DEBRIS.equals(broken)) {
      return ANCIENT_DEBRIS.equals(drop) && level >= getConfig().debrisFromLevel ? NETHERITE_SCRAP : null;
    }
    Id raw = PickaxeAutosmelt.getRawDropFor(broken);
    return raw != null && raw.equals(drop) ? PickaxeAutosmelt.getIngotFor(broken) : null;
  }

  @Override
  protected Id cue() {
    return NetherDeclarations.Cues.FORGE_HANDS_DROP;
  }

  @Override
  protected void args(BlockDropItemEvent e, FxArgs.Builder args) {
    args.id("block", e.brokenState().type());
  }

  @Override
  protected void fallback(FxEmitter fx, Id broken, Id result) {
    fx.particle(Particles.FLAME, 4, 0D, 0.1D, 0D, 0.15D, 0.02D)
        .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(broken)), 4, 0D, 0D, 0D, 0.2D, 0.05D)
        .sound(Sounds.BLOCK_FURNACE_FIRE_CRACKLE, 0.5F, 1.2F);
  }

  @Override
  protected double chance(int level) {
    return byLevel(getConfig().smeltedByLevel, level);
  }

  @ConfigDescription("Smelt ore as you mine in the Nether, near heat, while burning or with Fire Resistance. Rank III also refines ancient debris.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of raw ore drops smelted while you burn or mine beside heat, at levels 1, 2 and 3.", impact = "Higher values smelt more of what you mine.")
    double[] smeltedByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "First level at which ancient debris comes out as netherite scrap.", impact = "Lower values give scrap sooner; 4 or more turns it off.")
    int debrisFromLevel = 3;
    @ConfigDoc(value = "How many blocks from the ore lava, magma or fire still heats it.", impact = "Higher values smelt ore farther from heat.")
    int heatReach = 2;
  }
}
