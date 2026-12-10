package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.skill.CraftingDeclarations;

/**
 * Crafting leading Nether, second ability: wither skeleton skulls you craft can fly charged from Wither Skull Throw,
 * hitting harder and withering longer. The platform has no blue skull, so the charge shows in the hit.
 */
public final class CraftedSkullsBurn extends PairAbility<CraftedSkullsBurn.Config> {
  private static final long THROW_WINDOW_MILLIS = 500L;
  private static final Id WITHER = Id.minecraft("wither");
  private final Map<UUID, Long> throwing = playerState();
  private final Set<UUID> charged = ConcurrentHashMap.newKeySet();

  public CraftedSkullsBurn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_sand"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chargedByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    charged.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (NetherSkullToss.WITHER_SKELETON_SKULL.equals(e.currentItem().type()) && Refunds.takes(e) && getActiveLevel(player) > 0) {
      ItemRef skull = e.currentItem().copy();
      Forging.stamp(skull, player);
      e.setCurrentItem(skull);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().mainHand();
    if (e.startsItemUse() && NetherSkullToss.WITHER_SKELETON_SKULL.equals(held.type())
        && Forging.craftedBy(held, player)) {
      throwing.put(player.uuid(), System.currentTimeMillis() + THROW_WINDOW_MILLIS);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef skull = e.projectile();
    if (!NetherSkullToss.WITHER_SKULL.equals(skull.type()) || !(skull.shooter() instanceof PlayerRef player)) {
      return;
    }
    Long until = throwing.remove(player.uuid());
    int level = getActiveLevel(player);
    if (until != null && until >= System.currentTimeMillis() && level > 0
        && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().chargedByLevel, level)) {
      charged.add(skull.uuid());
      Fx.attach(this, skull, FxCue.of(CraftingDeclarations.CUE_SKULL_TRAIL), FxKind.AESTHETIC, player);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef skull && charged.contains(skull.uuid())
        && skull.shooter() instanceof PlayerRef player && e.entity() instanceof LivingRef) {
      fire(player, null, e.entity().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    charged.remove(e.entity().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * getConfig().damageScale);
    target.addEffect(EffectInstance.of(WITHER, getConfig().witherTicks, 1));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Wither skeleton skulls you craft can fly charged from Wither Skull Throw, hitting harder and withering longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a thrown crafted skull flies charged at levels 1, 2 and 3.", impact = "Higher values charge more throws.")
    double[] chargedByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Damage times this for a charged skull.", impact = "Higher values make charged skulls hit harder.")
    double damageScale = 1.5D;
    @ConfigDoc(value = "Ticks of Wither II a charged skull leaves.", impact = "Higher values wither targets longer.")
    int witherTicks = 160;
  }
}
