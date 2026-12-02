package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Unarmed leading Discovery, third ability: punching through gravel, sand or dirt can turn up Archaeologist's finds. */
public final class SiftingFists extends PairAbility<SiftingFists.Config> {
  private static final Set<String> SOFT = Set.of("gravel", "sand", "red_sand", "dirt", "coarse_dirt", "rooted_dirt");
  private static final List<String> FINDS = List.of("brick", "clay_ball", "bone", "flint", "string", "coal");

  public SiftingFists(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gravel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (!e.isCancelled() && !ItemKinds.isItem(player.inventory().mainHand()) && getActiveLevel(player) > 0
        && block.type().isMinecraft() && SOFT.contains(block.type().path())) {
      fire(player, null, block.center(), Mutations.farmed(block), block);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (block == null || random.nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    String find = FINDS.get(random.nextInt(FINDS.size()));
    block.world().dropItemNaturally(block.center().position(),
        AdaptApi.platform().host().items().create(Id.minecraft(find), 1 + random.nextInt(2)));
    cue(block.center(), FxCue.of(UnarmedDeclarations.cue("sift")), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Punching through gravel, sand or dirt with bare fists can turn up Archaeologist's common finds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance per block at levels 1, 2 and 3.", impact = "Higher values find more.")
    double[] chanceByLevel = {0.02D, 0.03D, 0.04D};
  }
}
