package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/** Agility leading Rift, third ability: a shot Untouchable sidesteps blinks you a few blocks to the side instead. */
public final class BlinkReflex extends PairAbility<BlinkReflex.Config> {
  private static final Id CUE = Id.adapt("agility/blink_reflex");
  private final AgilityMoves.DodgeSpotter dodges = new AgilityMoves.DodgeSpotter();

  public BlinkReflex(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blinkBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      dodges.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageByEntityEvent e) {
    ProjectileRef shot = dodges.dodged(e);
    if (shot != null && e.entity() instanceof PlayerRef player) {
      fire(player, null, player.location(), false, shot);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 look = player.location().direction().withY(0D);
    if (look.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    look = look.normalize();
    double blocks = byLevel(getConfig().blinkBlocksByLevel, use.level());
    double side = ThreadLocalRandom.current().nextBoolean() ? 1D : -1D;
    Loc destination = landing(player, new Vec3(-look.z() * side, 0D, look.x() * side), blocks);
    if (destination == null) {
      destination = landing(player, new Vec3(look.z() * side, 0D, -look.x() * side), blocks);
    }
    Loc from = player.location();
    destination = destination == null ? null : RiftBlink.admitPredicted(this, player, from, destination);
    if (destination == null) {
      return Outcome.MISSED;
    }
    Vec3 crossed = destination.position().subtract(from.position());
    if (!MotionPush.blink(player, crossed)) {
      RiftTeleports.blinking(player, destination);
      player.teleport(destination, TeleportCause.PLUGIN);
    }
    cue(from, new FxCue(CUE, FxArgs.builder().id("ability", getId()).number("dx", crossed.x()).number("dy", 0D).number("dz", crossed.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.PORTAL, 12, 0.4D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.6F));
    cue(destination, new FxCue(CUE, FxArgs.builder().id("ability", getId()).number("dx", -crossed.x()).number("dy", 0D).number("dz", -crossed.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.REVERSE_PORTAL, 8, 0.3D));
    return Outcome.INSTANT;
  }

  /**
   * The farthest safe spot up to {@code blocks} along {@code side} with nothing solid in between, at least one block
   * away, or null.
   */
  private static Loc landing(PlayerRef player, Vec3 side, double blocks) {
    Loc from = player.location();
    for (double step = Math.floor(blocks); step >= 1D; step--) {
      Loc candidate = from.add(side.multiply(step));
      if (RiftBlinkPath.isSafeDestination(candidate, player.height())
          && RiftBlinkPath.hasClearSight(from.add(0D, 0.5D, 0D), candidate.add(0D, 0.5D, 0D))
          && RiftBlinkPath.hasClearSight(from.add(0D, 1.5D, 0D), candidate.add(0D, 1.5D, 0D))) {
        return candidate;
      }
    }
    return null;
  }

  @ConfigDescription("A shot you sidestep while sprinting blinks you a few blocks to the side.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest blink to the side at levels 1, 2 and 3, in blocks.", impact = "Higher values carry you further out of the line of fire.")
    double[] blinkBlocksByLevel = {2D, 3D, 4D};

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
