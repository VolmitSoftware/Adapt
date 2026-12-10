package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBastionStance;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Blocking, first ability: sneaking still with a shield in the off hand keeps Bastion Stance's
 * projectile cover while drawing, and arrows from the stance take part of Heavy Draw's damage bonus at full speed.
 */
public final class PaviseArcher extends PairAbility<PaviseArcher.Config> {
  private static final ProjectileMemo<Double> BONUS = ProjectileMemo.create();
  private final RecentStep steps = new RecentStep(playerState());

  public PaviseArcher(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      steps.record(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0 || !planted(player)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Double bonus = BONUS.get(e.damager());
    if (bonus != null && ArrowShots.archer(e, getConfig().projectiles) != null) {
      e.setDamage(e.damage() * (1D + bonus));
      return;
    }
    if (e.entity() instanceof PlayerRef defender && e.damager() instanceof ProjectileRef
        && ShotFilter.launcher(getConfig().launchers, defender.activeItem()) && planted(defender) && getActiveLevel(defender) > 0) {
      fire(defender, null, defender.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    if (shot != null) {
      BONUS.set(ArrowShots.arrow(shot), byLevel(getConfig().bonusShareByLevel, use.level()) * ArrowShots.heavyBonus(player));
      cue(player.location(), new FxCue(RangedPairCues.PAVISE_BRACE, FxArgs.builder()
              .vector("direction", player.eyeLocation().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 6, 0.3D));
      return Outcome.INSTANT;
    }
    EntityDamageByEntityEvent incoming = context(EntityDamageByEntityEvent.class);
    BlockingBastionStance bastion = PairAbility.owned(BlockingBastionStance.ID, BlockingBastionStance.class);
    if (incoming == null || bastion == null || !bastion.isEnabled()) {
      return Outcome.MISSED;
    }
    double reduction = bastion.getProjectileReduction(Math.max(1, bastion.getActiveLevel(player)));
    incoming.setDamage(Math.max(0D, incoming.damage() * (1D - reduction)));
    cue(player.eyeLocation(), new FxCue(RangedFidelity.CUE_PAVISE_ARCHER, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.particle(Particles.CLOUD, 5, 0, 0, 0, 0.1D, 0.02D));
    return Outcome.INSTANT;
  }

  private boolean planted(PlayerRef player) {
    Vec3 step = steps.step(player);
    return player.isSneaking() && player.isOnGround() && BlockingShields.isShield(player.inventory().offHand())
        && step.lengthSquared() <= getConfig().stillSpeedSquared;
  }

  @ConfigDescription("Sneaking still with a shield keeps Bastion Stance while drawing, and stance arrows take part of Heavy Draw's bonus at full speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of Heavy Draw's damage bonus that stance arrows get at levels 1, 2 and 3. Stormshot's bonus counts when held; Heavy Draw counts as level 1 when not learned.", impact = "Higher values make stance arrows hit harder.")
    double[] bonusShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Largest squared horizontal speed, in blocks per tick, that still counts as standing still.", impact = "Higher values let the stance hold while drifting.")
    double stillSpeedSquared = 0.0025D;
  }
}
