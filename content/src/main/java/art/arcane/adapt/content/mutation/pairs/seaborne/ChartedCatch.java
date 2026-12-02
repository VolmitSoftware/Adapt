package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.api.world.CompassPort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.LocatedStructure;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Seaborne leading Discovery, first ability: some catches come up as a sea chart to the nearest structure of a type
 * Cartographer Pulse can find and Trailblazer has not recorded yet, so Trailblazer pays on arrival.
 */
public final class ChartedCatch extends PairAbility<ChartedCatch.Config> {
  private static final String VISITED = "discovery.trailblazer.structure.";

  public ChartedCatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (SeaborneKit.caught(e) == null || getActiveLevel(player) <= 0
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, getActiveLevel(player))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerProfile profile = getPlayer(player);
    if (profile == null) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    LocatedStructure found = null;
    for (Id type : DiscoveryCartographerPulse.SEARCHED_TYPES) {
      if (profile.stat(VISITED + type) > 0) {
        continue;
      }
      LocatedStructure candidate = player.world().locateStructure(from, type, getConfig().searchChunks, false);
      if (candidate != null && (found == null || flatDistance(from, candidate.at()) < flatDistance(from, found.at()))) {
        found = candidate;
      }
    }
    if (found == null) {
      return Outcome.MISSED;
    }
    Loc at = found.at();
    boolean registered = Declarations.registered();
    ItemRef chart = registered ? SeaborneDeclarations.SEA_CHART.create(1) : SeaborneKit.item(Id.minecraft("paper"), 1);
    chart.setDisplayName(Text.key(PairMessages.signatureKey(getSlot()) + ".chart").resolve(player));
    chart.setLore(List.of(DiscoverySixthSense.structureName(found.structure(), null) + ": " + at.blockX()
        + ", " + at.blockZ()));
    if (registered) {
      SeaborneDeclarations.CHART_TARGET.write(chart, new SeaborneDeclarations.ChartTarget(at.blockX(), at.blockZ()));
      if (CompassPort.current().available()) {
        CompassPort.current().point(chart, at);
      }
    } else {
      chart.setGlintOverride(true);
    }
    SeaborneKit.giveCatch(player, chart);
    cue(player.location().add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.CHART_UNFURL, FxArgs.builder().vector("direction", player.eyeLocation().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.GLOW, 6, 0D, 0D, 0D, 0.3D, 0D)
        .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.8F, 1.1F));
    return Outcome.INSTANT;
  }

  private static double flatDistance(Loc from, Loc to) {
    return Math.hypot(to.x() - from.x(), to.z() - from.z());
  }

  @ConfigDescription("Some catches come up as a sea chart naming the nearest structure you have not visited yet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a catch brings up a chart at levels 1, 2 and 3.", impact = "Higher values give charts more often.")
    double[] chanceByLevel = {0.1D, 0.14D, 0.2D};
    @ConfigDoc(value = "How far a chart searches for each structure type Cartographer Pulse finds, in chunks.", impact = "Higher values find farther structures but search longer.")
    int searchChunks = 32;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 60_000L, 60_000L};
    }
  }
}
