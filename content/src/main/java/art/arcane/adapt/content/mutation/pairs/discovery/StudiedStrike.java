package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Swords, first ability: study a creature with Insight and your next sword hit on it lands as an
 * Executioner's Edge finishing blow, whatever its health.
 */
public final class StudiedStrike extends PairAbility<StudiedStrike.Config> {
  private final GazeTimer gaze = new GazeTimer();
  private final Map<UUID, UUID> studied = playerState();

  public StudiedStrike(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(studyMillis(level), 1), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> study(player));
      }
    }
  }

  private void study(PlayerRef player) {
    int level = getActiveLevel(player);
    GazeTimer.Gaze look = level <= 0 ? null : gaze.look(player, getConfig().gazeRange);
    if (look != null && look.heldMillis(System.currentTimeMillis()) >= studyMillis(level)
        && !look.target().uuid().equals(studied.put(player.uuid(), look.target().uuid()))) {
      if (!LayerPort.current().show(look.target(), LayerSpec.of(DiscoveryDeclarations.LAYER_CROSSHAIR).onlyFor(player)
          .forTicks(getConfig().crosshairTicks))) {
        fx(look.target().location().add(0D, look.target().height() + 0.3D, 0D), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player)
            .burst(Particles.CRIT, 6, 0.2D);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (studied.isEmpty() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || !ItemKinds.isSword(player.inventory().mainHand())) {
      return;
    }
    UUID target = studied.get(player.uuid());
    if (target != null && target.equals(victim.uuid())) {
      studied.remove(player.uuid());
      fire(player, victim, null, false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
    studied.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + finishingBonus(use.player())));
    LayerPort.current().hide(target, DiscoveryDeclarations.LAYER_CROSSHAIR);
    cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(DiscoveryDeclarations.CUE_STUDY_STRIKE,
            FxArgs.builder().vector("direction", use.player().location().direction()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 12, 0, 0, 0, 0.3D, 0.1D));
    return Outcome.INSTANT;
  }

  /** Duelist's Verdict's finishing bonus at the player's level, which stands in for Executioner's Edge; else the config's. */
  double finishingBonus(PlayerRef player) {
    DuelistsVerdict verdict = PairAbility.owned(DuelistsVerdict.ID, DuelistsVerdict.class);
    int level = verdict == null ? 0 : verdict.getActiveLevel(player);
    return level > 0 ? verdict.getFinishingBonus(level) : getConfig().finishingBonus;
  }

  @Override
  public void unregister() {
    gaze.clear();
    super.unregister();
  }

  long studyMillis(int level) {
    return Math.max(0L, byLevel(getConfig().studyMillisByLevel, level));
  }

  @ConfigDescription("Study a creature and your next sword hit on it lands as a finishing blow, whatever its health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the crosshair stays on a studied creature for a client with the mod.", impact = "Higher values keep the mark longer.")
    int crosshairTicks = 200;
    @ConfigDoc(value = "How long you study a creature at levels 1, 2 and 3, in milliseconds.", impact = "Lower values ready the blow faster.")
    long[] studyMillisByLevel = {3000L, 2500L, 2000L};
    @ConfigDoc(value = "Finishing bonus without Duelist's Verdict, as a share of the hit.", impact = "Higher values make the studied hit stronger.")
    double finishingBonus = 0.35D;
    @ConfigDoc(value = "Farthest a creature can be studied from, in blocks.", impact = "Higher values study from farther away.")
    double gazeRange = 16D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
