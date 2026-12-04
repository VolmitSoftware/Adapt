/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class TamingHealthBoost extends SimpleAdaptation<TamingHealthBoost.Config> {
  public static final Id ID = Id.adapt("tame/health");
  private static final String LIFECYCLE_SCOPE = "tame-health";
  private static final long ATTRIBUTE_REFRESH_MILLIS = 4753L;
  private static final long OWNER_LEVEL_REFRESH_MILLIS = 1000L;
  private static final long STATE_PRUNE_MILLIS = 60000L;
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private final TameableOwnershipIndex ownershipIndex = TameableOwnershipIndex.instance();
  private final TameableOwnershipIndex.Generation generation = ownershipIndex.claimGeneration(LIFECYCLE_SCOPE);
  private final TameAttributeBoost boost = new TameAttributeBoost(Id.of("adapt", "tame-health-boost"), Attributes.MAX_HEALTH, this::showBoost);
  private final Map<UUID, Long> nextUpdateAt = new ConcurrentHashMap<>();
  private final Map<UUID, Long> activeStatAt = new ConcurrentHashMap<>();
  private final Map<UUID, OwnerState> ownerStates = new ConcurrentHashMap<>();
  private final Cooldowns masterworkResistanceCooldowns = cooldowns();
  private final AtomicBoolean lifecycleCleanupStarted = new AtomicBoolean();
  private Iterator<TameableOwnershipIndex.TrackedTameable> workCursor = Collections.emptyIterator();
  private long nextOwnerLevelRefresh;
  private long nextStatePrune;

  static double elapsedActiveTicks(Long previous, long now) {
    if (previous == null || now <= previous) {
      return 0D;
    }
    return (now - previous) / 50D;
  }

  public TamingHealthBoost() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.taming.health");
    setIcon(Id.minecraft("cooked_beef"));
    setInterval(50);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("golden_apple"))
        .key("challenge_taming_health_boost_72k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_taming_health_boost_72k", "taming.health-boost.ticks-active", 72000, 400);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    UUID ownerId = player.player().uuid();
    ownerStates.remove(ownerId);
    nextOwnerLevelRefresh = 0L;
    Iterator<TameableOwnershipIndex.TrackedTameable> pets = ownershipIndex.iterator();
    while (pets.hasNext()) {
      TameableOwnershipIndex.TrackedTameable tracked = pets.next();
      if (ownerId.equals(tracked.ownerId())) {
        LivingRef entity = tracked.entity();
        if (entity != null) {
          AdaptApi.scheduler().runEntity(entity, () -> {
            if (ownerId.equals(ownershipIndex.refreshOwner(tracked))) {
              boost.remove(entity);
            }
          });
        }
      }
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getHealthBoost(level), 0), 1);
  }

  private double getHealthBoost(int level) {
    return ((getLevelPercent(level) * getConfig().healthBoostFactor) + getConfig().healthBoostBase);
  }

  @Override
  public void unregister() {
    if (lifecycleCleanupStarted.compareAndSet(false, true)) {
      ownershipIndex.cleanupLoaded(generation, boost::remove);
      ownerStates.clear();
      nextUpdateAt.clear();
      activeStatAt.clear();
      boost.clear();
    }
    super.unregister();
  }

  @Override
  public void onTick() {
    if (lifecycleCleanupStarted.get() || !ownershipIndex.isGenerationCurrent(generation)) {
      return;
    }

    long now = System.currentTimeMillis();
    List<PlayerProfile> candidates = isEnabled() ? learnedCandidates(now) : List.of();
    if (isEnabled()) {
      refreshOwnerStates(candidates, now);
    } else {
      ownerStates.clear();
    }
    if (ownerStates.isEmpty() && boost.isEmpty()) {
      pruneState(now);
      return;
    }

    ownershipIndex.ensureBootstrapped();
    ownershipIndex.discoverNearbyFolia(candidates, now);
    processTameables(now);
    pruneState(now);
  }

  private void refreshOwnerStates(List<PlayerProfile> online, long now) {
    if (now < nextOwnerLevelRefresh) {
      return;
    }

    if (AdaptApi.scheduler().isRegionized()) {
      refreshFoliaOwnerStates(online);
      nextOwnerLevelRefresh = now + OWNER_LEVEL_REFRESH_MILLIS;
      return;
    }

    Map<UUID, OwnerState> refreshed = new HashMap<>(online.size());
    for (PlayerProfile adaptPlayer : online) {
      PlayerRef owner = adaptPlayer.player();
      if (owner == null || !owner.isOnline()) {
        continue;
      }

      int level = getActiveLevel(owner);
      if (level > 0) {
        refreshed.put(owner.uuid(), new OwnerState(adaptPlayer, level));
      }
    }
    ownerStates.clear();
    ownerStates.putAll(refreshed);
    nextOwnerLevelRefresh = now + OWNER_LEVEL_REFRESH_MILLIS;
  }

  private void refreshFoliaOwnerStates(List<PlayerProfile> online) {
    Set<UUID> onlineIds = new HashSet<>(online.size());
    for (PlayerProfile adaptPlayer : online) {
      PlayerRef owner = adaptPlayer.player();
      if (owner == null) {
        continue;
      }

      UUID ownerId = owner.uuid();
      onlineIds.add(ownerId);
      AdaptApi.scheduler().runEntity(owner, () -> ownershipIndex.runIfGenerationCurrent(generation, () -> {
        if (lifecycleCleanupStarted.get()) {
          return;
        }
        if (!owner.isOnline()) {
          ownerStates.remove(ownerId);
          return;
        }

        int level = getActiveLevel(owner);
        if (level > 0) {
          ownerStates.put(ownerId, new OwnerState(adaptPlayer, level));
        } else {
          ownerStates.remove(ownerId);
        }
      }));
    }
    ownerStates.keySet().removeIf(ownerId -> !onlineIds.contains(ownerId));
  }

  private void processTameables(long now) {
    if (!workCursor.hasNext()) {
      workCursor = ownershipIndex.iterator();
    }

    int limit = Math.max(1, getConfig().maxTameablesPerPass);
    int examined = 0;
    while (examined < limit && workCursor.hasNext()) {
      TameableOwnershipIndex.TrackedTameable tracked = workCursor.next();
      examined++;

      UUID entityId = tracked.entityId();
      Long nextUpdate = nextUpdateAt.get(entityId);
      if (nextUpdate != null && now < nextUpdate) {
        continue;
      }

      nextUpdateAt.put(entityId, now + ATTRIBUTE_REFRESH_MILLIS);
      Runnable updateTask = () -> ownershipIndex.runIfGenerationCurrent(generation, () -> {
        if (!lifecycleCleanupStarted.get()) {
          updateTrackedTameable(tracked);
        }
      });
      if (AdaptApi.scheduler().isRegionized()) {
        LivingRef entity = tracked.entity();
        if (entity != null) {
          AdaptApi.scheduler().runEntity(entity, updateTask);
        }
      } else {
        updateTask.run();
      }
    }
  }

  private void updateTrackedTameable(TameableOwnershipIndex.TrackedTameable tracked) {
    UUID ownerId = ownershipIndex.refreshOwner(tracked);
    LivingRef entity = tracked.entity();
    if (ownerId == null || entity == null) {
      if (entity != null) {
        boost.remove(entity);
      } else {
        boost.forget(tracked.entityId());
      }
      nextUpdateAt.remove(tracked.entityId());
      activeStatAt.remove(tracked.entityId());
      return;
    }

    OwnerState state = ownerStates.get(ownerId);
    int level = state == null ? 0 : state.level();
    boost.update(entity, level, getHealthBoost(level));
    if (state != null && level > 0 && boost.isApplied(tracked.entityId())) {
      double activeTicks = activeTicksSinceLastUpdate(tracked.entityId());
      if (activeTicks > 0D) {
        addActiveTicks(state.ownerData(), activeTicks);
      }
    } else {
      activeStatAt.remove(tracked.entityId());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent event) {
    if (event.isCancelled() || !(event.entity() instanceof LivingRef pet) || pet instanceof PlayerRef
        || !pet.has(EntityTrait.TAMEABLE) || pet.tameOwner() == null) {
      return;
    }
    OwnerState state = ownerStates.get(pet.tameOwner());
    PlayerRef owner = state == null ? null : state.ownerData().player();
    if (owner == null || !masterworked(owner)) {
      return;
    }
    double remaining = pet.health() - event.finalDamage();
    if (remaining <= 0D || remaining >= pet.maxHealth() / 3D
        || !masterworkResistanceCooldowns.isReady(pet.uuid(), getConfig().masterworkResistanceCooldownMillis)) {
      return;
    }
    masterworkResistanceCooldowns.mark(pet.uuid());
    pet.addEffect(EffectInstance.of(RESISTANCE, getConfig().masterworkResistanceTicks, 0));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent event) {
    clearEntityState(event.entity().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent event) {
    if (event.phase() != ChunkEntitiesEvent.Phase.UNLOAD) {
      return;
    }
    for (EntityRef entity : event.entities()) {
      if (entity.has(EntityTrait.TAMEABLE)) {
        nextUpdateAt.remove(entity.uuid());
        activeStatAt.remove(entity.uuid());
        if (entity instanceof LivingRef pet) {
          // The boost is not saved, so take it off here and keep the health it held for when the pet loads again.
          boost.remove(pet);
        }
      }
    }
  }

  private void showBoost(LivingRef j) {
    Fx.cue(this, j, FxCue.of(TamingDeclarations.CUE_VIGOR), FxPriority.TRANSITION, FxKind.AESTHETIC, null,
        (FxEmitter fx) -> {
          NatureLooks.collarRig(this, j, 16, Rgb.of(0xF38BAA), FxKind.AESTHETIC, null);
          fx.column(Particles.HEART, 3, 1.2D)
              .chord(Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.4F, 1.5F, Sounds.ENTITY_WOLF_PANT, 0.5F, 1.4F);
        });
  }

  private void pruneState(long now) {
    if (now < nextStatePrune) {
      return;
    }

    nextUpdateAt.keySet().removeIf(entityId -> !ownershipIndex.contains(entityId));
    activeStatAt.keySet().removeIf(entityId -> !ownershipIndex.contains(entityId));
    masterworkResistanceCooldowns.clearExpired(getConfig().masterworkResistanceCooldownMillis);
    nextStatePrune = now + STATE_PRUNE_MILLIS;
  }

  private double activeTicksSinceLastUpdate(UUID entityId) {
    long now = System.currentTimeMillis();
    Long previous = activeStatAt.put(entityId, now);
    return elapsedActiveTicks(previous, now);
  }

  private void addActiveTicks(PlayerProfile ownerData, double activeTicks) {
    PlayerRef owner = ownerData.player();
    if (owner == null) {
      return;
    }

    AdaptApi.scheduler().runEntity(owner, () -> ownershipIndex.runIfGenerationCurrent(generation, () -> {
      if (!lifecycleCleanupStarted.get()) {
        addStat(ownerData.player(), "taming.health-boost.ticks-active", activeTicks);
      }
    }));
  }

  private void clearEntityState(UUID entityId) {
    boost.forget(entityId);
    nextUpdateAt.remove(entityId);
    activeStatAt.remove(entityId);
  }

  private record OwnerState(PlayerProfile ownerData, int level) {
  }

  @ConfigDescription("Increase your tamed animal maximum health.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Health Boost Factor for the Taming Health Boost adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double healthBoostFactor = 2.5;
    @ConfigDoc(value = "Controls Health Boost Base for the Taming Health Boost adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double healthBoostBase = 0.57;
    @ConfigDoc(value = "Maximum loaded tameables examined per scheduler pass.", impact = "Higher values refresh very large pet populations faster but increase per-tick work.")
    int maxTameablesPerPass = 128;
    @ConfigDoc(value = "Masterwork: ticks of Resistance I a pet gets when a hit drops it below a third of its health.", impact = "Higher values keep a hurt pet protected longer.")
    int masterworkResistanceTicks = 80;
    @ConfigDoc(value = "Masterwork: milliseconds before the same pet can get the low-health Resistance again.", impact = "Lower values let one pet get the burst more often.")
    long masterworkResistanceCooldownMillis = 60000;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
