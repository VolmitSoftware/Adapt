package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.HunterPredatorFocus;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Axes leading Hunter, first ability: a thrown axe opens a Blood Trail and readies a focused follow-up swing. */
public final class TrackingThrow extends PairAbility<TrackingThrow.Config> {
  private static final int MAX_TRAILS = 64;
  private static final Rgb TRAIL_RED = new Rgb(170, 20, 30);
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();

  public TrackingThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/tracking_throw"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().rampByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (!(impact.hitEntity() instanceof LivingRef target) || target instanceof PlayerRef
        || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    HunterBloodTrail trail = owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    int trailLevel = Math.max(1, AxesKit.level(player, trail));
    if (trail != null && trail.isEnabled()) {
      trail.wounds.mark(player, target, trail.getTrailDurationTicks(trailLevel), trail.getTrackingRange(trailLevel),
          MAX_TRAILS);
    }
    long window = byLevel(getConfig().windowMillisByLevel, use.level());
    marks.put(player.uuid(), new Mark(target.uuid(), System.currentTimeMillis() + window, use.level()));
    int ticks = (int) (window / 50L);
    boolean marked = AxesKit.mark(this, player, target, TRAIL_RED, true, ticks);
    ScreenPort screen = ScreenPort.current();
    if (screen.renders(player)) {
      screen.play(player, new ScreenFx(AdaptIds.ScreenEffects.SCREEN_VIGNETTE, 0.25F, 3, Math.max(1, ticks - 6), 3, TRAIL_RED));
    }
    if (!marked) {
      fx(target.location().add(0D, target.height() * 0.6D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .burst(Particles.DAMAGE_INDICATOR, 6, 0.3D);
    }
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null) {
      return;
    }
    PlayerRef player = hit.attacker();
    Mark mark = marks.get(player.uuid());
    if (mark == null || !mark.target().equals(hit.target().uuid())) {
      return;
    }
    marks.remove(player.uuid());
    ScreenPort.current().stop(player, AdaptIds.ScreenEffects.SCREEN_VIGNETTE);
    HunterPredatorFocus focus = owned(HunterPredatorFocus.ID, HunterPredatorFocus.class);
    if (mark.until() < System.currentTimeMillis() || focus == null || !focus.isEnabled()) {
      return;
    }
    int focusLevel = Math.max(1, AxesKit.level(player, focus));
    double stacks = focus.getRampCap(focusLevel) * byLevel(getConfig().rampByLevel, mark.level());
    e.setDamage(e.damage() * (1D + stacks * getConfig().bonusPerStack));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    marks.remove(e.player().uuid());
  }

  private record Mark(UUID target, long until, int level) {
  }

  @ConfigDescription("A thrown axe starts a Blood Trail and your next axe hit on that mob lands with Predator Focus ramped.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after the throw the follow-up hit counts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to close in.")
    long[] windowMillisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Share of Predator Focus's full ramp the follow-up hit gets at levels 1, 2 and 3.", impact = "Higher values make the follow-up hit harder.")
    double[] rampByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Damage bonus per ramp stack, as Predator Focus's own per-stack bonus.", impact = "Higher values make each ramp stack worth more.")
    double bonusPerStack = 0.07D;
  }
}
