package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Hunter leading Blocking, second ability: a hit your raised shield fully stops sets off Blood Frenzy as if it had
 * landed at your current health, and adds Apex Predator stacks on whoever threw it.
 */
public final class BracedFury extends PairAbility<BracedFury.Config> {
  private Subscription blocked = Subscription.NONE;

  public BracedFury(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
    requires(BloodFrenzy.ID, MirrorGuard.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(cooldownMillis(level), 0), 1);
    statLore(v, String.valueOf(byLevel(getConfig().stacksByLevel, level)), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    blocked = MirrorGuard.onBlocked(this::stopped);
  }

  @Override
  public void unregister() {
    blocked.cancel();
    super.unregister();
  }

  /** A raised shield fully stopped {@code hit}. */
  void stopped(PlayerRef player, EntityDamageByEntityEvent hit) {
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    if (attacker != null && getActiveLevel(player) > 0 && player.isBlocking() && !attacker.uuid().equals(player.uuid())) {
      fire(player, attacker, null, Mutations.farmed(player, attacker), hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BloodFrenzy frenzy = PairAbility.owned(BloodFrenzy.ID, BloodFrenzy.class);
    if (!(use.target() instanceof LivingRef attacker) || frenzy == null) {
      return Outcome.MISSED;
    }
    boolean frenzied = frenzy.frenzy(player, player.health() / player.maxHealth(), BloodFrenzy.Cause.ABILITY, true);
    int stacks = HunterRamp.raise(player, attacker, byLevel(getConfig().stacksByLevel, use.level()));
    if (!frenzied && stacks <= 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc face = FxAnchors.shield(player, Hand.OFF_HAND);
    cue(face, new FxCue(HunterPairCues.BRACED_FURY, FxArgs.builder()
            .vector("direction", attacker.location().position().subtract(player.location().position()))
            .flag("frenzied", frenzied).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), 8, 0.4D));
    if (frenzied) {
      addStat(player, "hunter.braced-fury.frenzies", 1);
    }
    return Outcome.QUIET;
  }

  @ConfigDescription("Hits your raised shield stops set off Blood Frenzy as if they had landed and add Apex Predator stacks on the attacker.")
  public static class Config extends PairAbility.Config {
    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_250L, 1_000L};
    }

    @ConfigDoc(value = "Apex Predator stacks added on the attacker of each stopped hit, at levels 1, 2 and 3.", impact = "Higher values build the ramp faster from blocks alone.")
    int[] stacksByLevel = {1, 1, 2};
  }
}
