package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.RangedShots;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Chronos leading Ranged, first ability: sneak and right click air with a clock to freeze the enemy arrows, tridents
 * and fireballs near you. When they resume they fly back at their shooters as your own shots, carrying your Stormshot
 * pierce and Hunter's Web snare.
 */
public final class ArrowStop extends PairAbility<ArrowStop.Config> {
  private static final long HOLD_TICKS = 2L;
  private static final double MIN_SPEED = 1.2D;

  public ArrowStop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fletching_table"));
  }

  private record Frozen(ProjectileRef shot, TemporalFreezeRegistry.Lease lease, EntityRef shooter, double speed) {
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().frozenTicksByLevel, level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() == InteractAction.RIGHT_CLICK_AIR && player.isSneaking() && RecallKit.holdsClock(player)
        && getActiveLevel(player) > 0 && fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    int ticks = byLevel(getConfig().frozenTicksByLevel, use.level());
    Loc center = player.location();
    int frozen = 0;
    for (EntityRef entity : player.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (frozen >= getConfig().maxShots) {
        break;
      }
      if (!(entity instanceof ProjectileRef shot) || !enemyShot(player, shot)
          || entity.location().distanceSquared(center) > radius * radius) {
        continue;
      }
      Frozen hold = new Frozen(shot, TemporalFreezeRegistry.acquire(shot), shot.shooter(),
          Math.max(MIN_SPEED, Math.sqrt(shot.velocity().lengthSquared())));
      freeze(shot);
      AdaptApi.scheduler().runEntity(shot, () -> keep(player, hold, ticks), HOLD_TICKS);
      frozen++;
    }
    if (frozen <= 0) {
      return Outcome.MISSED;
    }
    fx(center.add(0D, 1D, 0D), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player)
        .ring(Particles.END_ROD, radius * 0.5D, 16, 0.1D);
    return Outcome.INSTANT;
  }

  private static boolean enemyShot(PlayerRef player, ProjectileRef shot) {
    EntityRef shooter = shot.shooter();
    boolean kind = RangedProjectiles.isArrowLike(shot) || RangedProjectiles.TRIDENT.equals(shot.type())
        || shot.has(EntityTrait.FIREBALL);
    return kind && shooter != null && !shooter.uuid().equals(player.uuid()) && shot.isValid() && !shot.isInBlock()
        && !TemporalFreezeRegistry.isFrozen(shot);
  }

  private static void freeze(ProjectileRef shot) {
    shot.setGravity(false);
    shot.setVelocity(Vec3.ZERO);
  }

  private void keep(PlayerRef player, Frozen hold, int ticksLeft) {
    ProjectileRef shot = hold.shot();
    if (!shot.isValid()) {
      TemporalFreezeRegistry.forget(shot.uuid());
      return;
    }
    if (ticksLeft > HOLD_TICKS) {
      freeze(shot);
      AdaptApi.scheduler().runEntity(shot, () -> keep(player, hold, (int) (ticksLeft - HOLD_TICKS)), HOLD_TICKS);
      return;
    }
    TemporalFreezeRegistry.release(shot, hold.lease(), returnVelocity(hold));
    if (!player.isOnline()) {
      return;
    }
    shot.setShooter(player);
    Stormshot stormshot = owned(Stormshot.ID, Stormshot.class);
    int stormLevel = stormshot == null ? 0 : stormshot.getActiveLevel(player);
    if (stormLevel > 0 && RangedProjectiles.isArrowLike(shot)) {
      RangedShots.pierce(shot, stormshot.getPierce(stormLevel));
    }
    HuntersWeb web = owned(HuntersWeb.ID, HuntersWeb.class);
    int webLevel = web == null ? 0 : web.getActiveLevel(player);
    if (webLevel > 0) {
      HuntersWeb.WEB_LEVEL.set(shot, webLevel);
    }
  }

  private static Vec3 returnVelocity(Frozen hold) {
    ProjectileRef shot = hold.shot();
    EntityRef shooter = hold.shooter();
    Vec3 from = shot.location().position();
    if (shooter != null && shooter.isValid() && shooter.location().sameWorld(shot.location())) {
      Vec3 toward = shooter.location().add(0D, shooter.height() * 0.6D, 0D).position().subtract(from);
      if (toward.lengthSquared() > 1.0E-6D) {
        return toward.normalize().multiply(hold.speed());
      }
    }
    return Vec3.ZERO;
  }

  @ConfigDescription("Sneak and right click air with a clock to freeze enemy shots near you and send them back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you enemy shots are frozen, in blocks, at levels 1, 2 and 3.", impact = "Higher values catch shots farther away.")
    double[] radiusByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "How long shots stay frozen before they fly back, in ticks, at levels 1, 2 and 3.", impact = "Higher values hold them longer.")
    int[] frozenTicksByLevel = {20, 40, 60};
    @ConfigDoc(value = "Most shots one use freezes.", impact = "Higher values catch bigger volleys at a higher cost.")
    int maxShots = 24;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
