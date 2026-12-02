package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Rift, first ability: pick a structure kind with its binding (a sneaking left click of an ender eye
 * where bindings do not reach the server), then throw
 * the eye: it is used up and sets off toward the nearest structure of that kind.
 */
public final class SeekersEye extends PairAbility<SeekersEye.Config> {
  private static final Id EYE = Id.minecraft("ender_eye");
  private static final List<Id> KINDS = DiscoveryStructures.SENSED;

  private final Map<UUID, Integer> kinds = playerState();
  private Subscription cycleKey = Subscription.NONE;

  public SeekersEye(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_rod"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    cycleKey = BindingRoute.on(this, DiscoveryDeclarations.SEEKERS_EYE, this::cycle);
  }

  @Override
  public void unregister() {
    cycleKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !EYE.equals(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    if (player.isSneaking() && (e.action() == InteractAction.LEFT_CLICK_AIR || e.action() == InteractAction.LEFT_CLICK_BLOCK)) {
      if (BindingRoute.vanilla(player, DiscoveryDeclarations.SEEKERS_EYE)) {
        cycle(player);
      }
      return;
    }
    Integer kind = kinds.get(player.uuid());
    if (e.action().isRightClick() && kind != null) {
      fire(player, null, player.location(), false, e);
    }
  }

  private void cycle(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    int next = Math.floorMod(kinds.getOrDefault(player.uuid(), -1) + 1, KINDS.size());
    kinds.put(player.uuid(), next);
    HudStatus.ambient(player, this, TextFormat.LIGHT_PURPLE + DiscoverySixthSense.structureName(null, KINDS.get(next)));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    Integer kind = kinds.get(player.uuid());
    if (e == null || kind == null) {
      return Outcome.MISSED;
    }
    Id type = KINDS.get(kind);
    Loc found = PairFinds.locate(player, type, reach(use.level()));
    e.setCancelled(true);
    if (found == null) {
      HudStatus.ambient(player, this, TextFormat.GRAY + text("none").withMarkup("kind",
          DiscoverySixthSense.structureName(null, type)).resolve());
      return Outcome.MISSED;
    }
    player.inventory().removeItem(EYE, 1);
    player.setCompassTarget(found);
    Loc eye = player.eyeLocation();
    Vec3 direction = new Vec3(found.x() - eye.x(), 0D, found.z() - eye.z()).normalize();
    Loc end = eye.add(direction.multiply(getConfig().flightBlocks)).add(0D, 2D, 0D);
    Vec3 throwing = end.position().subtract(eye.position()).normalize().multiply(getConfig().eyeSpeed);
    if (BoltPort.current().fire(player, eye, throwing, BoltSpec.builder(AdaptIds.EntityStyles.BOLT).gravity(0D)
        .trail(AdaptParticles.MAP_INK.type()).lifetimeTicks(getConfig().eyeHangTicks).build()).isEmpty()) {
      fx(eye, FxPriority.TRANSITION, FxKind.AESTHETIC, player).line(Particles.PORTAL, end.x(), end.y(), end.z(), 24);
    }
    long distance = Math.round(Math.sqrt(Math.pow(found.x() - eye.x(), 2) + Math.pow(found.z() - eye.z(), 2)));
    HudStatus.ambient(player, this, TextFormat.LIGHT_PURPLE + DiscoverySixthSense.structureName(null, type) + " "
        + TextFormat.YELLOW + DiscoverySixthSense.compassDirection(direction.x(), direction.z()) + " " + TextFormat.GRAY + distance);
    return Outcome.INSTANT;
  }

  int reach(int level) {
    return Math.max(16, byLevel(getConfig().reachByLevel, level));
  }

  @ConfigDescription("Pick a structure kind, then throw an ender eye toward the nearest one of it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed of the thrown eye where it flies as a bolt, in blocks per tick.", impact = "Higher values reach the bearing sooner.")
    double eyeSpeed = 0.8D;
    @ConfigDoc(value = "Ticks the thrown eye lasts where it flies as a bolt.", impact = "Higher values keep it hanging longer.")
    int eyeHangTicks = 80;
    @ConfigDoc(value = "Search reach at levels 1, 2 and 3, in blocks.", impact = "Higher values find structures farther away but search longer.")
    int[] reachByLevel = {500, 1000, 2000};
    @ConfigDoc(value = "How far the eye's trail reaches, in blocks.", impact = "Higher values draw a longer trail.")
    double flightBlocks = 12D;
  }
}
