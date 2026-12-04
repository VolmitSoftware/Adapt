package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBastionStance;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Optional;

/**
 * Golemancy leading Blocking, third ability: while you hold Bastion Stance, your golems nearby heal as they would at
 * home and take less knockback.
 */
public final class BastionRally extends PairAbility<BastionRally.Config> {
  public BastionRally(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_door"));
    requires(BlockingBastionStance.ID);
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().knockbackCutByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0 && holding(player)) {
      fire(player, null, player.location(), Mutations.farmed(player, null));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof MobRef body)) {
      return;
    }
    Optional<GolemHandle> golem = Golems.of(body);
    PlayerRef owner = golem.map(Golems::owner).orElse(null);
    if (owner == null || !holding(owner)) {
      return;
    }
    int level = getActiveLevel(owner);
    double reach = byLevel(getConfig().radiusByLevel, Math.max(1, level));
    if (level <= 0 || !owner.location().sameWorld(body.location()) || owner.location().distanceSquared(body.location()) > reach * reach) {
      return;
    }
    e.setKnockback(e.knockback().multiply(1D - byLevel(getConfig().knockbackCutByLevel, level)));
  }

  @Override
  public Outcome run(BlockUse use) {
    List<GolemHandle> golems = Golems.near(use.player(), byLevel(getConfig().radiusByLevel, use.level()),
        (GolemHandle h) -> h.entity().health() < h.entity().maxHealth());
    if (golems.isEmpty()) {
      return Outcome.MISSED;
    }
    double heal = getConfig().healPerSecond;
    for (GolemHandle golem : golems) {
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> {
        body.heal(heal);
        Loc top = body.location().add(0, body.height(), 0);
        cue(top, GolemCues.tether(top, use.player().location().add(0, 1.0D, 0), AdaptParticles.IMPACT_RING.type()), FxPriority.AMBIENT,
            FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter.burst(Particles.HEART, 1, 0.3D));
      });
    }
    return Outcome.INSTANT;
  }

  /** Bastion Stance as its own check reads it: sneaking behind a raised shield, with the stance learned or lent. */
  private boolean holding(PlayerRef player) {
    return player.isBlocking() && player.isSneaking() && BlockingShields.held(this, player)
        && Golems.level(BlockingBastionStance.ID, player) > 0;
  }

  @ConfigDescription("While you hold Bastion Stance, your golems nearby heal and take less knockback.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which golems rally at levels 1, 2 and 3.", impact = "Higher values rally golems from farther away.")
    double[] radiusByLevel = {8D, 10D, 12D};
    @ConfigDoc(value = "Share of knockback rallied golems ignore at levels 1, 2 and 3.", impact = "Higher values keep golems planted.")
    double[] knockbackCutByLevel = {0.15D, 0.2D, 0.25D};
    @ConfigDoc(value = "Health each rallied golem heals per second, the rate golems heal at home.", impact = "Higher values heal golems faster.")
    double healPerSecond = 1D;
  }
}
