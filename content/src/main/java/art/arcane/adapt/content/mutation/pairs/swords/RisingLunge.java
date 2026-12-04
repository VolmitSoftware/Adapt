package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Swords leading Agility, second ability: a Lunge Strike landed in the air with Super Jump lifts you and the creature
 * you hit together for a follow-up above the ground.
 */
public final class RisingLunge extends PairAbility<RisingLunge.Config> {
  public RisingLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    requires(SwordsLungeStrike.ID, AgilitySuperJump.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().liftBlocksByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || attacker.isOnGround() || !SwordsKit.lunging(attacker)
        || SwordsKit.level(attacker, AgilitySuperJump.ID) <= 0) {
      return;
    }
    fire(attacker, combat.target(), combat.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double speed = LungeHelpers.liftSpeed(byLevel(getConfig().liftBlocksByLevel, use.level()));
    if (!LungeHelpers.LUNGE_PUSH.push(player, player.velocity().withY(Math.max(player.velocity().y(), speed)))) {
      lift(player, speed);
    }
    lift(target, speed);
    cue(player.location(), FxCue.of(SwordsPairCues.RISING_LUNGE), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .burst(Particles.CLOUD, 10, 0.4D)
        .particle(Particles.SWEEP_ATTACK, 1, 0, 1D, 0, 0D, 0D));
    return Outcome.INSTANT;
  }

  private static void lift(EntityRef entity, double speed) {
    AdaptApi.scheduler().runEntity(entity, () -> {
      if (entity.isValid()) {
        entity.setVelocity(entity.velocity().withY(Math.max(entity.velocity().y(), speed)));
      }
    }, 1L);
  }

  @ConfigDescription("A Lunge Strike in the air with Super Jump lifts you and your target together.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks you and the target rise at levels 1, 2 and 3.", impact = "Higher values carry the fight higher.")
    double[] liftBlocksByLevel = {2D, 3D, 4D};

    public Config() {
      cooldownMillisByLevel = new long[]{14_000L, 11_000L, 8_000L};
    }
  }
}
