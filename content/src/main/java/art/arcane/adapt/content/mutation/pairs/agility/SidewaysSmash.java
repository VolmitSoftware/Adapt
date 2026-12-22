package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility leading Kinetics, first ability: an air dash that ends in a creature while you hold a mace lands as a mace
 * smash from a set height, throwing the crowd around it and cracking the target's armor, with no climb needed.
 */
public final class SidewaysSmash extends PairAbility<SidewaysSmash.Config> {
  private static final Id CUE_SMASH = Id.adapt("agility/sideways_smash");
  private static final String SLOT = "sideways-smash";
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);

  public SidewaysSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().fallBlocksByLevel, level), 0), 1);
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
    return getActiveLevel(player) > 0 && ItemKinds.isMace(player.inventory().mainHand());
  }

  private void onDash(PlayerRef player) {
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, 1,
        () -> !player.isOnGround() && ItemKinds.isMace(player.inventory().mainHand()),
        (LivingRef target) -> getActiveDamageLevel(player, target) > 0
            && fire(player, target, target.location(), false));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    double fall = byLevel(getConfig().fallBlocksByLevel, use.level());
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    double damage = player.attributeValue(Attributes.ATTACK_DAMAGE) + smashBonus(fall);
    target.damage(damage, player);
    AdaptAttributeService.get().applyTimed(target, getId().toString(), SLOT, Attributes.ARMOR,
        -getConfig().armorCracked, AttributeOperation.ADD_VALUE, getConfig().crackTicks);
    for (EntityRef nearby : target.nearbyEntities(getConfig().throwRadius, 2D, getConfig().throwRadius)) {
      if (nearby instanceof LivingRef living && !(nearby instanceof PlayerRef) && !nearby.uuid().equals(target.uuid())) {
        Vec3 away = nearby.location().position().subtract(target.location().position()).withY(0D);
        Vec3 push = away.lengthSquared() <= 1.0E-4D ? Vec3.ZERO : away.normalize().multiply(getConfig().throwSpeed);
        living.setVelocity(new Vec3(push.x(), getConfig().throwLift, push.z()));
      }
    }
    MotionPush.velocity(player, player.velocity().multiply(0.2D).withY(0.3D));
    player.setFallDistance(0F);
    Vec3 side = player.velocity().withY(0D);
    ShockSpec shock = new ShockSpec(getConfig().throwRadius, 0.8D, 5, player);
    ShockPort.current().shock(target.location(), side.lengthSquared() > 1.0E-4D
        ? shock.cone(new Vec3(-side.z(), 0D, side.x()).normalize(), 300D) : shock);
    cue(target.location(), AgilityMoves.cue(CUE_SMASH, this), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      MotionRigs.gust(this, target.location(), 0.4D, 1.9D, 8, Rgb.of(0xFFFFFF), FxKind.AESTHETIC, player);
      MotionRigs.crack(this, target.location(), 0.8D, 12, FxKind.AESTHETIC, player);
      fx.chord(Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.8F, 0.8F, Sounds.BLOCK_ANVIL_LAND, 0.4F, 1.4F);
    });
    return Outcome.INSTANT;
  }

  /** The extra damage a mace smash from {@code fall} blocks deals, as vanilla scales it. */
  static double smashBonus(double fall) {
    double first = Math.min(fall, 3D);
    double second = Math.min(Math.max(0D, fall - 3D), 5D);
    double rest = Math.max(0D, fall - 8D);
    return (first * 4D) + (second * 2D) + rest;
  }

  @ConfigDescription("An air dash into a creature with a mace lands as a smash from a set height.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fall height the smash counts as, in blocks, at levels 1, 2 and 3.", impact = "Higher values hit much harder.")
    double[] fallBlocksByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks after the dash a creature can still be hit.", impact = "Higher values catch creatures further along the dash.")
    int sweepTicks = 10;
    @ConfigDoc(value = "How close a creature must come to count as hit, in blocks.", impact = "Higher values land the smash more easily.")
    double reach = 1.4D;
    @ConfigDoc(value = "Radius around the target that the smash throws, in blocks.", impact = "Higher values throw more of the crowd.")
    double throwRadius = 3.5D;
    @ConfigDoc(value = "Horizontal speed the crowd is thrown at, in blocks per tick.", impact = "Higher values throw them farther.")
    double throwSpeed = 0.8D;
    @ConfigDoc(value = "Upward speed the crowd is thrown at, in blocks per tick.", impact = "Higher values throw them higher.")
    double throwLift = 0.45D;
    @ConfigDoc(value = "Armor taken off the target for a while.", impact = "Higher values leave it softer for follow-up hits.")
    double armorCracked = 4D;
    @ConfigDoc(value = "Ticks the target's armor stays cracked.", impact = "Higher values keep it soft longer.")
    long crackTicks = 100L;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
