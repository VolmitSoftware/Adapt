package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedBatteringCharge;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

import java.util.Map;

/** Unarmed leading Rift, third ability: a Battering Charge that would fall short blinks you into the target. */
public final class BlinkCharge extends PairAbility<BlinkCharge.Config> {
  public BlinkCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blinkByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.LEFT_CLICK_AIR || !UnarmedKit.sprintPunch(player) || getActiveLevel(player) <= 0) {
      return;
    }
    Loc eye = player.eyeLocation();
    double reach = getConfig().reach + byLevel(getConfig().blinkByLevel, getActiveLevel(player));
    RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), reach, 0.3D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(player.uuid()));
    if (hit != null && hit.entity() instanceof LivingRef target
        && target.location().distanceSquared(player.location()) > getConfig().reach * getConfig().reach
        && canDamageTarget(player, target)) {
      fire(player, target, target.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (target == null) {
      return Outcome.MISSED;
    }
    Vec3 to = target.location().position().subtract(player.location().position());
    double distance = to.length();
    if (distance <= getConfig().reach) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    Loc arrive = from.add(new Vec3(to.x(), 0D, to.z()).normalize().multiply(distance - getConfig().stopShort));
    if (!predicted(player, arrive)) {
      player.teleport(arrive, TeleportCause.PLUGIN);
    }
    AbilityDamage.deal(target, getConfig().damage, player);
    UnarmedBatteringCharge.shove(player, target, getConfig().knockback);
    UnarmedFx.shock(target.location(), 1.5D, getConfig().knockback, player);
    Vec3 path = arrive.position().subtract(from.position());
    cue(from.add(0D, 1D, 0D), new FxCue(UnarmedDeclarations.cue("blink"), FxArgs.builder().number("dx", path.x())
            .number("dy", path.y()).number("dz", path.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.PORTAL, 20, 0.3D, 0.5D, 0.3D, 0.2D, 0D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 1.6F));
    return Outcome.INSTANT;
  }

  private boolean predicted(PlayerRef player, Loc arrive) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available()) {
      return false;
    }
    motion.grant(player, UnarmedDeclarations.BLINK, new MotionTuning(1, Map.of("ticks", (double) getConfig().dashTicks)));
    motion.charge(player, UnarmedDeclarations.BLINK, 1, 0, arrive.position());
    return true;
  }

  @ConfigDescription("A Battering Charge that would fall short blinks you the last stretch into the target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra blocks the blink closes at levels 1, 2 and 3.", impact = "Higher values reach targets farther off.")
    double[] blinkByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Blocks a punch reaches on its own; targets nearer than this need no blink.", impact = "Match it to your melee reach.")
    double reach = 3D;
    @ConfigDoc(value = "Blocks short of the target you arrive.", impact = "Lower values put you closer.")
    double stopShort = 1.2D;
    @ConfigDoc(value = "Damage the blinked charge deals.", impact = "Higher values hit harder.")
    double damage = 4D;
    @ConfigDoc(value = "Push of the blinked charge, as Battering Charge shoves.", impact = "Higher values throw the target farther.")
    double knockback = 1D;
    @ConfigDoc(value = "Ticks the predicted closing dash takes on modded clients.", impact = "Higher values make the blink a visible dash.")
    int dashTicks = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 6000L, 4000L};
    }
  }
}
