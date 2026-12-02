package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Unarmed leading Agility, first ability: a Battering Charge hit springs you back off the target, up and away. */
public final class ReboundCharge extends PairAbility<ReboundCharge.Config> {
  private final Map<UUID, Long> softLandings = new ConcurrentHashMap<>();

  public ReboundCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_ball"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reboundByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.damager() instanceof PlayerRef player && e.entity() instanceof LivingRef victim
        && UnarmedKit.sprintPunch(player) && getActiveLevel(player) > 0) {
      fire(player, victim, victim.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() == DamageCause.FALL && e.entity() instanceof PlayerRef player) {
      Long until = softLandings.remove(player.uuid());
      if (until != null && System.currentTimeMillis() <= until) {
        e.setCancelled(true);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double speed = byLevel(getConfig().reboundByLevel, use.level()) * getConfig().speedPerBlock;
    if (!UnarmedFx.impulse(player, UnarmedDeclarations.REBOUND, speed, getConfig().lift)) {
      Vec3 back = UnarmedKit.flatLook(player).multiply(-speed);
      player.setVelocity(new Vec3(back.x(), getConfig().lift, back.z()));
    }
    softLandings.put(player.uuid(), System.currentTimeMillis() + getConfig().softLandingMillis);
    cue(player.location(), new FxCue(UnarmedDeclarations.cue("rebound"),
        UnarmedFx.facing(FxArgs.builder(), UnarmedKit.flatLook(player).multiply(-1D), 120D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.CLOUD, 8, 0.3D, 0.1D, 0.3D, 0.05D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Battering Charge hit springs you back off the target, up and away, with no fall damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks you spring back at levels 1, 2 and 3.", impact = "Higher values put more room between you.")
    double[] reboundByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Launch speed per block of rebound.", impact = "Higher values throw you farther per block.")
    double speedPerBlock = 0.3D;
    @ConfigDoc(value = "Upward speed of the rebound.", impact = "Higher values lift you higher.")
    double lift = 0.55D;
    @ConfigDoc(value = "Time after the rebound a fall does no damage, in milliseconds.", impact = "Higher values cover longer falls.")
    long softLandingMillis = 3000L;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
