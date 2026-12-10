package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

/**
 * Hunter leading Agility, third ability: while Vanishing Step keeps you invisible, a Slipstream slide carries you
 * further, and every mob you slide past loses track of you. It follows the slide itself, so a rebound slide key works.
 */
public final class GhostSlide extends PairAbility<GhostSlide.Config> {
  private static final Id OWNER = Id.adapt("hunter/ghost_slide");
  private static final long TUNE_MILLIS = 1_000L;
  private final MotionGrant slide = MotionGrant.of(AgilityMotionIds.KERNEL_SLIDE);
  private Subscription slideHook = Subscription.NONE;

  public GhostSlide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    setInterval(TUNE_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    if (!MotionGrant.live()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> lengthen(player));
      }
    }
  }

  @Override
  protected void onRuntimeActivated() {
    slideHook = Slipstream.onSlide(this::slid);
  }

  @Override
  public void unregister() {
    slideHook.cancel();
    slide.clear(OWNER);
    super.unregister();
  }

  /**
   * Grants the Slipstream slide kernel a longer, faster run while the player is veiled, above Slipstream's own grant,
   * and withdraws it once they are seen.
   */
  private void lengthen(PlayerRef player) {
    Slipstream slipstream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    int own = slipstream == null || !slipstream.isEnabled() ? 0 : slipstream.getActiveLevel(player);
    int level = getActiveLevel(player);
    if (own <= 0 || level <= 0 || !veiled(player)) {
      slide.sync(player, OWNER, new MotionTuning(0, Map.of()));
      return;
    }
    double factor = 1D + byLevel(getConfig().longerByLevel, level);
    slide.sync(player, OWNER, new MotionTuning(own + 1, Map.of(
        "speed", slipstream.getSlideForce(own) * factor,
        "maxTicks", Math.ceil(slipstream.getSlideTicks(own) * factor),
        "cooldown", (double) Math.max(1L, slipstream.getSlideCooldownMillis(own) / 50L))));
  }

  private static boolean veiled(PlayerRef player) {
    return player.isInvisible() || player.hasEffect(HunterKit.INVISIBILITY);
  }

  /** Fires for the player as a Slipstream slide starts while Vanishing Step keeps them invisible. */
  void slid(PlayerRef player) {
    if (getActiveLevel(player) > 0 && veiled(player)) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (slide.granted(player.uuid())) {
      afterimage(player);
    } else {
      Vec3 velocity = player.velocity();
      double factor = 1D + byLevel(getConfig().longerByLevel, use.level());
      player.setVelocity(new Vec3(velocity.x() * factor, velocity.y(), velocity.z() * factor));
    }
    for (int tick = 0; tick <= getConfig().slideTicks; tick += 2) {
      AdaptApi.scheduler().runEntity(player, () -> shake(player), tick);
    }
    return Outcome.INSTANT;
  }

  /** Leaves a fading ghost of the player behind every few ticks of the slide. */
  private void afterimage(PlayerRef player) {
    for (int tick = 0; tick <= getConfig().slideTicks; tick += 4) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline() && slide.state(player).phase() == AgilityKernels.SLIDING) {
          cue(player.location(), FxCue.of(HunterPairCues.GHOST_SLIDE), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
              (FxEmitter emitter) -> emitter.burst(Particles.WHITE_ASH, 3, 0.3D));
        }
      }, tick);
    }
  }

  private void shake(PlayerRef player) {
    double radius = getConfig().passRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob) {
        LivingRef target = mob.target();
        if (target != null && target.uuid().equals(player.uuid())) {
          LoseTarget.drop(mob);
        }
      }
    }
  }

  @ConfigDescription("An invisible Slipstream slide carries you further and shakes off every mob you pass.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much further the slide carries you at levels 1, 2 and 3.", impact = "Higher values slide farther.")
    double[] longerByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "How long passing mobs are shaken off after the slide starts, in ticks.", impact = "Higher values cover longer slides.")
    int slideTicks = 20;
    @ConfigDoc(value = "How close a mob must be to lose track of you, in blocks.", impact = "Higher values shake off mobs farther from your path.")
    double passRadius = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
