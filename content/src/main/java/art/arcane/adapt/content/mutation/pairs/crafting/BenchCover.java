package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import java.util.concurrent.atomic.AtomicReference;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Blocking, third ability: while a Portable Table is open, your off-hand shield takes hits from the
 * front. Where mob accents run, the shield stays raised in the vanilla blocking pose while the table is open, so others
 * see the cover.
 */
public final class BenchCover extends PairAbility<BenchCover.Config> {
  private static final long COVER_TICKS = 21L;
  private final Set<UUID> crafting = ConcurrentHashMap.newKeySet();

  public BenchCover(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("scaffolding"));
    requires(CraftingStations.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().wearByLevel, level)), 1);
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
    if (PortableUse.opened(player) && getActiveLevel(player) > 0 && crafting.add(player.uuid())
        && AccentPort.current().available()) {
      AtomicReference<TaskHandle> cover = new AtomicReference<>();
      cover.set(AdaptApi.scheduler().repeatEntity(player, () -> {
        if (!crafting.contains(player.uuid()) || !player.isOnline()) {
          TaskHandle handle = cover.get();
          if (handle != null) {
            handle.cancel();
          }
          return;
        }
        if (BlockingShields.isShield(player.inventory().offHand())) {
          AccentPort.current().play(player, AccentPort.Accent.BLOCK);
        }
      }, 1L, COVER_TICKS, null));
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

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && crafting.contains(player.uuid())
        && BlockingShields.isShield(player.inventory().offHand())
        && BlockingParry.faces(player, e.damager(), getConfig().minFacingAlignment)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    ItemRef shield = player.inventory().offHand();
    if (e == null || !BlockingShields.isShield(shield)) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    int max = shield.maxDamage() > 0 ? shield.maxDamage() : AdaptApi.platform().host().items().maxDurability(shield.type());
    int damage = shield.damage() + byLevel(getConfig().wearByLevel, use.level());
    ItemRef worn = shield.copy();
    worn.setDamage(damage);
    player.inventory().setOffHand(max > 0 && damage >= max ? AdaptApi.platform().host().items().empty() : worn);
    cue(player.location().add(0, 1, 0), new FxCue(CraftingDeclarations.CUE_SHIELD_CLANG,
        FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.1F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("While a Portable Table is open, hits from the front are taken by the shield in your off hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shield durability each stopped hit costs at levels 1, 2 and 3.", impact = "Higher values wear the shield faster.")
    int[] wearByLevel = {2, 3, 4};
    @ConfigDoc(value = "How squarely the attacker must face you, from -1 to 1.", impact = "Higher values cover a narrower front.")
    double minFacingAlignment = 0.15D;
  }
}
