package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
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
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility leading Blocking, third ability: a slide into a mob with a shield in your off hand hits it as a Bulwark Bash,
 * and the mobs around it are pushed back and slowed.
 */
public final class SlideTackle extends PairAbility<SlideTackle.Config> {
  private static final Id CUE_BASH = Id.adapt("agility/slide_tackle");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public SlideTackle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bashDamageByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  private boolean watchesSlide(PlayerRef player) {
    return getActiveLevel(player) > 0 && BlockingShields.isShield(player.inventory().offHand());
  }

  private void onSlide(PlayerRef player) {
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, 1, () -> AgilityMoves.sliding(player),
        (LivingRef target) -> getActiveDamageLevel(player, target) > 0
            && fire(player, target, target.location(), false));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    target.damage(byLevel(getConfig().bashDamageByLevel, use.level()), player);
    double radius = getConfig().pushRadius;
    for (EntityRef nearby : target.nearbyEntities(radius, 2D, radius)) {
      if (nearby instanceof LivingRef living && !(nearby instanceof PlayerRef)) {
        Vec3 away = nearby.location().position().subtract(player.location().position()).withY(0D);
        if (away.lengthSquared() > 1.0E-4D) {
          Vec3 push = away.normalize().multiply(getConfig().pushSpeed);
          living.setVelocity(new Vec3(push.x(), 0.3D, push.z()));
        }
        living.addEffect(EffectInstance.of(SLOWNESS, (int) getConfig().slowTicks, 0));
      }
    }
    Vec3 ahead = target.location().position().subtract(player.location().position()).withY(0D);
    ShockSpec shock = new ShockSpec(radius, getConfig().pushSpeed, 4, player);
    ShockPort.current().shock(target.location(), ahead.lengthSquared() > 1.0E-4D ? shock.cone(ahead.normalize(), 90D) : shock);
    cue(target.location(), AgilityMoves.cue(CUE_BASH, this), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 10, 0.4D)
        .sound(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 0.7F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A slide into a mob with a shield bashes it and pushes back the mobs around it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bash damage at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] bashDamageByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Radius around the target pushed back, in blocks.", impact = "Higher values push more of the crowd.")
    double pushRadius = 3D;
    @ConfigDoc(value = "Speed the crowd is pushed back at, in blocks per tick.", impact = "Higher values push them farther.")
    double pushSpeed = 0.7D;
    @ConfigDoc(value = "Ticks the pushed mobs stay slowed.", impact = "Higher values hold them back longer.")
    long slowTicks = 40L;
    @ConfigDoc(value = "Ticks of the slide that can tackle.", impact = "Higher values tackle further along the slide.")
    int sweepTicks = 30;
    @ConfigDoc(value = "How close a mob must come to be tackled, in blocks.", impact = "Higher values tackle wider.")
    double reach = 1.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
