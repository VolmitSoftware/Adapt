package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Blocking leading Nether, first ability: every fireball, blaze charge and wither skull your shield blocks flies back
 * at its shooter as soul fire, and every melee hit it blocks brands the attacker with soul burn. Soul fire is ability
 * damage, so it reaches fire-immune creatures.
 */
public final class EmberGuard extends ShieldAbility<EmberGuard.Config> {
  private static final String FACTOR_NAME = "ember-guard-damage-factor";
  private static final DataKey<Double> FACTOR = DataKey.adapt(FACTOR_NAME, DataCodecs.DOUBLE);
  private static final Id FIREBALL = Id.minecraft("fireball");
  private static final Id SMALL_FIREBALL = Id.minecraft("small_fireball");
  private static final Id WITHER_SKULL = Id.minecraft("wither_skull");
  private static final Id SOUL_SAND_BREAK = Id.minecraft("block.soul_sand.break");
  private static final int TICKS_PER_SECOND = 20;
  private final BlockingMirror mirror = new BlockingMirror(this, FACTOR_NAME, this::returned);

  public EmberGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"), Hook.BLOCK);
  }

  @Override
  protected void onRuntimeActivated() {
    mirror.activate();
  }

  @Override
  public void unregister() {
    mirror.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.pc(byLevel(c.returnDamageByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(c.soulBurnSecondsByLevel, level) * 1000D, 0), 2);
    statLore(v, Format.f(byLevel(c.soulBurnDamageByLevel, level), 1), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef shot)) {
      return;
    }
    if (returnedShot(shot) && e.entity() instanceof LivingRef victim && victim.fireImmune()) {
      e.setCancelled(true);
      return;
    }
    mirror.applyReflectedDamage(e, shot);
    if (!isFireShot(shot) || BlockingMirror.reflected(shot) || !(e.entity() instanceof PlayerRef defender)
        || BlockingShields.blocker(this, e) == null || getActiveLevel(defender) <= 0 || !mirror.accepting()) {
      return;
    }
    if (fire(defender, BlockingParry.attacker(shot), null, false, shot)) {
      e.setCancelled(true);
    }
  }

  /** A returned shot that strikes a fire-immune creature deals its soul-fire impact as ability damage. */
  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef shot = e.projectile();
    if (!returnedShot(shot) || !(e.hitEntity() instanceof LivingRef victim) || !victim.fireImmune()
        || !(shot.shooter() instanceof PlayerRef owner) || getActiveLevel(owner) <= 0 || !canDamageTarget(owner, victim)) {
      return;
    }
    double damage = impactDamage(shot.type()) * shot.data().getOrDefault(FACTOR, 1D);
    AdaptApi.scheduler().runEntity(victim, () -> {
      if (victim.isValid() && !victim.isDead()) {
        AbilityDamage.deal(victim, damage, owner);
        flicker(owner, victim);
      }
    });
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !(hit.damager() instanceof ProjectileRef)) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef defender = use.player();
    LivingRef attacker = use.target();
    ProjectileRef shot = context(ProjectileRef.class);
    if (shot != null) {
      if (attacker != null && !canDamageTarget(defender, attacker)) {
        return Outcome.MISSED;
      }
      double share = byLevel(getConfig().returnDamageByLevel, use.level());
      return mirror.reflect(defender, shot, new BlockingMirror.Shot(1D, share, 0L, 0.08D, 1.2D)) ? Outcome.QUIET : Outcome.MISSED;
    }
    if (attacker == null || !attacker.isValid() || !canDamageTarget(defender, attacker)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int ticks = (int) Math.round(byLevel(c.soulBurnSecondsByLevel, use.level()) * TICKS_PER_SECOND);
    double dps = byLevel(c.soulBurnDamageByLevel, use.level()) * (attacker instanceof PlayerRef ? c.playerSoulBurnShare : 1D);
    if (!NetherBurn.sear(this, attacker, dps, ticks, defender)) {
      return Outcome.MISSED;
    }
    if (!attacker.fireImmune()) {
      attacker.setFireTicks(Math.max(attacker.fireTicks(), ticks));
    }
    flicker(defender, attacker);
    return Outcome.QUIET;
  }

  private void returned(PlayerRef defender, BlockingMirror.Reflection reflection) {
    Vec3 along = reflection.velocity();
    FxArgs args = FxArgs.builder().integer("phase", 1).vector("direction", along).build();
    GuardFx.cue(this, defender.location().add(0, 1.2D, 0), BlockingDeclarations.CUE_EMBER_CATCH, args, FxPriority.COMBAT,
        FxKind.AESTHETIC, defender, (FxEmitter fallback) -> fallback
            .particle(Particles.SOUL_FIRE_FLAME, 10, 0, 0.2D, 0.2D, 0.2D, 0.04D).sound(Id.minecraft("item.firecharge.use"), 0.6F, 1.4F));
  }

  private void flicker(PlayerRef owner, LivingRef victim) {
    FxArgs args = FxArgs.builder().integer("phase", 0)
        .vector("direction", victim.location().position().subtract(owner.location().position())).build();
    GuardFx.cue(this, victim.location().add(0, 1D, 0), BlockingDeclarations.CUE_EMBER_CATCH, args, FxPriority.COMBAT,
        FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
            .particle(Particles.SOUL_FIRE_FLAME, 10, 0, 0.3D, 0.5D, 0.3D, 0.02D).sound(SOUL_SAND_BREAK, 0.5F, 1.2F));
  }

  private static boolean isFireShot(ProjectileRef shot) {
    Id type = shot.type();
    return FIREBALL.equals(type) || SMALL_FIREBALL.equals(type) || WITHER_SKULL.equals(type);
  }

  private static boolean returnedShot(ProjectileRef shot) {
    return shot.data().hasAny(FACTOR.id());
  }

  private double impactDamage(Id type) {
    Config c = getConfig();
    if (WITHER_SKULL.equals(type)) {
      return c.witherSkullDamage;
    }
    return SMALL_FIREBALL.equals(type) ? c.blazeChargeDamage : c.fireballDamage;
  }

  @ConfigDescription("Fire shots your shield blocks fly back as soul fire that hurts fire-immune creatures, and blocked melee hits brand the attacker with soul burn.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a returned shot's impact damage at levels 1, 2 and 3.", impact = "Higher values make returned shots hit harder.")
    double[] returnDamageByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Impact damage of a ghast fireball against a fire-immune creature, before the level share.", impact = "Higher values hurt fire-immune creatures more.")
    double fireballDamage = 6D;
    @ConfigDoc(value = "Impact damage of a blaze charge against a fire-immune creature, before the level share.", impact = "Higher values hurt fire-immune creatures more.")
    double blazeChargeDamage = 5D;
    @ConfigDoc(value = "Impact damage of a wither skull against a fire-immune creature, before the level share.", impact = "Higher values hurt fire-immune creatures more.")
    double witherSkullDamage = 8D;
    @ConfigDoc(value = "Seconds a creature that hits your shield burns with soul fire at levels 1, 2 and 3.", impact = "Higher values burn attackers longer.")
    double[] soulBurnSecondsByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Soul burn damage per second at levels 1, 2 and 3; it ignores fire immunity.", impact = "Higher values burn harder.")
    double[] soulBurnDamageByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Share of the soul burn a player attacker takes.", impact = "Higher values burn players harder.")
    double playerSoulBurnShare = 0.5D;
  }
}
