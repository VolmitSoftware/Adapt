package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedShockwave;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * An ability that is a Shockwave Clap. A mutated player no longer has Shockwave Clap itself (Seismic Throw took it
 * in), so the ability claps on the clap's own input (a sneaking bare-hand swing, or the clap binding), and only when its condition holds;
 * {@link #run} decides that and calls {@link #release}.
 *
 * @param <C> the ability's config
 */
public abstract class ClapAbility<C extends ClapAbility.Config> extends PairAbility<C> {
  private final UnarmedShockwave wave = new UnarmedShockwave(this, this::pushed);
  private final Map<UUID, Long> grabMisses = playerState();
  private final UnarmedHolds.Grabbing grabWatcher = (PlayerRef holder, LivingRef target, boolean held) -> {
    if (target == null && !held) {
      grabMisses.put(holder.uuid(), System.currentTimeMillis());
    }
  };
  private Subscription clapKey = Subscription.NONE;

  protected ClapAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  /** A sneak-hit that fails to grab makes the swing that follows a miss, not a clap, for this long. */
  static final long GRAB_MISS_MILLIS = 1_000L;

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_AIR) {
      return;
    }
    PlayerRef player = e.player();
    Long missed = grabMisses.get(player.uuid());
    if (missed != null && System.currentTimeMillis() - missed < GRAB_MISS_MILLIS) {
      return;
    }
    if (player.isSneaking() && BindingRoute.vanilla(player, UnarmedDeclarations.CLAP)) {
      clap(player);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    clapKey = BindingRoute.on(this, UnarmedDeclarations.CLAP, this::clap);
    UnarmedHolds.watchGrab(grabWatcher);
  }

  @Override
  public void unregister() {
    clapKey.cancel();
    UnarmedHolds.unwatchGrab(grabWatcher);
    super.unregister();
  }

  private void clap(PlayerRef player) {
    if (UnarmedKit.bareHanded(player) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  /** Releases the clap's cone from the player with {@code extraForce} more push than the base clap. */
  protected final void release(PlayerRef player, double extraForce) {
    wave.release(cone(player, extraForce, UnarmedShockwave.targetFxLimit(8)));
  }

  /** For claps with their own visuals, keep the same push without the burst or individual impact clouds. */
  protected final void push(PlayerRef player) {
    wave.push(cone(player, 0D, 0));
  }

  private UnarmedShockwave.Wave cone(PlayerRef player, double extraForce, int targetFxLimit) {
    Loc origin = player.location();
    int candidates = UnarmedShockwave.candidateLimit(UnarmedKit.MAX_CREATURES);
    return new UnarmedShockwave.Wave(player, origin, origin.direction().normalize(), getConfig().range,
        getConfig().force + extraForce, getConfig().upwardForce, 0D, getConfig().coneDot, candidates,
        UnarmedShockwave.affectedLimit(getConfig().maxPushed, candidates), targetFxLimit, Set.of(player.uuid()));
  }

  /** The creatures the clap would reach now, nearest first. */
  protected final List<LivingRef> inCone(PlayerRef player) {
    return UnarmedKit.cone(this, player, getConfig().range, getConfig().coneDot, getConfig().maxPushed);
  }

  /** Runs on the player's thread once the wave settled, with the creatures it pushed. */
  protected void pushed(PlayerRef player, List<LivingRef> hits) {
  }

  /** The clap every clap ability shares: Shockwave Clap's reach and push at its top level. */
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the clap reaches, in blocks.", impact = "Higher values reach creatures farther away.")
    double range = 6.5D;
    @ConfigDoc(value = "How hard the clap pushes.", impact = "Higher values throw creatures farther.")
    double force = 1.6D;
    @ConfigDoc(value = "Upward part of the push.", impact = "Higher values lift creatures higher.")
    double upwardForce = 0.4D;
    @ConfigDoc(value = "Look dot a creature needs to be inside the cone.", impact = "Lower values widen the cone.")
    double coneDot = 0.45D;
    @ConfigDoc(value = "Most creatures one clap pushes.", impact = "Higher values push bigger crowds.")
    int maxPushed = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
