package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.api.world.ShockPort;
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
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Brewing leading Kinetics, first ability: splash potions you throw burst with Windburst's force, throwing nearby
 * mobs outward and up. You, your teammates and your pets are skipped.
 */
public final class ConcussionFlask extends PairAbility<ConcussionFlask.Config> {
  private static final int MAX_THROWN = 16;

  public ConcussionFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("firework_rocket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().forceShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    if (!e.isCancelled() && e.potion().shooter() instanceof PlayerRef thrower && getActiveLevel(thrower) > 0) {
      fire(thrower, null, e.potion().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc at = e.potion().location();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    double force = windburstForce(player) * byLevel(getConfig().forceShareByLevel, use.level());
    int thrown = 0;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (thrown >= MAX_THROWN) {
        break;
      }
      if (!(entity instanceof LivingRef living) || ally(player, living) || living.location().distance(at) > radius
          || !canDamageTarget(player, living)) {
        continue;
      }
      Vec3 away = living.location().position().subtract(at.position()).withY(0D);
      Vec3 push = away.lengthSquared() < 0.0001D ? Vec3.ZERO : away.normalize().multiply(force);
      living.setVelocity(push.add(0D, force * 0.6D, 0D));
      thrown++;
    }
    ShockPort shock = ShockPort.current();
    if (!shock.available() || !shock.shock(at, new ShockSpec(radius, force, 6, player))) {
      fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player).ring(Particles.GUST, radius, 12, 0.2D);
    }
    return thrown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean ally(PlayerRef player, LivingRef living) {
    return living.uuid().equals(player.uuid()) || player.uuid().equals(living.tameOwner())
        || (living instanceof PlayerRef other && player.isOnTeamWith(other));
  }

  private double windburstForce(PlayerRef player) {
    KineticsWindburst windburst = PairAbility.owned(KineticsWindburst.ID, KineticsWindburst.class);
    if (windburst == null || !windburst.isEnabled()) {
      return getConfig().fallbackForce;
    }
    return windburst.getForce(Math.max(1, Brews.parentLevel(windburst, player)));
  }

  @ConfigDescription("Your splash potions burst with Windburst's force and throw nearby mobs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Burst radius at levels 1, 2 and 3, in blocks.", impact = "Higher values throw mobs farther from the splash.")
    double[] radiusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Share of Windburst's throw the burst uses at levels 1, 2 and 3.", impact = "Higher values throw harder.")
    double[] forceShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Throw force when Windburst is disabled.", impact = "Higher values throw harder.")
    double fallbackForce = 1D;
  }
}
