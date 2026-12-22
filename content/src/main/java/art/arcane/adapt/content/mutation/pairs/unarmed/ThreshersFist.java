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
import art.arcane.adapt.api.protection.ProtectionProbes;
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
import art.arcane.adapt.platform.value.Loc;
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
    if (most <= 0) {
      return Outcome.MISSED;
    }
    List<BlockRef> ripe = field(punched, most);
    if (BreakWavePort.current().available() && UnarmedFx.breakWave(player, ripe, (BlockRef crop) -> harvest(player, crop))) {
      UnarmedKit.holdCombo(player);
      return Outcome.INSTANT;
    }
    int harvested = 0;
    for (BlockRef crop : ripe) {
      if (harvest(player, crop)) {
        harvested++;
      }
    }
    if (harvested <= 0) {
      return Outcome.MISSED;
    }
    UnarmedKit.holdCombo(player);
    return Outcome.INSTANT;
  }

  private List<BlockRef> field(BlockRef punched, int most) {
    List<BlockRef> crops = new ArrayList<>();
    int radius = Math.min(6, (int) Math.ceil(Math.sqrt(Math.max(1, most))) / 2);
    crops.add(punched);
    for (int ring = 1; ring <= radius && crops.size() < most; ring++) {
      for (int dx = -ring; dx <= ring && crops.size() < most; dx++) {
        for (int dz = -ring; dz <= ring && crops.size() < most; dz++) {
          if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
            continue;
          }
          Loc at = punched.location().add(dx, 0, dz);
          if (AdaptApi.scheduler().owns(at) && at.world().isChunkLoaded(at.blockX() >> 4, at.blockZ() >> 4)) {
            BlockRef near = punched.relative(dx, 0, dz);
            if (HerbalismHarvest.isMature(near) && !Mutations.farmedHarvest(near)) {
              crops.add(near);
            }
          }
        }
      }
    }
    return crops;
  }

  private boolean harvest(PlayerRef player, BlockRef crop) {
    BlockStateRef state = crop.state();
    if (!HerbalismHarvest.isMature(crop) || !canBlockBreak(player, crop.location())
        || !ProtectionProbes.attemptBlockBreak(player, crop)) {
      return false;
    }
    ItemRef hand = AdaptApi.platform().host().items().empty();
    List<ItemRef> drops = new ArrayList<>(crop.drops(hand, player));
    boolean replant = canBlockPlace(player, crop.location()) && ProtectionProbes.attemptBlockPlaceProbe(player, crop);
    boolean seeded = false;
    for (ItemRef drop : drops) {
      if (replant && drop.type().equals(state.placementItem()) && drop.amount() > 0) {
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
    if (seeded) {
      crop.setState(state.with("age", "0"), true);
    } else {
      crop.setType(HerbalismReplant.AIR, true);
    }
    HerbalismReplant.harvestFx(this, player, crop, seeded);
    return true;
  }

  @ConfigDescription("Punch a ripe crop bare-handed to reap a patch around it, replant from the drops and keep your combo. At full rank one blow covers a nine by nine field.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Crops one punch harvests at levels 1, 2 and 3.", impact = "Higher values clear more of the field per punch.")
    int[] cropsByLevel = {1, 25, 81};
  }
}
