package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Unarmed leading Chronos, second ability: a creature thrown with Grapple hangs in stasis at the top of its arc. */
public final class HungThrow extends HurlAbility<HungThrow.Config> {
  public HungThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (flight.landed()) {
        return true;
      }
      if (!flight.apex()) {
        return false;
      }
      fire(player, target, target.location(), false);
      return true;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().holdTicksByLevel, use.level());
    UnarmedFx.cue(this, target, UnarmedDeclarations.cue("hung"), FxArgs.builder().integer("ticks", ticks + 8)
            .integer("hold", ticks).number("height", target.height()).build(), use.player(), (FxEmitter fx) -> {
          Looks.waveRig(this, target.location().add(0D, target.height() / 2D, 0D), 0.8D, 0.8D, ticks, Rgb.of(0xE8C878),
              FxKind.AESTHETIC, use.player());
          fx.sound(Sounds.BLOCK_BELL_RESONATE, 0.6F, 1.6F);
        });
    PackScene stasis = PackScene.open(this, target.location().add(0D, target.height() / 2D, 0D), 48D, ticks + 4,
        FxKind.AESTHETIC, use.player(), 1D);
    if (stasis != null) {
      double size = Math.max(1D, target.height() * 1.2D);
      stasis.part(PackLook.STASIS, null, Vec3.ZERO, new Vec3(size, size, size), Quat.IDENTITY, 0D);
      stasis.show();
      stasis.later(ticks, () -> stasis.end(4, 1D));
    }
    if (UnarmedFx.timeScale(target, 0D, ticks)) {
      return Outcome.lasting(target, ticks);
    }
    if (target instanceof PlayerRef) {
      hang(target, ticks, null);
      return Outcome.lasting(target, ticks);
    }
    TemporalFreezeRegistry.Lease lease = TemporalFreezeRegistry.acquire(target);
    TemporalFreezeRegistry.stamp(target, lease);
    target.setGravity(false);
    hang(target, ticks, lease);
    return Outcome.lasting(target, ticks);
  }

  /**
   * Holds the creature still for {@code ticks}. A player is only held by its velocity: gravity a player loses is saved
   * with them if they leave mid-hang. A mob's gravity comes back through its lease, or from the stamp when it was
   * saved mid-hang and loads again.
   */
  private static void hang(LivingRef target, int ticks, @Nullable TemporalFreezeRegistry.Lease lease) {
    target.setVelocity(Vec3.ZERO);
    AtomicInteger left = new AtomicInteger(ticks);
    AtomicReference<TaskHandle> handle = new AtomicReference<>();
    handle.set(AdaptApi.scheduler().repeatEntity(target, () -> {
      if (!target.isValid() || target.isDead() || left.decrementAndGet() <= 0) {
        if (lease != null) {
          TemporalFreezeRegistry.release(target, lease, Vec3.ZERO);
        }
        TaskHandle running = handle.get();
        if (running != null) {
          running.cancel();
        }
        return;
      }
      target.setVelocity(Vec3.ZERO);
    }, 1L, 1L, () -> {
      if (lease != null) {
        TemporalFreezeRegistry.forget(target.uuid());
      }
    }));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    TemporalFreezeRegistry.thaw(e);
  }

  @ConfigDescription("A creature thrown with Grapple hangs in stasis at the top of its arc, then drops.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the creature hangs at levels 1, 2 and 3.", impact = "Higher values give more time to punch it.")
    int[] holdTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Longest a thrown creature is watched for the top of its arc, in ticks.", impact = "Higher values catch longer throws.")
    int maxFlightTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8000L, 6000L};
    }
  }
}
