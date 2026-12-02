package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;

/** Unarmed leading Herbalism, first ability: punching a ripe crop harvests and replants it and the crops beside it. */
public final class ThreshersFist extends PairAbility<ThreshersFist.Config> {
  public ThreshersFist(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().cropsByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || ItemKinds.isItem(player.inventory().mainHand()) || !UnarmedKit.bareHanded(player)
        || getActiveLevel(player) <= 0 || !HerbalismHarvest.isMature(e.block())) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmedHarvest(e.block()), e.block());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef punched = context(BlockRef.class);
    if (punched == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int most = byLevel(getConfig().cropsByLevel, use.level());
    int harvested = 0;
    if (BreakWavePort.current().available()) {
      List<BlockRef> ripe = new ArrayList<>();
      for (BlockRef crop : field(punched)) {
        if (ripe.size() < most && (crop == punched || !Mutations.farmedHarvest(crop))) {
          ripe.add(crop);
        }
      }
      if (UnarmedFx.breakWave(player, ripe, (BlockRef crop) -> harvest(player, crop))) {
        UnarmedKit.holdCombo(player);
        return Outcome.INSTANT;
      }
    }
    for (BlockRef crop : field(punched)) {
      if (harvested >= most) {
        break;
      }
      if ((crop == punched || !Mutations.farmedHarvest(crop)) && harvest(player, crop)) {
        harvested++;
      }
    }
    if (harvested <= 0) {
      return Outcome.MISSED;
    }
    UnarmedKit.holdCombo(player);
    return Outcome.INSTANT;
  }

  private List<BlockRef> field(BlockRef punched) {
    List<BlockRef> crops = new ArrayList<>(9);
    crops.add(punched);
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        BlockRef near = punched.relative(dx, 0, dz);
        if ((dx != 0 || dz != 0) && HerbalismHarvest.isMature(near)) {
          crops.add(near);
        }
      }
    }
    return crops;
  }

  private boolean harvest(PlayerRef player, BlockRef crop) {
    BlockStateRef state = crop.state();
    if (!HerbalismHarvest.isMature(crop) || !canBlockBreak(player, crop.location())) {
      return false;
    }
    ItemRef hand = AdaptApi.platform().host().items().empty();
    List<ItemRef> drops = new ArrayList<>(crop.drops(hand, player));
    boolean seeded = false;
    for (ItemRef drop : drops) {
      if (drop.type().equals(state.placementItem()) && drop.amount() > 0) {
        drop.setAmount(drop.amount() - 1);
        seeded = true;
        break;
      }
    }
    for (ItemRef drop : drops) {
      if (ItemKinds.isItem(drop) && drop.amount() > 0) {
        crop.world().dropItemNaturally(crop.center().position(), drop);
      }
    }
    if (seeded && canBlockPlace(player, crop.location())) {
      crop.setState(state.with("age", "0"), true);
    } else {
      crop.setType(HerbalismReplant.AIR, true);
    }
    HerbalismReplant.harvestFx(this, player, crop, seeded);
    return true;
  }

  @ConfigDescription("Punching a ripe crop with an empty hand harvests and replants it and the crops beside it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Crops one punch harvests at levels 1, 2 and 3.", impact = "Higher values clear more of the field per punch.")
    int[] cropsByLevel = {1, 3, 5};
  }
}
