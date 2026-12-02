package art.arcane.adapt.content.mutation.pairs.brewing;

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
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Agility, second ability: a lingering Leaping brew of yours becomes a launch pad. A jump inside it
 * gets your Super Jump lift with no sneak, and anyone landing back in it takes no fall damage. The pad keeps its
 * starting 3-block radius for its own life.
 */
public final class UpdraftCloud extends PairAbility<UpdraftCloud.Config> {
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private static final double RADIUS = 3D;
  private static final double GRAVITY = 0.08D;
  private static final double MAX_LIFT = 1.6D;
  private final Map<UUID, Pad> pads = new ConcurrentHashMap<>();
  private final CloudFields clouds = new CloudFields();

  public UpdraftCloud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_hide"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().liftShareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().padMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && Brews.carries(Brews.effects(e.item()), List.of(JUMP_BOOST))) {
      fire(thrower, null, e.cloud().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    Pad pad = e.isCancelled() ? null : padAt(e.player().location());
    if (pad == null || clouds.moves(e.player())) {
      return;
    }
    double apex = pad.apex();
    double lift = Math.min(MAX_LIFT, Math.sqrt(2D * GRAVITY * apex) + 0.42D);
    Vec3 motion = e.player().velocity();
    e.player().setVelocity(new Vec3(motion.x(), Math.max(motion.y(), lift), motion.z()));
    cue(e.player().location(), new FxCue(BrewingDeclarations.Cues.UPDRAFT_LAUNCH, FxArgs.builder().number("lift", lift).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, e.player(), (FxEmitter fallback) -> fallback
            .particle(Particles.CLOUD, 8, 0.3D, 0.1D, 0.3D, 0.05D, 0D));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!pads.isEmpty() && e.cause() == DamageCause.FALL && padAt(e.entity().location()) != null) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LingeringPotionSplashEvent e = context(LingeringPotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    AgilitySuperJump jump = PairAbility.owned(AgilitySuperJump.ID, AgilitySuperJump.class);
    double height = jump == null || !jump.isEnabled() ? getConfig().fallbackApex
        : jump.getJumpHeight(Math.max(1, Brews.parentLevel(jump, use.player())));
    long now = System.currentTimeMillis();
    pads.values().removeIf((Pad pad) -> pad.until() < now);
    pads.put(e.cloud().uuid(), new Pad(e.cloud().location(), height * byLevel(getConfig().liftShareByLevel, use.level()),
        now + byLevel(getConfig().padMillisByLevel, use.level())));
    double apex = height * byLevel(getConfig().liftShareByLevel, use.level());
    clouds.openMoving(e.cloud().location(), RADIUS,
        (int) (byLevel(getConfig().padMillisByLevel, use.level()) / 50L), Rgb.of(0x9FE3C8), BrewingDeclarations.UPDRAFT,
        Map.of("lift", Math.min(MAX_LIFT, Math.sqrt(2D * GRAVITY * apex) + 0.42D)));
    return Outcome.INSTANT;
  }

  private Pad padAt(Loc at) {
    if (pads.isEmpty()) {
      return null;
    }
    long now = System.currentTimeMillis();
    for (Pad pad : pads.values()) {
      if (pad.until() >= now && pad.center().sameWorld(at) && Math.abs(at.y() - pad.center().y()) <= 2D
          && Math.hypot(at.x() - pad.center().x(), at.z() - pad.center().z()) <= RADIUS) {
        return pad;
      }
    }
    return null;
  }

  private record Pad(Loc center, double apex, long until) {
  }

  @ConfigDescription("A lingering Leaping brew of yours becomes a launch pad with no fall damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Super Jump lift a jump in the pad gets, at levels 1, 2 and 3.", impact = "Higher values launch higher.")
    double[] liftShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long the pad works at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the pad longer.")
    long[] padMillisByLevel = {10_000L, 15_000L, 20_000L};
    @ConfigDoc(value = "Super Jump apex used when Super Jump is disabled, in blocks.", impact = "Higher values launch higher.")
    double fallbackApex = 1.5D;
  }
}
