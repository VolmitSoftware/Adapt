package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Discovery leading Ranged, second ability: a Cartographer Pulse with a bow in your off hand also fires a burning flare
 * arrow toward the structure and leaves a long marker line pointing at it.
 */
public final class PulseFlare extends PairAbility<PulseFlare.Config> {
  private Subscription pulseHook = Subscription.NONE;

  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id LINE_BLOCK = Id.minecraft("red_stained_glass");
  private static final Rgb FLARE = new Rgb(255, 90, 40);

  private final StatWatch pulses = new StatWatch();

  public PulseFlare(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(flareTicks(level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    if (PairFinds.pulseClick(e)) {
      beforePulse(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    if (PairFinds.pulseClick(e)) {
      afterPulse(e.player());
    }
  }

  private void beforePulse(PlayerRef player) {
    if (getActiveLevel(player) > 0 && ItemKinds.isRanged(player.inventory().offHand())) {
      pulses.before(player.uuid(), statOf(player, StatWatch.PULSES));
    }
  }

  private void afterPulse(PlayerRef player) {
    if (pulses.rose(player.uuid(), statOf(player, StatWatch.PULSES))) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    Subscription before = DiscoveryCartographerPulse.PRESSES.before(this, this::beforePulse);
    Subscription after = DiscoveryCartographerPulse.PRESSES.after(this, this::afterPulse);
    pulseHook = () -> {
      before.cancel();
      after.cancel();
    };
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pulses.forget(e.player().uuid());
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc target = PairFinds.pulseTarget(player);
    if (target == null || !player.inventory().contains(ARROW, 1)) {
      return Outcome.MISSED;
    }
    Loc eye = player.eyeLocation();
    Vec3 direction = target.position().subtract(eye.position()).normalize();
    Vec3 flight = new Vec3(direction.x(), Math.max(0.35D, direction.y()), direction.z()).normalize().multiply(getConfig().flareSpeed);
    player.inventory().removeItem(ARROW, 1);
    Loc base = new Loc(target.world(), target.x(), eye.y(), target.z());
    MarkViews.beam(getId().toString(), "flare-beam", player, base, FLARE, flareTicks(use.level()) * 4);
    if (BoltPort.current().fire(player, eye.add(direction.multiply(0.65D)), flight,
        BoltSpec.builder(AdaptIds.EntityStyles.BOLT).trail(AdaptParticles.EMBER.type()).lifetimeTicks(flareTicks(use.level())).build()).isPresent()) {
      return Outcome.INSTANT;
    }
    player.launchProjectile(ARROW, (ProjectileRef arrow) -> {
      arrow.setVelocity(flight);
      arrow.setFireTicks(flareTicks(use.level()));
      arrow.setGlowing(true);
    });
    Loc start = eye.add(direction.multiply(0.65D));
    MarkViews.line(getId().toString(), "flare", player, start, start.add(direction.multiply(getConfig().lineBlocks)),
        AdaptApi.platform().host().items().blockState(LINE_BLOCK), FLARE, 0.12D, flareTicks(use.level()));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    pulseHook.cancel();
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  int flareTicks(int level) {
    return Math.max(20, byLevel(getConfig().flareTicksByLevel, level));
  }

  @ConfigDescription("A Cartographer Pulse with a bow in your off hand fires a flare and leaves a marker toward the structure.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the flare and its marker last at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the marker up longer.")
    int[] flareTicksByLevel = {600, 1200, 1800};
    @ConfigDoc(value = "Speed of the flare arrow.", impact = "Higher values fire the flare farther.")
    double flareSpeed = 3D;
    @ConfigDoc(value = "Length of the marker line, in blocks.", impact = "Higher values draw a longer marker.")
    double lineBlocks = 24D;
  }
}
