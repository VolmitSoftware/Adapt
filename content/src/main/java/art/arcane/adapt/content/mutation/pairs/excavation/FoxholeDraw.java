package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Excavation leading Ranged, third ability: shots behind a low earthen bank or from a Landshaper shaft you dug fly as if drawn further, and mobs that
 * cannot see you do not turn on you for them. The draw itself is the client's, so a partly drawn shot is topped up
 * toward a full draw instead.
 */
public final class FoxholeDraw extends PairAbility<FoxholeDraw.Config> {
  private static final double FULL_DRAW_SPEED = 3D;
  private final ShaftLog shafts = new ShaftLog();

  public FoxholeDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
    requires(Landshaper.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().drawByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> shafts.put(player, shaft, getConfig().shaftMillis));
    }
  }

  /** Drawing a bow inside the foxhole draws faster on the client and server together, where use speed is shared. */
  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    if (!e.startsItemUse() || !ShotFilter.launcher(getConfig().launchers, item) || getActiveLevel(player) <= 0 || !inCover(player)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0) {
      double share = Math.min(0.9D, byLevel(getConfig().drawByLevel, level));
      UseTimePort.current().scale(player, item.type(), 1D / (1D - share), getConfig().drawWindowTicks);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.shooter() instanceof PlayerRef player && e.projectile() != null
        && ShotFilter.launcher(getConfig().launchers, e.bow()) && getActiveLevel(player) > 0
        && inCover(player) && !e.isCancelled()) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player && shafts.inside(player) != null && getActiveLevel(player) > 0
        && e.entity() instanceof LivingRef mob && !mob.hasLineOfSight(player)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shafts.forget(e.player().uuid());
  }

  /** Crouch and aim over a soft, waist-high block. Only a dug shaft also suppresses unseen aggro. */
  private boolean inCover(PlayerRef player) {
    if (shafts.inside(player) != null) {
      return true;
    }
    if (!player.isSneaking() || !player.isOnGround()) {
      return false;
    }
    Loc feet = player.location();
    Vec3 heading = feet.direction().withY(0D);
    if (heading.lengthSquared() < 1.0E-6D) {
      return false;
    }
    Loc lip = feet.add(heading.normalize());
    if (!lip.world().isChunkLoaded(lip.chunkX(), lip.chunkZ())
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(lip, 0D, 0D))) {
      return false;
    }
    BlockRef cover = lip.world().blockAt(lip);
    return cover.isSolid() && ExcavationSoftFall.isSoftGround(cover.type()) && cover.relative(0, 1, 0).isPassable();
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent e = context(EntityShootBowEvent.class);
    if (e == null || e.projectile() == null) {
      return Outcome.MISSED;
    }
    if (e.shooter() instanceof PlayerRef shooter && UseTimePort.current().factor(shooter, e.bow().type()) > 1D) {
      return Outcome.INSTANT;
    }
    Vec3 velocity = e.projectile().velocity();
    double speed = velocity.length();
    if (speed <= 0.01D || speed >= FULL_DRAW_SPEED) {
      return Outcome.MISSED;
    }
    double topped = Math.min(FULL_DRAW_SPEED, speed + ((FULL_DRAW_SPEED - speed) * byLevel(getConfig().drawByLevel, use.level())));
    e.projectile().setVelocity(velocity.multiply(topped / speed));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Crouch behind a low earthen bank or fire from a Landshaper shaft for a faster draw. The shaft also keeps monsters that cannot see you from targeting you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the missing draw a shot from the shaft makes up at levels 1, 2 and 3.", impact = "Higher values make quick shots fly like full draws.")
    double[] drawByLevel = {0.25D, 0.4D, 0.55D};
    @ConfigDoc(value = "Ticks a bow drawn in the shaft keeps the faster draw.", impact = "Higher values cover slower, held draws.")
    int drawWindowTicks = 60;
    @ConfigDoc(value = "Milliseconds a dug shaft counts as your foxhole.", impact = "Higher values let you come back to older shafts.")
    long shaftMillis = 300_000L;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
  }
}
