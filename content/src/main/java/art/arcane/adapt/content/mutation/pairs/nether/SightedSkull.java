package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Nether leading Ranged, second ability: sneak with a wither skeleton skull in hand to see where a throw would fly,
 * as Trajectory Sight shows arrows, and Force Shot's speed carries into the skull you throw.
 */
public final class SightedSkull extends PairAbility<SightedSkull.Config> {
  private static final String PREVIEW = "nether/sighted_skull";
  private static final Rgb PREVIEW_COLOR = Rgb.of(0x5FD3E0);
  private static final int MAX_SEGMENTS = 40;
  private Subscription aimKey = Subscription.NONE;

  public SightedSkull(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    NetherSkullToss.onThrow(getClass().getName(), (PlayerRef player, Thrown skull) -> {
      if (getActiveLevel(player) > 0) {
        fire(player, null, player.location(), false, skull);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().forceShareByLevel, level) * getConfig().forceSpeedBonus, 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    aimKey = BindingRoute.on(this, NetherDeclarations.Bindings.SKULL_AIM, (PlayerRef player) -> {
      if (getActiveLevel(player) > 0 && player.inventory().contains(NetherSkullToss.WITHER_SKELETON_SKULL, 1)) {
        preview(player);
      }
    });
  }

  @Override
  public void unregister() {
    aimKey.cancel();
    aimKey = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!BindingRoute.vanilla(player, NetherDeclarations.Bindings.SKULL_AIM) || !e.isSneaking()
        || !NetherSkullToss.WITHER_SKELETON_SKULL.equals(player.inventory().mainHand().type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    preview(player);
  }

  private void preview(PlayerRef player) {
    Loc eye = player.eyeLocation();
    Vec3 dir = eye.direction().normalize();
    double reach = getConfig().previewBlocks;
    if (NetherSkullToss.real() && MarkPort.current().renders(player)) {
      previewArc(player, eye, dir.multiply(NetherSkullToss.SPEED * (1D + bonus(getActiveLevel(player)))), reach);
      return;
    }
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
    Thrown real = context(Thrown.class);
    if (real != null) {
      real.entity().setVelocity(real.entity().velocity().multiply(1D + bonus(use.level())));
      return Outcome.INSTANT;
    }
    ProjectileLaunchEvent e = context(ProjectileLaunchEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ProjectileRef skull = e.projectile();
    double bonus = byLevel(getConfig().forceShareByLevel, use.level()) * getConfig().forceSpeedBonus;
    skull.setVelocity(skull.velocity().multiply(1D + bonus));
    return Outcome.INSTANT;
  }

  private double bonus(int level) {
    return byLevel(getConfig().forceShareByLevel, level) * getConfig().forceSpeedBonus;
  }

  /**
   * The real skull's own flight from the eye, stepped with its gravity and drawn as private line segments that end
   * at the first solid block, for the thrower only.
   */
  private void previewArc(PlayerRef player, Loc eye, Vec3 velocity, double reach) {
    MarkPort marks = MarkPort.current();
    marks.clearViewer(PREVIEW, player.uuid());
    Vec3 at = eye.position();
    Vec3 step = velocity;
    double travelled = 0D;
    MarkStyle style = MarkStyle.outline(PREVIEW_COLOR);
    for (int segment = 0; segment < MAX_SEGMENTS && travelled < reach; segment++) {
      Vec3 next = at.add(step);
      boolean landed = !player.world().blockAt(eye.withPosition(next)).isPassable();
      marks.line(PREVIEW, Integer.toString(segment), player, eye.withPosition(at), eye.withPosition(next), style, 10);
      if (landed) {
        break;
      }
      travelled += step.length();
      at = next;
      step = step.add(0D, -NetherSkullToss.GRAVITY, 0D);
    }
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
