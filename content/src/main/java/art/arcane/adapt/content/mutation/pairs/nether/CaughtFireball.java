package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Nether leading Chronos, second ability: a ghast fireball that would hit you stops in the air for a moment, as if
 * caught in a Stasis Field, giving you time to punch it back.
 */
public final class CaughtFireball extends PairAbility<CaughtFireball.Config> {
  private static final Rgb CAUGHT = new Rgb(232, 200, 120);

  public CaughtFireball(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().frozenTicksByLevel, level) * 50L, 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    if (e.isCancelled() || !(e.hitEntity() instanceof PlayerRef player) || !NetherKit.ghastFireball(e.projectile())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.projectile().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ProjectileRef fireball = e.projectile();
    e.setCancelled(true);
    int frozen = byLevel(getConfig().frozenTicksByLevel, use.level());
    if (TimePort.current().entitiesAvailable() && TimePort.current().scale(fireball, 0D, frozen)) {
      cue(fireball.location(), new FxCue(NetherDeclarations.Cues.CAUGHT_FIREBALL, FxArgs.builder()
              .integer("ticks", frozen).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player(),
          (FxEmitter fx) -> Looks.gatherRig(this, fireball.location().add(0D, -0.6D, 0D), 0.7D, 1.2D, frozen, CAUGHT,
              FxKind.FUNCTIONAL, use.player()));
      return Outcome.lasting(fireball, frozen);
    }
    Vec3 flight = fireball.velocity();
    boolean gravity = fireball.hasGravity();
    fireball.setVelocity(Vec3.ZERO);
    fireball.setGravity(false);
    int ticks = byLevel(getConfig().frozenTicksByLevel, use.level());
    AdaptApi.scheduler().runEntity(fireball, () -> {
      if (fireball.isValid() && fireball.velocity().lengthSquared() <= 1.0E-6D) {
        fireball.setGravity(gravity);
        fireball.setVelocity(flight);
      }
    }, ticks);
    Looks.gather(this, fireball.location().add(0D, -0.6D, 0D), 0.7D, 1.2D, ticks, CAUGHT, FxKind.FUNCTIONAL, use.player());
    fx(fireball.location(), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player())
        .sound(Sounds.BLOCK_BELL_RESONATE, 0.5F, 1.6F);

    return Outcome.lasting(fireball, ticks);
  }

  @ConfigDescription("A ghast fireball about to hit you freezes in the air for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the fireball stays frozen, in ticks, at levels 1, 2 and 3.", impact = "Higher values give more time to punch it back.")
    int[] frozenTicksByLevel = {20, 30, 40};

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
