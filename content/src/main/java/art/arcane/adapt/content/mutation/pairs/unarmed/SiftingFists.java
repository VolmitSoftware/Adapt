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
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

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

  // Transform the pending drop before inventory collectors take it. The break itself may never produce a drop.
  @Handle(priority = EventPriority.LOW)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    Id broken = e.brokenState().type();
    if (e.isCancelled() || !broken.isMinecraft() || !SOFT.contains(broken.path()) || !player.gameMode().isSurvivalLike()
        || ItemKinds.isItem(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    ItemEntityRef source = null;
    for (ItemEntityRef drop : e.items()) {
      ItemRef item = drop.item();
      if (!ItemKinds.isItem(item) || !(broken.equals(item.type())
          || (broken.path().equals("gravel") && item.type().equals(Id.minecraft("flint"))))) {
        continue;
      }
      // Vanilla produces one of these. Leave custom or combined yields alone if the source is ambiguous.
      if (source != null || item.amount() != 1) {
        return;
      }
      source = drop;
    }
    if (source != null) {
      fire(player, null, e.block().center(), Mutations.farmed(e.block()), source);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemEntityRef source = context(ItemEntityRef.class);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (source == null || random.nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    String find = FINDS.get(random.nextInt(FINDS.size()));
    source.setItem(AdaptApi.platform().host().items().create(Id.minecraft(find), 1 + random.nextInt(2)));
    cue(source.location(), FxCue.of(UnarmedDeclarations.cue("sift")), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Break gravel, sand or dirt with an empty hand for a chance to replace its normal drop with a common Archaeologist find.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance per block at levels 1, 2 and 3.", impact = "Higher values find more.")
    double[] chanceByLevel = {0.02D, 0.03D, 0.04D};
  }
}
