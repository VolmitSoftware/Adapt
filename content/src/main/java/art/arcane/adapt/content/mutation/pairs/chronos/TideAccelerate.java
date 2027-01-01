package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Chronos leading Seaborne, second ability: your time aura also works on the sea. Kelp, seagrass and sea pickles
 * grow near you, and from level 2 turtle eggs crack toward hatching.
 */
public final class TideAccelerate extends AuraPulse<TideAccelerate.Config> {
  private static final Id CUE = Id.adapt("chronos/tide_accelerate");
  private static final Id TURTLE_EGG = Id.minecraft("turtle_egg");
  private static final Set<Id> SEA_PLANTS = Set.of(Id.minecraft("kelp"), Id.minecraft("kelp_plant"),
      Id.minecraft("seagrass"), Id.minecraft("sea_pickle"));

  public TideAccelerate(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("kelp"), 5000L);
    requires(ChronosAccelerate.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().growChanceByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().groupByLevel, level), 2);
    statLore(v, Format.duration(getConfig().restMillis, 1), 3);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent event) {
    PlayerRef player = event.player();
    if (event.clickedBlock() == null || !SHELL.equals(player.inventory().mainHand().type())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0) {
      focus(event, byLevel(getConfig().groupByLevel, level), getConfig().restMillis,
          (BlockRef block) -> (SEA_PLANTS.contains(block.type())
              || (level >= getConfig().turtleEggLevel && TURTLE_EGG.equals(block.type())))
              && !Mutations.farmed(block) && canBlockPlace(player, block.location()) && canInteract(player, block.location()));
    }
  }

  private static final Id SHELL = Id.minecraft("nautilus_shell");

  @Override
  protected void pulse(PlayerRef player, double radius) {
    List<BlockRef> sea = AuraKit.sample(player, radius, getConfig().samples,
        (BlockRef block) -> SEA_PLANTS.contains(block.type()) || TURTLE_EGG.equals(block.type()));
    if (!sea.isEmpty()) {
      fire(player, null, player.location(), false, new Sea(sea));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Sea sea = context(Sea.class);
    Focus focus = context(Focus.class);
    if (sea == null && focus == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double chance = byLevel(getConfig().growChanceByLevel, use.level());
    boolean grew = false;
    for (BlockRef block : focus == null ? sea.blocks() : focus.group()) {
      if ((focus == null && ThreadLocalRandom.current().nextDouble() >= chance) || Mutations.farmed(block)
          || !canBlockPlace(player, block.location())) {
        continue;
      }
      if (TURTLE_EGG.equals(block.type())) {
        if (use.level() >= getConfig().turtleEggLevel && crack(block, focus != null)) {
          ChronosAccelerate.cropFx(this, block.world(), block.x(), block.y(), block.z(), player, CUE);
          grew = true;
        }
      } else if (block.applyBoneMeal(BlockFace.UP)) {
        ChronosAccelerate.cropFx(this, block.world(), block.x(), block.y(), block.z(), player, CUE);
        grew = true;
      }
    }
    return grew ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean crack(BlockRef egg, boolean focused) {
    BlockStateRef state = egg.state();
    String hatch = state.property("hatch");
    if (hatch == null) {
      return false;
    }
    int stage = Integer.parseInt(hatch);
    if (stage >= 2) {
      return false;
    }
    egg.setState(state.with("hatch", String.valueOf(focused ? 2 : stage + 1)), true);
    return true;
  }

  private record Sea(List<BlockRef> blocks) {
  }

  @ConfigDescription("Focus your time aura on a group of sea plants or turtle eggs with a nautilus shell.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance per pulse that a sampled sea plant grows at levels 1, 2 and 3.", impact = "Higher values grow the sea faster.")
    double[] growChanceByLevel = {0.15D, 0.225D, 0.3D};
    @ConfigDoc(value = "Lowest level at which turtle eggs crack toward hatching.", impact = "Lower values hatch eggs sooner in the tree.")
    int turtleEggLevel = 2;
    @ConfigDoc(value = "Blocks sampled around you per pulse.", impact = "Higher values reach more plants but cost more work.")
    int samples = 24;
    @ConfigDoc(value = "Maximum connected targets in a focused pulse.", impact = "Higher values reach larger groups.")
    int[] groupByLevel = {12, 24, 48};
    @ConfigDoc(value = "Milliseconds between focused pulses.", impact = "A shorter delay lets you work more groups.")
    long restMillis = 6_000L;
  }
}
