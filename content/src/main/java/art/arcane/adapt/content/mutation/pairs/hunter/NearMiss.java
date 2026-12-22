package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Hunter leading Agility, third ability: a shot Untouchable sidesteps at a sprint sets off Blood Frenzy as if it had
 * hit, and puts the living shooter on the blood trail.
 */
public final class NearMiss extends PairAbility<NearMiss.Config> {
  private Subscription sidestepHook = Subscription.NONE;

  public NearMiss(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spectral_arrow"));
    requires(Untouchable.ID, BloodFrenzy.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(cooldownMillis(level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    sidestepHook = Untouchable.onSidestep(this::sidestepped);
  }

  @Override
  public void unregister() {
    sidestepHook.cancel();
    super.unregister();
  }

  /** Untouchable sidestepped {@code projectile}: counts when the player sprints and a living mob or player shot it. */
  void sidestepped(PlayerRef player, ProjectileRef projectile) {
    EntityRef shooter = projectile.shooter();
    if (player.isSprinting() && shooter instanceof LivingRef living && !living.uuid().equals(player.uuid())
        && getActiveLevel(player) > 0) {
      fire(player, living, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BloodFrenzy frenzy = PairAbility.owned(BloodFrenzy.ID, BloodFrenzy.class);
    if (!(use.target() instanceof LivingRef shooter) || frenzy == null) {
      return Outcome.MISSED;
    }
    boolean frenzied = frenzy.frenzy(player, player.health() / player.maxHealth(), BloodFrenzy.Cause.ABILITY, true);
    StalkersTrail stalkers = HunterKit.stalkers(player);
    boolean trailed = stalkers != null && !(shooter instanceof PlayerRef) && stalkers.refresh(player, shooter);
    if (!frenzied && !trailed) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc from = FxAnchors.contact(player, shooter.location());
    Loc to = FxAnchors.contact(shooter, player.location());
    cue(from, new FxCue(HunterPairCues.NEAR_MISS, FxArgs.builder().vector("to", to.position())
            .flag("trailed", trailed).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .line(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.5F), to.x(), to.y(), to.z(), 10)
            .sound(Sounds.ENTITY_ARROW_HIT_PLAYER, 0.3F, 0.6F));
    if (frenzied) {
      addStat(player, "hunter.near-miss.frenzies", 1);
    }
    return Outcome.QUIET;
  }

  @ConfigDescription("A shot Untouchable sidesteps at a sprint sets off Blood Frenzy as if it hit, and puts the shooter on your blood trail.")
  public static class Config extends PairAbility.Config {
    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
