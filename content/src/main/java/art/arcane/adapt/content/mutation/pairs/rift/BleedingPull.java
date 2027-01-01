package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Swords, third ability: while your Void Magnet is armed, each pulse drags the creatures your Witherblade has bled, and
 * that still wither, a step toward you.
 */
public final class BleedingPull extends PairAbility<BleedingPull.Config> {
  private static final Id CUE = Id.adapt("rift/bleeding_pull");

  private static final Id WITHER = Id.minecraft("wither");
  private static final int MAX_MARKS = 16;
  private static final double DRAG_SHARE = 0.45D;
  private final Map<UUID, Map<UUID, LivingRef>> bled = new ConcurrentHashMap<>();

  public BleedingPull(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(RiftVoidMagnet.ID, Witherblade.ID);
    setInterval(RiftMagnetPulls.PULSE_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stepByLevel, level), 1), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    RiftMagnetPulls.armed(this, (PlayerRef player, RiftEnderStash.Magnet magnet) -> {
      if (getActiveLevel(player) > 0 && bled.containsKey(player.uuid())) {
        fire(player, null, player.location(), false);
      }
    });
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || target instanceof PlayerRef || getActiveLevel(player) <= 0
        || !ItemKinds.isSword(player.inventory().mainHand()) || target.effect(WITHER) == null) {
      return;
    }
    Witherblade blade = PairAbility.owned(Witherblade.ID, Witherblade.class);
    if (blade == null || !blade.isEnabled() || blade.getActiveLevel(player) <= 0) {
      return;
    }
    Map<UUID, LivingRef> marks = bled.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    if (marks.size() < MAX_MARKS || marks.containsKey(target.uuid())) {
      marks.put(target.uuid(), target);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    bled.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Map<UUID, LivingRef> marks = bled.get(player.uuid());
    if (marks == null) {
      return Outcome.MISSED;
    }
    double step = byLevel(getConfig().stepByLevel, use.level());
    double reach = getConfig().reach;
    Loc center = player.location();
    int pulled = 0;
    for (Iterator<LivingRef> it = marks.values().iterator(); it.hasNext(); ) {
      LivingRef target = it.next();
      if (!target.isValid() || target.isDead() || target.effect(WITHER) == null
          || !target.location().sameWorld(center) || target.location().distanceSquared(center) > reach * reach) {
        it.remove();
        continue;
      }
      if (drag(player, target, step)) {
        pulled++;
        RiftFidelity.tether(player, "bleeding_pull:" + target.uuid(), player.location().add(0D, 1D, 0D),
            target.location().add(0D, target.height() * 0.5D, 0D), (int) Math.max(4L, RiftMagnetPulls.PULSE_MILLIS / 50L));
        RiftFidelity.outline(player, "bleeding_pull:mark:" + target.uuid(), target, RiftFidelity.RIFT,
            (int) Math.max(4L, RiftMagnetPulls.PULSE_MILLIS / 50L), false);
      }
    }
    if (marks.isEmpty()) {
      bled.remove(player.uuid(), marks);
    }
    return pulled > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean drag(PlayerRef player, LivingRef target, double step) {
    Loc from = target.location();
    Loc to = player.location();
    double dx = to.x() - from.x();
    double dz = to.z() - from.z();
    double distance = Math.sqrt((dx * dx) + (dz * dz));
    double move = Math.min(step, distance - getConfig().closest);
    if (move <= 0.05D || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(target))
        || isProtectedFriendly(player, target) || !canPVE(player, target)) {
      return false;
    }
    Loc dest = from.add((dx / distance) * move, 0D, (dz / distance) * move);
    BlockRef feet = dest.world().blockAt(dest);
    if (!feet.isPassable() || !feet.relative(0, 1, 0).isPassable()) {
      return false;
    }
    if (RiftFidelity.registered()) {
      double speed = move * DRAG_SHARE;
      target.setVelocity(new Vec3((dx / distance) * speed, Math.max(0.05D, target.velocity().y()), (dz / distance) * speed));
    } else {
      target.teleport(dest, TeleportCause.PLUGIN);
    }
    cue(from.add(0D, 1D, 0D), new FxCue(CUE, RiftCues.path(from, dest)), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.PORTAL, 6, 0, 0.3D, 0, 0.3D, 0.05D));
    return true;
  }

  @ConfigDescription("Your armed Void Magnet drags the creatures your sword has bled toward you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks a bleeding creature is dragged per pulse at levels 1, 2 and 3.", impact = "Higher values close the gap faster.")
    double[] stepByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Farthest a bleeding creature can be, in blocks, and still be dragged.", impact = "Higher values reach creatures that ran farther.")
    double reach = 16D;
    @ConfigDoc(value = "Closest a creature is dragged to you, in blocks.", impact = "Lower values pull creatures right up to you.")
    double closest = 1.5D;
  }
}
