package art.arcane.adapt.content.mutation.pairs.chronos;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Axes, first ability: sneak and click a clock to rewind your last thrown axe, clearing its throw
 * cooldown and pulling it into your hand when it lies where its flight ended. Worldsplitter axes fly home on their own,
 * so most rewinds only clear the cooldown. A throw is the axe leaving your hand on a click that put it on cooldown.
 */
public final class RewoundThrow extends PairAbility<RewoundThrow.Config> {
  private static final Id CUE = Id.adapt("chronos/rewound_throw");

  private static final double FIND_RADIUS = 2.5D;
  private static final double LAUNCH_RADIUS = 2.5D;
  /** Degrees per tick the recalled axe turns, against the way it was thrown. */
  private static final double RECALL_SPIN = 36D;
  private static final int RECALL_TICKS = 60;
  private final Map<UUID, Id> raised = new ConcurrentHashMap<>();
  private Subscription bound = Subscription.NONE;
  private final Map<UUID, Throw> throwsByPlayer = new ConcurrentHashMap<>();
  private final Map<UUID, UUID> ownersByBall = new ConcurrentHashMap<>();

  public RewoundThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  private record Throw(UUID ball, Id axe, Loc landed) {
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void watchThrow(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    if (ItemKinds.isAxe(hand) && getActiveLevel(player) > 0) {
      raised.put(player.uuid(), hand.type());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void seeThrow(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    Id axe = raised.remove(player.uuid());
    if (axe == null || axe.equals(player.inventory().mainHand().type()) || !player.hasCooldown(axe)) {
      return;
    }
    Loc eye = player.eyeLocation();
    for (EntityRef entity : player.world().nearbyEntities(eye.position(), LAUNCH_RADIUS, LAUNCH_RADIUS, LAUNCH_RADIUS)) {
      if (entity instanceof ProjectileRef ball && player.uuid().equals(ball.shooterId()) && ball.item() != null
          && axe.equals(ball.item().type())) {
        Throw previous = throwsByPlayer.put(player.uuid(), new Throw(ball.uuid(), axe, null));
        if (previous != null) {
          ownersByBall.remove(previous.ball());
        }
        ownersByBall.put(ball.uuid(), player.uuid());
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    landed(e.projectile());
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityRemoveEvent e) {
    landed(e.entity());
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, ChronosDeclarations.CLOCK, this::bound);
  }

  @Override
  public void unregister() {
    bound.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.PHYSICAL && BindingRoute.vanilla(player, ChronosDeclarations.CLOCK)
        && player.isSneaking() && RecallKit.holdsClock(player)
        && throwsByPlayer.containsKey(player.uuid()) && getActiveLevel(player) > 0
        && fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerQuitEvent e) {
    UUID player = e.player().uuid();
    raised.remove(player);
    Throw known = throwsByPlayer.remove(player);
    if (known != null) {
      ownersByBall.remove(known.ball());
    }
  }

  private void bound(PlayerRef player) {
    if (throwsByPlayer.containsKey(player.uuid())
        && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Throw known = throwsByPlayer.get(player.uuid());
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (known == null || known.landed() == null || !known.landed().sameWorld(player.location())
        || known.landed().distanceSquared(player.location()) > range * range) {
      return Outcome.MISSED;
    }
    ItemEntityRef dropped = find(known);
    if (dropped == null && !player.hasCooldown(known.axe())) {
      return Outcome.MISSED;
    }
    throwsByPlayer.remove(player.uuid(), known);
    Loc from = known.landed();
    if (dropped != null) {
      from = dropped.location();
      ItemRef axe = dropped.item().copy();
      if (!recall(player, dropped, axe)) {
        dropped.remove();
        ChronosFidelity.fly(axe, from, player);
        give(player, axe);
      }
    }
    player.setCooldown(known.axe(), 0);
    Worldsplitter throwing = owned(Worldsplitter.ID, Worldsplitter.class);
    if (throwing != null) {
      throwing.throwing.cooldowns.clear(player.uuid());
    }
    Loc eye = player.eyeLocation();
    cue(from.add(0D, 0.3D, 0D), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .line(Particles.REVERSE_PORTAL, eye.x(), eye.y(), eye.z(), 12));
    return Outcome.INSTANT;
  }

  /**
   * Where thrown items are real, the landed axe lifts and flies back into the hand spinning backward, and is handed
   * over when it arrives. False when it could not be thrown back.
   */
  private static boolean recall(PlayerRef player, ItemEntityRef dropped, ItemRef axe) {
    if (!ThrownPort.current().available()) {
      return false;
    }
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM)
        .spin(-RECALL_SPIN)
        .gravity(0D)
        .drag(0D)
        .lifetimeTicks(RECALL_TICKS)
        .onReturn((Thrown thrown) -> AdaptApi.scheduler().runEntity(player, () -> give(player, axe)))
        .build();
    return ThrownPort.current().recallItem(dropped, player, spec).isPresent();
  }

  private static void give(PlayerRef player, ItemRef axe) {
    if (player.inventory().mainHand().isEmpty()) {
      player.inventory().setMainHand(axe);
      return;
    }
    for (ItemRef overflow : player.inventory().addItem(axe)) {
      player.world().dropItem(player.location().position(), overflow);
    }
  }

  private void landed(EntityRef entity) {
    UUID owner = ownersByBall.remove(entity.uuid());
    if (owner == null) {
      return;
    }
    throwsByPlayer.computeIfPresent(owner, (UUID id, Throw known) -> known.ball().equals(entity.uuid()) && known.landed() == null
        ? new Throw(known.ball(), known.axe(), entity.location()) : known);
  }

  private static ItemEntityRef find(Throw known) {
    Loc at = known.landed();
    if (at.world() == null) {
      return null;
    }
    ItemEntityRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), FIND_RADIUS, FIND_RADIUS, FIND_RADIUS)) {
      if (entity instanceof ItemEntityRef item && entity.isValid() && known.axe().equals(item.item().type())) {
        double distance = entity.location().distanceSquared(at);
        if (distance < best) {
          best = distance;
          nearest = item;
        }
      }
    }
    return nearest;
  }

  @ConfigDescription("Sneak and click a clock to rewind your last thrown axe and clear its throw cooldown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the fallen axe may be from you, in blocks, at levels 1, 2 and 3.", impact = "Higher values recall axes from farther away.")
    double[] rangeByLevel = {16D, 32D, 48D};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
