package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Brewing leading Blocking, second ability: a lingering brew of yours thrown at your own feet keeps working at its
 * full size while you hold Bastion Stance in it. The platform has no way to stop a cloud shrinking, so while the stance
 * holds the cloud's effects are given at its starting radius each second.
 */
public final class PlantedCloud extends PairAbility<PlantedCloud.Config> {
  private final CloudFields clouds = new CloudFields();
  private static final int PULSE_TICKS = 20;
  private static final double FULL_RADIUS = 3D;
  private static final double FEET = 3D;
  private static final double LINGERING_SHARE = 0.25D;

  public PlantedCloud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower == null || getActiveLevel(thrower) <= 0 || !thrower.location().sameWorld(e.cloud().location())
        || thrower.location().distance(e.cloud().location()) > FEET) {
      return;
    }
    fire(thrower, null, e.cloud().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    LingeringPotionSplashEvent e = context(LingeringPotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(e.item())) {
      effects.add(Brews.stretched(effect, LINGERING_SHARE));
    }
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    EntityRef cloud = e.cloud();
    Loc center = cloud.location();
    AtomicInteger pulses = new AtomicInteger((int) (byLevel(getConfig().holdMillisByLevel, use.level()) / 50L / PULSE_TICKS));
    clouds.open(center, FULL_RADIUS, (int) (byLevel(getConfig().holdMillisByLevel, use.level()) / 50L), Rgb.of(0xA070C0),
        false);
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatAt(center, () -> {
      boolean held = holding(player, center);
      if (pulses.get() <= 0 || (!held && !cloud.isValid())) {
        task.get().cancel();
        return;
      }
      if (!held) {
        return;
      }
      pulses.decrementAndGet();
      for (EntityRef entity : center.world().nearbyEntities(center.position(), FULL_RADIUS, 1.5D, FULL_RADIUS)) {
        if (entity instanceof LivingRef living && living.location().distance(center) <= FULL_RADIUS + 0.5D) {
          for (EffectInstance effect : effects) {
            Brews.give(living, effect);
          }
        }
      }
      cue(center.add(0D, 0.3D, 0D), new FxCue(BrewingDeclarations.Cues.CLOUD_DOSE,
              FxArgs.builder().number("radius", FULL_RADIUS).integer("left", Math.max(0, pulses.get())).build()),
          FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> GearRigs.crown(this, center, FULL_RADIUS * 0.9D, FULL_RADIUS, 0.5D,
              GearRigs.WITCH, 12, FxKind.AESTHETIC, player, GearRigs.FALLBACK));
    }, PULSE_TICKS, PULSE_TICKS));
    return Outcome.INSTANT;
  }

  private boolean holding(PlayerRef player, Loc center) {
    return player.isOnline() && player.isBlocking() && player.isSneaking() && BlockingShields.held(this, player)
        && player.location().sameWorld(center) && player.location().distance(center) <= FULL_RADIUS;
  }

  @ConfigDescription("A lingering brew of yours at your feet stays full size while you hold Bastion Stance in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest the cloud is held at full size at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold the cloud longer.")
    long[] holdMillisByLevel = {10_000L, 15_000L, 20_000L};
  }
}
