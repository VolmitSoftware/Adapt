package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingPreferences;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.ProjectileReturn;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Blocking, second ability: a shot that hits your raised shield while you are in the air flies back at
 * its shooter harder than it came and hands back a Skyrunner charge, and raising the shield in the air keeps the run.
 */
public final class KiteShield extends PairAbility<KiteShield.Config> {
  static final Id CUE = Id.adapt("agility/kite_shield");
  private final Map<UUID, Long> lastRefund = playerState();

  public KiteShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spectral_arrow"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().returnByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().refundSpacingMillisByLevel, level), 1), 2);
  }

  /** A shield raised in the air keeps Slipstream's run through the landing that follows. */
  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    if (e.startsItemUse() && item != null && BlockingShields.isShield(item) && !player.isOnGround()
        && getActiveLevel(player) > 0) {
      holdRun(player);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef shot)
        || !(shot.shooter() instanceof LivingRef shooter) || player.isOnGround() || !player.isBlocking()
        || !BlockingShields.held(this, player) || !BlockingShields.inFront(player, shot) || BlockingMirror.reflected(shot)
        || getActiveLevel(player) <= 0 || refusesPlayers(player, shooter)) {
      return;
    }
    fire(player, shooter, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.damager() instanceof ProjectileRef shot) || !(use.target() instanceof LivingRef shooter)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Vec3 momentum = player.velocity();
    double damage = e.damage();
    if (!ProjectileReturn.reverse(this, shot, player, shooter, byLevel(getConfig().returnByLevel, level))) {
      return Outcome.MISSED;
    }
    shot.setPickupRule(ArrowPickup.DISALLOWED);
    e.setCancelled(true);
    if (damage >= getConfig().wearMinimumDamage) {
      BlockingShields.wear(this, player, 1 + (int) Math.floor(damage));
    }
    player.setVelocity(momentum);
    holdRun(player);
    boolean refunded = refund(player, level);
    boolean main = BlockingShields.isShield(player.inventory().mainHand());
    Vec3 back = shooter.location().position().subtract(player.location().position());
    Vec3 toward = back.lengthSquared() > 1.0E-6D ? back.normalize() : player.location().direction();
    cue(player, new FxCue(CUE, AgilityMoves.args(this).flag("main", main).flag("refund", refunded)
            .vector("toward", toward).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.dust(SkillMaterial.BLOCKING_GLASS, 0.8F), 6, toward.x() * 0.5D, 1.15D, toward.z() * 0.5D, 0.25D, 0D)
        .particle(Particles.CLOUD, refunded ? 4 : 2, 0D, 0.1D, 0D, 0.2D, 0.02D)
        .sound(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 1.4F));
    return Outcome.QUIET;
  }

  /** One Skyrunner charge back, at most once per the level's spacing. */
  private boolean refund(PlayerRef player, int level) {
    long now = AdaptApi.clock().millis();
    Long last = lastRefund.get(player.uuid());
    if (last != null && now - last < byLevel(getConfig().refundSpacingMillisByLevel, level)) {
      return false;
    }
    if (!AgilityMoves.refundAirCharges(player, 1)) {
      return false;
    }
    lastRefund.put(player.uuid(), now);
    return true;
  }

  /** Mirror Block's rule: a player's shot is answered only while its player targets preference is on. */
  private static boolean refusesPlayers(PlayerRef defender, LivingRef shooter) {
    if (!(shooter instanceof PlayerRef)) {
      return false;
    }
    BlockingMirrorBlock mirror = PairAbility.owned(BlockingMirrorBlock.ID, BlockingMirrorBlock.class);
    return mirror != null && !mirror.preferenceEnabled(defender, BlockingPreferences.PLAYERS);
  }

  private void holdRun(PlayerRef player) {
    Slipstream stream = AgilityMoves.slipstream();
    if (stream != null) {
      stream.holdRun(player.uuid(), AdaptApi.clock().millis() + getConfig().airHoldMillis);
    }
  }

  @ConfigDescription("Shots on your raised shield in the air fly back at the shooter and hand you a Skyrunner charge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage of a returned shot as a share of what it would have dealt, at levels 1, 2 and 3.", impact = "Higher values punish archers harder.")
    double[] returnByLevel = {1.0D, 1.25D, 1.5D};
    @ConfigDoc(value = "Least time between Skyrunner charges handed back at levels 1, 2 and 3, in milliseconds.", impact = "Lower values keep you in the air longer.")
    long[] refundSpacingMillisByLevel = {2_000L, 1_500L, 1_000L};
    @ConfigDoc(value = "How long a shield raised in the air, or a returned shot, keeps Slipstream's run, in milliseconds.", impact = "Higher values keep the run through longer landings.")
    long airHoldMillis = 1_500L;
    @ConfigDoc(value = "Shot damage from which the shield wears, as a vanilla block wears it.", impact = "Higher values spare the shield on light shots.")
    double wearMinimumDamage = 3D;
  }
}
