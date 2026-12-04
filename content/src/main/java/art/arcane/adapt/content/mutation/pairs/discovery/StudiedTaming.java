package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.TamingWildEmpathy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Discovery leading Taming, second ability: hold an Insight look on a wild animal before you feed it and Wild
 * Empathy's instant tame is more likely to take.
 */
public final class StudiedTaming extends PairAbility<StudiedTaming.Config> {
  private final GazeTimer gaze = new GazeTimer();
  private final Map<UUID, UUID> studied = playerState();

  public StudiedTaming(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(TamingWildEmpathy.ID);
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(studyMillis(level), 1), 1);
    statLore(v, "+" + Format.pc(bonus(level), 0), 2);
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
        AdaptApi.scheduler().runEntity(player, () -> {
          int level = getActiveLevel(player);
          GazeTimer.Gaze look = level <= 0 ? null : gaze.look(player, getConfig().gazeRange);
          if (look != null && look.target().has(EntityTrait.TAMEABLE) && look.target().tameOwner() == null
              && look.heldMillis(System.currentTimeMillis()) >= studyMillis(level)) {
            studied.put(player.uuid(), look.target().uuid());
          }
        });
      }
    }
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.hand() != Hand.MAIN_HAND || !(e.clicked() instanceof LivingRef target)
        || !target.uuid().equals(studied.get(player.uuid())) || target.tameOwner() != null || getActiveLevel(player) <= 0) {
      return;
    }
    TamingWildEmpathy empathy = PairAbility.owned(TamingWildEmpathy.ID, TamingWildEmpathy.class);
    if (empathy != null && empathy.getActiveLevel(player) > 0
        && empathy.isTameFood(target.type(), player.inventory().mainHand().type())) {
      fire(player, target, null, false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
    studied.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEntityEvent e = context(PlayerInteractEntityEvent.class);
    TamingWildEmpathy empathy = PairAbility.owned(TamingWildEmpathy.ID, TamingWildEmpathy.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (e == null || empathy == null || target == null) {
      return Outcome.MISSED;
    }
    studied.remove(player.uuid());
    double odds = Math.min(0.999D, empathy.getTamingOdds(empathy.getActiveLevel(player)));
    double second = Math.min(1D, bonus(use.level()) / (1D - odds));
    if (ThreadLocalRandom.current().nextDouble() >= second) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    Id food = player.inventory().mainHand().type();
    UUID ownerId = player.uuid();
    AdaptApi.scheduler().runEntity(target, () -> empathy.forceTame(player, ownerId, target, food));
    cue(target, FxCue.of(DiscoveryDeclarations.CUE_INKED_HEART), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter ignored) -> {
    });
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    gaze.clear();
    super.unregister();
  }

  long studyMillis(int level) {
    return Math.max(0L, byLevel(getConfig().studyMillisByLevel, level));
  }

  double bonus(int level) {
    return Math.max(0D, byLevel(getConfig().bonusByLevel, level));
  }

  @ConfigDescription("Study a wild animal before you feed it and Wild Empathy's instant tame is likelier.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you study the animal at levels 1, 2 and 3, in milliseconds.", impact = "Lower values ready the bonus faster.")
    long[] studyMillisByLevel = {2000L, 1500L, 1000L};
    @ConfigDoc(value = "Tame chance added at levels 1, 2 and 3, in points of chance.", impact = "Higher values tame studied animals more often.")
    double[] bonusByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Farthest an animal can be studied from, in blocks.", impact = "Higher values study from farther away.")
    double gazeRange = 16D;
  }
}
