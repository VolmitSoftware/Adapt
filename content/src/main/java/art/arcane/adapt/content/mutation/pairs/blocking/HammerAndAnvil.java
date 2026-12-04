package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Blocking leading Golemancy, third ability: a Bulwark Bash that drives a mob toward your golem gets it punched skyward. */
public final class HammerAndAnvil extends ShieldAbility<HammerAndAnvil.Config> {
  public HammerAndAnvil(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chipped_anvil"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, EntityDamageByEntityEvent hit) {
    fire(striker, target, null, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef p = use.player();
    if (target == null || !target.isValid()) {
      return Outcome.MISSED;
    }
    Vec3 push = target.location().position().subtract(p.location().position()).withY(0);
    if (push.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Vec3 along = push.normalize();
    GolemHandle golem = OwnedGolems.nearest(p, target.location(), byLevel(getConfig().rangeByLevel, use.level()),
        (GolemHandle handle) -> ahead(handle, target, along));
    MobRef body = golem == null ? null : golem.entity();
    if (body == null) {
      return Outcome.MISSED;
    }
    double damage = byLevel(getConfig().damageByLevel, use.level());
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead()) {
        return;
      }
      target.setNoDamageTicks(0);
      AbilityDamage.deal(target, damage, p);
      target.setVelocity(target.velocity().withY(getConfig().launch));
    }, 4);
    GuardFx.shock(body.location(), 1.2D, 0.5D, p);
    GuardFx.cue(this, body, BlockingDeclarations.CUE_PUNCH, FxArgs.builder().entity("target", target.uuid()).flag("uppercut", true)
        .build(), FxPriority.COMBAT, p, (FxEmitter emitter) -> emitter.sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 1F, 0.8F));
    return Outcome.INSTANT;
  }

  private static boolean ahead(GolemHandle handle, LivingRef target, Vec3 along) {
    MobRef body = handle.entity();
    if (body == null || !body.isValid()) {
      return false;
    }
    Vec3 to = body.location().position().subtract(target.location().position()).withY(0);
    return to.lengthSquared() > 1.0E-6D && to.normalize().dot(along) >= 0.5D;
  }

  @ConfigDescription("A Bulwark Bash that knocks a mob toward your golem has the golem punch it into the air.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the bashed mob the golem may stand at levels 1, 2 and 3.", impact = "Higher values let the golem stand farther off.")
    double[] rangeByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Extra damage of the golem's punch at levels 1, 2 and 3.", impact = "Higher values make the punch hit harder.")
    double[] damageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Upward speed of the punch.", impact = "Higher values throw the mob higher.")
    double launch = 0.9D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 9_000L};
    }
  }
}
