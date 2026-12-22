package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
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
import java.util.Optional;

/**
 * Brewing leading Chronos, second ability: every splash you brewed breaks again at the same spot two seconds later.
 * The echo is applied directly, never posted as a splash, so it cannot echo again or trigger another splash ability.
 * Lasting effects come back at a share of their length, Healing and Harming at a share of their strength. A ring marks
 * the spot for the last second before it lands.
 */
public final class EchoSplash extends PairAbility<EchoSplash.Config> {
  private static final Id MAGIC = Id.minecraft("magic");
  private static final double HEAL_PER_LEVEL = 4D;
  private static final double HARM_PER_LEVEL = 6D;
  private static final int MAX_LEVEL_SHIFT = 4;

  public EchoSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().echoByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().instantByLevel, level), 0), 2);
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
    double lastingShare = byLevel(getConfig().echoByLevel, use.level());
    double instantShare = byLevel(getConfig().instantByLevel, use.level());
    List<EffectInstance> lasting = new ArrayList<>();
    List<EffectInstance> instants = new ArrayList<>();
    for (EffectInstance effect : e.effects()) {
      if (Brews.instant(effect.type())) {
        instants.add(effect);
      } else if (!effect.isInfinite()) {
        lasting.add(Brews.stretched(effect, lastingShare));
      }
    }
    if (lasting.isEmpty() && instants.isEmpty()) {
      return Outcome.MISSED;
    }
    Loc at = e.potion().location();
    PlayerRef player = use.player();
    double radius = getConfig().radius;
    int delay = getConfig().delayTicks;
    Optional<Anchor> ghost = AnchorPort.current().place(at, new AnchorSpec(getId(), e.potion().uuid().toString(),
        new FxCue(BrewingDeclarations.Cues.ECHO_GHOST, FxArgs.builder().number("radius", radius).integer("delay", delay).build()),
        delay + 10, false));
    int warn = Math.min(delay, getConfig().telegraphTicks);
    AdaptApi.scheduler().runAt(at, () -> telegraph(player, at, radius, warn), delay - warn);
    AdaptApi.scheduler().runAt(at, () -> {
      land(player, at, radius, lasting, instants, instantShare);
      ghost.ifPresent((Anchor anchor) -> anchor.update(FxArgs.builder().number("radius", radius).flag("echo", true)
          .integer("delay", delay).build()));
    }, delay);
    return Outcome.QUIET;
  }

  private void telegraph(PlayerRef player, Loc at, double radius, int ticks) {
    cue(at, new FxCue(BrewingDeclarations.Cues.ECHO_SPLASH, FxArgs.builder().number("radius", radius).integer("ticks", ticks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .ring(Particles.REVERSE_PORTAL, radius, 24, 0.1D)
            .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.5F, 1.2F));
  }

  private void land(PlayerRef thrower, Loc at, double radius, List<EffectInstance> lasting, List<EffectInstance> instants,
                    double instantShare) {
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, 2D, radius)) {
      if (!(entity instanceof LivingRef living) || !living.isValid() || living.isDead() || living.location().distance(at) > radius) {
        continue;
      }
      boolean self = living.uuid().equals(thrower.uuid());
      if (self) {
        List<EffectInstance> helpful = new ArrayList<>();
        for (EffectInstance effect : lasting) {
          if (!Brews.harmful(effect.type())) {
            helpful.add(effect);
          }
        }
        Brews.apply(thrower, helpful, thrower);
      } else {
        Brews.dose(this, thrower, living, lasting);
      }
      for (EffectInstance effect : instants) {
        instant(thrower, living, effect, instantShare, self);
      }
    }
  }

  private void instant(PlayerRef thrower, LivingRef target, EffectInstance effect, double share, boolean self) {
    double scale = 1 << Math.min(MAX_LEVEL_SHIFT, effect.amplifier());
    if (Brews.INSTANT_HEALTH.equals(effect.type())) {
      target.heal(HEAL_PER_LEVEL * scale * share);
    } else if (Brews.INSTANT_DAMAGE.equals(effect.type()) && !self && canDamageTarget(thrower, target)) {
      target.damage(HARM_PER_LEVEL * scale * share, MAGIC, thrower);
    }
  }

  @ConfigDescription("Your splash brews break a second time at the same spot two seconds later.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a lasting effect's length the echo gives at levels 1, 2 and 3.", impact = "Higher values make the echo last longer.")
    double[] echoByLevel = {0.66D, 0.85D, 1D};
    @ConfigDoc(value = "Share of Healing's and Harming's strength the echo gives at levels 1, 2 and 3.", impact = "Higher values make the echo heal and hurt more.")
    double[] instantByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Radius of the echo in blocks.", impact = "Higher values catch more creatures.")
    double radius = 4D;
    @ConfigDoc(value = "Ticks between the splash and its echo.", impact = "Higher values give players longer to step out.")
    int delayTicks = 40;
    @ConfigDoc(value = "Ticks before the echo that its ring is shown.", impact = "Higher values warn players earlier.")
    int telegraphTicks = 20;
  }
}
