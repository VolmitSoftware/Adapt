package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility leading Unarmed, second ability: punching a mob while you hang latched on a wall kicks you off it, launching
 * you away as a wall jump would, and the mob takes your fist with Pressure Point's slow.
 */
public final class WallKick extends PairAbility<WallKick.Config> {
  private static final Id CUE_KICK = Id.adapt("agility/wall_kick_off");
  private static final Id CUE_PRINT = Id.adapt("agility/boot_print");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public WallKick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sticky_piston"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().launchShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && e.entity() instanceof LivingRef target
        && player.inventory().mainHand().isEmpty() && AgilityMoves.latched(player) && getActiveLevel(player) > 0) {
      fire(player, target, target.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Skyrunner sky = AgilityMoves.skyrunner();
    if (!(use.target() instanceof LivingRef target) || sky == null) {
      return Outcome.MISSED;
    }
    sky.latch.release(player);
    if (MotionGrant.live()) {
      MotionLedger.port().enter(player, AgilityMotionIds.KERNEL_SKYRUNNER, AgilityKernels.IDLE, Vec3.ZERO);
    }
    Vec3 away = player.location().position().subtract(target.location().position()).withY(0D);
    Vec3 push = away.lengthSquared() <= 1.0E-4D ? Vec3.ZERO : away.normalize().multiply(getConfig().awaySpeed);
    double share = byLevel(getConfig().launchShareByLevel, use.level());
    MotionPush.velocity(player, new Vec3(push.x() * share, getConfig().launchVelocity * share, push.z() * share));
    player.setFallDistance(0F);
    target.addEffect(EffectInstance.of(SLOWNESS, (int) getConfig().slowTicks, getConfig().slowAmplifier));
    cue(target.location().add(0D, target.height() * 0.5D, 0D), AgilityMoves.cue(CUE_PRINT, this), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> { });
    cue(player.location(), AgilityMoves.cue(CUE_KICK, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.CLOUD, 6, 0.3D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.8F, 1.1F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Punching a mob while latched kicks you off the wall and slows the mob.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Launch as a share of a wall jump at levels 1, 2 and 3.", impact = "Higher values kick you off harder.")
    double[] launchShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Upward speed of a full launch, in blocks per tick.", impact = "Higher values kick you higher.")
    double launchVelocity = 0.9D;
    @ConfigDoc(value = "Speed away from the mob of a full launch, in blocks per tick.", impact = "Higher values kick you further back.")
    double awaySpeed = 0.6D;
    @ConfigDoc(value = "Ticks the kicked mob stays slowed.", impact = "Higher values hold it back longer.")
    long slowTicks = 40L;
    @ConfigDoc(value = "Slowness amplifier on the kicked mob, 0 for Slowness I.", impact = "Higher values slow harder.")
    int slowAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
