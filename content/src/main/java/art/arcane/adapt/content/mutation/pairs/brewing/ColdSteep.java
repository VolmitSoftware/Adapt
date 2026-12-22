package art.arcane.adapt.content.mutation.pairs.brewing;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.StandWarp;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Brewing leading Seaborne, first ability: a stand of yours touching water brews faster, and the potions it brews
 * last longer on anyone who drinks them while wet.
 */
public final class ColdSteep extends PairAbility<ColdSteep.Config> {
  static final DataKey<Integer> STEEPED = DataKey.adapt("cold_steep_level", DataCodecs.INT);
  private static final Id WATER = Id.minecraft("water");
  private static final BlockFace[] SIDES = {BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST,
      BlockFace.WEST, BlockFace.UP};
  private static final int ROUND_TICKS = 20;
  private final StandWarp warp = new StandWarp();

  public ColdSteep(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_crystals"));
    setInterval(ROUND_TICKS * 50L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedByLevel, level), 2) + "x", 1);
    statLore(v, Format.pc(byLevel(getConfig().wetLongerByLevel, level), 0), 2);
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
        wet(stand.block()) ? byLevel(getConfig().speedByLevel, level) - 1D : 0D);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BrewEvent e) {
    UUID owner = e.isCancelled() || !wet(e.block()) ? null : BlockOwners.owner(e.block()).orElse(null);
    PlayerRef brewer = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (brewer != null && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemConsumeEvent e) {
    Integer level = e.isCancelled() || !e.player().isInWater() ? null : e.item().data().get(STEEPED);
    if (level == null) {
      return;
    }
    List<EffectInstance> longer = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(e.item())) {
      longer.add(Brews.stretched(effect, 1D + byLevel(getConfig().wetLongerByLevel, level)));
    }
    ItemRef drink = e.item().copy();
    Brews.setEffects(drink, longer);
    e.setItem(drink);
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent e = context(BrewEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int marked = 0;
    for (int slot = 0; slot < e.results().size(); slot++) {
      ItemRef potion = e.results().get(slot);
      if (!Brews.effects(potion).isEmpty()) {
        potion.data().set(STEEPED, use.level());
        ItemVariants.apply(potion, ItemVariants.FROSTED);
        e.results().set(slot, potion);
        marked++;
      }
    }
    if (marked > 0) {
      cue(use.center(), FxCue.of(BrewingDeclarations.Cues.FROST_STEEP), FxPriority.AMBIENT, FxKind.AESTHETIC,
          use.player(), (FxEmitter fallback) -> {
          });
    }
    return marked > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  static boolean wet(BlockRef stand) {
    for (BlockFace side : SIDES) {
      if (WATER.equals(stand.relative(side).type())) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Your stands touching water brew faster, and their potions last longer drunk wet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Brew speed of a stand touching water at levels 1, 2 and 3, as a multiple.", impact = "Higher values finish brews sooner.")
    double[] speedByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "How much longer its potions last when drunk in water, at levels 1, 2 and 3.", impact = "Higher values reward drinking wet.")
    double[] wetLongerByLevel = {0.15D, 0.3D, 0.5D};
  }
}
