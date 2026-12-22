package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryTrailblazer;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Discovery, third ability: riding one of your mounts, Trailblazer's speed reward goes to the mount as
 * well. Where movement is predicted the mount's own kernel carries the pace, so the speed-up shows on the frame.
 */
public final class ScoutMount extends PairAbility<ScoutMount.Config> {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id MOVEMENT_SPEED = Id.minecraft("movement_speed");
  private static final Id HORSE_JUMP = Id.minecraft("entity.horse.jump");
  private static final Id HORSE_GALLOP = Id.minecraft("entity.horse.gallop");
  private static final Id CAMEL_DASH = Id.minecraft("entity.camel.dash");
  private static final Id GRAVEL_STEP = Id.minecraft("block.gravel.step");
  private final Map<UUID, Integer> paced = new ConcurrentHashMap<>();

  public ScoutMount(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(DiscoveryTrailblazer.ID);
    MotionLedger.onReset(this, (ScoutMount self, PlayerRef player) -> self.paced.remove(player.uuid()));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= 3 ? "Trailblazer" : Format.f(byLevel(getConfig().speedCapByLevel, level) + 1), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.vehicle() != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          LivingRef mount = mount(player);
          if (mount != null) {
            fire(player, null, mount.location(), false, mount);
          } else {
            unpace(player);
          }
        });
      } else if (player != null) {
        unpace(player);
      }
    }
  }

  /** The mount of yours the player rides, or null. */
  private static @Nullable LivingRef mount(PlayerRef player) {
    return player.vehicle() instanceof LivingRef mount && PetEvents.ownedBy(mount, player) ? mount : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mount = context(LivingRef.class);
    return mount != null && share(use.player(), mount, use.level()) ? Outcome.INSTANT : Outcome.MISSED;
  }

  /**
   * Gives {@code mount} the rider's Trailblazer Speed; true only when the pace is new or its strength changed, so the
   * surge shows once and not on every refresh.
   */
  boolean share(PlayerRef player, LivingRef mount, int level) {
    EffectInstance reward = player.effect(SPEED);
    if (reward == null || PetEvents.level(DiscoveryTrailblazer.ID, player) <= 0) {
      unpace(player);
      return false;
    }
    int amplifier = level >= 3 ? reward.amplifier() : Math.min(reward.amplifier(), byLevel(getConfig().speedCapByLevel, level));
    Integer before = paced.put(player.uuid(), amplifier);
    boolean fresh = before == null || before != amplifier;
    if (!pace(player, mount, amplifier, fresh)) {
      mount.addEffect(EffectInstance.of(SPEED, getConfig().holdTicks, amplifier));
    }
    if (fresh) {
      surge(player, mount);
    }
    return fresh;
  }

  /** Hands the mount's kernel the Speed pace at {@code amplifier}; false where movement is not predicted. */
  private boolean pace(PlayerRef player, LivingRef mount, int amplifier, boolean fresh) {
    MotionPort motion = MotionLedger.port();
    double base = mount.attributeValue(MOVEMENT_SPEED);
    if (!motion.available() || Double.isNaN(base)) {
      return false;
    }
    if (fresh) {
      double pace = base * getConfig().paceScale * (1D + (0.2D * (amplifier + 1)));
      motion.grant(player, TamingDeclarations.KERNEL_SCOUT, new MotionTuning(1, Map.of("pace", pace)));
    }
    return true;
  }

  /** The mount digging in as the pace takes hold: drag marks under its hooves and a glint at its front feet. */
  private void surge(PlayerRef player, LivingRef mount) {
    Loc at = mount.location();
    Id ground = at.world().blockAt(at.add(0, -0.2D, 0)).type();
    Vec3 heading = at.direction().withY(0D);
    Vec3 back = heading.lengthSquared() < 1.0E-6D ? Vec3.ZERO : heading.normalize().multiply(-0.6D);
    cue(at, new FxCue(TamingDeclarations.CUE_SCOUT_PACE, FxArgs.builder().vector("direction", heading).id("species", mount.type())
            .id("block", ground).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(GuardFx.crack(ground), 4, back.x(), 0.05D, back.z(), 0.2D, 0D)
            .particle(Particles.WAX_OFF, 2, -back.x(), 0.1D, -back.z(), 0.15D, 0D)
            .sound(surgeSound(mount.type()), 0.5F, 1.1F));
  }

  /** The horse family gallops, a camel dashes, any other mount steps; an unknown one treads on gravel. */
  static Id surgeSound(Id species) {
    if (Id.minecraft("camel").equals(species)) {
      return CAMEL_DASH;
    }
    Id jump = SpeciesSounds.of(species, SpeciesSounds.Voice.JUMP).orElse(null);
    if (HORSE_JUMP.equals(jump)) {
      return HORSE_GALLOP;
    }
    return SpeciesSounds.of(species, SpeciesSounds.Voice.STEP).orElse(GRAVEL_STEP);
  }

  private void unpace(PlayerRef player) {
    if (paced.remove(player.uuid()) != null && MotionLedger.port().available()) {
      MotionLedger.port().revoke(player, TamingDeclarations.KERNEL_SCOUT);
    }
  }

  @Override
  public void unregister() {
    paced.clear();
    super.unregister();
  }

  @ConfigDescription("Trailblazer's speed reward also goes to the mount you ride.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Highest Speed amplifier the mount gets at levels 1 and 2, 0 for Speed I; level 3 matches your reward.", impact = "Higher values speed the mount more.")
    int[] speedCapByLevel = {0, 1};
    @ConfigDoc(value = "Ticks each refresh of the mount's Speed lasts.", impact = "Higher values keep it after the reward ends.")
    int holdTicks = 40;
    @ConfigDoc(value = "Blocks per tick a mount covers per point of its movement speed attribute.", impact = "Higher values make the shared pace faster.")
    double paceScale = 2.2D;
  }
}
