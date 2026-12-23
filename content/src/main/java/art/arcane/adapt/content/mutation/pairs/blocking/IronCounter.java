package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.golemancy.GolemLeap;
import art.arcane.adapt.content.adaptation.golemancy.GolemWorkMotion;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Blocking leading Golemancy, first ability: any parry sends the golems you own nearby, and your Bulwark Golem wherever it
 * stands, at the attacker. Each leaps in and strikes for its own attack damage, harder for every Counter Guard stack the
 * parry spent.
 */
public final class IronCounter extends ShieldAbility<IronCounter.Config> {
  /** Ticks the shield-to-attacker link of the cue takes to cross. */
  static final long LINK_TICKS = 5;
  private static final long MILLIS_PER_TICK = 50L;

  private final Map<UUID, Long> struck = new ConcurrentHashMap<>();

  public IronCounter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"), Hook.PARRY, Hook.COUNTER);
  }

  @Override
  public void unregister() {
    struck.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxGolemsByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerStackByLevel, level), 1), 2);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && attacker.isValid() && !attacker.isDead()) {
      fire(defender, attacker, null, false, new Parry(Guard.countered(defender, hit)));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    Parry parry = context(Parry.class);
    PlayerRef defender = use.player();
    if (attacker == null || parry == null || !canDamageTarget(defender, attacker)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    List<GolemHandle> answering = answering(defender, attacker, use.level());
    if (answering.isEmpty()) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick() * MILLIS_PER_TICK;
    boolean first = true;
    for (GolemHandle golem : answering) {
      MobRef body = golem.entity();
      double punch = body.attributeValue(Attributes.ATTACK_DAMAGE);
      double damage = (Double.isNaN(punch) ? c.fallbackPunch : punch)
          + (parry.stacks() * byLevel(c.damagePerStackByLevel, use.level()));
      struck.put(body.uuid(), now);
      engage(defender, golem, attacker, damage);
      cue(defender, body, attacker, parry.stacks(), first);
      first = false;
    }
    return Outcome.QUIET;
  }

  /** The golems that answer this parry: nearest first, within reach, off cooldown and capped by level. */
  private List<GolemHandle> answering(PlayerRef defender, LivingRef attacker, int level) {
    Config c = getConfig();
    long now = AdaptApi.clock().tick() * MILLIS_PER_TICK;
    Loc from = defender.location();
    int cap = (int) byLevel(c.maxGolemsByLevel, level);
    List<GolemHandle> chosen = new ArrayList<>();
    for (GolemHandle golem : OwnedGolems.within(defender, from, Math.max(c.leapRange, c.bulwarkRange), BulwarkGolem::combatant)) {
      MobRef body = golem.entity();
      if (chosen.size() >= cap) {
        break;
      }
      double reach = golem.summoned() ? c.bulwarkRange : c.leapRange;
      Long last = struck.get(body.uuid());
      if (body.location().distance(from) <= reach && (last == null || now - last >= c.perGolemCooldownMillis)) {
        chosen.add(golem);
      }
    }
    return chosen;
  }

  /** Sends one golem at the attacker: a leap on a clear arc, a checked step beside it for a far Bulwark Golem, else its own legs. */
  private void engage(PlayerRef owner, GolemHandle golem, LivingRef attacker, double damage) {
    MobRef body = golem.entity();
    AdaptApi.scheduler().runEntity(body, () -> {
      if (!body.isValid() || !attacker.isValid() || attacker.isDead()) {
        return;
      }
      Config c = getConfig();
      Loc beside = beside(attacker, body.location());
      double distance = body.location().distance(attacker.location());
      Runnable strike = () -> strike(owner, body, attacker, damage);
      if (distance <= c.strikeReach) {
        strike.run();
      } else if (golem.summoned() && distance > c.leapRange) {
        if (SafeTeleport.moveEntity(this, owner, body, beside)) {
          AdaptApi.scheduler().runEntity(body, strike, c.stepStrikeTicks);
        } else {
          closeIn(body, attacker, strike);
        }
      } else if (!arcClear(body, beside)
          || !GolemLeap.leap(golem, beside, c.leapApex, (GolemHandle landed) -> land(body, attacker, strike))) {
        closeIn(body, attacker, strike);
      }
    });
  }

  /** The standing spot a golem lands at, just short of the attacker on the golem's side. */
  private Loc beside(LivingRef attacker, Loc golem) {
    Vec3 away = golem.position().subtract(attacker.location().position()).withY(0D);
    Vec3 back = away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(getConfig().landShort);
    return attacker.location().add(back);
  }

  /** Whether the golem's body clears every block along the leap arc, checked every half block. */
  private boolean arcClear(MobRef body, Loc to) {
    Loc from = body.location();
    Vec3 start = from.position();
    Vec3 span = to.position().subtract(start);
    int steps = Math.max(1, (int) Math.ceil(span.length() / getConfig().arcStep));
    double apex = getConfig().leapApex;
    for (int i = 1; i < steps; i++) {
      double t = i / (double) steps;
      Vec3 at = start.add(span.multiply(t)).add(0D, 4D * apex * t * (1D - t), 0D);
      for (double rise : new double[]{getConfig().arcLow, getConfig().arcHigh}) {
        BlockRef block = from.world().blockAt((int) Math.floor(at.x()), (int) Math.floor(at.y() + rise), (int) Math.floor(at.z()));
        if (!block.isPassable()) {
          return false;
        }
      }
    }
    return true;
  }

  /** A leap can still end short, against a wall or with the attacker gone on, so the golem strikes only within reach. */
  private void land(MobRef body, LivingRef attacker, Runnable strike) {
    if (attacker.isValid() && body.location().distance(attacker.location()) <= getConfig().strikeReach) {
      strike.run();
    } else {
      closeIn(body, attacker, strike);
    }
  }

  /** The golem walks to the attacker and strikes when it arrives. */
  private void closeIn(MobRef body, LivingRef attacker, Runnable strike) {
    Config c = getConfig();
    AtomicInteger age = new AtomicInteger();
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatEntity(body, () -> {
      int now = age.incrementAndGet();
      TaskHandle handle = task.get();
      boolean gone = !body.isValid() || !attacker.isValid() || attacker.isDead();
      boolean arrived = !gone && body.location().distance(attacker.location()) <= c.strikeReach;
      if (arrived) {
        strike.run();
      } else if (!gone && now < c.pathTicks) {
        body.pathTo(attacker.location(), c.pathSpeed);
        return;
      }
      body.stopPathing();
      if (handle != null) {
        handle.cancel();
      }
    }, 0L, 1L, () -> {
    }));
  }

  private void strike(PlayerRef owner, MobRef body, LivingRef attacker, double damage) {
    if (!body.isValid() || !attacker.isValid() || attacker.isDead() || !canDamageTarget(owner, attacker)) {
      return;
    }
    GolemWorkMotion.pose(body, attacker.location());
    AbilityDamage.deal(attacker, damage, body);
  }

  private void cue(PlayerRef defender, MobRef body, LivingRef attacker, int stacks, boolean first) {
    GolemBody kind = GolemBody.of(body).orElse(GolemBody.IRON);
    Loc feet = defender.location();
    Vec3 shield = GuardFx.shieldOffset(defender);
    Vec3 contact = attacker.location().add(0D, attacker.height() * 0.55D, 0D).position().subtract(feet.position());
    GuardFx.cue(this, (EntityRef) defender, BlockingDeclarations.CUE_IRON_COUNTER, FxArgs.builder()
            .entity("golem", body.uuid()).entity("target", attacker.uuid()).integer("pips", stacks)
            .id("body", Id.adapt(kind.name().toLowerCase(Locale.ROOT))).number("tall", attacker.height())
            .flag("repeat", !first).build(),
        FxPriority.COMBAT, defender, (FxEmitter emitter) -> {
          if (first) {
            GuardFx.plainFlight(this, feet, defender, GearRigs.IRON, 0.3D, (int) LINK_TICKS, GuardFx.others(defender), shield, contact);
          }
          emitter.particle(GuardFx.crack(GearRigs.IRON), 5, contact.x(), contact.y(), contact.z(), 0.2D, 0.05D)
              .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.6F, 1.0F);
        });
    if (first) {
      GuardFx.packFlight(this, feet, defender, PackLook.PLATE, SkillMaterial.GOLEMANCY_IRON, 0.3D, Quat.IDENTITY, (int) LINK_TICKS,
          GuardFx.others(defender), shield, contact);
    }
  }

  /** A parried hit and the Counter Guard stacks it spent. */
  private record Parry(int stacks) {
  }

  @ConfigDescription("A parry sends your nearby golems, and your Bulwark Golem wherever it stands, to leap at the attacker and strike it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you a bound golem may stand and still answer.", impact = "Higher values call golems from farther away.")
    double leapRange = 16D;
    @ConfigDoc(value = "Blocks from you your Bulwark Golem may stand and still answer.", impact = "Higher values call it from farther away.")
    double bulwarkRange = 32D;
    @ConfigDoc(value = "Most golems that answer one parry at levels 1, 2 and 3.", impact = "Higher values bring more golems.")
    int[] maxGolemsByLevel = {3, 4, 5};
    @ConfigDoc(value = "Extra damage per Counter Guard stack the parry spent, at levels 1, 2 and 3.", impact = "Higher values make big counters hit harder.")
    double[] damagePerStackByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Time one golem waits before it answers again, in milliseconds.", impact = "Higher values let each golem strike less often.")
    long perGolemCooldownMillis = 4_000L;
    @ConfigDoc(value = "Strike damage when the golem's attack damage cannot be read.", impact = "Higher values make the strike hit harder on such servers.")
    double fallbackPunch = 15D;
    @ConfigDoc(value = "How high the leap arc peaks above its higher end, in blocks.", impact = "Higher values leap higher and take longer.")
    double leapApex = 1.5D;
    @ConfigDoc(value = "Distance between arc checks, in blocks.", impact = "Lower values check the arc more closely.")
    double arcStep = 0.5D;
    @ConfigDoc(value = "Height above the golem's feet of the low arc check, in blocks.", impact = "Lower values check nearer the ground.")
    double arcLow = 0.5D;
    @ConfigDoc(value = "Height above the golem's feet of the high arc check, in blocks.", impact = "Higher values refuse arcs under low ceilings.")
    double arcHigh = 2.2D;
    @ConfigDoc(value = "How far short of the attacker the golem lands, in blocks.", impact = "Higher values land farther from the attacker.")
    double landShort = 1.6D;
    @ConfigDoc(value = "Blocks from the attacker within which the golem strikes.", impact = "Higher values let it strike from farther away.")
    double strikeReach = 3D;
    @ConfigDoc(value = "Ticks after a far Bulwark Golem steps in before it strikes.", impact = "Higher values delay the blow.")
    long stepStrikeTicks = 2L;
    @ConfigDoc(value = "Ticks a golem walks toward the attacker before it gives up.", impact = "Higher values chase for longer.")
    int pathTicks = 60;
    @ConfigDoc(value = "Walking speed of a golem that goes on foot.", impact = "Higher values close the gap faster.")
    double pathSpeed = 1.2D;
  }
}
