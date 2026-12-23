package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Ranged, second ability: sneak with a wither skeleton skull in hand to see where a throw would fly,
 * as Trajectory Sight shows arrows, and Force Shot's speed carries into the skull you throw. The Adapt client draws
 * the arc itself every frame from the live aim; elsewhere the server draws it, following the aim where the thrower
 * can be shown private lines.
 */
public final class SightedSkull extends PairAbility<SightedSkull.Config> {
  private static final String PREVIEW = "nether/sighted_skull";
  private static final Rgb PREVIEW_COLOR = Rgb.of(0x5FD3E0);
  private static final int MAX_SEGMENTS = 40;
  /** How often the server checks that a client-drawn sight should still show, in ticks. */
  private static final int WATCH_TICKS = 2;
  private final Map<UUID, FxAttach> sights = new ConcurrentHashMap<>();
  /** Per thrower: the running redraw of a server-drawn path. */
  private final Map<UUID, Object> aims = new ConcurrentHashMap<>();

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
  public void unregister() {
    sights.values().forEach(FxAttach::end);
    sights.clear();
    aims.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking()) {
      endSight(player);
      return;
    }
    if (!holdsSkull(player) || getActiveLevel(player) <= 0 || clientSight(player)) {
      return;
    }
    preview(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    raiseLater(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    raiseLater(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPickupItemEvent e) {
    if (e.entity() instanceof PlayerRef player) {
      raiseLater(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    endSight(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    endSight(e.player());
  }

  /** A skull brought to hand while already sneaking raises the client sight once the hand has changed. */
  private void raiseLater(PlayerRef player) {
    if (!player.isSneaking() || sights.containsKey(player.uuid()) || !NetherSkullToss.real()
        || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && player.isSneaking() && holdsSkull(player) && getActiveLevel(player) > 0) {
        clientSight(player);
      }
    }, 1);
  }

  private static boolean holdsSkull(PlayerRef player) {
    return NetherSkullToss.WITHER_SKELETON_SKULL.equals(player.inventory().mainHand().type());
  }

  /** Hands the arc to the thrower's own client with the skull's launch speed and gravity; false where it cannot. */
  private boolean clientSight(PlayerRef player) {
    if (sights.containsKey(player.uuid())) {
      return true;
    }
    if (!NetherSkullToss.real()) {
      return false;
    }
    FxAttach sight = Fx.attach(this, player, new FxCue(NetherDeclarations.Cues.SKULL_SIGHT, FxArgs.builder()
        .entity("owner", player.uuid())
        .number("speed", NetherSkullToss.SPEED * (1D + bonus(getActiveLevel(player))))
        .number("gravity", NetherSkullToss.GRAVITY)
        .build()), FxKind.FUNCTIONAL, player);
    if (!sight.active()) {
      return false;
    }
    sights.put(player.uuid(), sight);
    if (!AdaptApi.scheduler().runEntity(player, () -> watch(player, sight), WATCH_TICKS)) {
      endSight(player);
    }
    return true;
  }

  /** Ends the sight once the thrower stands up, lowers the skull or loses the ability. */
  private void watch(PlayerRef player, FxAttach sight) {
    if (sights.get(player.uuid()) != sight) {
      return;
    }
    if (!player.isOnline() || !player.isSneaking() || !holdsSkull(player) || getActiveLevel(player) <= 0
        || !AdaptApi.scheduler().runEntity(player, () -> watch(player, sight), WATCH_TICKS)) {
      endSight(player);
    }
  }

  private void endSight(PlayerRef player) {
    FxAttach sight = sights.remove(player.uuid());
    if (sight != null) {
      sight.end();
    }
    if (aims.remove(player.uuid()) != null) {
      MarkPort.current().clearViewer(PREVIEW, player.uuid());
    }
  }

  private void preview(PlayerRef player) {
    if (MarkPort.current().renders(player)) {
      Object aim = new Object();
      if (aims.putIfAbsent(player.uuid(), aim) == null) {
        followAim(player, aim);
      }
      return;
    }
    Loc eye = player.eyeLocation();
    Vec3 dir = eye.direction().normalize();
    ElementLooks.guideRig(this, eye.add(dir.multiply(0.8D)), eye.add(dir.multiply(getConfig().previewBlocks)), 40,
        PREVIEW_COLOR, player);
  }

  /** Redraws the path from the live aim until the thrower stands up, lowers the skull or loses the ability. */
  private void followAim(PlayerRef player, Object aim) {
    previewArc(player);
    boolean scheduled = AdaptApi.scheduler().runEntity(player, () -> {
      if (aims.get(player.uuid()) != aim) {
        return;
      }
      if (!player.isOnline() || !player.isSneaking() || !holdsSkull(player) || getActiveLevel(player) <= 0) {
        endSight(player);
      } else {
        followAim(player, aim);
      }
    }, WATCH_TICKS);
    if (!scheduled) {
      endSight(player);
    }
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
   * The skull's own flight from where it leaves the thrower, drawn as private line segments that end at the first
   * solid block, for the thrower only. A real skull falls on its way; a wither skull flies straight.
   */
  private void previewArc(PlayerRef player) {
    boolean real = NetherSkullToss.real();
    double gravity = real ? NetherSkullToss.GRAVITY : 0D;
    double reach = getConfig().previewBlocks;
    Loc eye = player.eyeLocation();
    Loc start = real ? eye : NetherSkullToss.muzzle(eye);
    MarkPort marks = MarkPort.current();
    marks.clearViewer(PREVIEW, player.uuid());
    Vec3 at = start.position();
    Vec3 step = eye.direction().normalize().multiply(NetherSkullToss.SPEED * (1D + bonus(getActiveLevel(player))));
    double travelled = 0D;
    MarkStyle style = MarkStyle.outline(PREVIEW_COLOR);
    for (int segment = 0; segment < MAX_SEGMENTS && travelled < reach; segment++) {
      Vec3 next = at.add(step);
      boolean landed = !player.world().blockAt(start.withPosition(next)).isPassable();
      marks.line(PREVIEW, Integer.toString(segment), player, start.withPosition(at), start.withPosition(next), style, 10);
      if (landed) {
        break;
      }
      travelled += step.length();
      at = next;
      step = step.add(0D, -gravity, 0D);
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
