package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.EntityPushedByEntityAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityWorldEvent;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.ShieldDisableEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.inventory.CraftingInventory;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static art.arcane.adapt.bukkit.event.BukkitEventMaps.entity;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.living;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.player;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.vec;
import static art.arcane.adapt.bukkit.event.BukkitTranslations.cancel;

/**
 * Stand-ins for Paper-only events, built from the nearest Bukkit event. Loaded only on servers without Paper's API, where
 * they post the same core events with less detail: jumps cannot be cancelled, crafts report one result per click, and
 * entities count as added a tick after they spawn or when their chunk loads, and a shield disable is seen in the hit
 * that causes it and undone or changed on the next tick.
 */
@SuppressWarnings("removal")
final class SpigotFallbackTranslations {
  private static final Map<org.bukkit.event.entity.EntityKnockbackEvent.KnockbackCause, EntityKnockbackEvent.Cause> KNOCKBACK_CAUSES =
      BukkitEventMaps.byName(org.bukkit.event.entity.EntityKnockbackEvent.KnockbackCause.class, EntityKnockbackEvent.Cause.class,
          EntityKnockbackEvent.Cause.UNKNOWN);

  private SpigotFallbackTranslations() {
  }

  static List<Translation<?>> all() {
    return List.of(KNOCKBACK, JUMP, ADD_ON_SPAWN, ADD_ON_LOAD, REMOVE_FROM_WORLD, CRAFTED, SHIELD_DISABLE);
  }

  static final Translation<org.bukkit.event.entity.EntityKnockbackEvent> KNOCKBACK = new Translation<>(
      org.bukkit.event.entity.EntityKnockbackEvent.class,
      List.of(EntityKnockbackEvent.class, EntityPushedByEntityAttackEvent.class)) {
    @Override
    public Class<? extends EntityKnockbackEvent> target(org.bukkit.event.entity.EntityKnockbackEvent event) {
      return event instanceof org.bukkit.event.entity.EntityKnockbackByEntityEvent
          ? EntityPushedByEntityAttackEvent.class
          : EntityKnockbackEvent.class;
    }

    @Override
    public void bridge(org.bukkit.event.entity.EntityKnockbackEvent event, Poster poster) {
      boolean cancelled = event.isCancelled();
      Vec3 knockback = vec(event.getFinalKnockback());
      EntityKnockbackEvent.Cause cause = event.getCause() == null
          ? EntityKnockbackEvent.Cause.UNKNOWN
          : KNOCKBACK_CAUSES.get(event.getCause());
      EntityKnockbackEvent core = event instanceof org.bukkit.event.entity.EntityKnockbackByEntityEvent byEntity
          ? new EntityPushedByEntityAttackEvent(entity(event.getEntity()), cause, knockback, entity(byEntity.getSourceEntity()))
          : new EntityKnockbackEvent(entity(event.getEntity()), cause, knockback);
      if (event instanceof org.bukkit.event.entity.EntityKnockbackByEntityEvent byEntity) {
        core.setSources(entity(byEntity.getSourceEntity()), null);
      }
      core.setCancelled(cancelled);
      poster.post(core);
      cancel(event, cancelled, core);
      if (!core.knockback().equals(knockback)) {
        Vec3 changed = core.knockback();
        event.setFinalKnockback(new org.bukkit.util.Vector(changed.x(), changed.y(), changed.z()));
      }
    }
  };

  static final Translation<org.bukkit.event.player.PlayerStatisticIncrementEvent> JUMP = new Translation<>(
      org.bukkit.event.player.PlayerStatisticIncrementEvent.class, List.of(PlayerJumpEvent.class)) {
    @Override
    public Class<? extends PlayerJumpEvent> target(org.bukkit.event.player.PlayerStatisticIncrementEvent event) {
      return event.getStatistic() == Statistic.JUMP ? PlayerJumpEvent.class : null;
    }

    @Override
    public boolean cancelled(org.bukkit.event.player.PlayerStatisticIncrementEvent event) {
      return false;
    }

    @Override
    public void bridge(org.bukkit.event.player.PlayerStatisticIncrementEvent event, Poster poster) {
      Player jumper = event.getPlayer();
      poster.post(new PlayerJumpEvent(player(jumper), BukkitRefs.loc(jumper.getLocation())));
    }
  };

  static final Translation<org.bukkit.event.entity.EntitySpawnEvent> ADD_ON_SPAWN = addOnSpawn(AdaptApi::scheduler);

  /**
   * Spigot fires the spawn before the entity joins the world, so the add is posted a tick later and only for an entity
   * that is then in the world, which is when Paper and the mod loaders post it.
   */
  static Translation<org.bukkit.event.entity.EntitySpawnEvent> addOnSpawn(Supplier<AdaptScheduler> scheduler) {
    return new Translation<>(org.bukkit.event.entity.EntitySpawnEvent.class, List.of(EntityWorldEvent.class)) {
      @Override
      public boolean cancelled(org.bukkit.event.entity.EntitySpawnEvent event) {
        return false;
      }

      @Override
      public void bridge(org.bukkit.event.entity.EntitySpawnEvent event, Poster poster) {
        if (event.isCancelled()) {
          return;
        }
        Entity spawned = event.getEntity();
        scheduler.get().runGlobal(() -> {
          if (spawned.isValid()) {
            poster.post(new EntityWorldEvent(entity(spawned), EntityWorldEvent.Phase.ADD));
          }
        }, 1L);
      }
    };
  }

  static final Translation<org.bukkit.event.world.EntitiesLoadEvent> ADD_ON_LOAD = BukkitTranslations.simple(
      org.bukkit.event.world.EntitiesLoadEvent.class, EntityWorldEvent.class, (event, poster) -> {
        for (Entity loaded : event.getEntities()) {
          poster.post(new EntityWorldEvent(entity(loaded), EntityWorldEvent.Phase.ADD));
        }
      });

  static final Translation<org.bukkit.event.entity.EntityRemoveEvent> REMOVE_FROM_WORLD = BukkitTranslations.simple(
      org.bukkit.event.entity.EntityRemoveEvent.class, EntityWorldEvent.class,
      (event, poster) -> poster.post(new EntityWorldEvent(entity(event.getEntity()), EntityWorldEvent.Phase.REMOVE)));

  static final Translation<org.bukkit.event.inventory.CraftItemEvent> CRAFTED = new Translation<>(
      org.bukkit.event.inventory.CraftItemEvent.class, List.of(ItemCraftedEvent.class)) {
    @Override
    public Class<? extends ItemCraftedEvent> target(org.bukkit.event.inventory.CraftItemEvent event) {
      return event.getWhoClicked() instanceof Player ? ItemCraftedEvent.class : null;
    }

    @Override
    public boolean cancelled(org.bukkit.event.inventory.CraftItemEvent event) {
      return false;
    }

    @Override
    public void bridge(org.bukkit.event.inventory.CraftItemEvent event, Poster poster) {
      if (event.isCancelled() || event.getAction() == InventoryAction.NOTHING || event.getAction() == InventoryAction.CLONE_STACK
          || !(event.getWhoClicked() instanceof Player crafter)) {
        return;
      }
      CraftingInventory inventory = event.getInventory();
      ItemCraftedEvent report = new ItemCraftedEvent(player(crafter), GapEventMaps.itemOrEmpty(inventory.getResult()).copy(),
          GapEventMaps.key(event.getRecipe()));
      report.setConfirmation(InferredCraft.track(event));
      poster.post(report);
    }
  };

  /** Vanilla's shield cooldown after a disabling hit. */
  static final int SHIELD_DISABLE_TICKS = 100;

  static final Translation<org.bukkit.event.entity.EntityDamageByEntityEvent> SHIELD_DISABLE = shieldDisable(AdaptApi::scheduler);

  /**
   * Spigot fires no shield event, so a hit by an axe on a player who is blocking counts as a disable. The cooldown is set
   * after the damage event, so a cancel or a new length is applied to the shield cooldown on the next tick.
   */
  static Translation<org.bukkit.event.entity.EntityDamageByEntityEvent> shieldDisable(Supplier<AdaptScheduler> scheduler) {
    return new Translation<>(org.bukkit.event.entity.EntityDamageByEntityEvent.class, List.of(ShieldDisableEvent.class)) {
      @Override
      public Class<? extends ShieldDisableEvent> target(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        return event.getEntity() instanceof Player victim && victim.isBlocking() && disables(event.getDamager())
            ? ShieldDisableEvent.class
            : null;
      }

      @Override
      public boolean cancelled(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        return false;
      }

      @Override
      public void bridge(org.bukkit.event.entity.EntityDamageByEntityEvent event, Poster poster) {
        if (event.isCancelled() || !(event.getEntity() instanceof Player victim)) {
          return;
        }
        ShieldDisableEvent core = new ShieldDisableEvent(player(victim), GapEventMaps.itemOrEmpty(shield(victim)),
            living((LivingEntity) event.getDamager()), SHIELD_DISABLE_TICKS);
        poster.post(core);
        if (!core.isCancelled() && core.ticks() == SHIELD_DISABLE_TICKS) {
          return;
        }
        int ticks = core.isCancelled() ? 0 : core.ticks();
        scheduler.get().runEntity(core.player(), () -> victim.setCooldown(Material.SHIELD, ticks), 1L);
      }
    };
  }

  static boolean disables(Entity damager) {
    if (!(damager instanceof LivingEntity attacker)) {
      return false;
    }
    EntityEquipment equipment = attacker.getEquipment();
    return equipment != null && equipment.getItemInMainHand().getType().name().endsWith("_AXE");
  }

  static ItemStack shield(Player player) {
    ItemStack off = player.getInventory().getItemInOffHand();
    return off.getType() == Material.SHIELD ? off : player.getInventory().getItemInMainHand();
  }
}
