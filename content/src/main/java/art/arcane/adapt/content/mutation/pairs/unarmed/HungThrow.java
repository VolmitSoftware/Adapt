package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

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
    UnarmedFx.cue(this, target, UnarmedDeclarations.cue("hung"), FxArgs.builder().integer("ticks", ticks).build(),
        use.player(), (FxEmitter fx) -> {
          Looks.waveRig(this, target.location().add(0D, target.height() / 2D, 0D), 0.8D, 0.8D, 14, Rgb.of(0xE8C878), FxKind.AESTHETIC,
              use.player());
          fx.sound(Sounds.BLOCK_BELL_RESONATE, 0.6F, 1.6F);
        });
    if (UnarmedFx.timeScale(target, 0D, ticks)) {
      return Outcome.lasting(target, ticks);
    }
    boolean gravity = target.hasGravity();
    target.setGravity(false);
    target.setVelocity(Vec3.ZERO);
    AtomicInteger left = new AtomicInteger(ticks);
    AtomicReference<TaskHandle> handle = new AtomicReference<>();
    handle.set(AdaptApi.scheduler().repeatEntity(target, () -> {
      if (!target.isValid() || target.isDead() || left.decrementAndGet() <= 0) {
        target.setGravity(gravity);
        TaskHandle running = handle.get();
        if (running != null) {
          running.cancel();
        }
        return;
      }
      target.setVelocity(Vec3.ZERO);
    }, 1L, 1L, () -> target.setGravity(gravity)));
    return Outcome.lasting(target, ticks);
  }

  @ConfigDescription("A creature thrown with Grapple hangs in stasis at the top of its arc, then drops.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the creature hangs at levels 1, 2 and 3.", impact = "Higher values give more time to punch it.")
    int[] holdTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Longest a thrown creature is watched for the top of its arc, in ticks.", impact = "Higher values catch longer throws.")
    int maxFlightTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{14_000L, 12_000L, 10_000L};
    }
  }
}
