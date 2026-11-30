package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Nether leading Ranged, second ability: sneak with a wither skeleton skull in hand to see where a throw would fly,
 * as Trajectory Sight shows arrows, and Force Shot's speed carries into the skull you throw.
 */
public final class SightedSkull extends PairAbility<SightedSkull.Config> {
  public SightedSkull(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().forceShareByLevel, level) * getConfig().forceSpeedBonus, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking() || !NetherSkullToss.WITHER_SKELETON_SKULL.equals(player.inventory().mainHand().type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    Loc eye = player.eyeLocation();
    Vec3 dir = eye.direction().normalize();
    double reach = getConfig().previewBlocks;
    fx(eye, FxPriority.TRAIL, FxKind.FUNCTIONAL, player).only(player)
        .line(Particles.SOUL, eye.x() + (dir.x() * reach), eye.y() + (dir.y() * reach), eye.z() + (dir.z() * reach),
            (int) Math.round(reach * 2D));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    PlayerRef player = NetherKit.skullThrower(e.projectile());
    if (!e.isCancelled() && player != null && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileLaunchEvent e = context(ProjectileLaunchEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ProjectileRef skull = e.projectile();
    double bonus = byLevel(getConfig().forceShareByLevel, use.level()) * getConfig().forceSpeedBonus;
    skull.setVelocity(skull.velocity().multiply(1D + bonus));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sneak with a skull to see its path, and thrown skulls fly faster with Force Shot's speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Force Shot's speed bonus a thrown skull gets, at levels 1, 2 and 3.", impact = "Higher values throw skulls faster.")
    double[] forceShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Force Shot's speed bonus at its top level, as a share of the skull's speed.", impact = "Higher values make every level faster.")
    double forceSpeedBonus = 1D;
    @ConfigDoc(value = "Length of the path preview in blocks.", impact = "Higher values show more of the path.")
    double previewBlocks = 24D;
  }
}
