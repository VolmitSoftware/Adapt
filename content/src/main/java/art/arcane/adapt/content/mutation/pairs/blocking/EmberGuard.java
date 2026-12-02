package art.arcane.adapt.content.mutation.pairs.blocking;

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
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Blocking leading Nether, first ability: fire shots your shield stops can fly back at their shooter, and while you
 * burn, melee hits you block set the attacker alight.
 */
public final class EmberGuard extends ShieldAbility<EmberGuard.Config> {
  private static final Set<Id> FIRE_SHOTS = Set.of(Id.minecraft("fireball"), Id.minecraft("small_fireball"),
      Id.minecraft("wither_skull"), Id.minecraft("dragon_fireball"));
  private final BlockingMirror mirror = new BlockingMirror(this, "ember-guard-damage-factor",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> BlockingMirrorBlock.mirrorFlash(this, defender));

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
    statLore(v, Format.pc(byLevel(getConfig().reflectChanceByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().burnTicksByLevel, level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef shot)) {
      return;
    }
    mirror.applyReflectedDamage(e, shot);
    if (!FIRE_SHOTS.contains(shot.type()) || BlockingMirror.reflected(shot) || !(e.entity() instanceof PlayerRef defender)
        || BlockingShields.blocker(this, e) == null || getActiveLevel(defender) <= 0 || !mirror.accepting()
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().reflectChanceByLevel, getActiveLevel(defender))) {
      return;
    }
    if (fire(defender, BlockingParry.attacker(shot), null, false, shot)) {
      e.setCancelled(true);
    }
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (defender.fireTicks() > 0) {
      GuardFx.layer(defender, LayerSpec.of(BlockingDeclarations.LAYER_EMBER).forTicks(defender.fireTicks()));
    }
    if (attacker != null && defender.fireTicks() > 0 && !(hit.damager() instanceof ProjectileRef)) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef defender = use.player();
    ProjectileRef shot = context(ProjectileRef.class);
    if (shot != null) {
      return mirror.reflect(defender, shot, new BlockingMirror.Shot(1D, 1D, 0L, 0.08D, 1.2D)) ? Outcome.INSTANT : Outcome.MISSED;
    }
    LivingRef attacker = use.target();
    if (attacker == null || !attacker.isValid() || !canDamageTarget(defender, attacker)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().burnTicksByLevel, use.level());
    attacker.setFireTicks(Math.max(attacker.fireTicks(), ticks));
    cue(attacker.location().add(0, 1D, 0), new FxCue(BlockingDeclarations.CUE_EMBER_CATCH, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fallback) -> fallback
        .particle(Particles.FLAME, 8, 0, 0.3D, 0.5D, 0.3D, 0.02D));
    return Outcome.lasting(attacker, ticks);
  }

  @ConfigDescription("Fire shots your shield stops can fly back; while you burn, blocked melee hits burn the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a blocked fireball, blaze shot or wither skull flies back, at levels 1, 2 and 3.", impact = "Higher values send more fire back.")
    double[] reflectChanceByLevel = {0.4D, 0.7D, 1D};
    @ConfigDoc(value = "Ticks a melee attacker burns when you block it while on fire, at levels 1, 2 and 3.", impact = "Higher values burn attackers longer.")
    int[] burnTicksByLevel = {40, 60, 80};
  }
}
