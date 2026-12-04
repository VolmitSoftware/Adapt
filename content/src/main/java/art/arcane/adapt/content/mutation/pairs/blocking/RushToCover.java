package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Agility, third ability: sneak while blocking toward an ally in reach and you dash to their side,
 * where Interpose covers them. A running start carries the dash farther.
 */
public final class RushToCover extends ShieldAbility<RushToCover.Config> {
  private Subscription rushKey = Subscription.NONE;

  public RushToCover(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"), Hook.INTERPOSE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && BindingRoute.vanilla(e.player(), BlockingDeclarations.RUSH)) {
      rush(e.player());
    }
  }

  @Override
  protected void onRuntimeActivated() {
    rushKey = BindingRoute.on(this, BlockingDeclarations.RUSH, this::rush);
  }

  @Override
  public void unregister() {
    rushKey.cancel();
    super.unregister();
  }

  private void rush(PlayerRef p) {
    if (!p.isBlocking() || !BlockingShields.held(this, p) || getActiveLevel(p) <= 0) {
      return;
    }
    PlayerRef ally = allyAhead(p, byLevel(getConfig().reachByLevel, getActiveLevel(p)));
    if (ally != null) {
      fire(p, ally, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef ally = use.target();
    PlayerRef p = use.player();
    if (ally == null || !ally.isValid()) {
      return Outcome.MISSED;
    }
    Vec3 toward = ally.location().position().subtract(p.location().position()).withY(0);
    double gap = toward.length() - getConfig().stopShort;
    if (gap <= 0.5D) {
      return Outcome.MISSED;
    }
    double speed = Math.min(getConfig().maxSpeed, gap * getConfig().speedPerBlock) * (p.isSprinting() ? getConfig().runningStart : 1D);
    GuardFx.tether(this, p, ally, BlockingDeclarations.CUE_INTERPOSE, null, p, (FxEmitter none) -> {
    });
    if (!GuardFx.fire(p, BlockingDeclarations.KERNEL_RUSH, use.level())) {
      p.setVelocity(toward.normalize().multiply(speed).withY(getConfig().lift));
    }
    cue(p.location(), new FxCue(BlockingDeclarations.CUE_COVER_DASH, FxArgs.builder().vector("direction", toward).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
        .particle(Particles.CLOUD, 8, 0, 0.3D, 0.1D, 0.3D, 0.05D)
        .sound(Sounds.ITEM_SHIELD_BLOCK, 0.7F, 1.4F));
    return Outcome.INSTANT;
  }

  private static @Nullable PlayerRef allyAhead(PlayerRef p, double reach) {
    Vec3 look = p.eyeLocation().direction().withY(0);
    if (look.lengthSquared() < 1.0E-6D) {
      return null;
    }
    Vec3 facing = look.normalize();
    PlayerRef best = null;
    double bestDistance = reach * reach;
    for (EntityRef near : p.nearbyEntities(reach, reach, reach)) {
      if (!(near instanceof PlayerRef ally) || ally.uuid().equals(p.uuid()) || ally.isDead()) {
        continue;
      }
      Vec3 to = ally.location().position().subtract(p.location().position()).withY(0);
      double distance = to.lengthSquared();
      if (distance > 1.0E-6D && distance <= bestDistance && to.normalize().dot(facing) >= 0.9D) {
        bestDistance = distance;
        best = ally;
      }
    }
    return best;
  }

  @ConfigDescription("Sneak while blocking toward an ally in reach to dash to their side and cover them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to the farthest ally you can rush to at levels 1, 2 and 3.", impact = "Higher values reach allies farther away.")
    double[] reachByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Dash speed per block of distance to cover.", impact = "Higher values carry you farther.")
    double speedPerBlock = 0.3D;
    @ConfigDoc(value = "Fastest dash before a running start.", impact = "Higher values let long rushes arrive.")
    double maxSpeed = 2.2D;
    @ConfigDoc(value = "Dash speed multiplier when you were sprinting, as Wind Up builds speed.", impact = "Higher values reward a running start.")
    double runningStart = 1.3D;
    @ConfigDoc(value = "Upward push that keeps the dash off the ground.", impact = "Higher values hop higher.")
    double lift = 0.25D;
    @ConfigDoc(value = "Blocks short of the ally the dash aims to stop.", impact = "Higher values stop farther from them.")
    double stopShort = 1.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 12_000L};
    }
  }
}
