package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Unarmed leading Seaborne, first ability: a Grapple grab in water drags the creature under and drains its air. */
public final class DrowningGrip extends PairAbility<DrowningGrip.Config> {
  private static final int AIR_PER_BUBBLE = 30;

  public DrowningGrip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("kelp"));
    requires(art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
    statLore(v, byLevel(getConfig().bubblesByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !player.isInWater() || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef held = UnarmedKit.held(player);
    if (held != null && held.uuid().equals(e.entity().uuid())) {
      fire(player, held, held.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.isInWater()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().holdTicksByLevel, use.level());
    int drain = byLevel(getConfig().bubblesByLevel, use.level()) * AIR_PER_BUBBLE;
    AtomicInteger left = new AtomicInteger(ticks);
    AtomicReference<TaskHandle> handle = new AtomicReference<>();
    handle.set(AdaptApi.scheduler().repeatEntity(target, () -> {
      int tick = left.decrementAndGet();
      if (!target.isValid() || target.isDead() || tick < 0) {
        TaskHandle running = handle.get();
        if (running != null) {
          running.cancel();
        }
        return;
      }
      Vec3 velocity = target.velocity();
      if (HoldPort.current().holding(target).isEmpty() && velocity.y() > -getConfig().sinkSpeed) {
        target.setVelocity(new Vec3(velocity.x(), -getConfig().sinkSpeed, velocity.z()));
      }
      if ((ticks - tick) % 20 == 0) {
        target.setRemainingAir(Math.max(-20, target.remainingAir() - drain));
      }
    }, 1L, 1L, null));
    UnarmedFx.cue(this, target, UnarmedDeclarations.cue("drowning"),
        FxArgs.builder().integer("ticks", ticks).integer("bubbles", byLevel(getConfig().bubblesByLevel, use.level())).build(),
        use.player(), (FxEmitter fx) -> fx.particle(Particles.BUBBLE, 12, 0.3D, 1.4D, 0.3D, 0.05D, 0D));
    return Outcome.lasting(target, ticks);
  }

  @ConfigDescription("A Grapple grab in water drags the creature under and drains its air while you hold it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the creature is held under at levels 1, 2 and 3.", impact = "Higher values drown it longer.")
    int[] holdTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Bubbles of air it loses each second at levels 1, 2 and 3.", impact = "Higher values drown it faster.")
    int[] bubblesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Downward speed it is held at.", impact = "Higher values pull it down faster.")
    double sinkSpeed = 0.15D;
  }
}
