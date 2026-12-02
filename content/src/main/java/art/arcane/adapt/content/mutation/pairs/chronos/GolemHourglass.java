package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Golemancy, third ability: a hit that would shatter one of your golems near you leaves it at low
 * health instead and slows its attacker, as Hourglass Guard does for you. Each golem can be saved once per cooldown.
 */
public final class GolemHourglass extends PairAbility<GolemHourglass.Config> {
  private final Map<UUID, Long> readyAt = new ConcurrentHashMap<>();

  public GolemHourglass(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("totem_of_undying"));
  }

  private static final Id ANCHORS = Id.adapt("chronos/golem_hourglass");

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef golem) || golem.health() - e.finalDamage() > 0D) {
      return;
    }
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    UUID ownerId = registry.isEmpty() ? null : registry.get().ownerOf(golem).orElse(null);
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null || getActiveLevel(owner) <= 0 || !owner.location().sameWorld(golem.location())
        || owner.location().distanceSquared(golem.location()) > getConfig().radius * getConfig().radius
        || readyAt.getOrDefault(golem.uuid(), 0L) > System.currentTimeMillis()) {
      return;
    }
    fire(owner, null, golem.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef golem)) {
      return Outcome.MISSED;
    }
    readyAt.entrySet().removeIf((Map.Entry<UUID, Long> entry) -> entry.getValue() <= System.currentTimeMillis());
    readyAt.put(golem.uuid(), System.currentTimeMillis() + byLevel(getConfig().golemCooldownMillisByLevel, use.level()));
    e.setCancelled(true);
    golem.setHealth(Math.min(golem.maxHealth(), Math.max(1D, getConfig().survivalHealth)));
    golem.setNoDamageTicks(Math.max(golem.noDamageTicks(), getConfig().invulnerabilityTicks));
    LivingRef attacker = GuardKit.attacker(e);
    if (attacker != null && !(attacker instanceof PlayerRef)) {
      AdaptApi.scheduler().runEntity(attacker, () -> {
        if (!ChronosTime.slow(attacker, getConfig().slowTicks, getConfig().slowAmplifier)) {
          attacker.addEffect(EffectInstance.of(ChronosHourglassGuard.SLOWNESS, getConfig().slowTicks,
              getConfig().slowAmplifier).withAmbient(true).withParticles(false).withIcon(false));
        }
        ChronosHourglassGuard.slowFx(this, attacker, use.player());
      });
    }
    ChronosHourglassGuard.saveFx(this, use.player());
    if (AnchorPort.current().available()) {
      AnchorPort.current().place(golem.location().add(0D, golem.height() + 0.6D, 0D), new AnchorSpec(ANCHORS,
          golem.uuid().toString(), FxCue.of(ChronosCues.HOURGLASS), Math.max(1, getConfig().invulnerabilityTicks), false));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A killing blow on your golem leaves it at low health and slows the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time before the same golem can be saved again at levels 1, 2 and 3, in milliseconds.", impact = "Higher values make each golem's save rarer.")
    long[] golemCooldownMillisByLevel = {180_000L, 120_000L, 90_000L};
    @ConfigDoc(value = "How close to you the golem must be, in blocks.", impact = "Higher values protect golems farther away.")
    double radius = 24D;
    @ConfigDoc(value = "Health the golem is left with.", impact = "Higher values leave the golem sturdier after a save.")
    double survivalHealth = 4D;
    @ConfigDoc(value = "Ticks the golem cannot be hurt after a save.", impact = "Higher values give it more time to recover.")
    int invulnerabilityTicks = 40;
    @ConfigDoc(value = "Ticks of slowness on the attacker.", impact = "Higher values keep the attacker slow longer.")
    int slowTicks = 50;
    @ConfigDoc(value = "Slowness amplifier on the attacker.", impact = "Higher values slow it more.")
    int slowAmplifier = 2;
  }
}
