package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Agility, third ability: each craft taken from a Portable Table while you sprint banks a few seconds
 * of Armor Up's armor, so crafting on the run does not leave you bare.
 */
public final class RunningBench extends PairAbility<RunningBench.Config> {
  private final Set<UUID> crafting = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> heldUntil = playerState();

  public RunningBench(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(CraftingStations.ID, AgilityArmorUp.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().mostMillisByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    crafting.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (PortableUse.clicks(e)) {
      opened(e.player());
    }
  }

  private void opened(PlayerRef player) {
    if (PortableUse.opened(player) && player.isSprinting() && getActiveLevel(player) > 0) {
      crafting.add(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(InventoryCloseEvent e) {
    crafting.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerQuitEvent e) {
    crafting.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerDeathEvent e) {
    crafting.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (crafting.contains(player.uuid()) && Refunds.takes(e)
        && Parents.learned(player, AgilityArmorUp.ID)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    long until = Math.max(now, heldUntil.getOrDefault(player.uuid(), now));
    long next = Math.min(now + byLevel(getConfig().mostMillisByLevel, use.level()),
        until + byLevel(getConfig().holdMillisByLevel, use.level()));
    heldUntil.put(player.uuid(), next);
    AdaptAttributeService.get().applyTimed(player, getId().toString(), "held", Attributes.ARMOR, getConfig().armor,
        AttributeOperation.ADD_VALUE, (int) ((next - now) / 50L));
    cue(player, new FxCue(CraftingPairCues.RUNNING_BENCH, FxArgs.builder().integer("flecks", (int) Math.min(8L, (next - now) / 1000L + 1L))
            .build()), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Crafts taken from a Portable Table while sprinting bank a few seconds of Armor Up's armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds of armor each craft banks at levels 1, 2 and 3.", impact = "Higher values hold the armor longer per craft.")
    long[] holdMillisByLevel = {1_000L, 2_000L, 3_000L};
    @ConfigDoc(value = "Most milliseconds banked at once at levels 1, 2 and 3.", impact = "Higher values allow longer holds.")
    long[] mostMillisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Armor points held, standing in for Armor Up's armor.", impact = "Higher values protect more while crafting.")
    double armor = 4D;
  }
}
