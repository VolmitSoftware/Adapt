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
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

public class TamingHealthRegeneration extends SimpleAdaptation<TamingHealthRegeneration.Config> {
  public static final Id ID = Id.adapt("tame/health_regeneration");
  private static final int MAX_COOLDOWN_ENTRIES = 8192;
  private static final int MAX_PENDING_REQUESTS = 1024;
  private static final int MAX_REQUESTS_PER_TICK = 64;
  private static final long REGENERATION_COOLDOWN_MILLIS = 8000L;
  private static final long COOLDOWN_PRUNE_INTERVAL_MILLIS = 1000L;
  private static final long LEARNED_OWNER_REFRESH_INTERVAL_MILLIS = 1000L;

  private final Object cooldownLock = new Object();
  private final Map<UUID, Long> nextRegenerationAt = new HashMap<>();
  private final ArrayBlockingQueue<RegenerationRequest> pendingRegenerations = new ArrayBlockingQueue<>(MAX_PENDING_REQUESTS);
  private final AtomicBoolean lifecycleClosed = new AtomicBoolean(false);
  private volatile Set<UUID> learnedOwnerIds = Set.of();
  private long nextCooldownPrune;
  private long nextLearnedOwnerRefresh;

  public TamingHealthRegeneration() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.taming.regeneration");
    setIcon(Id.minecraft("golden_apple"));
    setInterval(50);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("glistering_melon_slice"))
        .key("challenge_taming_regen_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_taming_regen_1k", "taming.health-regen.health-regened", 1000, 400);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRegenSpeed(level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (lifecycleClosed.get() || !isEnabled() || !getSkill().isEnabled() || e.finalDamage() <= 0D) {
      return;
    }
    requestRegeneration(e.entity(), false);
    requestRegeneration(e.damager(), true);
  }

  /** Queues a heal for a tamed pet that was hurt, or that bit something when its owner has masterworked Taming. */
  private void requestRegeneration(EntityRef entity, boolean biting) {
    if (!(entity instanceof LivingRef tameable)
        || !tameable.has(EntityTrait.TAMEABLE)
        || !AdaptApi.platform().host().animals().isTamed(tameable)) {
      return;
    }
    PlayerRef owner = onlineOwner(tameable);
    if (owner == null) {
      return;
    }

    UUID ownerId = owner.uuid();
    if (!learnedOwnerIds.contains(ownerId) || (biting && !masterworked(owner))) {
      return;
    }

    UUID tameableId = tameable.uuid();
    long now = System.currentTimeMillis();
    if (!reserveCooldown(tameableId, now)) {
      return;
    }

    if (!pendingRegenerations.offer(new RegenerationRequest(owner, ownerId, tameable, tameableId))) {
      removeCooldown(tameableId);
    }
  }

  private void prepareRegeneration(PlayerRef owner, UUID ownerId, LivingRef tameable, UUID tameableId) {
    if (lifecycleClosed.get() || !owner.isOnline() || !owner.uuid().equals(ownerId)) {
      return;
    }

    int level = getActiveLevel(owner);
    if (level <= 0) {
      return;
    }

    double requestedHealing = getRegenSpeed(level);
    if (requestedHealing <= 0D || !Double.isFinite(requestedHealing)) {
      return;
    }

    AdaptApi.scheduler().runEntity(tameable, () -> applyRegeneration(owner, ownerId, tameable, tameableId, requestedHealing));
  }

  private void applyRegeneration(PlayerRef owner, UUID ownerId, LivingRef tameable, UUID tameableId, double requestedHealing) {
    PlayerRef currentOwner = lifecycleClosed.get() || !tameable.isValid() || tameable.isDead() ? null : onlineOwner(tameable);
    if (currentOwner == null
        || !tameable.uuid().equals(tameableId)
        || !currentOwner.uuid().equals(ownerId)) {
      return;
    }

    double actualHealing = TameRegeneration.heal(this, currentOwner, tameable, requestedHealing);
    if (actualHealing <= 0D) {
      return;
    }

    AdaptApi.scheduler().runEntity(owner, () -> recordHealing(owner, ownerId, actualHealing));
  }

  private void recordHealing(PlayerRef owner, UUID ownerId, double actualHealing) {
    if (lifecycleClosed.get() || !owner.isOnline() || !owner.uuid().equals(ownerId)) {
      return;
    }
    addStat(owner, "taming.health-regen.health-regened", actualHealing);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    removeCooldown(e.entity().uuid());
  }

  private static PlayerRef onlineOwner(LivingRef tameable) {
    UUID ownerId = tameable.tameOwner();
    return ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
  }

  public double getRegenSpeed(int level) {
    return ((getLevelPercent(level) * (getLevelPercent(level)) * getConfig().regenFactor) + getConfig().regenBase);
  }

  private boolean reserveCooldown(UUID tameableId, long now) {
    synchronized (cooldownLock) {
      Long nextRegeneration = nextRegenerationAt.get(tameableId);
      if (nextRegeneration != null && nextRegeneration > now) {
        return false;
      }
      if (nextRegeneration == null && nextRegenerationAt.size() >= MAX_COOLDOWN_ENTRIES) {
        nextRegenerationAt.values().removeIf(next -> next <= now);
        if (nextRegenerationAt.size() >= MAX_COOLDOWN_ENTRIES) {
          return false;
        }
      }
      nextRegenerationAt.put(tameableId, now + REGENERATION_COOLDOWN_MILLIS);
      return true;
    }
  }

  private void removeCooldown(UUID tameableId) {
    synchronized (cooldownLock) {
      nextRegenerationAt.remove(tameableId);
    }
  }

  @Override
  public void onTick() {
    if (lifecycleClosed.get()) {
      return;
    }

    long now = System.currentTimeMillis();
    refreshLearnedOwners(now);
    for (int i = 0; i < MAX_REQUESTS_PER_TICK; i++) {
      RegenerationRequest request = pendingRegenerations.poll();
      if (request == null) {
        break;
      }
      AdaptApi.scheduler().runEntity(request.owner(), () -> prepareRegeneration(
          request.owner(),
          request.ownerId(),
          request.tameable(),
          request.tameableId()));
    }

    if (now < nextCooldownPrune) {
      return;
    }
    nextCooldownPrune = now + COOLDOWN_PRUNE_INTERVAL_MILLIS;
    synchronized (cooldownLock) {
      nextRegenerationAt.values().removeIf(next -> next <= now);
    }
  }

  private void refreshLearnedOwners(long now) {
    if (now < nextLearnedOwnerRefresh) {
      return;
    }
    nextLearnedOwnerRefresh = now + LEARNED_OWNER_REFRESH_INTERVAL_MILLIS;
    List<PlayerProfile> learned = learnedCandidates(now);
    if (learned.isEmpty()) {
      learnedOwnerIds = Set.of();
      return;
    }

    HashSet<UUID> refreshed = new HashSet<>(learned.size());
    for (PlayerProfile adaptPlayer : learned) {
      PlayerRef player = adaptPlayer.player();
      if (player != null) {
        refreshed.add(player.uuid());
      }
    }
    learnedOwnerIds = Set.copyOf(refreshed);
  }

  @Override
  public void unregister() {
    lifecycleClosed.set(true);
    learnedOwnerIds = Set.of();
    pendingRegenerations.clear();
    synchronized (cooldownLock) {
      nextRegenerationAt.clear();
    }
    super.unregister();
  }

  static void regenerationFx(Adaptation<?> owner, PlayerRef cause, LivingRef pet, double actualHealing) {
    int duration = Math.max(4, Math.min(7, 4 + (int) Math.ceil(actualHealing / 2D)));
    int heartCount = Math.max(1, Math.min(2, (int) Math.ceil(actualHealing / 3D)));
    GuardFx.cue(owner, pet, TamingDeclarations.CUE_MEND, GuardFx.args("heal", actualHealing), FxPriority.TRANSITION, cause,
        (FxEmitter fx) -> fx.particle(Particles.HEART, heartCount, 0, 0.4D, 0, 0.12D, 0.01D)
            .particle(Particles.VILLAGER_HAPPY, 3, 0, 0.1D, 0, 0.25D, 0)
            .chord(Sounds.ENTITY_WOLF_PANT, 0.5F, 1.3F, Sounds.BLOCK_NOTE_BLOCK_BELL, 0.3F, 1.8F));
    if (GuardFx.registered()) {
      return;
    }
    FxTimeline.follow(owner, pet, FxKind.AESTHETIC, cause)
        .duration(duration)
        .priority(FxPriority.TRANSITION)
        .cullRadius(24)
        .frame((fx, tick, progress) -> {
          if (tick > 0) {
            fx.particle(Particles.HEART, heartCount, 0, 0.4D + progress, 0, 0.12D, 0.01D);
          }
        })
        .start();
  }

  @ConfigDescription("Increase your tamed animal regeneration rate.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Regen Factor for the Taming Health Regeneration adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double regenFactor = 5;
    @ConfigDoc(value = "Controls Regen Base for the Taming Health Regeneration adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double regenBase = 1;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }
  }

  private record RegenerationRequest(PlayerRef owner, UUID ownerId, LivingRef tameable, UUID tameableId) {
  }
}
