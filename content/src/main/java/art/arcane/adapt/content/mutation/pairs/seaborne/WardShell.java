package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** Seaborne leading Blocking, second ability: a shield in the off hand gives your Tidal Ward extra room that builds in rain. */
public final class WardShell extends PairAbility<WardShell.Config> {
  private static final long TICK_MILLIS = 500L;

  private final WardLayer layer = new WardLayer(getId().toString(), "ward-shell");

  public WardShell(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("turtle_helmet"));
    requires(SeaborneTidalWard.ID);
    setInterval(TICK_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.f(byLevel(getConfig().capByLevel, level) / 2D, 1), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> tick(player));
      }
    }
  }

  void tick(PlayerRef player) {
    int level = getActiveLevel(player);
    boolean shielded = level > 0 && BlockingShields.isShield(player.inventory().offHand()) && SeaborneKit.wardLevel(player) > 0;
    double seconds = TICK_MILLIS / 1000D;
    if (shielded && SeaborneWet.isRainingOn(player)) {
      double gained = layer.shift(player, getConfig().gainPerSecond * seconds, byLevel(getConfig().capByLevel, level));
      double after = layer.held(player);
      // One ripple when a new gold heart starts filling, even after damage has spent the previous one.
      if (gained > 0 && Math.ceil((after - gained) / 2) < Math.ceil(after / 2)) {
        fx(player, FxPriority.AMBIENT, FxKind.AESTHETIC, player).only(player)
            .ring(Particles.dustTransition(Rgb.of(0x509DBF), Rgb.of(0xFFE396), 0.65F), 0.54D, 8, 0.9D);
      }
    } else if (!shielded || !SeaborneKit.wet(player)) {
      layer.shift(player, -getConfig().drainPerSecond * seconds, level > 0 ? byLevel(getConfig().capByLevel, level) : 0D);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    layer.drop(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("Tidal Ward holds more absorption while a shield rests in your off hand; the extra builds while you stand in the rain.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra ward absorption room at levels 1, 2 and 3; 2 points are a heart.", impact = "Higher values hold more absorption.")
    double[] capByLevel = {2D, 4D, 6D};
    @ConfigDoc(value = "Extra points gained per second in the rain.", impact = "Higher values fill the extra room faster.")
    double gainPerSecond = 0.5D;
    @ConfigDoc(value = "Extra points lost per second without the shield or once dry.", impact = "Higher values empty the extra room faster.")
    double drainPerSecond = 2D;
  }
}
