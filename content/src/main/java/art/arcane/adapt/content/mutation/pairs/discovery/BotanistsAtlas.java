package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * Discovery leading Herbalism, first ability: your first visit to a biome hands you one of its native plants, and Keen
 * Eye outlines rare plants nearby: glow berries, cocoa, pitcher plants and spore blossoms.
 */
public final class BotanistsAtlas extends PassiveSurvey<BotanistsAtlas.Config> {
  private static final Set<Id> RARE = Set.of(Id.minecraft("cave_vines"), Id.minecraft("cave_vines_plant"), Id.minecraft("cocoa"),
      Id.minecraft("pitcher_plant"), Id.minecraft("pitcher_crop"), Id.minecraft("spore_blossom"));
  private static final Rgb PLANT = new Rgb(120, 230, 90);

  private final FirstSight firsts = new FirstSight("botanists-atlas");
  private final Cooldowns pulses = cooldowns();

  public BotanistsAtlas(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_sapling"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && pulses.isReady(player.uuid(), getConfig().pulseMillis)) {
        pulses.mark(player.uuid());
        AdaptApi.scheduler().runEntity(player, () -> survey(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pulses.clear(e.player().uuid());
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  protected @Nullable String show(PlayerRef player, int level) {
    StringBuilder finds = new StringBuilder();
    FirstSight.Visit visit = firsts.check(getPlayer(player), player);
    if (visit != null && visit.kind() == FirstSight.Kind.BIOME) {
      PairFinds.give(player, PairFinds.item(nativePlant(visit.type().path()), 1));
      cue(player, new FxCue(DiscoveryDeclarations.CUE_BOTANIST,
          FxArgs.builder().vector("direction", player.location().direction()).build()),
          FxPriority.TRANSITION, FxKind.AESTHETIC, player, fx -> fx
              .particle(Particles.dust(PLANT, 0.5F), 2, 0, 0.85, 0, 0.15, 0)
              .sound(Sounds.BLOCK_GRASS_PLACE, 0.34F, 1.42F));
      finds.append(visit.type()).append(';');
    }
    List<BlockRef> plants = KeenEyeFinds.blocksAround(player.location(), reach(level), getConfig().maxOutlines,
        (Id type) -> RARE.contains(type));
    for (BlockRef plant : plants) {
      if (plant.type().path().startsWith("cave_vines") && !"true".equals(plant.state().property("berries"))) {
        continue;
      }
      KeenEyeScan.glimmer(this, player, plant, PLANT, (int) (getConfig().pulseMillis / 50L) + 10);
      finds.append(plant.pos()).append(';');
    }
    return finds.isEmpty() ? null : finds.toString();
  }

  /** A plant native to the biome, by its name. */
  static String nativePlant(String biome) {
    if (biome.contains("cherry")) {
      return "cherry_sapling";
    }
    if (biome.contains("birch")) {
      return "birch_sapling";
    }
    if (biome.contains("dark_forest")) {
      return "dark_oak_sapling";
    }
    if (biome.contains("taiga") || biome.contains("grove") || biome.contains("snowy")) {
      return "spruce_sapling";
    }
    if (biome.contains("jungle")) {
      return "jungle_sapling";
    }
    if (biome.contains("savanna")) {
      return "acacia_sapling";
    }
    if (biome.contains("mangrove")) {
      return "mangrove_propagule";
    }
    if (biome.contains("desert") || biome.contains("badlands")) {
      return "cactus";
    }
    if (biome.contains("swamp") || biome.contains("river")) {
      return "sugar_cane";
    }
    if (biome.contains("flower") || biome.contains("meadow")) {
      return "cornflower";
    }
    if (biome.contains("crimson")) {
      return "crimson_fungus";
    }
    if (biome.contains("warped")) {
      return "warped_fungus";
    }
    if (biome.contains("ocean") || biome.contains("beach")) {
      return "kelp";
    }
    if (biome.contains("plains")) {
      return "wheat_seeds";
    }
    return "oak_sapling";
  }

  @Override
  public void unregister() {
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  @ConfigDescription("A first biome visit hands you a native plant, and Keen Eye outlines rare plants nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the rare plant outlines at levels 1, 2 and 3, in blocks.", impact = "Higher values outline plants farther away but scan more blocks.")
    int[] reachByLevel = {8, 16, 24};
    @ConfigDoc(value = "Most plants outlined per pulse.", impact = "Lower values send fewer outlines.")
    int maxOutlines = 10;
    @ConfigDoc(value = "Milliseconds between pulses.", impact = "Higher values scan less often.")
    long pulseMillis = 5000L;
  }
}
