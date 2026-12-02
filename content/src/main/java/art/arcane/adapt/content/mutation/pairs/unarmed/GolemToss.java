package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldEnd;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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
  private static final double REACH = 4.0D;
  private final Map<UUID, Long> tossed = new ConcurrentHashMap<>();
  private final Map<UUID, Hold> carried = new ConcurrentHashMap<>();
  private Subscription tossKey = Subscription.NONE;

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
    if (player.isSneaking() && BindingRoute.vanilla(player, UnarmedDeclarations.GOLEM_TOSS)) {
      pickUp(player, e.clicked());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking() && BindingRoute.vanilla(e.player(), UnarmedDeclarations.GOLEM_TOSS)) {
      hurl(e.player());
    }
  }

  @Override
  protected void onRuntimeActivated() {
    tossKey = BindingRoute.hold(this, UnarmedDeclarations.GOLEM_TOSS, this::aimed, this::hurl);
  }

  @Override
  public void unregister() {
    tossKey.cancel();
    super.unregister();
  }

  private void aimed(PlayerRef player) {
    Loc eye = player.eyeLocation();
    EntityRef golem = player.world().rayTraceEntity(eye.position(), eye.direction(), REACH, 0.3D,
        (EntityRef entity) -> UnarmedGolems.of(entity).isPresent());
    if (golem != null) {
      pickUp(player, golem);
    }
  }

  private void pickUp(PlayerRef player, EntityRef clicked) {
    if (!UnarmedKit.emptyHanded(player) || getActiveLevel(player) <= 0) {
      return;
    }
    Optional<GolemHandle> golem = UnarmedGolems.of(clicked);
    if (golem.isPresent() && player.uuid().equals(golem.get().owner())
        && (golem.get().body() == GolemBody.COPPER || golem.get().body() == GolemBody.FROST)) {
      fire(player, null, player.location(), false, golem.get());
    }
  }

  private void hurl(PlayerRef player) {
    Hold hold = carried.remove(player.uuid());
    if (hold != null && hold.active()) {
      Vec3 look = player.location().direction().normalize();
      hold.release(look.multiply(getConfig().force).withY(getConfig().upward));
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
    double damage = byLevel(getConfig().damageByLevel, use.level());
    if (HoldPort.current().available()) {
      Optional<Hold> hold = HoldPort.current().begin(player, body, HoldSpec.builder(Double.MAX_VALUE)
          .breakFree(HoldSpec.BreakFree.NEVER)
          .maxTicks(getConfig().maxFlightTicks * 4)
          .onEnd((HoldEnd end) -> tossed.put(body.uuid(), System.currentTimeMillis() + getConfig().safeMillis))
          .onImpact((HoldImpact impact) -> AdaptApi.scheduler().runEntity(player, () -> struck(player, body, impact, damage)))
          .build());
      if (hold.isPresent()) {
        carried.put(player.uuid(), hold.get());
        UnarmedFx.cue(this, body, UnarmedDeclarations.cue("golem_toss"), FxArgs.builder().text("body", golem.body().name()).build(),
            player, (FxEmitter fx) -> {
            });
        return Outcome.INSTANT;
      }
    }
    Vec3 look = player.location().direction().normalize();
    body.setVelocity(look.multiply(getConfig().force).withY(getConfig().upward));
    tossed.put(body.uuid(), System.currentTimeMillis() + getConfig().safeMillis);
    Flight.follow(body, getConfig().maxFlightTicks, (Flight flight) -> {
      List<LivingRef> hit = UnarmedKit.foes(this, player, body.location(), getConfig().hitRadius, 4);
      for (LivingRef creature : hit) {
        if (!creature.uuid().equals(body.uuid()) && UnarmedGolems.of(creature).isEmpty()) {
          AbilityDamage.deal(creature, damage, player);
          creature.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, 1));
          cue(creature.location().add(0D, 1D, 0D), FxCue.of(UnarmedDeclarations.cue("golem_impact")), FxPriority.COMBAT,
              FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
                  .particle(Particles.SNOWFLAKE, 10, 0.3D, 0.3D, 0.3D, 0.05D, 0D));
          return true;
        }
      }
      return flight.landed();
    });
    return Outcome.INSTANT;
  }

  private void struck(PlayerRef player, MobRef body, HoldImpact impact, double damage) {
    if (!(impact.struck() instanceof LivingRef creature) || creature.uuid().equals(body.uuid())
        || UnarmedGolems.of(creature).isPresent() || !canDamageTarget(player, creature)) {
      return;
    }
    AbilityDamage.deal(creature, damage, player);
    if (!UnarmedFx.timeScale(creature, 0.5D, getConfig().slowTicks)) {
      creature.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, 1));
    }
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
