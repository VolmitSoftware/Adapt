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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Nether leading Excavation, second ability: Nether stone you break in the Nether can turn up a Treasure Hunter find
 * from a Nether table: gold nuggets, quartz, blaze powder and the odd ancient debris.
 */
public final class AshTreasure extends MasonAbility<AshTreasure.Config> {
  public AshTreasure(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("quartz"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (at == null || at.world() == null || random.nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    at.world().dropItemNaturally(at.position(), roll(random, getConfig().debrisChance));
    cue(at, new FxCue(NetherDeclarations.Cues.FIND_POP, FxArgs.builder().color("color", new Rgb(255, 130, 40)).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .burst(Particles.LAVA, 3, 0.25D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.4F));
    return Outcome.INSTANT;
  }

  static ItemRef roll(ThreadLocalRandom random, double debrisChance) {
    if (random.nextDouble() < debrisChance) {
      return NetherKit.item(Id.minecraft("ancient_debris"), 1);
    }
    return switch (random.nextInt(3)) {
      case 0 -> NetherKit.item(Id.minecraft("gold_nugget"), 2 + random.nextInt(4));
      case 1 -> NetherKit.item(Id.minecraft("quartz"), 1 + random.nextInt(3));
      default -> NetherKit.item(Id.minecraft("blaze_powder"), 1);
    };
  }

  @ConfigDescription("Nether stone you break in the Nether can turn up Nether treasure.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a break turns up a find, at levels 1, 2 and 3.", impact = "Higher values find treasure more often.")
    double[] chanceByLevel = {0.01D, 0.02D, 0.03D};
    @ConfigDoc(value = "Share of finds that are ancient debris.", impact = "Higher values make debris finds more common.")
    double debrisChance = 0.05D;
  }
}
