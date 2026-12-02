package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Nether leading Unarmed, third ability: a ghast fireball you punch back flies faster and bursts harder. */
public final class HellfireVolley extends PairAbility<HellfireVolley.Config> {
  private final Map<UUID, Volley> volleys = new ConcurrentHashMap<>();

  public HellfireVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().speedByLevel, level), 2), 1);
    statLore(v, "x" + Format.f(byLevel(getConfig().blastByLevel, level), 2), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!NetherKit.ghastFireball(e.entity()) || !(e.damager() instanceof PlayerRef player)
        || !player.inventory().mainHand().isEmpty() || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.entity().location(), false, e.entity());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityExplodeEvent e) {
    Volley volley = volleys.isEmpty() ? null : volleys.remove(e.entity().uuid());
    if (volley == null || e.isCancelled() || !volley.puncher().isOnline()) {
      return;
    }
    double extra = getConfig().baseBlastDamage * (volley.blast() - 1D);
    double radius = getConfig().blastRadius;
    Loc at = e.location();
    for (EntityRef nearby : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (nearby instanceof LivingRef living && !living.uuid().equals(volley.puncher().uuid()) && !living.isDead()
          && canDamageTarget(volley.puncher(), living)) {
        AdaptApi.scheduler().runEntity(living, () -> AbilityDamage.deal(living, extra, volley.puncher()));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (!volleys.isEmpty() && e.cause() != EntityRemoveEvent.Cause.UNLOAD) {
      AdaptApi.scheduler().runEntity(e.entity(), () -> volleys.remove(e.entity().uuid()), 1);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef fireball = context(EntityRef.class);
    if (fireball == null) {
      return Outcome.MISSED;
    }
    double speed = byLevel(getConfig().speedByLevel, use.level());
    volleys.put(fireball.uuid(), new Volley(use.player(), byLevel(getConfig().blastByLevel, use.level())));
    AdaptApi.scheduler().runEntity(fireball, () -> fireball.setVelocity(fireball.velocity().multiply(speed)), 1);
    FxAttach trail = Fx.attach(this, fireball, new FxCue(NetherDeclarations.Cues.HELLFIRE_VOLLEY, FxArgs.builder()
        .number("speed", speed).build()), FxKind.AESTHETIC, use.player());
    if (!trail.active()) {
      fx(fireball.location(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.FLAME, 10, 0.4D);
    }
    return Outcome.INSTANT;
  }

  private record Volley(PlayerRef puncher, double blast) {
  }

  @ConfigDescription("Ghast fireballs you punch back fly faster and burst harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed multiplier of a punched fireball, at levels 1, 2 and 3.", impact = "Higher values send it back faster.")
    double[] speedByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Blast multiplier of a punched fireball, at levels 1, 2 and 3.", impact = "Higher values burst harder.")
    double[] blastByLevel = {1.25D, 1.5D, 1.75D};
    @ConfigDoc(value = "Damage a plain ghast fireball blast deals, the base the multiplier scales.", impact = "Higher values make the extra burst hurt more.")
    double baseBlastDamage = 6D;
    @ConfigDoc(value = "Radius the extra burst reaches, in blocks.", impact = "Higher values hit more around the blast.")
    double blastRadius = 3D;
  }
}
