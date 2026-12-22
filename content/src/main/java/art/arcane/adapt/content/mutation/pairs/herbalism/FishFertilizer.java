package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFlights;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Set;

/**
 * Herbalism leading Seaborne, second ability: a Compost Cascade also takes raw fish and seagrass from your inventory,
 * each fish filling the composter by several layers.
 */
public final class FishFertilizer extends PairAbility<FishFertilizer.Config> {
  private static final Set<Id> FISH = Set.of(Id.minecraft("cod"), Id.minecraft("salmon"), Id.minecraft("tropical_fish"),
      Id.minecraft("pufferfish"));
  private static final Id SEAGRASS = Id.minecraft("seagrass");
  private static final int FULL = 8;
  private static final int SLOTS = 36;

  public FishFertilizer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cod"));
    requires(HerbalismCompostCascade.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().layersPerFishByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    BlockRef composter = HerbalismG5Parts.cascadeTarget(e);
    if (composter != null && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, composter.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (use.at() == null) {
      return Outcome.MISSED;
    }
    BlockRef composter = use.at().world().blockAt(use.at());
    BlockStateRef state = composter.state();
    String raw = state.property("level");
    if (raw == null) {
      return Outcome.MISSED;
    }
    int fill = Integer.parseInt(raw);
    int start = fill;
    int perFish = byLevel(getConfig().layersPerFishByLevel, use.level());
    PlayerInventoryRef inventory = use.player().inventory();
    int slots = Math.min(SLOTS, inventory.size());
    ItemRef first = null;
    for (int slot = 0; slot < slots && fill < FULL; slot++) {
      ItemRef stack = inventory.item(slot);
      if (!ItemKinds.isItem(stack)) {
        continue;
      }
      int layers = FISH.contains(stack.type()) ? perFish : SEAGRASS.equals(stack.type()) ? getConfig().layersPerSeagrass : 0;
      if (layers <= 0) {
        continue;
      }
      if (first == null) {
        first = stack.copy();
        first.setAmount(1);
      }
      int used = 0;
      while (used < stack.amount() && fill < FULL) {
        fill = Math.min(FULL, fill + layers);
        used++;
      }
      if (used >= stack.amount()) {
        inventory.clear(slot);
      } else {
        stack.setAmount(stack.amount() - used);
        inventory.setItem(slot, stack);
      }
    }
    if (fill <= start) {
      return Outcome.MISSED;
    }
    composter.setState(state.with("level", Integer.toString(fill)), true);
    fishFx(use.player(), composter, first, fill);
    return Outcome.INSTANT;
  }

  /** The fish flies into the bin and lands on the compost with its own flop. */
  private void fishFx(PlayerRef player, BlockRef composter, ItemRef fish, int layers) {
    double surface = surfaceOffset(layers);
    Loc landing = composter.center().add(0D, surface, 0D);
    HerbalismFlights.fly(this, player, fish, FxAnchors.hand(player, Hand.MAIN_HAND), landing, FlyInSpec.SINGLE);
    Id flop = flop(fish.type());
    FxArgs args = FxArgs.builder().id("fish", fish.type()).integer("layers", layers).build();
    HerbalismFidelity.cue(this, composter.center(), "fish_compost", args, FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter ignored) -> FxTimeline.at(this, landing, FxKind.AESTHETIC, player)
            .duration(FlyInSpec.SINGLE.travelTicks() + 1).priority(FxPriority.TRANSITION)
            .frame((FxEmitter fx, int tick, double progress) -> {
              if (tick == FlyInSpec.SINGLE.travelTicks()) {
                fx.particle(Particles.SPLASH, 6, 0D, 0.05D, 0D, 0.2D, 0D).sound(flop, 0.4F, 1F);
              }
            }).start());
  }

  /** Height of the compost surface above the block centre at {@code layers}. */
  static double surfaceOffset(int layers) {
    return (1D + 2D * Math.max(0, Math.min(7, layers))) / 16D - 0.5D;
  }

  static Id flop(Id fish) {
    return switch (fish.path()) {
      case "cod" -> Id.minecraft("entity.cod.flop");
      case "salmon" -> Id.minecraft("entity.salmon.flop");
      case "tropical_fish" -> Id.minecraft("entity.tropical_fish.flop");
      case "pufferfish" -> Id.minecraft("entity.puffer_fish.flop");
      default -> Id.minecraft("block.wet_grass.place");
    };
  }

  @ConfigDescription("Compost Cascade takes raw fish and seagrass, and each fish fills several layers.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Composter layers each raw fish fills at levels 1, 2 and 3.", impact = "Higher values fill the composter faster.")
    int[] layersPerFishByLevel = {4, 6, 8};
    @ConfigDoc(value = "Composter layers each seagrass fills.", impact = "Higher values make seagrass worth more.")
    int layersPerSeagrass = 1;
  }
}
