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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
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

import java.util.Map;
import java.util.UUID;

/** Blocking leading Kinetics, first ability: melee hits you block bounce the attacker off, and blocked arrows fly back faster. */
public final class SpringShield extends ShieldAbility<SpringShield.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private final BlockingMirror mirror = new BlockingMirror(this, "spring-shield-damage-factor",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> BlockingMirrorBlock.mirrorFlash(this, defender));
  private final Map<UUID, Long> sprung = playerState();

  public SpringShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_ball"), Hook.BLOCK);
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
    statLore(v, Format.f(byLevel(getConfig().pushBlocksByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().arrowSpeedByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void spring(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef shot) {
      mirror.applyReflectedDamage(e, shot);
    }
    if (!(e.damager() instanceof ProjectileRef shot) || !ARROW.equals(shot.type()) || BlockingMirror.reflected(shot)
        || !(e.entity() instanceof PlayerRef p) || BlockingShields.blocker(this, e) == null || getActiveLevel(p) <= 0
        || !mirror.accepting() || System.currentTimeMillis() < sprung.getOrDefault(p.uuid(), 0L)) {
      return;
    }
    double speed = byLevel(getConfig().arrowSpeedByLevel, getActiveLevel(p));
    if (mirror.reflect(p, shot, new BlockingMirror.Shot(speed, 1D, 0L, 0.08D, 1.2D * speed))) {
      sprung.put(p.uuid(), System.currentTimeMillis() + getConfig().arrowCooldownMillis);
      HudStatus.cooldown(p, this, getConfig().arrowCooldownMillis);
      e.setCancelled(true);
    }
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !(hit.damager() instanceof ProjectileRef)) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef p = use.player();
    if (attacker == null || !attacker.isValid()) {
      return Outcome.MISSED;
    }
    double push = byLevel(getConfig().pushBlocksByLevel, use.level()) * getConfig().speedPerBlock;
    AdaptApi.scheduler().runEntity(attacker, () -> BlockingPerfectGuard.push(attacker, p.location(), push), 1);
    GuardFx.accent(this, p, BlockingDeclarations.CUE_SPRING, FxArgs.EMPTY, p);
    GuardFx.cue(this, attacker.location().add(0, 1D, 0), BlockingDeclarations.CUE_SPRING,
        FxArgs.builder().flag("struck", true).build(), FxPriority.COMBAT, p, (FxEmitter emitter) -> emitter
            .particle(Particles.ITEM_SLIME, 6, 0, 0.3D, 0.3D, 0.3D, 0.05D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Blocked melee attackers bounce off your shield, and blocked arrows fly back faster.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks a blocked attacker is pushed at levels 1, 2 and 3.", impact = "Higher values throw attackers farther.")
    int[] pushBlocksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Push speed per block of distance.", impact = "Higher values throw harder.")
    double speedPerBlock = 0.35D;
    @ConfigDoc(value = "Speed of a blocked arrow sent back, as a multiple of how fast it came, at levels 1, 2 and 3.", impact = "Higher values send arrows back harder.")
    double[] arrowSpeedByLevel = {1.3D, 1.6D, 2D};
    @ConfigDoc(value = "Time between arrows sent back, in milliseconds.", impact = "Lower values send more arrows back.")
    long arrowCooldownMillis = 2_000L;
  }
}
