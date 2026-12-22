package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Kinetics, first ability: an arrow fired from well above its target lands like a mace smash, its
 * damage rising with the drop, and at higher levels it throws nearby mobs away as Windburst does.
 */
public final class PlungingShot extends PairAbility<PlungingShot.Config> {
  private static final ProjectileMemo<Double> LAUNCH_Y = ProjectileMemo.create();

  public PlungingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerBlockByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().throwShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && getActiveLevel(player) > 0) {
      LAUNCH_Y.set(ArrowShots.arrow(e), player.location().y());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Double from = LAUNCH_Y.get(e.damager());
    PlayerRef player = from == null ? null : ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || e.isCancelled() || !(e.entity() instanceof LivingRef target) || !TargetRules.harmable(this, player, target)
        || from - e.entity().location().y() <= getConfig().freeDrop || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, e.entity(), e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    Double from = e == null ? null : LAUNCH_Y.get(e.damager());
    if (from == null) {
      return Outcome.MISSED;
    }
    LivingRef target = (LivingRef) e.entity();
    double drop = Math.min(getConfig().maxDrop, from - target.location().y() - getConfig().freeDrop);
    if (target instanceof PlayerRef) {
      drop = Math.min(drop, getConfig().playerDrop);
    }
    e.setDamage(e.damage() + (drop * byLevel(getConfig().damagePerBlockByLevel, use.level())));
    double share = byLevel(getConfig().throwShareByLevel, use.level());
    Loc center = target.location();
    if (share > 0D) {
      double radius = getConfig().throwRadius;
      int thrown = 0;
      for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
        if (thrown >= getConfig().maxThrown || !(entity instanceof LivingRef near) || near.uuid().equals(target.uuid())
            || near.uuid().equals(use.player().uuid()) || !TargetRules.harmable(this, use.player(), near)
            || !TargetRules.movable(use.player(), near) || !target.hasLineOfSight(near)) {
          continue;
        }
        Vec3 away = near.location().position().subtract(center.position()).withY(0D);
        Vec3 push = (away.lengthSquared() < 1.0E-4D ? new Vec3(1D, 0D, 0D) : away.normalize())
            .multiply(getConfig().throwForce * share).withY(getConfig().throwLift * share);
        near.setVelocity(near.velocity().add(push));
        thrown++;
      }
    }
    if (!ShockPort.current().available() || !ShockPort.current().shock(center,
        new ShockSpec(getConfig().throwRadius, Math.max(0.5D, Math.min(3D, drop / 4D)), 10, use.player()))) {
      GearRigs.shock(this, center, 0.3D, 1.6D, GearRigs.CLOUD, 8, FxKind.AESTHETIC, use.player(), GearRigs.EVERYONE);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Shoot downhill to scatter the crowd around your target. Each block past the first three adds damage, up to a limit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks credited after the initial drop.", impact = "Higher values increase the height damage ceiling.")
    double maxDrop = 24D;
    @ConfigDoc(value = "Most blocks credited against another player.", impact = "Higher values raise the PvP damage ceiling.")
    double playerDrop = 8D;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Extra damage per block dropped past the free drop, at levels 1, 2 and 3.", impact = "Higher values reward high shots more.")
    double[] damagePerBlockByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Share of a Windburst throw nearby mobs take at levels 1, 2 and 3.", impact = "Higher values throw nearby mobs harder.")
    double[] throwShareByLevel = {0.4D, 0.7D, 1D};
    @ConfigDoc(value = "Blocks of drop that add nothing.", impact = "Lower values let shorter drops smash.")
    double freeDrop = 3D;
    @ConfigDoc(value = "Blocks around the target within which mobs are thrown.", impact = "Higher values throw a wider crowd.")
    double throwRadius = 3.5D;
    @ConfigDoc(value = "Horizontal speed of a full throw, in blocks per tick.", impact = "Higher values throw mobs farther.")
    double throwForce = 1.2D;
    @ConfigDoc(value = "Upward speed of a full throw, in blocks per tick.", impact = "Higher values throw mobs higher.")
    double throwLift = 0.45D;
    @ConfigDoc(value = "Most mobs one smash throws.", impact = "Higher values throw more of a crowd.")
    int maxThrown = 8;
  }
}
