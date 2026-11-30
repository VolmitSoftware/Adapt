package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Axes, second ability: a blink while your thrown axe flies within range lands you where it is, and the
 * throw ends there so the axe comes back to your hand.
 */
public final class AxeAnchor extends PairAbility<AxeAnchor.Config> {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private final Map<UUID, ProjectileRef> thrown = playerState();

  public AxeAnchor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityWorldEvent e) {
    if (e.phase() != EntityWorldEvent.Phase.ADD || !(e.entity() instanceof ProjectileRef ball)
        || !SNOWBALL.equals(ball.type()) || !ItemKinds.isAxe(ball.item())
        || !(ball.shooter() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    thrown.put(player.uuid(), ball);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (!RiftBlinkShifts.blinked(e) || getActiveLevel(player) <= 0) {
      return;
    }
    ProjectileRef axe = flyingAxe(player, byLevel(getConfig().rangeByLevel, getActiveLevel(player)));
    if (axe != null) {
      fire(player, null, axe.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    thrown.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    PlayerRef player = use.player();
    ProjectileRef axe = flyingAxe(player, byLevel(getConfig().rangeByLevel, use.level()));
    if (e == null || axe == null) {
      return Outcome.MISSED;
    }
    Loc spot = standAt(player, axe.location());
    if (spot == null || !canInteract(player, spot) || !checkRegion(player, spot)) {
      return Outcome.MISSED;
    }
    RiftBlinkShifts.redirect(e, spot);
    thrown.remove(player.uuid());
    axe.remove();
    fx(spot.add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .burst(Particles.REVERSE_PORTAL, 10, 0.4D)
        .sound(Sounds.ITEM_TRIDENT_RETURN, 0.7F, 1.2F);
    return Outcome.INSTANT;
  }

  private @Nullable ProjectileRef flyingAxe(PlayerRef player, double range) {
    ProjectileRef axe = thrown.get(player.uuid());
    if (axe == null) {
      return null;
    }
    if (!axe.isValid() || axe.isDead()) {
      thrown.remove(player.uuid());
      return null;
    }
    Loc here = player.location();
    Loc there = axe.location();
    return here.sameWorld(there) && here.distanceSquared(there) <= range * range ? axe : null;
  }

  /** The spot under the flying axe when you fit there, else the spot below that or above it. */
  private static @Nullable Loc standAt(PlayerRef player, Loc axe) {
    Loc feet = new Loc(axe.world(), axe.x(), Math.floor(axe.y()), axe.z());
    for (double rise : new double[]{0D, -1D, 1D}) {
      Loc spot = feet.add(0D, rise, 0D);
      if (RiftBlinkPath.isSafeDestination(spot, player.height())) {
        return spot;
      }
    }
    return null;
  }

  @ConfigDescription("A blink while your thrown axe flies within range takes you to it and brings it back to your hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How near your thrown axe must be for the blink to go to it at levels 1, 2 and 3, in blocks.", impact = "Higher values reach axes thrown further away.")
    double[] rangeByLevel = {12D, 16D, 20D};
  }
}
