package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** Axes leading Agility, second ability: a thrown axe that sticks in a block pulls you to it like an Air Dash. */
public final class HatchetTether extends PairAbility<HatchetTether.Config> {
  public HatchetTether(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef ball = e.projectile();
    PlayerRef player = AxesKit.thrower(ball);
    if (player == null || e.hitBlock() == null || e.hitEntity() != null || getActiveLevel(player) <= 0
        || !player.world().uid().equals(ball.world().uid())) {
      return;
    }
    fire(player, null, ball.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    Loc impact = use.at();
    PlayerRef player = use.player();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (e == null || impact == null || impact.distanceSquared(player.location()) > range * range || !spendDash(player)) {
      return Outcome.MISSED;
    }
    Vec3 pull = impact.position().subtract(player.location().position());
    double distance = pull.length();
    if (distance < 1D) {
      return Outcome.MISSED;
    }
    AxesKit.recall(player, e.projectile().uuid());
    player.setVelocity(pull.multiply(1D / distance).multiply(Math.min(getConfig().maxSpeed, distance * getConfig().speedPerBlock))
        .add(0D, getConfig().lift, 0D));
    player.setFallDistance(0F);
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .line(Particles.CRIT, impact.x(), impact.y(), impact.z(), 10)
        .sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.7F, 1.3F);
    return Outcome.INSTANT;
  }

  private static boolean spendDash(PlayerRef player) {
    AgilityAirDash dash = owned(AgilityAirDash.ID, AgilityAirDash.class);
    int level = AxesKit.level(player, dash);
    if (level <= 0 || player.isOnGround()) {
      return true;
    }
    int used = dash.chargesUsed.getOrDefault(player.uuid(), 0);
    if (used >= dash.getMaxCharges(level)) {
      return false;
    }
    dash.chargesUsed.put(player.uuid(), used + 1);
    return true;
  }

  @ConfigDescription("A thrown axe that sticks in a block pulls you to it and spends one Air Dash charge in the air.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest pull in blocks at levels 1, 2 and 3.", impact = "Higher values reach farther anchors.")
    double[] rangeByLevel = {10D, 14D, 18D};
    @ConfigDoc(value = "Pull speed per block of distance, in blocks per tick.", impact = "Raise it if you land short.")
    double speedPerBlock = 0.16D;
    @ConfigDoc(value = "Fastest pull, in blocks per tick.", impact = "Higher values allow faster long pulls.")
    double maxSpeed = 2.4D;
    @ConfigDoc(value = "Upward speed added to the pull.", impact = "Higher values arc the pull higher.")
    double lift = 0.3D;

    public Config() {
      cooldownMillisByLevel = new long[]{14_000L, 11_000L, 8_000L};
    }
  }
}
