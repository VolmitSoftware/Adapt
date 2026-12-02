package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.RangedShots;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ChronosDeclarations;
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
import org.jetbrains.annotations.Nullable;

/**
 * Chronos leading Ranged, first ability: sneak and right click air with a clock to freeze the enemy arrows, tridents
 * and fireballs near you. When they resume they fly back at their shooters as your own shots, carrying your Stormshot
 * pierce and Hunter's Web snare.
 */
public final class ArrowStop extends PairAbility<ArrowStop.Config> {
  private Subscription bound = Subscription.NONE;
  private static final Id CUE = Id.adapt("chronos/arrow_stop");

  private static final long HOLD_TICKS = 2L;
  private static final double MIN_SPEED = 1.2D;

  public ArrowStop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fletching_table"));
  }

  private record Frozen(ProjectileRef shot, @Nullable TemporalFreezeRegistry.Lease lease, EntityRef shooter, double speed) {
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().frozenTicksByLevel, level) * 50D, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, ChronosDeclarations.CLOCK, this::bound);
  }

  @Override
  public void unregister() {
    bound.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() == InteractAction.RIGHT_CLICK_AIR && BindingRoute.vanilla(player, ChronosDeclarations.CLOCK)
        && player.isSneaking() && RecallKit.holdsClock(player)
        && getActiveLevel(player) > 0 && fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  private void bound(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    int ticks = byLevel(getConfig().frozenTicksByLevel, use.level());
    Loc center = player.location();
    boolean real = ChronosTime.real();
    int frozen = 0;
    for (EntityRef entity : player.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (frozen >= getConfig().maxShots) {
        break;
      }
      if (!(entity instanceof ProjectileRef shot) || !enemyShot(player, shot)
          || entity.location().distanceSquared(center) > radius * radius) {
        continue;
      }
      double speed = Math.max(MIN_SPEED, Math.sqrt(shot.velocity().lengthSquared()));
      if (real && ChronosFidelity.hang(shot, ticks + 1)) {
        hangReal(player, shot, speed, ticks);
        frozen++;
        continue;
      }
      Frozen hold = new Frozen(shot, TemporalFreezeRegistry.acquire(shot), shot.shooter(), speed);
      freeze(shot);
      AdaptApi.scheduler().runEntity(shot, () -> keep(player, hold, ticks), HOLD_TICKS);
      frozen++;
    }
    if (frozen <= 0) {
      return Outcome.MISSED;
    }
    if (real && FieldPort.current().available()) {
      FieldPort.current().open(center, FieldSpec.builder(AdaptIds.EntityStyles.STASIS, radius)
          .shape(FieldSpec.Shape.SPHERE, radius).lifetimeTicks(ticks).owner(player)
          .args(FxArgs.builder().id("look", AdaptIds.Cues.CHRONOS_STOPPED_AIR).number("radius", radius).build()).build());
    }
    cue(center.add(0D, 1D, 0D), new FxCue(CUE, FxArgs.builder().number("radius", radius).build()), FxPriority.GAMEPLAY,
        FxKind.FUNCTIONAL, player,
        (FxEmitter cueFx) -> cueFx
        .ring(Particles.END_ROD, radius * 0.5D, 16, 0.1D));
    return Outcome.INSTANT;
  }

  /**
   * A shot that really stops: its ticks are zero, so it hangs mid-spin with its momentum kept, under a clock ring
   * the caster sees pointing back at its shooter. On release it turns and flies at the shooter as the caster's own.
   */
  private void hangReal(PlayerRef player, ProjectileRef shot, double speed, int ticks) {
    EntityRef shooter = shot.shooter();
    ChronosFidelity.accent(this, shot, CUE, FxArgs.builder().number("radius", 0.4D).build(), player);
    if (shooter != null && shooter.location().sameWorld(shot.location())) {
      ChronosFidelity.line(player, "arrow-stop-" + shot.uuid(), shot.location(),
          shooter.location().add(0D, shooter.height() * 0.6D, 0D), ChronosFidelity.CHRONO, ticks);
    }
    Frozen hold = new Frozen(shot, null, shooter, speed);
    AdaptApi.scheduler().runEntity(shot, () -> {
      if (!shot.isValid()) {
        return;
      }
      ChronosTime.release(shot);
      shot.setVelocity(returnVelocity(hold));
      if (player.isOnline()) {
        claim(player, shot);
      }
    }, Math.max(1, ticks));
  }

  private static boolean enemyShot(PlayerRef player, ProjectileRef shot) {
    EntityRef shooter = shot.shooter();
    boolean kind = RangedProjectiles.isArrowLike(shot) || RangedProjectiles.TRIDENT.equals(shot.type())
        || shot.has(EntityTrait.FIREBALL);
    return kind && shooter != null && !shooter.uuid().equals(player.uuid()) && shot.isValid() && !shot.isInBlock()
        && !TemporalFreezeRegistry.isFrozen(shot) && TimePort.current().factor(shot) > 0D;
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
    if (player.isOnline()) {
      claim(player, shot);
    }
  }

  private void claim(PlayerRef player, ProjectileRef shot) {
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
