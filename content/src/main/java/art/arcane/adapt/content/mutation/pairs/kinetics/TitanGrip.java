package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedGrapple;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Unarmed, first ability: in Titan form, Grapple's hurl flies farther. */
public final class TitanGrip extends PairAbility<TitanGrip.Config> {
  private static final Id CUE_HURL = Id.adapt("kinetics/titan_hurl");
  private static final double HURLED_SPEED = 0.5D;
  private static final long HOLD_MILLIS = 6000L;
  private final Map<UUID, Held> held = playerState();
  private final UnarmedHolds.Throwing watcher = this::thrown;

  public TitanGrip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    UnarmedHolds.watch(watcher);
  }

  @Override
  public void unregister() {
    UnarmedHolds.unwatch(watcher);
    super.unregister();
  }

  /** A real hold's throw: the hurl leaves the hand and is scaled the tick after, so it flies as one motion. */
  private void thrown(PlayerRef p, LivingRef target, UnarmedHolds.Release cause) {
    if (!HoldPort.current().available() || getActiveLevel(p) <= 0 || !KineticsKit.titan(p)) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> fire(p, target, target.location(), false), 1L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hurlByLevel, level), 2), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || HoldPort.current().available() || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || ItemKinds.isTool(p.inventory().mainHand()) || getActiveLevel(p) <= 0 || !KineticsKit.titan(p)
        || KineticsKit.learned(UnarmedGrapple.ID, p) <= 0) {
      return;
    }
    Held grab = held.get(p.uuid());
    if (grab != null && System.currentTimeMillis() - grab.at() <= HOLD_MILLIS) {
      held.remove(p.uuid());
      release(p, grab.target());
    } else if (p.isSneaking()) {
      held.put(p.uuid(), new Held(target, System.currentTimeMillis()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    Held grab = e.isSneaking() || HoldPort.current().available() ? null : held.remove(e.player().uuid());
    if (grab != null && System.currentTimeMillis() - grab.at() <= HOLD_MILLIS) {
      release(e.player(), grab.target());
    }
  }

  private void release(PlayerRef p, LivingRef target) {
    AdaptApi.scheduler().runEntity(target, () -> fire(p, target, target.location(), false), 2L);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.isValid()) {
      return Outcome.MISSED;
    }
    Vec3 velocity = target.velocity();
    double flat = Math.sqrt((velocity.x() * velocity.x()) + (velocity.z() * velocity.z()));
    if (flat < HURLED_SPEED) {
      return Outcome.MISSED;
    }
    double scale = byLevel(getConfig().hurlByLevel, use.level());
    target.setVelocity(new Vec3(velocity.x() * scale, velocity.y(), velocity.z() * scale));
    cue(target, KineticsKit.cue(CUE_HURL, this), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> { });
    return Outcome.INSTANT;
  }

  private record Held(LivingRef target, long at) {
  }

  @ConfigDescription("In Mass Shift's Titan form, Grapple's hurl flies farther.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as far the hurl flies at levels 1, 2 and 3.", impact = "Higher values throw grabbed mobs farther.")
    double[] hurlByLevel = {1.25D, 1.5D, 2D};
  }
}
