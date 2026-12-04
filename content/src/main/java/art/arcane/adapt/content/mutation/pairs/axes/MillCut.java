package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeDropCatch;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/** Axes leading Crafting, second ability: logs a Timberfall swing fells come to your inventory as planks. */
public final class MillCut extends PairAbility<MillCut.Config> {
  private static final Id STICK = Id.minecraft("stick");

  public MillCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_planks"));
    requires(Timberfall.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "1 in " + byLevel(getConfig().logsPerSticksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (player == null || e.items().isEmpty() || !ItemKinds.isLog(e.brokenState().type())
        || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !(VEIN_MINED.get(e.block()) || Timberfall.fells(e.block())) || AxesKit.level(player, Timberfall.ID) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ItemOps items = AdaptApi.platform().host().items();
    int milled = 0;
    for (ItemEntityRef drop : e.items()) {
      ItemRef stack = drop.item();
      Id planks = planksOf(stack.type());
      if (!ItemKinds.isLog(stack.type()) || planks == null || !items.isItem(planks)) {
        continue;
      }
      drop.setItem(items.create(planks, stack.amount() * getConfig().planksPerLog));
      milled += stack.amount();
    }
    if (milled == 0) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int sticks = 0;
    int odds = Math.max(1, byLevel(getConfig().logsPerSticksByLevel, use.level()));
    for (int i = 0; i < milled; i++) {
      if (ThreadLocalRandom.current().nextInt(odds) == 0) {
        sticks += getConfig().sticksPerRoll;
      }
    }
    AxesKit.cue(this, e.block().center(), AxesDeclarations.CUE_MILL_SPLIT,
        FxArgs.builder().entity("target", player.uuid()).build(),
        FxPriority.TRAIL, player, () -> {
        });
    AxeDropCatch.transfer(e, player, (Id type) -> true);
    if (sticks > 0) {
      for (ItemRef left : player.inventory().addItem(items.create(STICK, sticks))) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    return Outcome.INSTANT;
  }

  /** The planks a log, wood or stem of this kind saws into; null for anything else. */
  static @Nullable Id planksOf(Id log) {
    String path = log.path();
    if (path.startsWith("stripped_")) {
      path = path.substring("stripped_".length());
    }
    for (String suffix : new String[]{"_log", "_wood", "_stem", "_hyphae", "_block"}) {
      if (path.endsWith(suffix)) {
        return Id.of(log.namespace(), path.substring(0, path.length() - suffix.length()) + "_planks");
      }
    }
    return null;
  }

  @ConfigDescription("Logs a Timberfall swing fells come to your inventory as planks, some with sticks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Planks each log becomes.", impact = "Higher values give more planks per log.")
    int planksPerLog = 4;
    @ConfigDoc(value = "One log in this many adds sticks, at levels 1, 2 and 3.", impact = "Lower values give sticks more often.")
    int[] logsPerSticksByLevel = {6, 5, 4};
    @ConfigDoc(value = "Sticks a lucky log adds.", impact = "Higher values give more sticks.")
    int sticksPerRoll = 2;
  }
}
