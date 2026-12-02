package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Ranged leading Crafting, third ability: a bow shot with a bundle of arrows in the off hand splits, spending extra
 * arrows from the bundle; each extra arrow deals part of the shot's damage.
 */
public final class BundledVolley extends PairAbility<BundledVolley.Config> {
  private static final String BUNDLE = "bundle";

  public BundledVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraArrowsByLevel, level), 1);
    statLore(v, Format.pc(getConfig().extraDamageShare, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0 || bundled(player.inventory().offHand()) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    PlayerRef player = use.player();
    ItemRef bundle = player.inventory().offHand();
    Optional<List<ItemRef>> stored = bundle == null ? Optional.empty() : bundle.bundleContents();
    if (shot == null || stored.isEmpty()) {
      return Outcome.MISSED;
    }
    List<ItemRef> contents = new ArrayList<>(stored.get());
    int extra = take(contents, byLevel(getConfig().extraArrowsByLevel, use.level()));
    if (extra <= 0) {
      return Outcome.MISSED;
    }
    bundle.setBundleContents(contents);
    player.inventory().setOffHand(bundle);
    ProjectileRef arrow = ArrowShots.arrow(shot);
    Vec3 velocity = arrow.velocity();
    double damage = arrow.damage() * getConfig().extraDamageShare;
    ArrowPickup pickup = arrow.pickupRule();
    for (int i = 0; i < extra; i++) {
      double yaw = Math.toRadians(getConfig().spreadDegrees * ((i / 2) + 1) * (i % 2 == 0 ? 1 : -1));
      Vec3 split = rotateYaw(velocity, yaw);
      player.launchProjectile(ArrowShots.ARROW, (ProjectileRef launched) -> {
        launched.setVelocity(split);
        launched.setDamage(damage);
        launched.setCritical(arrow.isCritical());
        launched.setPickupRule(pickup);
      });
    }
    cue(player.eyeLocation(), new FxCue(RangedPairCues.BUNDLED_VOLLEY, FxArgs.builder().integer("arrows", extra).vector("direction", velocity).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 4 + (extra * 2), 0.3D));
    return Outcome.INSTANT;
  }

  private static int bundled(ItemRef bundle) {
    if (bundle == null || bundle.isEmpty() || !BUNDLE.equals(bundle.type().path())) {
      return 0;
    }
    int arrows = 0;
    for (ItemRef item : bundle.bundleContents().orElse(List.of())) {
      if (ArrowShots.holds(item, ArrowShots.ARROW)) {
        arrows += item.amount();
      }
    }
    return arrows;
  }

  /** Removes up to {@code wanted} plain arrows from {@code contents}; how many it removed. */
  private static int take(List<ItemRef> contents, int wanted) {
    int taken = 0;
    for (int i = contents.size() - 1; i >= 0 && taken < wanted; i--) {
      ItemRef item = contents.get(i);
      if (!ArrowShots.holds(item, ArrowShots.ARROW)) {
        continue;
      }
      int use = Math.min(item.amount(), wanted - taken);
      taken += use;
      if (use >= item.amount()) {
        contents.remove(i);
      } else {
        contents.set(i, item.copyWithAmount(item.amount() - use));
      }
    }
    return taken;
  }

  private static Vec3 rotateYaw(Vec3 v, double radians) {
    double cos = Math.cos(radians);
    double sin = Math.sin(radians);
    return new Vec3((v.x() * cos) - (v.z() * sin), v.y(), (v.x() * sin) + (v.z() * cos));
  }

  @ConfigDescription("A bow shot with a bundle of arrows in the off hand splits, spending extra arrows from the bundle.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Extra arrows a split shot spends from the bundle at levels 1, 2 and 3.", impact = "Higher values fire wider volleys.")
    int[] extraArrowsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of the shot's damage each extra arrow deals.", impact = "Higher values make the extra arrows hit harder.")
    double extraDamageShare = 0.4D;
    @ConfigDoc(value = "Angle between the shot and each pair of extra arrows, in degrees.", impact = "Higher values spread the volley wider.")
    double spreadDegrees = 5D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
