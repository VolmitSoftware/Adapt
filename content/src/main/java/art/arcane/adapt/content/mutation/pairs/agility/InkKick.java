package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Seaborne, third ability: a recovery jump after a hit taken in water kicks off harder and leaves an
 * ink cloud behind you that blinds whatever was chasing you. Water too deep to jump from takes a jump stroke inside
 * Untouchable's recovery window instead.
 */
public final class InkKick extends PairAbility<InkKick.Config> {
  private static final Id CUE = Id.adapt("agility/ink_kick");
  private static final Rgb INK = new Rgb(24, 22, 34);
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private final AgilityMoves.KipSpotter kips = new AgilityMoves.KipSpotter(this, this::watchesKip, this::onKip);
  private final Map<UUID, Boolean> jumpHeld = playerState();

  /** Marks a kick from a jump stroke in water, which Untouchable's recovery did not push. */
  private record Stroke() {
  }

  public InkKick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
    requires(Untouchable.ID);
    needs(PlatformNeed.partialFeature(EngineFeature.PLAYER_INPUT, "fires only from water shallow enough to jump from"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().launchByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerMoveEvent e) {
    kips.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerMoveEvent e) {
    kips.after(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    PlayerRef player = e.player();
    boolean jump = e.input().jump();
    Boolean was = jumpHeld.put(player.uuid(), jump);
    if (!jump || Boolean.TRUE.equals(was) || !player.isInWater() || getActiveLevel(player) <= 0) {
      return;
    }
    Untouchable untouchable = AgilityMoves.untouchable();
    int level = AgilityMoves.level(untouchable, player);
    if (untouchable == null || level <= 0
        || untouchable.struckAt.remaining(player.uuid(), untouchable.getRecoveryWindowMillis(level)) <= 0L) {
      return;
    }
    untouchable.struckAt.clear(player.uuid());
    fire(player, null, player.location(), false, new Stroke());
  }

  private boolean watchesKip(PlayerRef player) {
    return getActiveLevel(player) > 0 && player.isInWater();
  }

  private void onKip(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double boost = 1D + byLevel(getConfig().launchByLevel, use.level());
    Untouchable untouchable = AgilityMoves.untouchable();
    Vec3 look = player.location().direction().withY(0D);
    if (context(Stroke.class) != null && untouchable != null && look.lengthSquared() > 1.0E-4D) {
      Vec3 kick = look.normalize().multiply(untouchable.getRecoverySpeed() * boost);
      MotionPush.velocity(player, new Vec3(kick.x(), Math.max(player.velocity().y(), getConfig().strokeLift), kick.z()));
    } else {
      MotionPush.velocity(player, player.velocity().multiply(boost));
    }
    double radius = getConfig().inkRadius;
    for (EntityRef nearby : player.nearbyEntities(radius, radius, radius)) {
      if (nearby instanceof LivingRef chaser && !(nearby instanceof PlayerRef)) {
        chaser.addEffect(EffectInstance.of(BLINDNESS, (int) getConfig().blindTicks, 0));
      }
    }
    if (FieldPort.current().available()) {
      int blind = (int) getConfig().blindTicks;
      FieldPort.current().open(player.location().add(0D, 0.8D, 0D), FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, radius)
          .shape(FieldSpec.Shape.SPHERE, radius).lifetimeTicks(blind).owner(player).blocksSight()
          .args(FxArgs.builder().color("tint", INK).number("alpha", 0D).build())
          .onEnter((Field field, EntityRef entered) -> {
            if (entered instanceof LivingRef chaser && !(entered instanceof PlayerRef)) {
              chaser.addEffect(EffectInstance.of(BLINDNESS, blind, 0));
            }
          }).build()).ifPresent((Field opened) -> StealthFx.smokeScreen(this, player.location().add(0D, 0.8D, 0D), radius,
          blind, FxArgs.builder().color("tint", INK).build(), player));
    }
    cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.SQUID_INK, 20, radius / 2D)
        .sound(Sounds.ENTITY_PLAYER_SPLASH, 0.7F, 0.8F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A recovery jump in water kicks off harder and leaves a blinding ink cloud.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra launch of the kick at levels 1, 2 and 3, as a share.", impact = "Higher values kick you further away.")
    double[] launchByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Radius of the ink cloud, in blocks.", impact = "Higher values blind more chasers.")
    double inkRadius = 4D;
    @ConfigDoc(value = "Ticks the ink blinds.", impact = "Higher values buy more time.")
    long blindTicks = 40L;
    @ConfigDoc(value = "Upward speed of a kick from a jump stroke in deep water, in blocks per tick.", impact = "Higher values lift you further toward the surface.")
    double strokeLift = 0.3D;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
