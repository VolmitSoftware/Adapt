package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityCombustByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityResurrectEvent;
import art.arcane.adapt.platform.event.entity.EntitySpellCastEvent;
import art.arcane.adapt.platform.event.entity.EntityTeleportEvent;
import art.arcane.adapt.platform.event.entity.EntityToggleGlideEvent;
import art.arcane.adapt.platform.event.entity.ExperienceOrbSpawnEvent;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.event.entity.FireworkExplodeEvent;
import art.arcane.adapt.platform.event.entity.HangingBreakByEntityEvent;
import art.arcane.adapt.platform.event.entity.HangingPlaceEvent;
import art.arcane.adapt.platform.event.entity.ItemDespawnEvent;
import art.arcane.adapt.platform.event.entity.ItemMergeEvent;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.util.common.compat.PaperApi;
import org.bukkit.Location;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Firework;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Spellcaster;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.ProjectileSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static art.arcane.adapt.bukkit.event.BukkitEventMaps.block;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.entity;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.living;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.player;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.stack;
import static art.arcane.adapt.bukkit.event.BukkitTranslations.cancel;

final class EntityGapTranslations {
  private EntityGapTranslations() {
  }

  static List<Translation<?>> all() {
    return List.of(SPAWN, ITEM_MERGE, ITEM_DESPAWN, POTION_SPLASH, LINGERING_SPLASH,
        CLOUD_APPLY, TOGGLE_GLIDE, PIGLIN_BARTER, TELEPORT, COMBUST_BY_ENTITY, SPELL_CAST, RESURRECT,
        EXPLOSION_PRIME, FIREWORK_EXPLODE, HANGING_PLACE, HANGING_BREAK_BY_ENTITY);
  }

  static final Translation<org.bukkit.event.entity.EntitySpawnEvent> SPAWN = new Translation<>(
      org.bukkit.event.entity.EntitySpawnEvent.class,
      List.of(CreatureSpawnEvent.class, ItemSpawnEvent.class, ExperienceOrbSpawnEvent.class)) {
    @Override
    public Class<? extends AdaptEvent> target(org.bukkit.event.entity.EntitySpawnEvent event) {
      if (event instanceof org.bukkit.event.entity.CreatureSpawnEvent) {
        return CreatureSpawnEvent.class;
      }
      if (event instanceof org.bukkit.event.entity.ItemSpawnEvent) {
        return ItemSpawnEvent.class;
      }
      return event.getEntity() instanceof ExperienceOrb ? ExperienceOrbSpawnEvent.class : null;
    }

    @Override
    public void bridge(org.bukkit.event.entity.EntitySpawnEvent event, Poster poster) {
      if (event.getEntity() instanceof ExperienceOrb orb) {
        if (!event.isCancelled()) {
          poster.post(new ExperienceOrbSpawnEvent((ExperienceOrbRef) entity(orb), entity(orbSource(orb))));
        }
        return;
      }
      boolean cancelled = event.isCancelled();
      art.arcane.adapt.platform.event.CancellableEvent core;
      if (event instanceof org.bukkit.event.entity.CreatureSpawnEvent creature) {
        core = new CreatureSpawnEvent(living(creature.getEntity()), BukkitRefs.loc(creature.getLocation()),
            GapEventMaps.spawnReason(creature.getSpawnReason()), entity(MobConversions.source(creature.getEntity())));
      } else if (event instanceof org.bukkit.event.entity.ItemSpawnEvent item) {
        core = new ItemSpawnEvent(BukkitRefs.itemEntity(item.getEntity()), BukkitRefs.loc(item.getLocation()));
      } else {
        return;
      }
      core.setCancelled(cancelled);
      poster.post(core);
      cancel(event, cancelled, core);
    }
  };

  static final Translation<org.bukkit.event.entity.ItemMergeEvent> ITEM_MERGE = BukkitTranslations.simple(
      org.bukkit.event.entity.ItemMergeEvent.class, ItemMergeEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        ItemMergeEvent core = new ItemMergeEvent(BukkitRefs.itemEntity(event.getEntity()), BukkitRefs.itemEntity(event.getTarget()));
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.entity.ItemDespawnEvent> ITEM_DESPAWN = BukkitTranslations.simple(
      org.bukkit.event.entity.ItemDespawnEvent.class, ItemDespawnEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        ItemDespawnEvent core = new ItemDespawnEvent(BukkitRefs.itemEntity(event.getEntity()), BukkitRefs.loc(event.getLocation()));
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.entity.PotionSplashEvent> POTION_SPLASH = new Translation<>(
      org.bukkit.event.entity.PotionSplashEvent.class, List.of(PotionSplashEvent.class)) {
    @Override
    public Class<? extends AdaptEvent> target(org.bukkit.event.entity.PotionSplashEvent event) {
      if (PaperApi.isSplitWaterSplashPhase(event)) {
        return null;
      }
      return PotionSplashEvent.class;
    }

    @Override
    public void bridge(org.bukkit.event.entity.PotionSplashEvent event, Poster poster) {
      boolean cancelled = event.isCancelled();
      ThrownPotion potion = event.getPotion();
      Map<LivingRef, Double> affected = new LinkedHashMap<>();
      for (LivingEntity entity : event.getAffectedEntities()) {
        affected.put(living(entity), event.getIntensity(entity));
      }
      PotionSplashEvent core = new PotionSplashEvent(BukkitRefs.projectile(potion), GapEventMaps.itemOrEmpty(potion.getItem()),
          GapEventMaps.effects(potion.getEffects()), affected);
      core.setCancelled(cancelled);
      poster.post(core);
      cancel(event, cancelled, core);
    }
  };

  static final Translation<org.bukkit.event.entity.LingeringPotionSplashEvent> LINGERING_SPLASH = BukkitTranslations.simple(
      org.bukkit.event.entity.LingeringPotionSplashEvent.class, LingeringPotionSplashEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        ThrownPotion potion = event.getEntity();
        LingeringPotionSplashEvent core = new LingeringPotionSplashEvent(BukkitRefs.projectile(potion),
            GapEventMaps.itemOrEmpty(potion.getItem()), entity(event.getAreaEffectCloud()));
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.entity.AreaEffectCloudApplyEvent> CLOUD_APPLY = BukkitTranslations.simple(
      org.bukkit.event.entity.AreaEffectCloudApplyEvent.class, AreaEffectCloudApplyEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        AreaEffectCloud cloud = event.getEntity();
        ProjectileSource source = cloud.getSource();
        List<LivingRef> affected = new ArrayList<>();
        for (LivingEntity entity : event.getAffectedEntities()) {
          affected.add(living(entity));
        }
        AreaEffectCloudApplyEvent core = new AreaEffectCloudApplyEvent(entity(cloud),
            source instanceof org.bukkit.entity.Entity shooter ? entity(shooter) : null,
            Paper121Access.basePotion(cloud), GapEventMaps.effects(cloud.getCustomEffects()), affected);
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.entity.EntityToggleGlideEvent> TOGGLE_GLIDE = new Translation<>(
      org.bukkit.event.entity.EntityToggleGlideEvent.class, List.of(EntityToggleGlideEvent.class)) {
    @Override
    public Class<? extends AdaptEvent> target(org.bukkit.event.entity.EntityToggleGlideEvent event) {
      return event.getEntity() instanceof LivingEntity ? EntityToggleGlideEvent.class : null;
    }

    @Override
    public void bridge(org.bukkit.event.entity.EntityToggleGlideEvent event, Poster poster) {
      boolean cancelled = event.isCancelled();
      EntityToggleGlideEvent core = new EntityToggleGlideEvent(living((LivingEntity) event.getEntity()), event.isGliding());
      core.setCancelled(cancelled);
      poster.post(core);
      cancel(event, cancelled, core);
    }
  };

  static final Translation<org.bukkit.event.entity.PiglinBarterEvent> PIGLIN_BARTER = BukkitTranslations.simple(
      org.bukkit.event.entity.PiglinBarterEvent.class, PiglinBarterEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        List<ItemStack> outcome = event.getOutcome();
        List<ItemRef> refs = GapEventMaps.items(outcome);
        PiglinBarterEvent core = new PiglinBarterEvent(entity(event.getEntity()), GapEventMaps.itemOrEmpty(event.getInput()), refs);
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
        if (!sameRefs(core.outcome(), refs)) {
          outcome.clear();
          for (ItemRef ref : core.outcome()) {
            if (ref != null && !ref.isEmpty()) {
              outcome.add(stack(ref));
            }
          }
        }
      });

  private static boolean sameRefs(List<ItemRef> after, List<ItemRef> before) {
    if (after.size() != before.size()) {
      return false;
    }
    for (int index = 0; index < after.size(); index++) {
      if (after.get(index) != before.get(index)) {
        return false;
      }
    }
    return true;
  }

  /** The entity an orb came from: Paper records it, Spigot does not. */
  private static org.bukkit.entity.Entity orbSource(ExperienceOrb orb) {
    if (!PaperApi.isPaper()) {
      return null;
    }
    java.util.UUID source = orb.getSourceEntityId();
    return source == null ? null : orb.getWorld().getEntity(source);
  }

  static final Translation<org.bukkit.event.entity.EntityTeleportEvent> TELEPORT = new Translation<>(
      org.bukkit.event.entity.EntityTeleportEvent.class, List.of(EntityTeleportEvent.class)) {
    @Override
    public Class<? extends AdaptEvent> target(org.bukkit.event.entity.EntityTeleportEvent event) {
      return event.getTo() == null || event.getEntity() instanceof org.bukkit.entity.Player ? null : EntityTeleportEvent.class;
    }

    @Override
    public void bridge(org.bukkit.event.entity.EntityTeleportEvent event, Poster poster) {
      boolean cancelled = event.isCancelled();
      Location target = event.getTo();
      Loc to = BukkitRefs.loc(target);
      EntityTeleportEvent core = new EntityTeleportEvent(entity(event.getEntity()), BukkitRefs.loc(event.getFrom()), to);
      core.setCancelled(cancelled);
      poster.post(core);
      cancel(event, cancelled, core);
      if (!core.to().equals(to)) {
        event.setTo(BukkitRefs.location(core.to()));
      }
    }
  };

  static final Translation<org.bukkit.event.entity.EntityCombustEvent> COMBUST_BY_ENTITY = new Translation<>(
      org.bukkit.event.entity.EntityCombustEvent.class, List.of(EntityCombustByEntityEvent.class)) {
    @Override
    public Class<? extends AdaptEvent> target(org.bukkit.event.entity.EntityCombustEvent event) {
      return event instanceof org.bukkit.event.entity.EntityCombustByEntityEvent ? EntityCombustByEntityEvent.class : null;
    }

    @Override
    public void bridge(org.bukkit.event.entity.EntityCombustEvent event, Poster poster) {
      if (!(event instanceof org.bukkit.event.entity.EntityCombustByEntityEvent byEntity)) {
        return;
      }
      boolean cancelled = event.isCancelled();
      int ticks = Math.round(event.getDuration() * 20F);
      EntityCombustByEntityEvent core = new EntityCombustByEntityEvent(entity(event.getEntity()),
          entity(byEntity.getCombuster()), ticks);
      core.setCancelled(cancelled);
      poster.post(core);
      cancel(event, cancelled, core);
      if (core.ticks() != ticks) {
        event.setDuration(core.ticks() / 20F);
      }
    }
  };

  static final Translation<org.bukkit.event.entity.EntitySpellCastEvent> SPELL_CAST = new Translation<>(
      org.bukkit.event.entity.EntitySpellCastEvent.class, List.of(EntitySpellCastEvent.class)) {
    @Override
    public Class<? extends AdaptEvent> target(org.bukkit.event.entity.EntitySpellCastEvent event) {
      return event.getSpell() == null || event.getSpell() == Spellcaster.Spell.NONE ? null : EntitySpellCastEvent.class;
    }

    @Override
    public void bridge(org.bukkit.event.entity.EntitySpellCastEvent event, Poster poster) {
      boolean cancelled = event.isCancelled();
      EntitySpellCastEvent core = new EntitySpellCastEvent(living(event.getEntity()), spell(event.getSpell()));
      core.setCancelled(cancelled);
      poster.post(core);
      cancel(event, cancelled, core);
    }
  };

  static Id spell(Spellcaster.Spell spell) {
    return new Id("minecraft", spell.name().toLowerCase(java.util.Locale.ROOT));
  }

  static final Translation<org.bukkit.event.entity.EntityResurrectEvent> RESURRECT = BukkitTranslations.simple(
      org.bukkit.event.entity.EntityResurrectEvent.class, EntityResurrectEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        org.bukkit.inventory.EquipmentSlot hand = event.getHand();
        EntityResurrectEvent core = new EntityResurrectEvent(living(event.getEntity()),
            hand == null ? null : BukkitEventMaps.hand(hand));
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.entity.ExplosionPrimeEvent> EXPLOSION_PRIME = BukkitTranslations.simple(
      org.bukkit.event.entity.ExplosionPrimeEvent.class, ExplosionPrimeEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        float radius = event.getRadius();
        ExplosionPrimeEvent core = new ExplosionPrimeEvent(entity(event.getEntity()), radius, event.getFire());
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
        if (core.radius() != radius) {
          event.setRadius(core.radius());
        }
      });

  static final Translation<org.bukkit.event.entity.FireworkExplodeEvent> FIREWORK_EXPLODE = BukkitTranslations.simple(
      org.bukkit.event.entity.FireworkExplodeEvent.class, FireworkExplodeEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        Firework firework = event.getEntity();
        org.bukkit.projectiles.ProjectileSource shooter = firework.getShooter();
        FireworkExplodeEvent core = new FireworkExplodeEvent(entity(firework),
            shooter instanceof org.bukkit.entity.Entity source ? entity(source) : null);
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.hanging.HangingPlaceEvent> HANGING_PLACE = BukkitTranslations.simple(
      org.bukkit.event.hanging.HangingPlaceEvent.class, HangingPlaceEvent.class, (event, poster) -> {
        boolean cancelled = event.isCancelled();
        HangingPlaceEvent core = new HangingPlaceEvent(entity(event.getEntity()), player(event.getPlayer()),
            block(event.getBlock()));
        core.setCancelled(cancelled);
        poster.post(core);
        cancel(event, cancelled, core);
      });

  static final Translation<org.bukkit.event.hanging.HangingBreakEvent> HANGING_BREAK_BY_ENTITY = new Translation<>(
      org.bukkit.event.hanging.HangingBreakEvent.class, List.of(HangingBreakByEntityEvent.class)) {
    @Override
    public Class<? extends AdaptEvent> target(org.bukkit.event.hanging.HangingBreakEvent event) {
      return event instanceof org.bukkit.event.hanging.HangingBreakByEntityEvent ? HangingBreakByEntityEvent.class : null;
    }

    @Override
    public void bridge(org.bukkit.event.hanging.HangingBreakEvent event, Poster poster) {
      if (!(event instanceof org.bukkit.event.hanging.HangingBreakByEntityEvent byEntity)) {
        return;
      }
      boolean cancelled = event.isCancelled();
      HangingBreakByEntityEvent core = new HangingBreakByEntityEvent(entity(event.getEntity()), entity(byEntity.getRemover()));
      core.setCancelled(cancelled);
      poster.post(core);
      cancel(event, cancelled, core);
    }
  };
}
