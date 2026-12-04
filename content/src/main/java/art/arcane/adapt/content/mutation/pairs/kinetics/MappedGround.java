package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryTrailblazer;
import art.arcane.adapt.content.adaptation.kinetics.KineticsSurfaceSkate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.UUID;
import java.util.Collections;
import java.util.LinkedHashMap;

/** Kinetics leading Discovery, third ability: Surface Skate glides faster in biomes Trailblazer has logged. */
public final class MappedGround extends PairAbility<MappedGround.Config> {
  private static final Rgb MAP_GRASS = new Rgb(127, 178, 56);
  private static final Map<String, Rgb> MAP_GROUNDS = mapGrounds();
  private static final Id CUE_SPARKS = Id.adapt("kinetics/mapped_skate");
  private static final String SLOT = "mapped-ground";
  private static final int CHECK_TICKS = 10;
  private final Map<UUID, Boolean> boosted = playerState();

  public MappedGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cartography_table"));
    requires(DiscoveryTrailblazer.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (p.ticksLived() % CHECK_TICKS != 0) {
      return;
    }
    boolean wanted = getActiveLevel(p) > 0 && skating(p) && mapped(p);
    if (wanted && boosted.containsKey(p.uuid())) {
      Id biome = p.world().blockAt(p.location()).biome();
      cue(p.location(), new FxCue(CUE_SPARKS, KineticsKit.args(this).color("tint", mapColor(biome)).build()), FxPriority.TRAIL,
          FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    }
    if (wanted && !boosted.containsKey(p.uuid())) {
      fire(p, null, p.location(), false);
    } else if (!wanted && boosted.remove(p.uuid()) != null) {
      AdaptAttributeService.get().remove(p, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    boosted.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    boosted.put(p.uuid(), Boolean.TRUE);
    AdaptAttributeService.get().apply(p, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED,
        byLevel(getConfig().speedByLevel, use.level()), AttributeOperation.ADD_MULTIPLIED_TOTAL);
    return Outcome.INSTANT;
  }

  /** The vanilla map colour of the ground a biome is drawn with on a map: sand, snow, water, foliage and so on. */
  static Rgb mapColor(Id biome) {
    String path = biome == null ? "" : biome.path();
    for (Map.Entry<String, Rgb> ground : MAP_GROUNDS.entrySet()) {
      if (path.contains(ground.getKey())) {
        return ground.getValue();
      }
    }
    return MAP_GRASS;
  }

  private static Map<String, Rgb> mapGrounds() {
    Map<String, Rgb> grounds = new LinkedHashMap<>();
    grounds.put("frozen", new Rgb(160, 160, 255));
    grounds.put("ice", new Rgb(160, 160, 255));
    grounds.put("snow", new Rgb(255, 255, 255));
    grounds.put("grove", new Rgb(255, 255, 255));
    grounds.put("peaks", new Rgb(112, 112, 112));
    grounds.put("stony", new Rgb(112, 112, 112));
    grounds.put("ocean", new Rgb(64, 64, 255));
    grounds.put("river", new Rgb(64, 64, 255));
    grounds.put("desert", new Rgb(247, 233, 163));
    grounds.put("beach", new Rgb(247, 233, 163));
    grounds.put("badlands", new Rgb(216, 127, 51));
    grounds.put("mushroom", new Rgb(127, 63, 178));
    grounds.put("swamp", new Rgb(102, 127, 51));
    grounds.put("mangrove", new Rgb(102, 127, 51));
    grounds.put("jungle", new Rgb(0, 124, 0));
    grounds.put("forest", new Rgb(0, 124, 0));
    grounds.put("taiga", new Rgb(0, 124, 0));
    grounds.put("cherry", new Rgb(242, 127, 165));
    grounds.put("savanna", new Rgb(183, 160, 79));
    grounds.put("nether", new Rgb(112, 2, 0));
    grounds.put("crimson", new Rgb(189, 48, 49));
    grounds.put("warped", new Rgb(22, 126, 134));
    grounds.put("basalt", new Rgb(25, 25, 25));
    grounds.put("soul", new Rgb(102, 76, 51));
    grounds.put("end", new Rgb(247, 233, 163));
    grounds.put("dripstone", new Rgb(76, 50, 35));
    grounds.put("lush", new Rgb(0, 124, 0));
    grounds.put("deep_dark", new Rgb(22, 22, 22));
    return Collections.unmodifiableMap(grounds);
  }

  private static boolean skating(PlayerRef p) {
    KineticsSurfaceSkate skate = PairAbility.owned(KineticsSurfaceSkate.ID, KineticsSurfaceSkate.class);
    return skate != null && skate.skating(p);
  }

  private boolean mapped(PlayerRef p) {
    if (KineticsKit.learned(DiscoveryTrailblazer.ID, p) <= 0) {
      return false;
    }
    PlayerProfile profile = getPlayer(p);
    Id biome = p.world().blockAt(p.location()).biome();
    return profile != null && biome != null && profile.stat("discovery.trailblazer.biome." + biome) > 0;
  }

  @ConfigDescription("Surface Skate glides faster in biomes your Trailblazer has already logged.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra speed while skating on mapped ground at levels 1, 2 and 3, as a share.", impact = "Higher values make known ground faster to cross.")
    double[] speedByLevel = {0.1D, 0.2D, 0.3D};
  }
}
