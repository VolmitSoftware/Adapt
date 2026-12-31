package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Unarmed leading Chronos, first ability: every combo punch lands again a second later as a Temporal Echo, which
 * slows the target and keeps the chain alive.
 */
public final class EchoKnuckles extends PairAbility<EchoKnuckles.Config> {
  private static final double ECHO_TICK_RATE = 0.85D;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public EchoKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
    requires(art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().echoShareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef victim) || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player)) {
      return;
    }
    int stacks = UnarmedKit.stacks(player);
    if (stacks > 0 && stacks % Math.max(1, getConfig().everyPunches) == 0 && e.damage() > 0D
        && TargetRules.harmable(this, player, victim) && !Mutations.farmed(player, victim)) {
      fire(player, victim, victim.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    LivingRef victim = use.target();
    PlayerRef player = use.player();
    if (hit == null || victim == null) {
      return Outcome.MISSED;
    }
    double echo = hit.damage() * byLevel(getConfig().echoShareByLevel, use.level());
    boolean scheduled = AdaptApi.scheduler().runEntity(victim, () -> {
      if (!victim.isValid() || victim.isDead() || !player.isOnline() || player.isDead() || getActiveLevel(player) <= 0
          || !player.location().sameWorld(victim.location()) || !TargetRules.harmable(this, player, victim)) {
        return;
      }
      AbilityDamage.deal(victim, echo, player);
      if (!UnarmedFx.timeScale(victim, ECHO_TICK_RATE, getConfig().slowTicks)) {
        victim.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, 0));
      }
      Loc struck = victim.location().add(0D, 1D, 0D);
      cue(struck, new FxCue(UnarmedDeclarations.cue("echo"), UnarmedFx.offset(FxArgs.builder(), struck,
          player.location().add(0D, 1.2D, 0D)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx
          .particle(Particles.REVERSE_PORTAL, 10, 0.2D, 0.4D, 0.2D, 0.05D, 0D));
      AdaptApi.scheduler().runEntity(player, () -> UnarmedKit.holdCombo(player));
    }, getConfig().delayTicks);
    return scheduled ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Every combo punch lands again a second later for part of its damage, slowing the target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the punch's damage the echo deals at levels 1, 2 and 3.", impact = "Higher values make the echo hit harder.")
    double[] echoShareByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Every how many combo stacks a punch echoes.", impact = "Lower values echo more often.")
    int everyPunches = 1;
    @ConfigDoc(value = "Ticks after the punch the echo lands.", impact = "Higher values delay the echo.")
    int delayTicks = 20;
    @ConfigDoc(value = "Ticks of Slowness the echo adds, as Aberrant Touch does.", impact = "Higher values slow the target longer.")
    int slowTicks = 40;
  }
}
