package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryRigs;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Discovery leading Rift, first ability: pick a structure kind with a sneaking left click of an ender eye, then throw the eye: it is used up and sets off toward the nearest structure of that kind.
 */
public final class SeekersEye extends PairAbility<SeekersEye.Config> {
  static final Id CUE_HANG = Id.adapt("discovery/seeker_hang");
  private static final Id EYE = Id.minecraft("ender_eye");
  private static final List<Id> KINDS = DiscoveryStructures.SENSED;

  private final Map<UUID, Integer> kinds = playerState();

  public SeekersEye(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_rod"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !EYE.equals(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    if (player.isSneaking() && (e.action() == InteractAction.LEFT_CLICK_AIR || e.action() == InteractAction.LEFT_CLICK_BLOCK)) {
      cycle(player);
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
    Loc launch = FxAnchors.hand(player, Hand.MAIN_HAND);
    Loc end = launch.add(direction.multiply(getConfig().flightBlocks)).add(0D, 2D, 0D);
    int flight = flightTicks(launch.position().distance(end.position()), getConfig().eyeSpeed);
    Vec3 throwing = end.position().subtract(launch.position()).normalize().multiply(getConfig().eyeSpeed);
    AtomicBoolean hung = new AtomicBoolean();
    if (BoltPort.current().fire(player, launch, throwing, BoltSpec.builder(AdaptIds.EntityStyles.BOLT).gravity(0D)
        .trail(Particles.PORTAL.type()).shows(EYE).lifetimeTicks(flight)
        .onHit((BoltHit hit) -> {
          if (hung.compareAndSet(false, true)) {
            hang(player, hit.at());
          }
        }).build()).isEmpty()) {
      Looks.tether(this, launch, end, 20, new Rgb(170, 110, 230), FxKind.AESTHETIC, player);
    }
    AdaptApi.scheduler().runAt(end, () -> {
      if (hung.compareAndSet(false, true)) {
        hang(player, end);
      }
    }, flight);
    long distance = Math.round(Math.sqrt(Math.pow(found.x() - eye.x(), 2) + Math.pow(found.z() - eye.z(), 2)));
    HudStatus.ambient(player, this, TextFormat.LIGHT_PURPLE + DiscoverySixthSense.structureName(null, type) + " "
        + TextFormat.YELLOW + DiscoverySixthSense.compassDirection(direction.x(), direction.z()) + " " + TextFormat.GRAY + distance);
    return Outcome.INSTANT;
  }

  /** Ticks the eye flies to cover {@code blocks} at {@code speed} blocks a tick. */
  static int flightTicks(double blocks, double speed) {
    return Math.max(1, (int) Math.ceil(blocks / Math.max(0.05D, speed)));
  }

  /** The eye hangs bobbing where its flight ended for its hang time, then breaks. */
  private void hang(PlayerRef player, Loc at) {
    int ticks = Math.max(2, getConfig().eyeHangTicks);
    cue(at, new FxCue(CUE_HANG, FxArgs.builder().integer("ticks", ticks).id("item", EYE).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
          ItemRef item = PairFinds.item("ender_eye", 1);
          DiscoveryRigs.tip(this, at, item, Vec3.ZERO, 0.4D, Quat.IDENTITY, Quat.IDENTITY, 1, ticks, player);
          timeline(at, FxKind.AESTHETIC, player).duration(ticks).priority(FxPriority.TRANSITION)
              .frame((FxEmitter f, int tick, double progress) -> {
                if (tick % 4 == 0 && tick < ticks - 1) {
                  f.particle(Particles.PORTAL, 2, 0D, 0D, 0D, 0.2D, 0D);
                }
                if (tick == ticks - 1) {
                  f.particle(Particles.itemCrack(item), 6, 0D, 0D, 0D, 0.1D, 0.05D);
                  f.sound(Sounds.ENTITY_ENDER_EYE_DEATH, 0.7F, 1.0F);
                }
              }).start();
        });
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
