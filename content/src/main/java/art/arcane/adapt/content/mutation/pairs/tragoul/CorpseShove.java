package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** TragOul leading Kinetics, second ability: Corpse Explosion throws the mobs it hits away from the corpse. */
public final class CorpseShove extends PairAbility<CorpseShove.Config> {
  private final NovaBursts bursts = new NovaBursts();

  public CorpseShove(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("piston"));
    requires(TragoulCorpseExplosion.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer != null && getActiveLevel(killer) > 0) {
      bursts.killed(killer, e.entity().location());
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef victim = NovaBursts.novaVictim(e, player);
    Loc corpse = victim == null ? null : bursts.corpse(player);
    if (corpse != null && corpse.sameWorld(victim.location())) {
      fire(player, victim, corpse, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    Loc corpse = use.at();
    if (victim == null || corpse == null || victim.isDead()) {
      return Outcome.MISSED;
    }
    Loc at = victim.location();
    double dx = at.x() - corpse.x();
    double dz = at.z() - corpse.z();
    double length = Math.sqrt((dx * dx) + (dz * dz));
    if (length < 0.05D) {
      double angle = Math.toRadians(at.yaw());
      dx = -Math.sin(angle);
      dz = Math.cos(angle);
      length = 1D;
    }
    double speed = byLevel(getConfig().blocksByLevel, use.level()) * getConfig().speedPerBlock;
    Vec3 push = new Vec3((dx / length) * speed, getConfig().lift, (dz / length) * speed);
    AdaptApi.scheduler().runEntity(victim, () -> {
      if (victim.isValid() && !victim.isDead()) {
        victim.setVelocity(push);
      }
    }, 1);
    if (!TragoulCues.shock(corpse, Math.sqrt(corpse.distanceSquared(at)) + 0.5D, speed, use.player())) {
      fx(at.add(0, 0.3D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.CLOUD, 4, 0.2D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Corpse Explosion throws the mobs it hits outward from the corpse.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks each mob is thrown at levels 1, 2 and 3.", impact = "Higher values throw mobs further.")
    double[] blocksByLevel = {3D, 4D, 6D};
    @ConfigDoc(value = "Horizontal speed given for each block of throw.", impact = "Higher values throw harder for the same distance setting.")
    double speedPerBlock = 0.3D;
    @ConfigDoc(value = "Upward speed given with the throw.", impact = "Higher values lift mobs off the ground more.")
    double lift = 0.35D;
  }
}
