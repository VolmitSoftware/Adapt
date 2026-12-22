package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.ShieldDesign;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility leading Blocking, third ability: a slide into a creature with a shield in your off hand bashes it, harder the
 * further Slipstream's run had built, and throws back everything in a cone ahead. Mobs are slowed; players only pushed.
 */
public final class SlideTackle extends PairAbility<SlideTackle.Config> {
  static final Id CUE = Id.adapt("agility/slide_tackle");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id DOOR_BANG = Id.minecraft("entity.zombie.attack_wooden_door");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public SlideTackle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().baseDamage, 0) + " to " + Format.f(getConfig().maxDamage, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().pushBlocksByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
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

  /** The run is read as the slide starts, before the slide's own carry changes it. */
  private void onSlide(PlayerRef player) {
    Tackle tackle = new Tackle(AgilityMoves.runProgress(player), heading(player));
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, 1, () -> AgilityMoves.sliding(player),
        (LivingRef target) -> getActiveDamageLevel(player, target) > 0
            && fire(player, target, target.location(), false, tackle));
  }

  @Override
  public Outcome run(BlockUse use) {
    Tackle tackle = context(Tackle.class);
    PlayerRef player = use.player();
    if (tackle == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double damage = damage(tackle.progress());
    target.damage(damage, player);
    Vec3 ahead = tackle.heading();
    double speed = byLevel(getConfig().pushBlocksByLevel, level) / getConfig().blocksPerSpeed;
    throwBack(player, target, ahead, speed);
    double cos = Math.cos(Math.toRadians(getConfig().coneDegrees / 2D));
    double reach = getConfig().coneReach;
    for (EntityRef nearby : player.nearbyEntities(reach, reach, reach)) {
      if (nearby instanceof LivingRef living && living != target && !living.uuid().equals(player.uuid())
          && inCone(player, living, ahead, reach, cos) && getActiveDamageLevel(player, living) > 0) {
        throwBack(player, living, ahead, speed);
      }
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    show(player, target, ahead, tackle.progress());
    return Outcome.QUIET;
  }

  /** The bash at a run progress from 0 to 1, capped. */
  double damage(double progress) {
    double share = Math.max(0D, Math.min(1D, progress));
    return Math.min(getConfig().maxDamage, getConfig().baseDamage + getConfig().speedDamage * share);
  }

  /** Velocity only: away from the slider and along the slide; mobs are slowed, players are not. */
  private void throwBack(PlayerRef player, LivingRef living, Vec3 ahead, double speed) {
    Vec3 away = living.location().position().subtract(player.location().position()).withY(0D);
    Vec3 direction = away.lengthSquared() > 1.0E-4D ? away.normalize().add(ahead).normalize() : ahead;
    living.setVelocity(new Vec3(direction.x() * speed, getConfig().lift, direction.z() * speed));
    if (!(living instanceof PlayerRef)) {
      living.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
    }
  }

  private static boolean inCone(PlayerRef player, LivingRef living, Vec3 ahead, double reach, double cos) {
    Vec3 toward = living.location().position().subtract(player.location().position()).withY(0D);
    double distance = toward.length();
    return distance <= reach && (distance < 1.0E-3D || toward.multiply(1D / distance).dot(ahead) >= cos);
  }

  private static Vec3 heading(PlayerRef player) {
    Vec3 moving = player.velocity().withY(0D);
    if (moving.lengthSquared() > 1.0E-3D) {
      return moving.normalize();
    }
    Vec3 facing = player.location().direction().withY(0D);
    return facing.lengthSquared() > 1.0E-6D ? facing.normalize() : new Vec3(0D, 0D, 1D);
  }

  private void show(PlayerRef player, LivingRef target, Vec3 ahead, double progress) {
    Rgb banner = banner(player.inventory().offHand());
    Loc contact = FxAnchors.contact(target, player.location());
    cue(contact, new FxCue(CUE, AgilityMoves.args(this).vector("direction", ahead).color("banner", banner)
            .number("power", progress).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.dust(banner, 1.0F), 6, 0D, 0D, 0D, 0.3D, 0D)
        .particle(Particles.CLOUD, 8, ahead.x() * 0.8D, -0.4D, ahead.z() * 0.8D, 0.6D, 0.05D)
        .sound(Sounds.ITEM_SHIELD_BLOCK, 1.0F, 0.6F)
        .sound(DOOR_BANG, 0.5F, 1.2F));
  }

  /** The shield's banner base colour, or Blocking's slate for a plain shield. */
  private static Rgb banner(ItemRef shield) {
    ShieldDesign design = BlockingShields.isShield(shield) ? shield.shieldDesign() : null;
    return design == null || design.baseColor() == null ? SkillMaterial.BLOCKING_SLATE : design.baseColor().color();
  }

  /** The run the slide began at and the slide's level heading. */
  private record Tackle(double progress, Vec3 heading) {
  }

  @ConfigDescription("A shield slide into a creature bashes it, harder the faster you ran, and throws back everything in front.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bash damage of a slide from a standing start.", impact = "Higher values hit harder at any speed.")
    double baseDamage = 4D;
    @ConfigDoc(value = "Bash damage added at the top of Slipstream's run, in proportion to how far it had built.", impact = "Higher values reward a longer run.")
    double speedDamage = 6D;
    @ConfigDoc(value = "Most bash damage one slide deals.", impact = "Higher values let a top speed slide hit harder.")
    double maxDamage = 10D;
    @ConfigDoc(value = "Blocks the bashed creature and the ones in the cone are thrown back at levels 1, 2 and 3.", impact = "Higher values clear more room.")
    double[] pushBlocksByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Blocks a push of one block per tick carries along the ground.", impact = "Higher values make the same push throw shorter.")
    double blocksPerSpeed = 2.2D;
    @ConfigDoc(value = "Upward speed of the throw, in blocks per tick.", impact = "Higher values lift the thrown creatures more.")
    double lift = 0.3D;
    @ConfigDoc(value = "How far ahead the cone reaches, in blocks.", impact = "Higher values throw creatures from further off.")
    double coneReach = 3D;
    @ConfigDoc(value = "Width of the cone ahead, in degrees.", impact = "Higher values throw creatures at your sides too.")
    double coneDegrees = 90D;
    @ConfigDoc(value = "Ticks thrown mobs stay slowed.", impact = "Higher values hold them back longer.")
    int slowTicks = 30;
    @ConfigDoc(value = "Slowness amplifier on thrown mobs; 3 is Slowness IV.", impact = "Higher values slow them more.")
    int slowAmplifier = 3;
    @ConfigDoc(value = "Ticks of the slide that can tackle.", impact = "Higher values tackle further along the slide.")
    int sweepTicks = 30;
    @ConfigDoc(value = "How close a creature must come to be tackled, in blocks.", impact = "Higher values tackle wider.")
    double reach = 1.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
