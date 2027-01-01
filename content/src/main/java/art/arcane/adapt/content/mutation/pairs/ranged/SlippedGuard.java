package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDodge;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Ranged leading Agility, second ability: the first melee blow that would land while you draw a bow or load a
 * crossbow is cancelled, you slip clear with Untouchable's sidestep, and a shot loosed soon after flies fully drawn.
 */
public final class SlippedGuard extends PairAbility<SlippedGuard.Config> {
  private static final Set<DamageCause> MELEE = Set.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK);
  private static final double MILLIS_PER_TICK = 50D;
  /** The tick each player's full-draw window closes on. */
  private final Map<UUID, Long> windows = playerState();

  public SlippedGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().slipBlocksByLevel, level), 1), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
    statLore(v, Format.duration(getConfig().fullDrawWindowMillis, 1), 3);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !MELEE.contains(e.cause())
        || e.damager() instanceof ProjectileRef || !(e.damager() instanceof LivingRef attacker)
        || attacker.uuid().equals(player.uuid()) || getActiveLevel(player) <= 0 || !ArrowShots.drawingLauncher(player)) {
      return;
    }
    fire(player, null, player.location(), false, new Blow(e, attacker));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || windows.isEmpty()) {
      return;
    }
    Long closes = windows.remove(player.uuid());
    if (closes == null || AdaptApi.clock().tick() > closes || e.force() < getConfig().minimumDraw || getActiveLevel(player) <= 0) {
      return;
    }
    ArrowShots.raiseToFullDraw(ArrowShots.arrow(e), getConfig().fullDrawSpeed, true);
  }

  @Override
  public Outcome run(BlockUse use) {
    Blow blow = context(Blow.class);
    if (blow == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    blow.event().setCancelled(true);
    Vec3 slip = slipDirection(player, blow.attacker());
    Loc from = player.location();
    AgilityDodge.sidestepFrom(this, player, slip, byLevel(getConfig().slipBlocksByLevel, use.level()));
    player.setFallDistance(0F);
    windows.put(player.uuid(), AdaptApi.clock().tick() + Math.round(getConfig().fullDrawWindowMillis / MILLIS_PER_TICK));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc floor = from.add(0D, -0.2D, 0D);
    double reach = byLevel(getConfig().slipBlocksByLevel, use.level());
    Vec3 end = from.position().add(slip.multiply(reach));
    cue(from, new FxCue(RangedPairCues.SLIPPED_GUARD, FxArgs.builder()
            .vector("direction", slip)
            .number("reach", reach)
            .id("floor", from.world().blockAt(floor).type())
            .build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.dust(SkillMaterial.AGILITY_LEATHER, 0.8F), 4, 0D, 0.1D, 0D, 0.25D, 0D)
            .line(Particles.dust(SkillMaterial.RANGED_FLETCHING, 0.5F), end.x(), from.y() + 0.3D, end.z(), 6));
    addStat(player, "ranged.slipped-guard.slips", 1);
    return Outcome.QUIET;
  }

  /** Away from the attacker and to one side of its line, so the slip reads as a sidestep rather than a retreat. */
  private static Vec3 slipDirection(PlayerRef player, LivingRef attacker) {
    Vec3 away = player.location().position().subtract(attacker.location().position()).withY(0D);
    if (away.lengthSquared() <= 1.0E-6D) {
      away = player.location().direction().withY(0D).multiply(-1D);
    }
    if (away.lengthSquared() <= 1.0E-6D) {
      away = new Vec3(0D, 0D, 1D);
    }
    away = away.normalize();
    Vec3 side = new Vec3(-away.z(), 0D, away.x()).multiply(ThreadLocalRandom.current().nextBoolean() ? 1D : -1D);
    return away.add(side).normalize();
  }

  /** The melee hit being slipped and who threw it. */
  private record Blow(EntityDamageByEntityEvent event, LivingRef attacker) {
  }

  @ConfigDescription("While you draw a bow or load a crossbow, the first melee blow that would hit you is sidestepped and your next shot flies fully drawn.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOWS);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
    @ConfigDoc(value = "Blocks you slip clear of the blow at levels 1, 2 and 3.", impact = "Higher values carry you farther from the attacker.")
    double[] slipBlocksByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Milliseconds after a slip in which your next shot flies fully drawn.", impact = "Higher values give more time for the answering shot.")
    long fullDrawWindowMillis = 1_500L;
    @ConfigDoc(value = "Speed of a fully drawn arrow, in blocks per tick.", impact = "Higher values make the answering shot fly faster and hit harder.")
    double fullDrawSpeed = 3D;
    @ConfigDoc(value = "Least draw the answering shot needs to fly fully drawn, from 0 to 1. 0.5 is half a draw.", impact = "Higher values ask for a longer draw after the slip.")
    double minimumDraw = 0.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
