package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Chronos, first ability: projectiles your shield blocks stop and hang frozen in front of it.
 * Lowering the shield sends them all back the way they came.
 */
public final class HeldVolley extends PairAbility<HeldVolley.Config> {
  private static final int FROZEN_TICKS = 600;
  private final Map<UUID, List<Held>> held = playerState();

  public HeldVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_rod"));
    setInterval(250);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    for (List<Held> shots : held.values()) {
      for (Held shot : shots) {
        ProjectileRef projectile = shot.shot();
        // Disable cancels scheduled work before the final save, so owned shots are let go here and now.
        if (AdaptApi.scheduler().owns(projectile)) {
          drop(projectile);
        } else {
          AdaptApi.scheduler().runEntity(projectile, () -> drop(projectile));
        }
      }
    }
    held.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().mostHeldByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().returnSpeedByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGHEST)
  public void freeze(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef shot) || !(e.entity() instanceof PlayerRef p) || BlockingShields.blocker(this, e) == null
        || getActiveLevel(p) <= 0) {
      return;
    }
    List<Held> shots = held.computeIfAbsent(p.uuid(), (UUID id) -> new ArrayList<>());
    if (shots.size() < byLevel(getConfig().mostHeldByLevel, getActiveLevel(p)) && fire(p, null, p.location(), false, shot)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    List<Held> shots = held.get(e.player().uuid());
    if (shots != null) {
      release(e.player(), shots);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    TemporalFreezeRegistry.thaw(e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef shot = context(ProjectileRef.class);
    PlayerRef p = use.player();
    if (shot == null || !shot.isValid()) {
      return Outcome.MISSED;
    }
    Vec3 incoming = shot.velocity();
    if (TimePort.current().scale(shot, 0.0D, FROZEN_TICKS)) {
      held.computeIfAbsent(p.uuid(), (UUID id) -> new ArrayList<>()).add(new Held(shot, incoming, System.currentTimeMillis()));
      GuardFx.accent(this, shot, BlockingDeclarations.CUE_FREEZE, FxArgs.EMPTY, p);
      AdaptApi.scheduler().runEntity(shot, () -> RangedProjectiles.resend(shot, p), 1L);
      return Outcome.INSTANT;
    }
    shot.setGravity(false);
    TemporalFreezeRegistry.stamp(shot, true);
    // The game discards an arrow left at rest by a cancelled hit, so it stops a tick later, after its bounce.
    AdaptApi.scheduler().runEntity(shot, () -> {
      if (shot.isValid() && held.getOrDefault(p.uuid(), List.of()).stream().anyMatch((Held h) -> h.shot() == shot)) {
        shot.setVelocity(Vec3.ZERO);
        RangedProjectiles.resend(shot, p);
      }
    }, 1L);
    held.computeIfAbsent(p.uuid(), (UUID id) -> new ArrayList<>()).add(new Held(shot, incoming, System.currentTimeMillis()));
    cue(shot.location(), new FxCue(BlockingDeclarations.CUE_HELD_SHOT, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback.particle(Particles.END_ROD, 4, 0, 0.1D, 0.1D, 0.1D, 0D));
    return Outcome.INSTANT;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (Map.Entry<UUID, List<Held>> entry : held.entrySet()) {
      PlayerRef p = AdaptApi.platform().host().player(entry.getKey());
      if (p == null || !p.isOnline()) {
        List<Held> shots = held.remove(entry.getKey());
        if (shots != null) {
          for (Held shot : shots) {
            AdaptApi.scheduler().runEntity(shot.shot(), () -> drop(shot.shot()));
          }
        }
        continue;
      }
      AdaptApi.scheduler().runEntity(p, () -> {
        List<Held> shots = held.get(p.uuid());
        if (shots != null && !shots.isEmpty() && (!p.isBlocking() || now - shots.get(0).at() > getConfig().holdMillis)) {
          release(p, shots);
        }
      });
    }
  }

  private void release(PlayerRef p, List<Held> shots) {
    held.remove(p.uuid());
    double speed = byLevel(getConfig().returnSpeedByLevel, getActiveLevel(p));
    for (Held shot : shots) {
      ProjectileRef projectile = shot.shot();
      AdaptApi.scheduler().runEntity(projectile, () -> {
        if (projectile.isValid()) {
          drop(projectile);
          RangedProjectiles.redirect(projectile, p);
          projectile.setVelocity(shot.incoming().multiply(-speed));
        }
      });
    }
    fx(p.eyeLocation(), FxPriority.COMBAT, FxKind.AESTHETIC, p).sound(Sounds.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.5F, 1.6F);
  }

  /** Lets a held shot go where it hangs: time and gravity back, nothing else changed. */
  private static void drop(ProjectileRef projectile) {
    if (!projectile.isValid()) {
      return;
    }
    TimePort.current().clear(projectile);
    projectile.setGravity(true);
    TemporalFreezeRegistry.unstamp(projectile);
  }

  private record Held(ProjectileRef shot, Vec3 incoming, long at) {
  }

  @ConfigDescription("Projectiles your shield blocks hang frozen before it and fly back when you lower it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most projectiles held at once at levels 1, 2 and 3.", impact = "Higher values hold a bigger volley.")
    int[] mostHeldByLevel = {3, 5, 8};
    @ConfigDoc(value = "Speed the held projectiles return at, as a share of how fast they came, at levels 1, 2 and 3.", impact = "Higher values send them back harder.")
    double[] returnSpeedByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Longest a volley is held before it returns on its own, in milliseconds.", impact = "Higher values let you hold longer.")
    long holdMillis = 10_000L;
  }
}
