package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedMeditation;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Seaborne leading Unarmed, third ability: meditating while wet fills your Tidal Ward, and the ward holds more. */
public final class TideMeditation extends PairAbility<TideMeditation.Config> {
  private static final long TICK_MILLIS = 500L;

  private final WardLayer layer = new WardLayer(getId().toString(), "tide-meditation");
  private final Map<UUID, Loc> still = playerState();
  private final Map<UUID, Long> carriedUntil = playerState();
  private final Set<UUID> settling = ConcurrentHashMap.newKeySet();

  public TideMeditation(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sea_pickle"));
    requires(UnarmedMeditation.ID, SeaborneTidalWard.ID);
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
    Loc here = player.location();
    Loc before = still.put(player.uuid(), here);
    boolean meditating = level > 0 && held(player) && player.inventory().mainHand().isEmpty() && before != null
        && before.sameWorld(here) && before.distanceSquared(here) <= getConfig().stillDistance * getConfig().stillDistance
        && SeaborneKit.level(player, UnarmedMeditation.ID) > 0 && SeaborneKit.wardLevel(player) > 0;
    double seconds = TICK_MILLIS / 1000D;
    boolean wet = SeaborneKit.wet(player);
    if (!meditating || !wet) {
      settling.remove(player.uuid());
    }
    if (meditating && wet) {
      carriedUntil.put(player.uuid(), System.currentTimeMillis() + byLevel(getConfig().carryMillisByLevel, level));
      if (settling.add(player.uuid())) {
        cue(player, FxCue.of(SeaborneDeclarations.Cues.TIDE_SPIRAL), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
            (FxEmitter fallback) -> fallback.only(player).helix(Particles.SPLASH, 0.55D, 1.1D, 12, 0D));
      }
      SeaborneKit.addWard(player, getConfig().wardPerSecond * seconds);
      layer.shift(player, getConfig().gainPerSecond * seconds, byLevel(getConfig().capByLevel, level));
    } else if (level <= 0 || (!wet && System.currentTimeMillis() >= carriedUntil.getOrDefault(player.uuid(), 0L))) {
      carriedUntil.remove(player.uuid());
      layer.shift(player, -getConfig().drainPerSecond * seconds, level > 0 ? byLevel(getConfig().capByLevel, level) : 0D);
    }
  }

  private static boolean held(PlayerRef player) {
    return BindingRoute.vanilla(player, SeaborneDeclarations.Bindings.TIDE_MEDITATION) ? player.isSneaking()
        : BindingRoute.down(player, SeaborneDeclarations.Bindings.TIDE_MEDITATION);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    layer.drop(e.player());
    still.remove(e.player().uuid());
    carriedUntil.remove(e.player().uuid());
    settling.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("Meditate in water or rain to fill your Tidal Ward and store up to four extra hearts. Carry them onto dry land for up to thirty seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time in milliseconds the extra ward holds after wet meditation.", impact = "Higher values give you longer to take the ward ashore.")
    long[] carryMillisByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Extra ward absorption room at levels 1, 2 and 3, in hearts doubled: 2 points are a heart.", impact = "Higher values hold more absorption.")
    double[] capByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ward points meditation adds per second while you are wet.", impact = "Higher values fill the ward faster.")
    double wardPerSecond = 1D;
    @ConfigDoc(value = "Extra points gained per second while you meditate wet.", impact = "Higher values fill the extra room faster.")
    double gainPerSecond = 2D;
    @ConfigDoc(value = "Farthest you may drift in half a second and still meditate, in blocks.", impact = "Higher values allow more drift.")
    double stillDistance = 0.15D;
    @ConfigDoc(value = "Extra points lost per second once dry.", impact = "Higher values empty the extra room faster.")
    double drainPerSecond = 2D;
  }
}
