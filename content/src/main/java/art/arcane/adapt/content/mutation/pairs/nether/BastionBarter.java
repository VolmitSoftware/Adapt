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
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Nether leading Discovery, first ability: a credited piglin barter can pay from a bastion treasure list instead.
 * Explorer's Luck raises the chance.
 */
public final class BastionBarter extends BarterAbility<BastionBarter.Config> {
  private static final List<Treasure> TREASURE = List.of(
      new Treasure(Id.minecraft("gold_block"), 1, 2),
      new Treasure(Id.minecraft("gold_ingot"), 3, 6),
      new Treasure(Id.minecraft("iron_ingot"), 3, 6),
      new Treasure(Id.minecraft("diamond"), 1, 2),
      new Treasure(Id.minecraft("ancient_debris"), 1, 1),
      new Treasure(Id.minecraft("netherite_scrap"), 1, 1),
      new Treasure(Id.minecraft("crying_obsidian"), 2, 4),
      new Treasure(Id.minecraft("gilded_blackstone"), 2, 4),
      new Treasure(Id.minecraft("spectral_arrow"), 6, 12),
      new Treasure(Id.minecraft("golden_carrot"), 6, 12));

  public BastionBarter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gilded_blackstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 1), 1);
    statLore(v, Format.pc(getConfig().explorersLuckBoost - 1D, 0), 2);
  }

  @Override
  protected void effect(PlayerRef broker, PiglinBarterEvent e, List<ItemRef> added) {
    cue(e.piglin().location().add(0D, 1.2D, 0D), new FxCue(NetherDeclarations.Cues.BARTER_TOSS, FxArgs.builder()
            .entity("target", broker.uuid()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC,
        broker, (FxEmitter fallback) -> fallback
            .burst(Particles.WAX_ON, 6, 0.4D)
            .sound(Sounds.ENTITY_PIGLIN_ADMIRING_ITEM, 0.7F, 1.4F));
  }

  @Override
  protected double chance(PlayerRef broker, int level) {
    ExplorersLuck luck = PairAbility.owned(ExplorersLuck.ID, ExplorersLuck.class);
    boolean lucky = luck != null && luck.isEnabled() && luck.getActiveLevel(broker) > 0;
    return byLevel(getConfig().chanceByLevel, level) * (lucky ? getConfig().explorersLuckBoost : 1D);
  }

  @Override
  protected boolean pay(PlayerRef broker, List<ItemRef> outcome, int level) {
    outcome.clear();
    outcome.add(roll());
    return true;
  }

  static ItemRef roll() {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    Treasure treasure = TREASURE.get(random.nextInt(TREASURE.size()));
    return NetherKit.item(treasure.type(), treasure.min() + random.nextInt(treasure.max() - treasure.min() + 1));
  }

  private record Treasure(Id type, int min, int max) {
  }

  @ConfigDescription("Piglin barters credited to you can pay from a bastion treasure list instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a credited barter pays bastion treasure instead, at levels 1, 2 and 3.", impact = "Higher values swap barters for treasure more often.")
    double[] chanceByLevel = {1D / 12D, 1D / 9D, 1D / 6D};
    @ConfigDoc(value = "How much Explorer's Luck multiplies the chance when you have learned it.", impact = "Higher values make Explorer's Luck count for more; 1 turns the boost off.")
    double explorersLuckBoost = 1.5D;
  }
}
