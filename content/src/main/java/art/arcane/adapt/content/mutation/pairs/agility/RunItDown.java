package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Hunter, first ability: sprinting after a creature you wounded holds Slipstream's run at its top
 * speed for a while, and an air dash aimed at it gives its charge back.
 */
public final class RunItDown extends PairAbility<RunItDown.Config> {
  private static final Id CUE_CHASE = Id.adapt("agility/run_it_down");
  private static final Rgb HUNT = new Rgb(200, 60, 40);
  private static final String SLOT = "run-it-down";
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);
  private final Map<UUID, Trail> trails = playerState();

  public RunItDown(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rearmsByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && e.entity() instanceof LivingRef quarry
        && !(e.entity() instanceof PlayerRef) && getActiveLevel(player) > 0) {
      Trail trail = trails.get(player.uuid());
      if (trail == null || !trail.quarry().uuid().equals(quarry.uuid())) {
        trails.put(player.uuid(), new Trail(quarry, AgilityMoves.now(), false, 0));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Trail trail = trails.get(player.uuid());
    if (trail == null || trail.held() || !player.isSprinting() || player.vehicle() != null || !fresh(trail)
        || !toward(player, trail.quarry())) {
      return;
    }
    fire(player, trail.quarry(), trail.quarry().location(), false);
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
    return trails.containsKey(player.uuid());
  }

  private void onDash(PlayerRef player) {
    Trail trail = trails.get(player.uuid());
    int level = getActiveLevel(player);
    if (trail == null || level <= 0 || !fresh(trail) || !toward(player, trail.quarry())
        || trail.rearms() >= byLevel(getConfig().rearmsByLevel, level)) {
      return;
    }
    if (AgilityMoves.refundAirCharges(player, 1)) {
      trails.put(player.uuid(), new Trail(trail.quarry(), trail.at(), trail.held(), trail.rearms() + 1));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Trail trail = trails.get(player.uuid());
    Slipstream stream = AgilityMoves.slipstream();
    int streamLevel = AgilityMoves.level(stream, player);
    if (trail == null || streamLevel <= 0) {
      return Outcome.MISSED;
    }
    trails.put(player.uuid(), new Trail(trail.quarry(), trail.at(), true, trail.rearms()));
    double gap = stream.getMaximumSpeedBonus(streamLevel) - AgilityMoves.runBonus(player);
    if (gap <= 0.001D) {
      return Outcome.MISSED;
    }
    long ticks = byLevel(getConfig().holdTicksByLevel, use.level());
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED, gap,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    if (MarkPort.current().renders(player)) {
      MarkPort.current().entity(getId().toString(), "quarry", player, trail.quarry(), MarkStyle.outline(HUNT), (int) ticks);
    }
    cue(player, new FxCue(CUE_CHASE, AgilityMoves.args(this).color("tint", HUNT).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.DAMAGE_INDICATOR, 4, 0.3D));
    return Outcome.lasting(player, (int) ticks);
  }

  private boolean fresh(Trail trail) {
    LivingRef quarry = trail.quarry();
    return quarry.isValid() && !quarry.isDead() && quarry.health() < quarry.maxHealth()
        && AgilityMoves.now() - trail.at() <= getConfig().trailTicks;
  }

  private boolean toward(PlayerRef player, LivingRef quarry) {
    Vec3 look = player.location().direction().withY(0D);
    Vec3 to = quarry.location().position().subtract(player.location().position()).withY(0D);
    return look.lengthSquared() > 1.0E-4D && to.lengthSquared() > 1.0E-4D
        && to.lengthSquared() <= getConfig().trailBlocks * getConfig().trailBlocks
        && look.normalize().dot(to.normalize()) >= getConfig().aimCos;
  }

  private record Trail(LivingRef quarry, long at, boolean held, int rearms) {
  }

  @ConfigDescription("Sprinting after a creature you wounded holds top run speed, and dashes at it come back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks top speed is held on a trail at levels 1, 2 and 3.", impact = "Higher values chase longer at full pace.")
    long[] holdTicksByLevel = {60L, 100L, 160L};
    @ConfigDoc(value = "Dashes at the quarry given back per trail at levels 1, 2 and 3.", impact = "Higher values chain more dashes.")
    int[] rearmsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Ticks after your hit a trail stays fresh.", impact = "Higher values follow older trails.")
    long trailTicks = 200L;
    @ConfigDoc(value = "Farthest the quarry can be, in blocks.", impact = "Higher values follow quarry further off.")
    double trailBlocks = 24D;
    @ConfigDoc(value = "Cosine of the widest angle between your look and the quarry.", impact = "Lower values accept looser chases.")
    double aimCos = 0.7D;
  }
}
