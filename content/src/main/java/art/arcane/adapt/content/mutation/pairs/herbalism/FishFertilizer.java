package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Set;

/**
 * Herbalism leading Seaborne, second ability: a Compost Cascade also takes raw fish and seagrass from your inventory,
 * each fish filling the composter by several layers.
 */
public final class FishFertilizer extends PairAbility<FishFertilizer.Config> {
  private Subscription cascadeHook = Subscription.NONE;

  private static final Id COMPOSTER = Id.minecraft("composter");
  private static final Set<Id> FISH = Set.of(Id.minecraft("cod"), Id.minecraft("salmon"), Id.minecraft("tropical_fish"),
      Id.minecraft("pufferfish"));
  private static final Id SEAGRASS = Id.minecraft("seagrass");
  private static final int FULL = 8;
  private static final int SLOTS = 36;

  public FishFertilizer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cod"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().layersPerFishByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    cascadeHook = HerbalismCompostCascade.PRESSES.before(this, (PlayerRef player) -> {
      BlockRef composter = HerbalismCompostCascade.aimedComposter(player);
      if (composter != null) {
        compost(player, composter);
      }
    });
  }

  @Override
  public void unregister() {
    cascadeHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef composter = e.clickedBlock();
    if (composter != null && player.isSneaking() && BindingRoute.vanilla(player, HerbalismDeclarations.COMPOST_CASCADE)) {
      compost(player, composter);
    }
  }

  private void compost(PlayerRef player, BlockRef composter) {
    if (!COMPOSTER.equals(composter.type()) || player.hasCooldown(COMPOSTER) || getActiveLevel(player) <= 0
        || HerbalismParts.level(HerbalismCompostCascade.ID, player) <= 0) {
      return;
    }
    fire(player, null, composter.location(), false);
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
    for (int slot = 0; slot < slots && fill < FULL; slot++) {
      ItemRef stack = inventory.item(slot);
      if (!ItemKinds.isItem(stack)) {
        continue;
      }
      int layers = FISH.contains(stack.type()) ? perFish : SEAGRASS.equals(stack.type()) ? getConfig().layersPerSeagrass : 0;
      if (layers <= 0) {
        continue;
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
    cue(composter.center(), new FxCue(Id.adapt("herbalism/compost_fill"), FxArgs.builder().id("accent", Id.adapt("bubble_stream")).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.BUBBLE, 10, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Compost Cascade takes raw fish and seagrass, and each fish fills several layers.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Composter layers each raw fish fills at levels 1, 2 and 3.", impact = "Higher values fill the composter faster.")
    int[] layersPerFishByLevel = {2, 3, 4};
    @ConfigDoc(value = "Composter layers each seagrass fills.", impact = "Higher values make seagrass worth more.")
    int layersPerSeagrass = 1;
  }
}
