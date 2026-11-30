package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Ranged, second ability: a hit you take puts your next arrow on edge; shot soon after, it flies faster
 * and pins whatever it strikes.
 */
public final class SpookedDraw extends PairAbility<SpookedDraw.Config> {
  private final Map<UUID, Long> spooked = playerState();
  private final Set<UUID> edged = ConcurrentHashMap.newKeySet();

  public SpookedDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null) {
      spooked.put(player.uuid(), System.currentTimeMillis() + byLevel(getConfig().windowMillisByLevel, getActiveLevel(player)));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef arrow = e.projectile();
    if (e.isCancelled() || !(arrow.shooter() instanceof PlayerRef player) || !arrow.type().path().contains("arrow")) {
      return;
    }
    Long until = spooked.get(player.uuid());
    if (until != null && until >= System.currentTimeMillis() && getActiveLevel(player) > 0) {
      fire(player, null, null, false, arrow);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef arrow = context(ProjectileRef.class);
    if (arrow == null || spooked.remove(use.player().uuid()) == null || edged.size() >= getConfig().maxArrows) {
      return Outcome.MISSED;
    }
    arrow.setVelocity(arrow.velocity().multiply(getConfig().speedFactor));
    edged.add(arrow.uuid());
    AdaptApi.scheduler().runEntity(arrow, () -> edged.remove(arrow.uuid()), getConfig().flightTicks);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !edged.remove(e.damager().uuid())) {
      return;
    }
    Adaptation.ProjectileContext shot = resolveProjectileContext(e);
    if (shot == null) {
      return;
    }
    LivingRef target = shot.target();
    AdaptApi.scheduler().runEntity(target, () -> AdaptAttributeService.get().applyTimed(target, getId().toString(), "pin",
        Attributes.MOVEMENT_SPEED, -1D, AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().pinTicks));
  }

  @ConfigDescription("After a hit, your next arrow shot soon flies faster and pins whatever it strikes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after the hit the arrow is on edge at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give you longer to shoot back.")
    long[] windowMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "How many times as fast the edged arrow flies.", impact = "Higher values shoot faster and farther.")
    double speedFactor = 1.5D;
    @ConfigDoc(value = "How long a struck target is pinned, in ticks.", impact = "Higher values hold targets in place longer.")
    int pinTicks = 40;
    @ConfigDoc(value = "How long an edged arrow keeps its pin, in ticks.", impact = "Higher values let slow arrows still pin.")
    int flightTicks = 200;
    @ConfigDoc(value = "Edged arrows in flight at once on the server.", impact = "Lower values bound memory.")
    int maxArrows = 256;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
