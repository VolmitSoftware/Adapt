package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/**
 * Crafting leading Trag'oul, first ability: sneaking over a Bone Harvest blood globe keeps it as an item. A kept globe
 * anywhere in the inventory is spent by the next iron or diamond tool or armor craft, and one in the off hand by any
 * tool or armor craft. A blood globe makes the craft roll Masterwork from the top of its range; a bone globe hands back
 * one of each input.
 */
public final class BloodSetCraft extends PairAbility<BloodSetCraft.Config> {
  private static final Id BLOOD_GLOBE = Id.minecraft("magma_cream");

  public BloodSetCraft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().topShareByLevel, level), 0), 1);
    statLore(v, String.join(", ", getConfig().inventoryTiers), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityPickupItemEvent e) {
    ItemEntityRef globe = e.item();
    if (!(e.entity() instanceof PlayerRef player) || !player.isSneaking()
        || !globe.data().has(TragoulBoneHarvest.GLOBE_KEY) || !BLOOD_GLOBE.equals(globe.item().type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef kept = Globes.create(true);
    if (player.inventory().offHand().isEmpty()) {
      player.inventory().setOffHand(kept);
    } else if (!player.inventory().addItem(kept).isEmpty()) {
      return;
    }
    e.setCancelled(true);
    globe.remove();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    ItemRef result = e.currentItem();
    if (!Refunds.takes(e) || Refunds.batch(e) || (!CraftingMasterwork.isTool(result.type()) && !Armor.is(result))
        || getActiveLevel(player) <= 0) {
      return;
    }
    int slot = Globes.slot(player.inventory(), inventoryTier(result.type()));
    if (slot != -1) {
      fire(player, null, player.location(), false, new Spend(e, slot));
    }
  }

  private boolean inventoryTier(Id result) {
    for (String tier : getConfig().inventoryTiers) {
      if (result.path().startsWith(tier + "_")) {
        return true;
      }
    }
    return false;
  }

  @Override
  public Outcome run(BlockUse use) {
    Spend spend = context(Spend.class);
    PlayerRef player = use.player();
    Boolean blood = spend == null ? null : Globes.blood(Globes.at(player.inventory(), spend.slot()));
    if (blood == null) {
      return Outcome.MISSED;
    }
    CraftItemEvent e = spend.craft();
    int slot = spend.slot();
    if (blood) {
      ItemRef gear = e.currentItem();
      boolean sure = use.level() >= 3 || Forging.isMasterwork(gear)
          || ThreadLocalRandom.current().nextDouble() < Forging.chance(player);
      if (!sure) {
        return Outcome.MISSED;
      }
      ItemRef plain = Forging.isMasterwork(gear) ? CraftingMasterwork.strip(gear) : gear;
      double top = byLevel(getConfig().topShareByLevel, use.level());
      ItemRef forged = Forging.force(player, plain == null ? gear : plain, 1D - (top * ThreadLocalRandom.current().nextDouble()));
      if (!Forging.isMasterwork(forged)) {
        return Outcome.MISSED;
      }
      e.setCurrentItem(forged);
    } else {
      Map<Id, Integer> materials = consumed(e.matrix(), e.currentItem().type());
      SkillCrafting.afterCraft(e, receipt -> {
        for (Id input : materials.keySet()) {
          if (receipt.claim(input)) {
            Refunds.give(player, input, 1);
          }
        }
      });
    }
    ItemRef globe = Globes.at(player.inventory(), slot);
    ItemRef spent = globe.copyWithAmount(1);
    FidelityKit.fly(spent.copy(), player.location().add(0D, 1D, 0D), Refunds.bench(player));
    Globes.put(player.inventory(), slot, globe.amount() > 1 ? globe.copyWithAmount(globe.amount() - 1) : null);
    SkillCrafting.onCraftFailure(e, () -> {
      ItemRef current = Globes.at(player.inventory(), slot);
      if (current.isEmpty()) {
        Globes.put(player.inventory(), slot, spent);
      } else if (current.isSimilar(spent) && current.amount() < current.maxStackSize()) {
        Globes.put(player.inventory(), slot, current.copyWithAmount(current.amount() + 1));
      } else {
        Refunds.give(player, spent);
      }
    });
    return Outcome.INSTANT;
  }

  /**
   * The plain ingredients the craft uses up. Gear in the grid (a repair, dye or mend carries it into the result), the
   * result's own type and stacks with data of their own are not refunded.
   */
  private static Map<Id, Integer> consumed(List<ItemRef> matrix, Id result) {
    List<ItemRef> plain = new ArrayList<>();
    for (ItemRef cell : matrix) {
      if (cell != null && !cell.isEmpty() && cell.maxStackSize() > 1 && !cell.type().equals(result)
          && cell.isSimilar(AdaptApi.platform().host().items().create(cell.type(), 1))) {
        plain.add(cell);
      }
    }
    return Refunds.counts(plain);
  }

  /** The craft a globe is spent on and the slot it is taken from. */
  private record Spend(CraftItemEvent craft, int slot) {
  }

  @ConfigDescription("Sneaking over a blood globe keeps it. A kept globe makes an iron or diamond tool or armor craft, or any gear craft while it is in the off hand, roll Masterwork high (blood) or hand back one of each input (bone).")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Top share of the Masterwork bonus range a blood globe rolls from at levels 1, 2 and 3.", impact = "Lower values roll closer to the best bonus.")
    double[] topShareByLevel = {0.5D, 1D / 3D, 0.25D};
    @ConfigDoc(value = "Material prefixes of gear that spends a globe kept anywhere in the inventory; other gear spends only an off-hand globe.", impact = "More entries spend inventory globes on more kinds of gear.")
    List<String> inventoryTiers = new ArrayList<>(List.of("iron", "diamond"));
  }
}
