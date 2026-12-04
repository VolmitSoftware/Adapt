package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClods;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Ranged, first ability: clods fly like loaded shots. Level 1 hits with Force Shot's extra punch,
 * level 2 adds Pinning Shot's slow, level 3 adds a Ricochet Bolt bounce onto the nearest other hostile. A clod is
 * already flying when the ranged hooks could run, so each one lands on impact instead of in flight.
 */
public final class LoadedClods extends PairAbility<LoadedClods.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int MAX_FLIGHTS = 256;
  private final Clods.Pending pending = new Clods.Pending();
  private final Map<UUID, Flown> flights = new ConcurrentHashMap<>();

  private record Flown(ExcavationClods.Flight flight, Id block) {
  }

  public LoadedClods(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().forceBonus, 0), 1);
    statLore(v, level >= 2 ? Format.duration(getConfig().pinTicks * 50D, 1) : "0", 2);
    statLore(v, level >= 3 ? Format.pc(getConfig().ricochetShare, 0) : "0", 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0) {
      pending.mark(hit, 1D);
      if (hit.flight() != null) {
        flights.put(hit.target().uuid(), new Flown(hit.flight(), hit.block()));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!Double.isNaN(pending.take(e)) && e.damager() instanceof PlayerRef owner) {
      fire(owner, e.entity(), e.entity().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pending.forget(e.player().uuid());
    if (flights.size() > MAX_FLIGHTS) {
      flights.clear();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    double damage = e.damage() * (1D + getConfig().forceBonus);
    e.setDamage(damage);
    PlayerRef player = use.player();
    Flown flown = flights.remove(target.uuid());
    if (use.level() >= 2) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().pinTicks, getConfig().pinAmplifier));
      if (flown != null) {
        pinned(target, flown.block());
      }
    }
    if (use.level() >= 3) {
      LivingRef next = nextTarget(player, target);
      if (next != null && flown != null
          && flown.flight().bounce(next, flown.flight().damage() * getConfig().ricochetShare)) {
        return Outcome.INSTANT;
      }
      if (next != null) {
        double bounce = damage * getConfig().ricochetShare;
        AdaptApi.scheduler().runEntity(next, () -> {
          if (next.isValid() && !next.isDead() && player.isOnline()) {
            AbilityDamage.deal(next, bounce, player);
          }
        }, 1L);
        Loc from = target.location().add(0D, 1D, 0D);
        Loc to = next.location().add(0D, 1D, 0D);
        ExcavationFidelity.cue(this, from, "clod_ricochet", FxArgs.builder().vector("span", new Vec3(to.x() - from.x(),
                to.y() - from.y(), to.z() - from.z())).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> TradeLooks.chipsRig(this, from, to, Id.minecraft("coarse_dirt"), 5, 8, FxKind.AESTHETIC,
                player));
      }
    }
    return Outcome.INSTANT;
  }

  /** The clod stays stuck to the pinned target for the pin, drawn as a layer carrying the clod's block. */
  private void pinned(LivingRef target, Id block) {
    LayerPort layers = LayerPort.current();
    if (layers.available()) {
      layers.show(target, LayerSpec.of(ExcavationFidelity.cueId("clod_stuck"))
          .item(AdaptApi.platform().host().items().create(block))
          .forTicks(getConfig().pinTicks));
    }
  }

  private @Nullable LivingRef nextTarget(PlayerRef player, LivingRef hit) {
    double radius = getConfig().ricochetRadius;
    LivingRef best = null;
    double bestDistance = radius * radius;
    for (EntityRef entity : hit.world().nearbyEntities(hit.location().position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && !living.uuid().equals(hit.uuid()) && Digging.hostile(living)
          && canDamageTarget(player, living)) {
        double distance = living.location().distanceSquared(hit.location());
        if (distance <= bestDistance) {
          best = living;
          bestDistance = distance;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Clods hit like loaded shots: more punch, then a pinning slow, then a ricochet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage share every loaded clod deals.", impact = "Higher values make clods hit harder.")
    double forceBonus = 0.25D;
    @ConfigDoc(value = "Ticks of slowness a clod pins its target with from level 2.", impact = "Higher values hold targets longer.")
    int pinTicks = 40;
    @ConfigDoc(value = "Slowness amplifier of the pin.", impact = "Higher values slow pinned mobs more.")
    int pinAmplifier = 1;
    @ConfigDoc(value = "Share of the clod's damage the level 3 ricochet deals to the next hostile.", impact = "Higher values make the bounce hit harder.")
    double ricochetShare = 0.5D;
    @ConfigDoc(value = "Blocks the ricochet looks for its next hostile.", impact = "Higher values bounce farther.")
    double ricochetRadius = 6D;
  }
}
