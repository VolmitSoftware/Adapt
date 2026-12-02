package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Unarmed, first ability: a bare hand punch right after a wall jump or an air dash lands as a sprinting
 * sucker punch, its knockback growing with your speed.
 */
public final class FlyingKick extends PairAbility<FlyingKick.Config> {
  private static final Id CUE = Id.adapt("agility/flying_kick");
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);
  private final AgilityMoves.ReleaseSpotter releases = new AgilityMoves.ReleaseSpotter(
      this, this::watchesWallKick, this::onWallKick);
  private final Map<UUID, Long> launchedAt = playerState();

  public FlyingKick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().knockbackCapByLevel, level), 1) + "x", 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onDash(PlayerRef player) {
    launchedAt.put(player.uuid(), AgilityMoves.now());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    releases.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    releases.after(e);
  }

  private boolean watchesWallKick(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onWallKick(PlayerRef player) {
    launchedAt.put(player.uuid(), AgilityMoves.now());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (launchedAt.isEmpty() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef)
        || !player.inventory().mainHand().isEmpty()) {
      return;
    }
    Long at = launchedAt.remove(player.uuid());
    int level = getActiveLevel(player);
    if (at != null && level > 0 && AgilityMoves.now() - at <= byLevel(getConfig().windowTicksByLevel, level)) {
      fire(player, e.entity(), e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + getConfig().punchDamage);
    Vec3 motion = player.velocity().withY(0D);
    Vec3 push = motion.lengthSquared() <= 1.0E-4D ? player.location().direction().withY(0D) : motion;
    if (push.lengthSquared() > 1.0E-4D) {
      double scale = Math.min(byLevel(getConfig().knockbackCapByLevel, use.level()), 1D + motion.length());
      Vec3 knock = push.normalize().multiply(getConfig().knockback * scale);
      target.setVelocity(new Vec3(knock.x(), getConfig().knockLift, knock.z()));
    }
    Vec3 kick = push.lengthSquared() <= 1.0E-4D ? Vec3.ZERO : push.normalize();
    cue(target.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).number("dx", kick.x())
        .number("dz", kick.z()).number("height", target.height() / 2D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.CLOUD, 6, 0.3D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.9F, 0.8F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A bare hand punch right after a wall jump or dash hits as a flying sucker punch.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks after the launch a punch still counts at levels 1, 2 and 3.", impact = "Higher values give more time to land it.")
    long[] windowTicksByLevel = {12L, 16L, 20L};
    @ConfigDoc(value = "Most the knockback grows with speed at levels 1, 2 and 3, as a multiple.", impact = "Higher values throw targets farther.")
    double[] knockbackCapByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Bonus damage of the flying punch.", impact = "Higher values hit harder.")
    double punchDamage = 2D;
    @ConfigDoc(value = "Knockback before speed scales it, in blocks per tick.", impact = "Higher values throw targets farther.")
    double knockback = 0.6D;
    @ConfigDoc(value = "Upward knockback, in blocks per tick.", impact = "Higher values pop targets up.")
    double knockLift = 0.35D;
  }
}
