package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Nether leading Discovery, second ability: Nether stone you break in the Nether can turn up an Archaeologist reward:
 * mostly gold nuggets and quartz, now and then a pottery sherd or a gold ingot.
 */
public final class RubbleFinds extends MasonAbility<RubbleFinds.Config> {
  private static final List<Id> SHERDS = List.of(Id.minecraft("snort_pottery_sherd"), Id.minecraft("skull_pottery_sherd"),
      Id.minecraft("burn_pottery_sherd"), Id.minecraft("danger_pottery_sherd"));

  public RubbleFinds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Math.round(byLevel(getConfig().blocksPerFindByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    ThreadLocalRandom random = ThreadLocalRandom.current();
    double perFind = Math.max(1D, byLevel(getConfig().blocksPerFindByLevel, use.level()));
    if (at == null || at.world() == null || random.nextDouble() >= 1D / perFind) {
      return Outcome.MISSED;
    }
    at.world().dropItemNaturally(at.position(), roll(random, getConfig().rareChance));
    cue(at, new FxCue(NetherDeclarations.Cues.FIND_POP, FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        use.player(), (FxEmitter fallback) -> fallback
        .burst(Particles.WAX_ON, 4, 0.3D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.1F));
    return Outcome.INSTANT;
  }

  static ItemRef roll(ThreadLocalRandom random, double rareChance) {
    if (random.nextDouble() < rareChance) {
      return random.nextBoolean() ? NetherKit.item(SHERDS.get(random.nextInt(SHERDS.size())), 1)
          : NetherKit.item(Id.minecraft("gold_ingot"), 1);
    }
    return random.nextBoolean() ? NetherKit.item(Id.minecraft("gold_nugget"), 3 + random.nextInt(4))
        : NetherKit.item(Id.minecraft("quartz"), 2 + random.nextInt(3));
  }

  @ConfigDescription("Nether stone you break in the Nether can turn up archaeology finds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "One find per this many Nether stone breaks on average, at levels 1, 2 and 3.", impact = "Lower values find things more often.")
    double[] blocksPerFindByLevel = {200D, 150D, 100D};
    @ConfigDoc(value = "Share of finds that are a pottery sherd or a gold ingot.", impact = "Higher values make the rare finds more common.")
    double rareChance = 0.15D;
  }
}
