package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Golemancy, third ability: a sneaking bare-hand grab picks up your own copper or frost golem and hurls
 * it; it lands on the first creature in its path, hurting and slowing it.
 */
public final class GolemToss extends PairAbility<GolemToss.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Map<UUID, Long> tossed = new ConcurrentHashMap<>();

  public GolemToss(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("snowball"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking() || !UnarmedKit.emptyHanded(player) || getActiveLevel(player) <= 0) {
      return;
    }
    Optional<GolemHandle> golem = UnarmedGolems.of(e.clicked());
    if (golem.isPresent() && player.uuid().equals(golem.get().owner())
        && (golem.get().body() == GolemBody.COPPER || golem.get().body() == GolemBody.FROST)) {
      fire(player, null, player.location(), false, golem.get());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() == DamageCause.FALL) {
      Long until = tossed.get(e.entity().uuid());
      if (until != null && System.currentTimeMillis() <= until) {
        e.setCancelled(true);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    PlayerRef player = use.player();
    if (golem == null) {
      return Outcome.MISSED;
    }
    MobRef body = golem.entity();
    Vec3 look = player.location().direction().normalize();
    body.setVelocity(look.multiply(getConfig().force).withY(getConfig().upward));
    tossed.put(body.uuid(), System.currentTimeMillis() + getConfig().safeMillis);
    double damage = byLevel(getConfig().damageByLevel, use.level());
    Flight.follow(body, getConfig().maxFlightTicks, (Flight flight) -> {
      List<LivingRef> hit = UnarmedKit.foes(this, player, body.location(), getConfig().hitRadius, 4);
      for (LivingRef creature : hit) {
        if (!creature.uuid().equals(body.uuid()) && UnarmedGolems.of(creature).isEmpty()) {
          AbilityDamage.deal(creature, damage, player);
          creature.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, 1));
          fx(creature.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
              .particle(Particles.SNOWFLAKE, 10, 0.3D, 0.3D, 0.3D, 0.05D, 0D);
          return true;
        }
      }
      return flight.landed();
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A sneaking bare-hand grab hurls your own copper or frost golem at the first creature in its path.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage the landing golem deals at levels 1, 2 and 3.", impact = "Higher values hurt the target more.")
    double[] damageByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Hurl force.", impact = "Higher values throw the golem farther.")
    double force = 1.4D;
    @ConfigDoc(value = "Upward part of the hurl.", impact = "Higher values arc the golem higher.")
    double upward = 0.4D;
    @ConfigDoc(value = "Blocks from the flying golem a creature is struck.", impact = "Higher values hit wider.")
    double hitRadius = 1.3D;
    @ConfigDoc(value = "Ticks of Slowness on the struck creature.", impact = "Higher values slow it longer.")
    int slowTicks = 60;
    @ConfigDoc(value = "Time the tossed golem takes no fall damage, in milliseconds.", impact = "Higher values cover longer flights.")
    long safeMillis = 4000L;
    @ConfigDoc(value = "Longest the toss is followed, in ticks.", impact = "Higher values follow longer throws.")
    int maxFlightTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
