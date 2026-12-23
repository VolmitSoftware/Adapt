package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Rift, first ability: a bow shot with an ender pearl in the off hand carries the pearl on the arrow,
 * and you teleport to where it lands; the pearl is spent. A landing past the range cap, or with no room to stand,
 * spends the pearl without moving you.
 */
public final class ArrowPearl extends PairAbility<ArrowPearl.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  /** How far off a struck wall the feet land: half a player's width and a little more. */
  private static final double WALL_GAP = 0.4D;
  private static final ProjectileMemo<Carried> CARRIED = ProjectileMemo.create();

  public ArrowPearl(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || !ArrowShots.holds(player.inventory().offHand(), ENDER_PEARL) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    Carried carried = CARRIED.get(e.projectile());
    PlayerRef player = carried == null || e.isCancelled() ? null : ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (player == null) {
      return;
    }
    CARRIED.remove(e.projectile());
    Loc landing = landing(e);
    if (!player.isOnline() || !landing.world().uid().equals(player.world().uid())
        || landing.distanceSquared(carried.from()) > carried.range() * carried.range() || !roomAt(landing)) {
      cue(e.projectile().location(), FxCue.of(RangedPairCues.PEARL_FIZZLE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.burst(Particles.PORTAL, 10, 0.3D));
      return;
    }
    Loc to = new Loc(landing.world(), landing.x(), landing.y(), landing.z(), player.location().yaw(), player.location().pitch());
    AdaptApi.scheduler().runEntity(player, () -> {
      cue(player.location(), FxCue.of(RangedFidelity.CUE_ARROW_PEARL), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter emitter) -> emitter.burst(Particles.REVERSE_PORTAL, 12, 0.4D));
      player.teleport(to, TeleportCause.ENDER_PEARL);
      player.setFallDistance(0F);
      cue(to, FxCue.of(RangedFidelity.CUE_ARROW_PEARL), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter emitter) -> {
          });
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    PlayerRef player = use.player();
    ItemRef pearl = player.inventory().offHand();
    if (shot == null || !ArrowShots.holds(pearl, ENDER_PEARL)) {
      return Outcome.MISSED;
    }
    ArrowShots.tip(ArrowShots.arrow(shot), pearl);
    if (player.gameMode() != GameMode.CREATIVE) {
      pearl.setAmount(pearl.amount() - 1);
      player.inventory().setOffHand(pearl.amount() <= 0 ? AdaptApi.platform().host().items().empty() : pearl);
    }
    CARRIED.set(ArrowShots.arrow(shot), new Carried(player.location(), byLevel(getConfig().rangeByLevel, use.level())));
    cue(player.location(), new FxCue(RangedPairCues.PEARL_NOCK, FxArgs.builder()
            .vector("direction", player.eyeLocation().direction()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.PORTAL, 8, 0.3D));
    return Outcome.INSTANT;
  }

  private static Loc landing(ProjectileHitEvent e) {
    Loc at = e.projectile().location();
    if (e.hitBlock() != null && e.hitFace() == BlockFace.UP) {
      return new Loc(at.world(), at.x(), e.hitBlock().y() + 1D, at.z());
    }
    if (e.hitBlock() != null && e.hitFace() != null && e.hitFace().isHorizontal()) {
      at = at.add(e.hitFace().dx() * WALL_GAP, 0D, e.hitFace().dz() * WALL_GAP);
    }
    return new Loc(at.world(), at.x(), Math.floor(at.y()), at.z());
  }

  private static boolean roomAt(Loc feet) {
    WorldRef world = feet.world();
    return world.blockAt(feet).isPassable() && world.blockAt(feet.add(0D, 1D, 0D)).isPassable();
  }

  private record Carried(Loc from, double range) {
  }

  @ConfigDescription("A bow shot with an ender pearl in the off hand takes you to where the arrow lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Farthest landing, in blocks from where you shot, at levels 1, 2 and 3.", impact = "Higher values carry you farther.")
    double[] rangeByLevel = {30D, 45D, 60D};

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
