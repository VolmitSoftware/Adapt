package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Unarmed leading Excavation, second ability: a mob thrown onto soft ground sinks in and is stuck for a moment. */
public final class PlantedThrow extends HurlAbility<PlantedThrow.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public PlantedThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (!flight.landed()) {
        return false;
      }
      BlockRef ground = target.world().blockAt(target.location()).relative(BlockFace.DOWN);
      if (ExcavationSoftFall.isSoftGround(ground.type())) {
        fire(player, target, target.location(), false);
      }
      return true;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().rootTicksByLevel, use.level());
    BlockRef ground = target.world().blockAt(target.location()).relative(BlockFace.DOWN);
    if (!bed(target, ticks)) {
      root(target, ticks);
    }
    UnarmedFx.cue(this, target, UnarmedDeclarations.cue("planted"),
        FxArgs.builder().id("block", ground.type()).integer("ticks", ticks).build(), use.player(),
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(ground.state()), 16, 0.4D, 0.1D, 0.4D, 0.1D, 0D));
    return Outcome.lasting(target, ticks);
  }

  private boolean bed(LivingRef target, int ticks) {
    if (!HoldPort.current().available()) {
      return false;
    }
    Loc sunk = target.location().add(0D, -getConfig().sinkDepth, 0D);
    HoldSpec spec = HoldSpec.builder(Double.MAX_VALUE).breakFree(HoldSpec.BreakFree.NEVER).maxTicks(ticks).build();
    return HoldPort.current().beginFixed(target, sunk, spec).isPresent();
  }

  private void root(LivingRef target, int ticks) {
    target.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().slowAmplifier));
    AtomicInteger left = new AtomicInteger(ticks);
    AtomicReference<TaskHandle> handle = new AtomicReference<>();
    handle.set(AdaptApi.scheduler().repeatEntity(target, () -> {
      if (!target.isValid() || target.isDead() || left.decrementAndGet() < 0) {
        TaskHandle running = handle.get();
        if (running != null) {
          running.cancel();
        }
        return;
      }
      Vec3 velocity = target.velocity();
      target.setVelocity(new Vec3(0D, Math.min(0D, velocity.y()), 0D));
    }, 1L, 1L, null));
  }

  @ConfigDescription("A mob thrown with Grapple onto soft ground sinks in and is stuck for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the mob stays rooted at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    int[] rootTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Slowness amplifier while rooted.", impact = "Higher values hold it more firmly.")
    int slowAmplifier = 6;
    @ConfigDoc(value = "Longest a thrown mob is watched for its landing, in ticks.", impact = "Higher values catch longer throws.")
    int maxFlightTicks = 60;
    @ConfigDoc(value = "Blocks the mob is sunk into the ground while bedded.", impact = "Higher values bury it deeper.")
    double sinkDepth = 0.5D;
  }
}
