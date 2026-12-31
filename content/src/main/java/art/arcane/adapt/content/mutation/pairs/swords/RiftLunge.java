package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.sword.KernelGrants;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Swords leading Rift, first ability: a sprinting sword swing at a creature beyond your reach blinks you the rest of
 * the way to it, and the swing lands on arrival.
 */
public final class RiftLunge extends PairAbility<RiftLunge.Config> implements SwordsLungeStrike.LungeTakeover {
  /** The tick of the player's life their last blink was accepted at or struck in. */
  private final Map<UUID, Integer> blinkedAt = playerState();
  private Subscription takeover = Subscription.NONE;

  public RiftLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
    requires(SwordsLungeStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blinkBlocksByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    takeover = SwordsLungeStrike.takeover(getId(), this);
    AgilityDash.yieldTo(getId(), this::took);
  }

  @Override
  public void unregister() {
    takeover.cancel();
    AgilityDash.yieldTo(getId(), null);
    super.unregister();
  }

  @Override
  public boolean ready(PlayerRef player) {
    return readyToFire(player);
  }

  @Override
  public boolean took(PlayerRef player) {
    Integer tick = blinkedAt.get(player.uuid());
    return tick != null && tick == player.ticksLived();
  }

  /** Runs before the abilities that lunge on the same swing, which give way to a blink. */
  @LearnerOnly(Actor.PLAYER)
  @Handle
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_AIR || e.hand() != Hand.MAIN_HAND) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !SwordsKit.isSword(e.item()) || !SwordsKit.lunging(player)) {
      return;
    }
    LivingRef target = aimed(player, getConfig().reach + byLevel(getConfig().blinkBlocksByLevel, level));
    if (target != null && fire(player, target, target.location(), false)) {
      rearmLunge(player, level);
    }
  }

  /** Gives the client its own lunge back for the cooldown and takes it away again once the next blink is ready. */
  private void rearmLunge(PlayerRef player, int level) {
    SwordsLungeStrike lunge = owned(SwordsLungeStrike.ID, SwordsLungeStrike.class);
    if (lunge != null && KernelGrants.available()) {
      lunge.rearm(player);
      AdaptApi.scheduler().runEntity(player, () -> lunge.rearm(player), cooldownMillis(level) / 50L + 1L);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || target.isDead()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc arrival = arrival(player, target, getConfig().standOff);
    if (arrival == null) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    if (!LungeHelpers.blink(this, LungeHelpers.RIFT_LUNGE, player, arrival,
        () -> strike(player, target, from, arrival))) {
      return Outcome.MISSED;
    }
    blinkedAt.put(player.uuid(), player.ticksLived());
    return Outcome.INSTANT;
  }

  private void strike(PlayerRef player, LivingRef target, Loc from, Loc arrival) {
    if (!target.isValid() || target.isDead() || !target.location().sameWorld(arrival)
        || target.location().distanceSquared(arrival) > getConfig().reach * getConfig().reach
        || !canDamageTarget(player, target) || getActiveLevel(player) <= 0) {
      return;
    }
    // On Folia the strike lands ticks after the click, so it is marked again.
    blinkedAt.put(player.uuid(), player.ticksLived());
    double swing = player.hasAttribute(Attributes.ATTACK_DAMAGE) ? player.attributeValue(Attributes.ATTACK_DAMAGE) : 1D;
    target.damage(swing, player);
    cue(from.add(0D, 1D, 0D), new FxCue(SwordsDeclarations.CUE_RIFT_STREAK, FxArgs.builder()
        .vector("direction", arrival.position().subtract(from.position())).number("distance", arrival.distance(from)).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx.burst(Particles.PORTAL, 16, 0.4D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 1.3F));
    cue(arrival.add(0D, 1D, 0D), new FxCue(SwordsPairCues.RIFT_ARRIVAL, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .burst(Particles.REVERSE_PORTAL, 12, 0.3D)
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D));
  }

  /** The creature the player swings at, past their reach and no farther than {@code range}, or null. */
  private @Nullable LivingRef aimed(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    UUID self = player.uuid();
    RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), range, 0.3D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(self) && !entity.has(EntityTrait.ARMOR_STAND));
    if (hit == null || !(hit.entity() instanceof LivingRef target) || target.isDead()
        || eye.position().distance(hit.position()) <= getConfig().reach || !canDamageTarget(player, target)) {
      return null;
    }
    boolean allowed = target instanceof PlayerRef ? canPVP(player, target.location()) : canPVE(player, target);
    return allowed ? target : null;
  }

  /** A clear spot {@code standOff} blocks short of the target on your side, facing it, or null. */
  static @Nullable Loc arrival(PlayerRef player, LivingRef target, double standOff) {
    Vec3 back = player.location().position().subtract(target.location().position()).withY(0D);
    Vec3 away = back.lengthSquared() < 1.0E-6D ? LungeHelpers.facing(player).multiply(-1D) : back.normalize();
    Loc base = target.location().add(away.multiply(standOff));
    Loc facing = base.withRotation(player.location().yaw(), player.location().pitch());
    if (LungeHelpers.standable(facing)) {
      return facing;
    }
    Loc raised = facing.add(0D, 1D, 0D);
    return LungeHelpers.standable(raised) ? raised : null;
  }

  @ConfigDescription("A sprinting sword swing at a far creature blinks you to it and lands the swing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks past your reach the blink covers at levels 1, 2 and 3.", impact = "Higher values reach farther targets.")
    double[] blinkBlocksByLevel = {5D, 6D, 8D};
    @ConfigDoc(value = "Your normal reach in blocks; only creatures beyond it pull the blink.", impact = "Higher values leave closer targets to an ordinary swing.")
    double reach = 3D;
    @ConfigDoc(value = "Blocks short of the target you arrive.", impact = "Higher values land you farther from it.")
    double standOff = 1.2D;

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 6000L, 4500L};
    }
  }
}
