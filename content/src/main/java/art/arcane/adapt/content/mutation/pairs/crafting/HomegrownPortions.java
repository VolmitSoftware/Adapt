package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.crafting.CraftingProvisioner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.block.FurnaceSmeltEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Crafting leading Herbalism, second ability: food made from crops you harvested rolls Provisioner a second time. */
public final class HomegrownPortions extends PairAbility<HomegrownPortions.Config> {
  static final DataKey<UUID> HARVESTED = DataKey.adapt("harvested_by", DataCodecs.UUID_STRING);

  public HomegrownPortions(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
    requires(CraftingProvisioner.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (player == null || e.brokenState().age() < 0 || e.brokenState().age() < e.brokenState().maxAge()
        || getActiveLevel(player) <= 0) {
      return;
    }
    for (ItemEntityRef drop : e.items()) {
      drop.setItem(FoodMarks.marked(drop.item(), HARVESTED, player.uuid()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (!Refunds.takes(e) || !player.uuid().equals(FoodMarks.carried(e.matrix(), HARVESTED))
        || !FoodMarks.food(e.currentItem(), getConfig().dishes) || getActiveLevel(player) <= 0) {
      return;
    }
    SkillCrafting.afterCraft(e, receipt -> fire(player, null, player.location(), false, receipt.result()));
  }

  @Handle(priority = EventPriority.LOW)
  public void on(FurnaceSmeltEvent e) {
    UUID owner = e.source().data().get(HARVESTED);
    PlayerRef player = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (player == null || !FoodMarks.food(e.result(), getConfig().dishes) || getActiveLevel(player) <= 0) {
      return;
    }
    if (fire(player, null, e.block().location(), false)) {
      ItemRef boosted = e.result().copy();
      boosted.setAmount(Math.min(boosted.maxStackSize(), boosted.amount() + getConfig().portions));
      e.setResult(boosted);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!Parents.learned(player, CraftingProvisioner.ID)
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Id food = context(Id.class);
    if (food != null) {
      Refunds.give(player, food, getConfig().portions);
    }
    cue(Refunds.bench(player), new FxCue(CraftingPairCues.HOMEGROWN, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter unused) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Food you craft or smelt from crops you harvested yourself rolls Provisioner a second time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the second roll at levels 1, 2 and 3.", impact = "Higher values give extra portions more often.")
    double[] chanceByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "Extra portions the second roll gives.", impact = "Higher values give more food per roll.")
    int portions = 1;
    @ConfigDoc(value = "Dishes that count as food besides what the server calls edible, as ids without the minecraft prefix.", impact = "Adding ids lets more crafts roll.")
    List<String> dishes = new ArrayList<>(List.of("bread", "cookie", "pumpkin_pie", "cake", "baked_potato",
        "mushroom_stew", "beetroot_soup", "rabbit_stew", "suspicious_stew"));
  }
}
