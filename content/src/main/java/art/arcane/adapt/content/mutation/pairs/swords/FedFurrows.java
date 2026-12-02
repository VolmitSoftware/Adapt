package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/** Swords leading Herbalism, third ability: a sword kill on grass or farmland grows the crops around the body a stage. */
public final class FedFurrows extends PairAbility<FedFurrows.Config> {
  private static final Id GRASS_BLOCK = Id.minecraft("grass_block");
  private static final Id FARMLAND = Id.minecraft("farmland");

  public FedFurrows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hay_block"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    LivingRef victim = e.entity();
    BlockRef feet = victim.world().blockAt(victim.location());
    Id ground = feet.relative(BlockFace.DOWN).type();
    if (!GRASS_BLOCK.equals(ground) && !FARMLAND.equals(ground) && !FARMLAND.equals(feet.type())) {
      return;
    }
    fire(killer, null, victim.location(), Mutations.farmed(killer, victim));
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc center = use.at();
    if (center == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    WorldRef world = center.world();
    int radius = (int) Math.round(byLevel(getConfig().radiusByLevel, use.level()));
    int cx = center.blockX();
    int cy = center.blockY();
    int cz = center.blockZ();
    int grown = 0;
    for (int x = cx - radius; x <= cx + radius && grown < getConfig().maxCrops; x++) {
      for (int z = cz - radius; z <= cz + radius && grown < getConfig().maxCrops; z++) {
        for (int y = cy - 1; y <= cy + 1; y++) {
          BlockRef block = world.blockAt(x, y, z);
          if (HerbalismGrowables.isCrop(block.type()) && grow(player, block)) {
            grown++;
            break;
          }
        }
      }
    }
    if (grown <= 0) {
      return Outcome.MISSED;
    }
    int sprouted = grown;
    cue(center.add(0, 0.5D, 0), new FxCue(SwordsDeclarations.CUE_FED_FURROWS, FxArgs.builder().number("radius", radius).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.HAPPY_VILLAGER, Math.min(24, sprouted * 2), radius * 0.5D, 0.3D, radius * 0.5D, 0D, 0D));
    return Outcome.INSTANT;
  }

  private boolean grow(PlayerRef player, BlockRef block) {
    BlockStateRef state = block.state();
    if (state.age() < 0 || state.age() >= state.maxAge() || !HerbalismGrowthPulses.mayGrow(this, player, block)) {
      return false;
    }
    block.setState(state.with("age", Integer.toString(state.age() + 1)), true);
    XpProvenance.recordBonemeal(block);
    return true;
  }

  @ConfigDescription("A sword kill on grass or farmland grows the crops around the body one stage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius around the body in which crops grow, in blocks, at levels 1, 2 and 3.", impact = "Higher values grow a wider field.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Most crops one kill grows.", impact = "Higher values let a kill in a big field grow more.")
    int maxCrops = 48;
  }
}
