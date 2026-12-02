package art.arcane.adapt.content.mutation.pairs.brewing;

import java.util.Optional;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.Anchor;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/**
 * Brewing leading Chronos, second ability: your splash brew splashes again at the same spot a moment later, the way
 * Temporal Echo replays a shot, weaker than the first. Only lasting effects echo; Healing and Harming land once.
 */
public final class EchoSplash extends PairAbility<EchoSplash.Config> {
  private static final double RADIUS = 4D;

  public EchoSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().echoByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().delayTicks * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0) {
      fire(thrower, null, e.potion().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    List<EffectInstance> echo = new ArrayList<>();
    for (EffectInstance effect : e.effects()) {
      if (!effect.isInfinite() && !Brews.instant(effect.type())) {
        echo.add(Brews.stretched(effect, byLevel(getConfig().echoByLevel, use.level())));
      }
    }
    if (echo.isEmpty()) {
      return Outcome.MISSED;
    }
    Loc at = e.potion().location();
    PlayerRef player = use.player();
    Optional<Anchor> ghost = AnchorPort.current().place(at, new AnchorSpec(getId(), e.potion().uuid().toString(),
        new FxCue(BrewingDeclarations.Cues.ECHO_GHOST, FxArgs.builder().number("radius", RADIUS).integer("delay", getConfig().delayTicks).build()),
        getConfig().delayTicks + 10, false));
    AdaptApi.scheduler().runAt(at, () -> {
      for (EntityRef entity : at.world().nearbyEntities(at.position(), RADIUS, 2D, RADIUS)) {
        if (entity instanceof LivingRef living && living.location().distance(at) <= RADIUS) {
          for (EffectInstance effect : echo) {
            Brews.give(living, effect);
          }
        }
      }
      if (ghost.isPresent()) {
        ghost.get().update(FxArgs.builder().number("radius", RADIUS).flag("echo", true).integer("delay", getConfig().delayTicks).build());
      } else {
        fx(at, FxPriority.TRANSITION, FxKind.AESTHETIC, player).particle(Particles.REVERSE_PORTAL, 16, 1D, 0.5D, 1D, 0.05D, 0D);
      }
    }, getConfig().delayTicks);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your splash brews splash a second, weaker time at the same spot a moment later.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the potion's length the echo gives at levels 1, 2 and 3.", impact = "Higher values make the echo stronger.")
    double[] echoByLevel = {0.33D, 0.5D, 0.66D};
    @ConfigDoc(value = "Ticks between the splash and its echo.", impact = "Higher values delay the echo.")
    int delayTicks = 40;
  }
}
