package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Unarmed, first ability: each iron golem builds a combo of its own punches, and the last punch of a
 * run hurls the target as Grapple does.
 */
public final class BrawlerFrame extends PairAbility<BrawlerFrame.Config> {
  /** The throw lands on the target's next tick: the server knocks a struck mob back right after the damage event. */
  private static final long THROW_DELAY_TICKS = 1L;
  private static final double LIFT_CLEARANCE = 0.4D;
  private static final int LIFT_SLACK_TICKS = 20;
  private final Map<UUID, Combo> combos = new ConcurrentHashMap<>();

  public BrawlerFrame(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().punchesByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    combos.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.hit(e, true);
    if (hit == null || hit.golem().body() != GolemBody.IRON || hit.other() instanceof PlayerRef) {
      return;
    }
    int level = getActiveLevel(hit.owner());
    if (level <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    UUID golem = hit.golem().id();
    Combo before = combos.get(golem);
    int count = before == null || now - before.at() > getConfig().comboWindowMillis ? 1 : before.count() + 1;
    if (count < byLevel(getConfig().punchesByLevel, level)) {
      combos.put(golem, new Combo(count, now));
      return;
    }
    combos.remove(golem);
    if (combos.size() > 256) {
      combos.values().removeIf((Combo combo) -> now - combo.at() > getConfig().comboWindowMillis);
    }
    fire(hit.owner(), hit.other(), hit.other().location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    Golems.Hit hit = context(Golems.Hit.class);
    LivingRef target = use.target();
    if (hit == null || target == null || !canPVE(use.player(), target)) {
      return Outcome.MISSED;
    }
    Vec3 away = target.location().position().subtract(hit.body().location().position());
    Vec3 flat = new Vec3(away.x(), 0D, away.z());
    Vec3 push = flat.length() < 1.0E-3D ? Vec3.ZERO : flat.normalize().multiply(getConfig().hurlSpeed);
    Vec3 hurl = push.add(0D, getConfig().hurlLift, 0D);
    if (overhead(hit.body(), target, hurl)) {
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runEntity(target, () -> target.setVelocity(hurl), THROW_DELAY_TICKS);
    cue(target.location().add(0, 1, 0), new FxCue(GolemancyDeclarations.CUE_BRAWLER_HURL, FxArgs.builder()
            .vector("direction", hurl).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx.burst(Particles.CRIT, 12, 0.4D));
    return Outcome.INSTANT;
  }

  /** The golem lifts the target overhead for a beat and throws it; the landing hurts it, where holds run. */
  private boolean overhead(MobRef golem, LivingRef target, Vec3 hurl) {
    HoldPort holds = HoldPort.current();
    if (!holds.available()) {
      return false;
    }
    Config config = getConfig();
    HoldSpec spec = HoldSpec.builder(config.liftMass)
        .handOffset(new Vec3(0D, golem.height() + LIFT_CLEARANCE, 0D))
        .breakFree(HoldSpec.BreakFree.NEVER)
        .maxTicks(config.liftTicks + LIFT_SLACK_TICKS)
        .onImpact((HoldImpact impact) -> {
          if (impact.thrown() instanceof LivingRef landed && landed.isValid() && !landed.isDead()) {
            landed.damage(config.landingDamage, golem);
          }
        })
        .build();
    Optional<Hold> hold = holds.begin(golem, target, spec);
    if (hold.isEmpty()) {
      return false;
    }
    golem.swingHand(Hand.MAIN_HAND);
    AdaptApi.scheduler().runEntity(golem, () -> {
      if (hold.get().active()) {
        golem.swingHand(Hand.MAIN_HAND);
        hold.get().release(hurl);
      }
    }, Math.max(1, config.liftTicks));
    return true;
  }

  private record Combo(int count, long at) {
  }

  @ConfigDescription("Your iron golems build combos of their own punches and hurl the target on the last one.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Golem punches in a run before the last one hurls the target, at levels 1, 2 and 3.", impact = "Lower values hurl more often.")
    int[] punchesByLevel = {6, 5, 4};
    @ConfigDoc(value = "Longest pause between two punches that keeps the run going, in milliseconds.", impact = "Higher values keep combos alive through slower fights.")
    long comboWindowMillis = 4_000L;
    @ConfigDoc(value = "Sideways speed of the hurl.", impact = "Higher values throw targets farther.")
    double hurlSpeed = 1.1D;
    @ConfigDoc(value = "Upward speed of the hurl.", impact = "Higher values throw targets higher.")
    double hurlLift = 0.5D;
    @ConfigDoc(value = "Ticks the golem holds the target overhead before the throw, where held throws run.", impact = "Higher values hold the target up longer.")
    int liftTicks = 12;
    @ConfigDoc(value = "Heaviest target the golem can lift overhead, in hold mass.", impact = "Higher values let it lift bigger mobs.")
    double liftMass = 6D;
    @ConfigDoc(value = "Damage the thrown target takes when it lands, where held throws run.", impact = "Higher values hurt more on landing.")
    double landingDamage = 4D;
  }
}
