package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Stealth, second ability: while you sneak hidden, by Shadowmeld or Umbral Form, a hoe picks and
 * replants the crop you click without a sound and without breaking your cover, for a number of crops each time.
 */
public final class QuietHarvest extends PairAbility<QuietHarvest.Config> {
  private static final Id AIR = Id.minecraft("air");
  private static final int HOE_COOLDOWN_TICKS = 10;
  private final Map<UUID, Integer> picked = new ConcurrentHashMap<>();

  public QuietHarvest(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("black_wool"));
    requires(HarvestMoon.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().cropsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    if (!hidden(player)) {
      picked.remove(player.uuid());
      return;
    }
    if (!player.isSneaking() || picked.getOrDefault(player.uuid(), 0) >= byLevel(getConfig().cropsByLevel, level)) {
      return;
    }
    BlockRef crop = HerbalismParts.replantTarget(e);
    if (crop != null) {
      fire(player, null, crop.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    picked.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    Adaptation<?> moon = HerbalismParts.parent(HarvestMoon.ID);
    PlayerRef player = use.player();
    HerbalismHarvest.Hoe hoe = moon == null ? null : HerbalismHarvest.readyHoe(moon, player);
    if (e == null || hoe == null || use.at() == null) {
      return Outcome.MISSED;
    }
    BlockRef crop = use.at().world().blockAt(use.at());
    if (!HerbalismHarvest.isMature(crop) || !moon.canBlockBreak(player, crop.location())
        || !moon.canBlockPlace(player, crop.location()) || !ProtectionProbes.attemptBlockBreakProbe(player, crop)) {
      return Outcome.MISSED;
    }
    BlockStateRef state = crop.state();
    List<ItemRef> drops = new ArrayList<>(crop.drops(hoe.tool(), player));
    boolean replanted = false;
    for (ItemRef drop : drops) {
      if (!replanted && ItemKinds.isItem(drop) && drop.type().equals(state.placementItem()) && drop.amount() > 0) {
        drop.setAmount(drop.amount() - 1);
        replanted = true;
      }
    }
    if (replanted) {
      crop.setState(state.with("age", "0"), false);
    } else {
      crop.setType(AIR, false);
    }
    HerbalismG1Parts.give(player, drops);
    player.setCooldown(hoe.material(), HOE_COOLDOWN_TICKS);
    picked.merge(player.uuid(), 1, Integer::sum);
    e.setCancelled(true);
    return Outcome.INSTANT;
  }

  /** Melded with Shadowmeld, or veiled by Umbral Form, which stands in for it once Stealth is mutated. */
  private static boolean hidden(PlayerRef player) {
    return StealthShadowmeld.isMelded(player) || StealthFx.veiled(player);
  }

  @ConfigDescription("While hidden by Shadowmeld or Umbral Form, a hoe harvests silently and keeps you hidden.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Crops you may pick silently each time you hide at levels 1, 2 and 3.", impact = "Higher values let you work a bigger field unseen.")
    int[] cropsByLevel = {4, 8, 16};
  }
}
