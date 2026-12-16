package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Golemancy leading Brewing, first ability: a Sorter golem beside a brewing stand keeps it running from its home chest.
 * It adds blaze powder, fills empty slots with water bottles, adds nether wart to water and carries finished potions home.
 */
public final class AlchemistGolem extends PairAbility<AlchemistGolem.Config> {
  private static final Id STAND = Id.minecraft("brewing_stand");
  private static final Id BLAZE_POWDER = Id.minecraft("blaze_powder");
  private static final Id NETHER_WART = Id.minecraft("nether_wart");
  private static final Id POTION = Id.minecraft("potion");
  private static final Id WATER = Id.minecraft("water");
  private static final int HOME_TICKS = 30;
  private static final Set<Id> BOTTLES = Set.of(POTION, Id.minecraft("splash_potion"), Id.minecraft("lingering_potion"));

  public AlchemistGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_powder"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().standsByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), Mutations.farmed(player, null));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    int worked = 0;
    for (GolemHandle golem : Golems.near(use.player(), getConfig().radius, (GolemHandle h) -> h.state().mode() == GolemMode.WORK
        && Golems.runs(h, GolemCoreType.SORTER))) {
      InventoryRef chest = Golems.homeChest(golem);
      if (chest == null) {
        continue;
      }
      for (BrewingStandRef stand : stands(use.player(), golem.entity().location(), byLevel(getConfig().standsByLevel, use.level()))) {
        List<ItemRef> fed = new ArrayList<>();
        List<ItemRef> home = new ArrayList<>();
        if (tend(stand, chest, fed, home)) {
          worked++;
          carry(golem.entity(), stand.block().center(), fed, home);
        }
      }
    }
    return worked > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /**
   * Shows the golem carrying what it fed the stand over in its hands and walking the first finished potion home, where
   * clients draw golem layers.
   */
  private static void carry(MobRef golem, Loc stand, List<ItemRef> fed, List<ItemRef> home) {
    if (!GolemHands.ferry(golem, stand, fed) && home.isEmpty()) {
      return;
    }
    if (!home.isEmpty() && GolemHands.available()) {
      ItemRef potion = home.getFirst();
      AdaptApi.scheduler().runEntity(golem, () -> GolemHands.hold(golem, potion, HOME_TICKS), (long) fed.size() * GolemHands.STEP_TICKS);
    }
  }

  /** Collects finished potions, refuels, refills water and adds wart into {@code fed} and {@code home}; true when anything moved. */
  private static boolean tend(BrewingStandRef stand, InventoryRef chest, List<ItemRef> fed, List<ItemRef> home) {
    if (stand.brewingTime() > 0) {
      return false;
    }
    boolean moved = false;
    ItemRef ingredient = stand.ingredient();
    boolean idle = ingredient == null || ingredient.isEmpty();
    for (int slot = 0; slot < 3 && idle; slot++) {
      ItemRef bottle = stand.bottle(slot);
      if (bottle != null && !bottle.isEmpty() && BOTTLES.contains(bottle.type()) && !water(bottle)) {
        int left = chest.addItem(bottle.copy()).stream().mapToInt(ItemRef::amount).sum();
        if (left < bottle.amount()) {
          home.add(bottle.copyWithAmount(bottle.amount() - left));
          stand.setBottle(slot, left == 0 ? AdaptApi.platform().host().items().empty() : bottle.copyWithAmount(left));
          moved = true;
        }
      }
    }
    ItemRef fuel = stand.fuel();
    if ((fuel == null || fuel.isEmpty()) && stand.fuelLevel() <= 0 && chest.removeItem(BLAZE_POWDER, 1) == 1) {
      stand.setFuel(AdaptApi.platform().host().items().create(BLAZE_POWDER));
      fed.add(AdaptApi.platform().host().items().create(BLAZE_POWDER));
      moved = true;
    }
    boolean allWater = true;
    for (int slot = 0; slot < 3; slot++) {
      ItemRef bottle = stand.bottle(slot);
      if (bottle == null || bottle.isEmpty()) {
        ItemRef water = takeWater(chest);
        if (water != null) {
          fed.add(water.copy());
          stand.setBottle(slot, water);
          moved = true;
        } else {
          allWater = false;
        }
      } else if (!water(bottle)) {
        allWater = false;
      }
    }
    ItemRef current = stand.ingredient();
    if (allWater && (current == null || current.isEmpty()) && chest.removeItem(NETHER_WART, 1) == 1) {
      stand.setIngredient(AdaptApi.platform().host().items().create(NETHER_WART));
      fed.add(AdaptApi.platform().host().items().create(NETHER_WART));
      moved = true;
    }
    return moved;
  }

  private static boolean water(ItemRef bottle) {
    return POTION.equals(bottle.type()) && WATER.equals(bottle.potionContents().map(PotionContents::potion).orElse(null));
  }

  private static ItemRef takeWater(InventoryRef chest) {
    List<ItemRef> contents = chest.contents();
    for (int slot = 0; slot < contents.size(); slot++) {
      ItemRef item = contents.get(slot);
      if (item != null && !item.isEmpty() && water(item)) {
        ItemRef one = item.copy();
        one.setAmount(1);
        if (item.amount() <= 1) {
          chest.clear(slot);
        } else {
          item.setAmount(item.amount() - 1);
          chest.setItem(slot, item);
        }
        return one;
      }
    }
    return null;
  }

  /** Brewing stands in reach of {@code at} that {@code owner} may open. */
  private List<BrewingStandRef> stands(PlayerRef owner, Loc at, int limit) {
    List<BrewingStandRef> stands = new ArrayList<>();
    WorldRef world = at.world();
    int r = getConfig().standReach;
    for (int dy = -1; dy <= 1 && world != null; dy++) {
      for (int dx = -r; dx <= r; dx++) {
        for (int dz = -r; dz <= r; dz++) {
          if (stands.size() >= limit) {
            return stands;
          }
          BlockRef block = world.blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          if (STAND.equals(block.type()) && canAccessChest(owner, block.location())) {
            block.brewingStand().ifPresent(stands::add);
          }
        }
      }
    }
    return stands;
  }

  @ConfigDescription("Sorter golems beside a brewing stand keep it running from their home chest and carry finished potions home.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most brewing stands one golem tends at levels 1, 2 and 3.", impact = "Higher values run more stands.")
    int[] standsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks from the golem a stand may stand.", impact = "Higher values reach stands farther away.")
    int standReach = 3;
    @ConfigDoc(value = "Blocks from you within which Sorters tend stands.", impact = "Higher values reach farther golems.")
    double radius = 96D;
  }
}
