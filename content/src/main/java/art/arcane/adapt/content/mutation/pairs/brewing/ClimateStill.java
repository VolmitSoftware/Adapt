package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.Set;
import java.util.UUID;

/** Brewing leading Discovery, third ability: your stands brew faster in the Nether, deserts and badlands. */
public final class ClimateStill extends PairAbility<ClimateStill.Config> {
  private static final Set<String> HOT = Set.of("desert", "badlands", "eroded_badlands", "wooded_badlands",
      "nether_wastes", "crimson_forest", "warped_forest", "soul_sand_valley", "basalt_deltas");
  private static final int ROUND_TICKS = 20;
  private final StandWarp warp = new StandWarp();

  public ClimateStill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sand"));
    setInterval(ROUND_TICKS * 50L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fasterByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    warp.watch(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryMoveItemEvent e) {
    warp.watch(e);
  }

  @Override
  public boolean hasTickDemand() {
    return !warp.idle();
  }

  @Override
  public void onTick() {
    warp.tick(ROUND_TICKS, this::ownerEffectLevel, (BrewingStandRef stand, UUID owner, int level) ->
        hot(stand.block()) ? byLevel(getConfig().fasterByLevel, level) : 0D);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BrewEvent e) {
    UUID owner = e.isCancelled() || !hot(e.block()) ? null : BlockOwners.owner(e.block()).orElse(null);
    PlayerRef brewer = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (brewer != null && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.HEAT_SHIMMER), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.WHITE_ASH, 8, 0.3D, 0.3D, 0.3D, 0.01D, 0D));
    return Outcome.INSTANT;
  }

  static boolean hot(BlockRef stand) {
    Id biome = stand.biome();
    return biome != null && biome.isMinecraft() && HOT.contains(biome.path());
  }

  @ConfigDescription("Your stands brew faster in the Nether, deserts and badlands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much faster stands brew in hot biomes at levels 1, 2 and 3.", impact = "Higher values finish brews sooner in the heat.")
    double[] fasterByLevel = {0.1D, 0.2D, 0.3D};
  }
}
