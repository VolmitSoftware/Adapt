package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/** A kick breaks a wall latch. Carry a Seismic Throw grab through an air move to slam it on landing. */
public final class WallKick extends PairAbility<WallKick.Config> {
  private static final Id CUE_KICK = Id.adapt("agility/wall_kick_off");
  private static final Id CUE_PRINT = Id.adapt("agility/boot_print");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  private final Map<UUID, Carry> carries = playerState();
  private Subscription moves = Subscription.NONE;

  private record Carry(UUID target, long tick) {
  }

  private record Landing(SeismicThrow thrower, double drop) {
  }

  public WallKick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sticky_piston"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().launchShareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerBlock, level), 1), 2);
    statLore(v, Format.pc(byLevel(getConfig().waveScale, level), 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    moves = AgilityMoves.onMove((PlayerRef player, AgilityMoves.MoveKind kind) -> {
      if (kind == AgilityMoves.MoveKind.SLIDE || kind == AgilityMoves.MoveKind.VAULT
          || carries.containsKey(player.uuid()) || getActiveLevel(player) <= 0) {
        return;
      }
      SeismicThrow thrower = owned(SeismicThrow.ID, SeismicThrow.class);
      LivingRef target = thrower == null ? null : thrower.held(player.uuid());
      if (thrower != null && target != null && canSlam(player, target)) {
        Carry carry = new Carry(target.uuid(), AgilityMoves.now());
        carries.put(player.uuid(), carry);
        watchLanding(thrower, player, carry, player.location().y(), !player.isOnGround());
      }
    });
  }

  @Override
  public void unregister() {
    moves.cancel();
    carries.clear();
    super.unregister();
  }

  private boolean canSlam(PlayerRef player, LivingRef target) {
    return player.isOnline() && !player.isDead() && target.isValid() && !target.isDead()
        && AdaptApi.scheduler().owns(target) && player.location().sameWorld(target.location())
        && !TargetRules.claimed(target) && !TargetRules.isBoss(target) && getActiveDamageLevel(player, target) > 0
        && TargetRules.harmable(this, player, target) && !Mutations.farmed(player, target);
  }

  private void watchLanding(SeismicThrow thrower, PlayerRef player, Carry carry, double peak, boolean airborne) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (carries.get(player.uuid()) != carry) {
        return;
      }
      LivingRef held = thrower.held(player.uuid());
      if (held == null || !carry.target().equals(held.uuid()) || player.isInWater() || !canSlam(player, held)
          || thrower.getActiveLevel(player) <= 0 || AgilityMoves.now() - carry.tick() > getConfig().carryTicks) {
        carries.remove(player.uuid(), carry);
        return;
      }
      double y = player.location().y();
      if (airborne && player.isOnGround()) {
        carries.remove(player.uuid(), carry);
        fire(player, held, held.location(), false, new Landing(thrower, peak - y));
      } else {
        watchLanding(thrower, player, carry, Math.max(peak, y), airborne || !player.isOnGround());
      }
    }, 1L);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && !AbilityDamage.dealing() && e.damager() instanceof PlayerRef player && e.entity() instanceof LivingRef target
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
    Landing landing = context(Landing.class);
    if (landing != null) {
      SeismicThrow thrower = landing.thrower();
      LivingRef held = thrower.held(player.uuid());
      if (held == null || !held.uuid().equals(target.uuid()) || !canSlam(player, target)) {
        return Outcome.MISSED;
      }
      thrower.grab.forget(player);
      double damage = byLevel(getConfig().damagePerBlock, use.level()) * Math.max(getConfig().minimumDrop, landing.drop());
      AbilityDamage.deal(target, Math.min(damage, getConfig().damageCap), player);
      thrower.shockwaveAt(player, target, thrower.getActiveLevel(player), byLevel(getConfig().waveScale, use.level()));
      cue(target.location(), AgilityMoves.cue(CUE_PRINT, this), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.burst(Particles.CLOUD, 8, 0.5D).sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.9F, 0.8F));
      return Outcome.INSTANT;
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

  @ConfigDescription("Kick off a wall with a punch or land an air move carrying a grabbed creature to slam it.")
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

    @ConfigDoc(value = "Slam damage per block fallen at each level.", impact = "Higher values hit harder.")
    double[] damagePerBlock = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Minimum blocks of drop counted on a slam.", impact = "Higher values make short jumps stronger.")
    double minimumDrop = 4D;
    @ConfigDoc(value = "Most damage dealt to a grabbed creature.", impact = "Higher values reward longer drops.")
    double damageCap = 24D;
    @ConfigDoc(value = "Seismic Throw wave scale at each level.", impact = "Higher values hit a wider area harder.")
    double[] waveScale = {1.2D, 1.35D, 1.5D};
    @ConfigDoc(value = "Ticks to wait for the landing.", impact = "Higher values allow longer carries.")
    int carryTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
