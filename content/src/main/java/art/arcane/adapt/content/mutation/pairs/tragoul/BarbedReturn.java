package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.CorpseLanceBolts;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** TragOul leading Ranged, third ability: a shot that hits you sends extra Thorns damage to the shooter, at any range. */
public final class BarbedReturn extends PairAbility<BarbedReturn.Config> {
  private static final double BARB_SPEED = 2.4D;

  public BarbedReturn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
    requires(CrimsonTide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef) || !(e.entity() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef shooter = ThornsHits.attacker(e);
    if (shooter != null && ThornsHits.thorns(player) > 0D) {
      fire(player, shooter, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef shooter = use.target();
    if (shooter == null || !shooter.isValid() || shooter.isDead() || !canDamageTarget(player, shooter)) {
      return Outcome.MISSED;
    }
    double damage = ThornsHits.thorns(player) * byLevel(getConfig().shareByLevel, use.level());
    if (CorpseLanceBolts.seek(AdaptIds.EntityStyles.BOLT, AdaptParticles.BONE_SHARD.type(), BARB_SPEED, false, player,
        player.location().add(0, 1.2D, 0), shooter, () -> barb(player, shooter, damage), () -> {
        })) {
      return Outcome.INSTANT;
    }
    barb(player, shooter, damage);
    return Outcome.INSTANT;
  }

  private void barb(PlayerRef player, LivingRef shooter, double damage) {
    if (!shooter.isValid() || shooter.isDead()) {
      return;
    }
    ThornsHits.strike(this, player, shooter, damage);
    Loc hit = shooter.location().add(0, shooter.height() * 0.6D, 0);
    TragoulCues.play(this, hit, TragOulDeclarations.CUE_BARB_RETURN,
        TragoulCues.toward(hit, player.location().add(0, 1.2D, 0)).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.burst(Particles.CRIT, 8, 0.3D));
  }

  @ConfigDescription("A shot that hits you sends extra Thorns damage back to the shooter, wherever it stands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage dealt to the shooter, as a share of Crimson Tide's Thorns, at levels 1, 2 and 3.", impact = "Higher values punish archers harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
