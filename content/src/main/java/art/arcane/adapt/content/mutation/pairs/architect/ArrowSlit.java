package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Architect leading Ranged, second ability: a shot fired through a one block gap in a wall you built hits harder and
 * shows its path.
 */
public final class ArrowSlit extends PairAbility<ArrowSlit.Config> {
  private static final DataKey<Double> SLIT = DataKey.adapt("arrow-slit-bonus", DataCodecs.DOUBLE);
  private final PlacedBlocks placed = new PlacedBlocks(1024);

  public ArrowSlit(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageBonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (!e.isCancelled() && e.shooter() instanceof PlayerRef player && e.projectile() instanceof ProjectileRef shot
        && ShotFilter.launcher(getConfig().launchers, e.bow()) && ShotFilter.projectile(getConfig().projectiles, shot)
        && getActiveLevel(player) > 0 && throughSlit(player)) {
      fire(player, null, player.eyeLocation(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager();
    Double bonus = damager == null || damager.data() == null ? null : damager.data().get(SLIT);
    if (bonus != null && bonus > 0D) {
      e.setDamage(e.damage() * (1D + bonus));
      damager.data().remove(SLIT);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent e = context(EntityShootBowEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    EntityRef arrow = e.projectile();
    arrow.data().set(SLIT, byLevel(getConfig().damageBonusByLevel, use.level()));
    Vec3 path = arrow.velocity().normalize().multiply(getConfig().pathLength);
    Loc eye = use.player().eyeLocation();
    if (!ArchitectMarks.stroke(use.player(), getId().toString(), arrow.uuid().toString(), eye, eye.add(path),
        ArchitectMarks.CHALK, 20)) {
      Looks.tetherRig(this, eye.add(0D, -0.2D, 0D), eye.add(path), 20, new Rgb(236, 236, 228), FxKind.FUNCTIONAL,
          use.player());
    }
    return Outcome.INSTANT;
  }

  /** True when, within two blocks of the bow along the aim, the open cell the shot passes has your blocks on both sides. */
  private boolean throughSlit(PlayerRef player) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    Vec3 side = new Vec3(-look.z(), 0D, look.x());
    if (side.lengthSquared() < 1.0E-4D) {
      return false;
    }
    side = side.normalize();
    WorldRef world = player.world();
    for (double along = 0.75D; along <= getConfig().reach; along += 0.5D) {
      Vec3 point = eye.position().add(look.multiply(along));
      BlockRef cell = world.blockAt(point.toBlockPos());
      if (!cell.isPassable()) {
        return false;
      }
      BlockRef left = world.blockAt(point.add(side).toBlockPos());
      BlockRef right = world.blockAt(point.subtract(side).toBlockPos());
      if (!left.equals(cell) && !right.equals(cell) && placed.placedBy(left, player.uuid())
          && placed.placedBy(right, player.uuid())) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Shots fired through a gap in your own wall hit harder and show their path.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added to a shot through a slit at levels 1, 2 and 3.", impact = "Higher values make slit shots hit harder.")
    double[] damageBonusByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "How far from the bow the slit may be, in blocks.", impact = "Higher values count slits farther from you.")
    double reach = 2D;
    @ConfigDoc(value = "Length of the shown shot path, in blocks.", impact = "Higher values show more of the path.")
    double pathLength = 16D;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ANY);
  }
}
