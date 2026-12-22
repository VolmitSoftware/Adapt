package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInRig;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.atomic.AtomicBoolean;

/** Seaborne leading Chronos, first ability: a thrown trident's hit repeats a moment later as a Temporal Echo. */
public final class EchoTrident extends PairAbility<EchoTrident.Config> {
  /** Ticks the echo's shade spends flying in before it strikes. */
  static final int APPROACH = 5;
  private static final ParticleSpec SAND = Particles.dust(SkillMaterial.CHRONOS_SAND, 0.8F);
  private final Cooldowns stormed = cooldowns();

  public EchoTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, onOff(level >= getConfig().stormLevel), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || AbilityDamage.dealing() || !(e.entity() instanceof LivingRef target) || e.damage() <= 0D
        || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    double damage = e.damage() * byLevel(getConfig().shareByLevel, level);
    boolean storm = level >= getConfig().stormLevel;
    int delay = Math.max(0, getConfig().delayTicks);
    int pre = Math.min(APPROACH, delay);
    Vec3 dir = e.damager().velocity();
    Vec3 heading = dir.lengthSquared() < 1.0E-6D ? Vec3.UP : dir.normalize();
    if (pre > 0) {
      if (delay - pre <= 0) {
        approach(player, target, heading, pre);
      } else {
        AdaptApi.scheduler().runEntity(target, () -> approach(player, target, heading, pre), delay - pre);
      }
    }
    AdaptApi.scheduler().runEntity(target, () -> echo(player, target, damage, storm), delay);
    return Outcome.INSTANT;
  }

  /** The echo's shade flying back in along the throw, {@code pre} ticks before it lands; nothing for a corpse. */
  private void approach(PlayerRef player, LivingRef target, Vec3 dir, int pre) {
    if (target.isDead() || !target.isValid()) {
      return;
    }
    AtomicBoolean rig = new AtomicBoolean();
    Loc centre = target.location().add(0D, target.height() * 0.5D, 0D);
    Fx.cue(this, target, new FxCue(SeaborneDeclarations.Cues.ECHO_TRIDENT, FxArgs.builder().vector("dir", dir)
            .integer("pre", pre).number("height", target.height()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          if (rig.compareAndSet(false, true)) {
            FlyInRig.fly(this, SeaborneKit.item(SeaborneKit.TRIDENT, 1), centre.add(dir.multiply(-2D)), centre,
                new FlyInSpec(1, pre, 0D, null), player, DisplayRig::fallbackViewer);
          }
        });
  }

  private void echo(PlayerRef player, LivingRef target, double damage, boolean storm) {
    if (!player.isOnline() || target.isDead() || !target.isValid()) {
      return;
    }
    AbilityDamage.deal(target, damage, player);
    if (!target.isDead() && target.isValid()) {
      Fx.cue(this, target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.ECHO_STRIKE,
              FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
          .particle(SAND, 6, 0D, 0D, 0D, 0.3D, 0.02D)
          .particle(Particles.SPLASH, 6, 0D, 0D, 0D, 0.3D, 0.05D)
          .sound(Sounds.ITEM_TRIDENT_HIT, 0.6F, 1.4F));
    }
    if (storm && SeaborneKit.wet(player) && SeaborneKit.strikeable(player, target)
        && stormed.isReady(target.uuid(), getConfig().stormGapMillis)) {
      double bolt = SeaborneKit.stormDamage(player);
      if (bolt > 0D) {
        stormed.mark(target.uuid());
        SeaborneKit.bolt(player, target, bolt);
      }
    }
  }

  @ConfigDescription("A thrown trident's hit echoes a moment later for part of its damage; the echo can call Storm Strike.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the hit the echo deals at levels 1, 2 and 3.", impact = "Higher values make the echo hit harder.")
    double[] shareByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Ticks between the hit and its echo.", impact = "Higher values delay the echo.")
    int delayTicks = 10;
    @ConfigDoc(value = "Level from which the echo calls Storm Strike's lightning while you are wet.", impact = "Lower values unlock the lightning sooner.")
    int stormLevel = 2;
    @ConfigDoc(value = "Shortest time between two echo bolts on one target, in milliseconds.", impact = "Lower values let echoes strike one target more often.")
    long stormGapMillis = 3_000L;
  }
}
