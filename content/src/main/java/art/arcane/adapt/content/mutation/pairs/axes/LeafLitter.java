package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Axes leading Herbalism, second ability: leaves your axe chains through are composted into bone meal for you. */
public final class LeafLitter extends PairAbility<LeafLitter.Config> {
  private static final Id BONE_MEAL = Id.minecraft("bone_meal");
  private final Map<UUID, Integer> composted = new ConcurrentHashMap<>();

  public LeafLitter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("composter"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().leavesPerMealByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || !ItemKinds.isLeaves(e.block().type()) || !ItemKinds.isAxe(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    composted.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int leaves = composted.merge(player.uuid(), 1, Integer::sum);
    if (leaves < byLevel(getConfig().leavesPerMealByLevel, use.level())) {
      return Outcome.MISSED;
    }
    composted.remove(player.uuid());
    ItemRef meal = AdaptApi.platform().host().items().create(BONE_MEAL, 1);
    if (use.at() != null) {
      AxeFidelity.flyIn(meal, use.at().add(0.5D, 0.5D, 0.5D), player);
    }
    for (ItemRef left : player.inventory().addItem(meal)) {
      player.world().dropItem(player.location().position(), left);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Leaves your axe chains through are composted on the spot into bone meal for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Leaves per bone meal at levels 1, 2 and 3.", impact = "Lower values compost faster.")
    int[] leavesPerMealByLevel = {16, 12, 8};
  }
}
