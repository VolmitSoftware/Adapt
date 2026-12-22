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
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.brewing.BrewResults;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

/**
 * Brewing leading Rift, first ability: an ender pearl brews an awkward potion into a Rift Potion. Drinking it blinks
 * you along your look to a safe spot as Rift Blink would; a splash of it flings every mob it hits away.
 */
public final class BottledBlink extends PairAbility<BottledBlink.Config> {
  static final DataKey<Byte> RIFT = DataKey.adapt("rift_potion", DataCodecs.BYTE);
  private static final int GROUND_SNAP = 5;

  public BottledBlink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
    ItemRef potion = BrewResults.result(AdaptIds.Potions.RIFT_DRAUGHT, () -> Potions.of(Potions.Type.REGULAR)
        .setName(Text.key(PairMessages.signatureKey(slot) + ".potion").resolve()).setColor(Rgb.of(0x2E8B57)).build());
    potion.data().set(RIFT, (byte) 1);
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-rift-potion"), Id.minecraft("ender_pearl"),
        Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")), potion, 400, 20));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    if (!e.isCancelled() && e.item().data().has(RIFT) && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, e.player().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !e.item().data().has(RIFT) || !(e.potion().shooter() instanceof PlayerRef thrower)
        || getActiveLevel(thrower) <= 0) {
      return;
    }
    fire(thrower, null, e.potion().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent splash = context(PotionSplashEvent.class);
    if (splash != null) {
      return fling(use, splash);
    }
    PlayerRef player = use.player();
    double distance = byLevel(getConfig().distanceByLevel, use.level());
    Loc destination = RiftBlinkPath.find(player, player.eyeLocation().direction(), new RiftBlinkPath.Shape(distance,
        1.5D, (double vertical) -> false, RiftBlink.Targeting.DISTANCE, RiftBlink.Landing.NEAR, GROUND_SNAP, 0));
    Loc origin = player.location();
    Loc admitted = destination == null ? null : RiftBlink.admitPredicted(this, player, origin, destination);
    if (admitted == null || admitted.distanceSquared(destination) > 1.0E-6D
        || !RiftBlinkPath.isSafeDestination(admitted, player.height())) {
      return Outcome.MISSED;
    }
    Vec3 travel = admitted.position().subtract(origin.position());
    if (!blink(player, travel)) {
      player.teleport(admitted.withRotation(origin.yaw(), origin.pitch()), TeleportCause.PLUGIN);
    }
    cue(origin.add(0D, 1D, 0D), new FxCue(BrewingDeclarations.Cues.RIFT_SEAM,
            FxArgs.builder().vector("to", admitted.position()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> fallback.particle(Particles.PORTAL, 20, 0.3D, 0.6D, 0.3D, 0.2D, 0D));
    return Outcome.INSTANT;
  }

  /** Gives the drinker one predicted blink toward the checked landing; false where kernels do not run. */
  private boolean blink(PlayerRef player, Vec3 travel) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available()) {
      return false;
    }
    motion.grant(player, BrewingDeclarations.BOTTLED_BLINK, new MotionTuning(1, Map.of("distance", travel.length(),
        "aimX", travel.x(), "aimY", travel.y(), "aimZ", travel.z())));
    motion.charge(player, BrewingDeclarations.BOTTLED_BLINK, 1, 0);
    return true;
  }

  private Outcome fling(BlockUse use, PotionSplashEvent splash) {
    Vec3 center = splash.potion().location().position();
    int flung = 0;
    for (LivingRef living : splash.affected().keySet()) {
      if (living instanceof PlayerRef || !TargetRules.harmable(this, use.player(), living)) {
        continue;
      }
      Vec3 away = living.location().position().subtract(center).withY(0D);
      Vec3 push = away.lengthSquared() < 0.0001D ? new Vec3(0D, 0D, 0D) : away.normalize().multiply(getConfig().flingStrength);
      living.setVelocity(push.add(0D, getConfig().flingLift, 0D));
      flung++;
    }
    return flung > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("An ender pearl brews a Rift Potion that blinks you when drunk and flings mobs when splashed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest the drink blinks you at levels 1, 2 and 3, in blocks.", impact = "Higher values blink farther.")
    double[] distanceByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Sideways speed a splash flings mobs with.", impact = "Higher values throw mobs farther.")
    double flingStrength = 1.2D;
    @ConfigDoc(value = "Upward speed a splash flings mobs with.", impact = "Higher values throw mobs higher.")
    double flingLift = 0.5D;
  }
}
