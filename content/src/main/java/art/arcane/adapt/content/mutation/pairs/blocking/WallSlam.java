package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Blocking leading Architect, second ability: a Bulwark Bash that drives a mob into a placed block pins it against
 * the wall, stunned, and deals extra damage.
 */
public final class WallSlam extends ShieldAbility<WallSlam.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");

  public WallSlam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_brick_wall"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().stunTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, EntityDamageByEntityEvent hit) {
    if (againstWall(striker, target)) {
      fire(striker, target, null, false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (target == null || hit == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().stunTicksByLevel, use.level());
    hit.setDamage(hit.damage() + byLevel(getConfig().damageByLevel, use.level()));
    AdaptApi.scheduler().runEntity(target, () -> {
      target.setVelocity(Vec3.ZERO);
      if (!TimePort.current().scale(target, 0D, ticks)) {
        target.addEffect(EffectInstance.of(SLOWNESS, ticks, 10).withParticles(false));
      }
      target.addEffect(EffectInstance.of(WEAKNESS, ticks, 1).withParticles(false));
    }, 1);
    Vec3 push = target.location().position().subtract(use.player().location().position()).withY(0).normalize();
    GuardFx.cue(this, target.location().add(push.multiply(.47D)).add(0, .72D, 0), BlockingDeclarations.CUE_STUN,
        FxArgs.builder().vector("direction", push).build(),
        FxPriority.COMBAT, use.player(), (FxEmitter emitter) -> emitter
            .burst(Particles.CRIT, 3, 0.18D)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.6F, 0.9F));
    return Outcome.lasting(target, ticks);
  }

  private static boolean againstWall(PlayerRef p, LivingRef target) {
    Vec3 push = target.location().position().subtract(p.location().position()).withY(0);
    if (push.lengthSquared() < 1.0E-6D) {
      return false;
    }
    Vec3 along = push.normalize();
    for (double step = 1D; step <= 2D; step += 1D) {
      Loc at = target.location().add(along.multiply(step));
      for (int up = 0; up <= 1; up++) {
        BlockRef block = target.world().blockAt(at.add(0, up, 0));
        if (block.isSolid() && Mutations.farmed(block)) {
          return true;
        }
      }
    }
    return false;
  }

  @ConfigDescription("A Bulwark Bash that drives a mob into a placed block stuns it there and deals extra damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the slammed mob is stunned at levels 1, 2 and 3.", impact = "Higher values hold it longer.")
    int[] stunTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Extra bash damage against the wall at levels 1, 2 and 3.", impact = "Higher values slam harder.")
    double[] damageByLevel = {2D, 3D, 4D};
  }
}
