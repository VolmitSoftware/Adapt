package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.adaptation.enchanting.SoulDropsEvent;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Iterator;
import java.util.List;

/**
 * Enchanting leading Rift, second ability: items you marked with Soul Link go into your ender chest when you die
 * instead of dropping, a few at a time and only now and then.
 */
public final class SoulboundRift extends PairAbility<SoulboundRift.Config> {
  public SoulboundRift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_crystal"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(SoulDropsEvent dropsEvent) {
    PlayerDeathEvent e = dropsEvent.death();
    PlayerRef player = e.player();
    if (getActiveDeathLevel(player) <= 0 || linked(e.drops()) == 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerDeathEvent e = context(PlayerDeathEvent.class);
    InventoryRef chest = use.player().enderChest();
    if (e == null || chest == null) {
      return Outcome.MISSED;
    }
    int left = byLevel(getConfig().itemsByLevel, use.level());
    int saved = 0;
    Iterator<ItemRef> drops = e.drops().iterator();
    while (drops.hasNext() && saved < left) {
      ItemRef item = drops.next();
      if (item == null || !EnchantingSoulVault.linked(item)) {
        continue;
      }
      int slot = emptySlot(chest);
      if (slot < 0) {
        break;
      }
      chest.setItem(slot, item.copy());
      drops.remove();
      saved++;
    }
    if (saved == 0) {
      return Outcome.MISSED;
    }
    EnchantingCues.play(this, use.player().location().add(0, 1D, 0), EnchantingDeclarations.CUE_SOUL_RIFT,
        FxArgs.builder().integer("items", saved).build(), FxPriority.TRANSITION, use.player(), (FxEmitter fx) -> fx
            .particle(Particles.PORTAL, 24, 0, 0.5D, 0, 0.6D, 0.2D));
    return Outcome.INSTANT;
  }

  private static int linked(List<ItemRef> drops) {
    int count = 0;
    for (ItemRef item : drops) {
      if (item != null && EnchantingSoulVault.linked(item)) {
        count++;
      }
    }
    return count;
  }

  private static int emptySlot(InventoryRef chest) {
    for (int slot = 0; slot < chest.size(); slot++) {
      ItemRef item = chest.item(slot);
      if (item == null || item.isEmpty()) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("Soul Linked items go into your ender chest when you die instead of dropping.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Linked items saved per death at levels 1, 2 and 3.", impact = "Higher values save more items.")
    int[] itemsByLevel = {1, 2, 3};

    public Config() {
      cooldownMillisByLevel = new long[]{1_800_000L, 1_200_000L, 900_000L};
    }
  }
}
