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
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Brewing leading Excavation, second ability: a stand of yours on mud, clay or soul soil brews faster and longer. */
public final class MudCellar extends PairAbility<MudCellar.Config> {
  private static final Set<Id> CELLAR_FLOORS = Set.of(Id.minecraft("mud"), Id.minecraft("clay"),
      Id.minecraft("soul_soil"), Id.minecraft("packed_mud"));
  private static final int ROUND_TICKS = 20;
  private final StandWarp warp = new StandWarp();

  public MudCellar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mud"));
    setInterval(ROUND_TICKS * 50L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fasterByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 2);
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
        onCellarFloor(stand.block()) ? byLevel(getConfig().fasterByLevel, level) : 0D);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BrewEvent e) {
    if (e.isCancelled() || !onCellarFloor(e.block())) {
      return;
    }
    UUID owner = BlockOwners.owner(e.block()).orElse(null);
    PlayerRef brewer = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (brewer != null && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent e = context(BrewEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    double longer = 1D + byLevel(getConfig().longerByLevel, use.level());
    int stretched = 0;
    List<ItemRef> results = e.results();
    for (int slot = 0; slot < results.size(); slot++) {
      ItemRef potion = results.get(slot);
      List<EffectInstance> effects = Brews.effects(potion);
      if (effects.isEmpty()) {
        continue;
      }
      List<EffectInstance> longerEffects = new ArrayList<>(effects.size());
      for (EffectInstance effect : effects) {
        longerEffects.add(Brews.stretched(effect, longer));
      }
      Brews.setEffects(potion, longerEffects);
      ItemVariants.apply(potion, ItemVariants.CLAY_STOPPER);
      results.set(slot, potion);
      stretched++;
    }
    if (stretched <= 0) {
      return Outcome.MISSED;
    }
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.MUD_SEAL), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.SPLASH, 8, 0.3D, 0.2D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  static boolean onCellarFloor(BlockRef stand) {
    return CELLAR_FLOORS.contains(stand.relative(BlockFace.DOWN).type());
  }

  @ConfigDescription("Your stands on mud, clay or soul soil brew faster and their potions last longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much faster the stand brews at levels 1, 2 and 3.", impact = "Higher values finish brews sooner.")
    double[] fasterByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "How much longer its potions last at levels 1, 2 and 3.", impact = "Higher values brew longer potions.")
    double[] longerByLevel = {0.1D, 0.15D, 0.2D};
  }
}
