package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Enchanting, second ability: Spellseed ripens a planted single-enchantment book one level higher. */
class SpellseedTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Spellseed seed;
  private BlockRef farmland;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillEnchanting.class));
    bench.kit.mutate("herbalism", "enchanting");
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    bench.player.setFoodLevel(20);
    bench.player.setLevel(30);
    bench.world.set(new BlockPos(2, Y - 1, 0), FakeBlockState.of("farmland"));
    farmland = bench.world.blockAt(2, Y - 1, 0);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private Spellseed learn(int level) {
    bench.kit.learn("herbalism", "enchanting", AbilitySlot.SECOND, level);
    seed = bench.handler("herbalism", "enchanting", AbilitySlot.SECOND, Spellseed.class);
    seed.getConfig().growMillisByLevel = new long[]{5_000L, 5_000L, 5_000L};
    seed.getConfig().auraSpeedPerStage = 0D;
    return seed;
  }

  private static FakeItem book(String enchantment, int level) {
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft(enchantment), level);
    return book;
  }

  private void plant(FakeItem book) {
    bench.player.holding(book);
    HerbalismG2Tests.click(bench, farmland);
  }

  private BlockRef marker() {
    return bench.world.blockAt(2, Y, 0);
  }

  private void ripen() {
    for (int i = 0; i < 6; i++) {
      seed.onTick();
    }
  }

  private BlockBreakEvent breakMarker(FakePlayer who) {
    return bench.adapt.post(new BlockBreakEvent(who, marker(), true, 0));
  }

  private List<ItemRef> droppedBooks() {
    return bench.world.items().stream().map(FakeItemEntity::item).filter((ItemRef item) -> BOOK.equals(item.type())).toList();
  }

  @Test
  void aPlantedBookRipensAndComesBackOneLevelHigher() {
    learn(1);
    plant(book("sharpness", 4));
    assertThat(seed.planted()).isEqualTo(1);
    assertThat(marker().type()).isEqualTo(Id.minecraft("torchflower_crop"));

    ripen();
    breakMarker(bench.player);

    assertThat(droppedBooks()).hasSize(1);
    assertThat(droppedBooks().get(0).storedEnchantments()).containsEntry(SHARPNESS, 5);
    assertThat(seed.planted()).isZero();
  }

  @Test
  void aTopLevelBookCannotBePlanted() {
    learn(1);

    plant(book("sharpness", 5));

    assertThat(seed.planted()).isZero();
    assertThat(bench.player.level()).isEqualTo(30);
  }

  @Test
  void aBookWithTwoEnchantmentsOrACurseCannotBePlanted() {
    learn(1);
    FakeItem two = book("sharpness", 3);
    two.setStoredEnchantment(Id.minecraft("smite"), 2);

    plant(two);
    plant(book("binding_curse", 1));

    assertThat(seed.planted()).isZero();
  }

  @Test
  void plantingChargesTheAnvilPriceLessTheDiscount() {
    Spellseed ability = learn(1);
    ability.getConfig().anvilMultipliers = List.of("sharpness=1");

    plant(book("sharpness", 4));

    assertThat(bench.player.level()).isEqualTo(30 - (5 - ability.getConfig().levelDiscountByLevel[0]));
  }

  @Test
  void aHigherLevelPaysLessAndPlantsMore() {
    Spellseed ability = learn(3);
    ability.getConfig().anvilMultipliers = List.of("sharpness=1");

    plant(book("sharpness", 4));

    assertThat(bench.player.level()).isEqualTo(30 - (5 - ability.getConfig().levelDiscountByLevel[2]));
    assertThat(ability.getConfig().maxPlantedByLevel[2]).isGreaterThan(ability.getConfig().maxPlantedByLevel[0]);
  }

  @Test
  void withoutEnoughLevelsNothingIsPlantedAndTheBookStays() {
    learn(1);
    bench.player.setLevel(1);
    FakeItem held = book("sharpness", 4);

    plant(held);

    assertThat(seed.planted()).isZero();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(BOOK);
  }

  @Test
  void growthWaitsWhileTheOwnerIsAway() {
    learn(1);
    plant(book("sharpness", 4));
    bench.player.moveTo(bench.player.location().add(200D, 0D, 0D));

    ripen();
    bench.player.moveTo(bench.player.location().add(-200D, 0D, 0D));
    breakMarker(bench.player);

    assertThat(droppedBooks()).hasSize(1);
    assertThat(droppedBooks().get(0).storedEnchantments()).containsEntry(SHARPNESS, 4);
  }

  @Test
  void breakingItUnripeReturnsTheBookUnchanged() {
    learn(1);
    plant(book("sharpness", 4));

    breakMarker(bench.player);

    assertThat(droppedBooks()).hasSize(1);
    assertThat(droppedBooks().get(0).storedEnchantments()).containsEntry(SHARPNESS, 4);
  }

  @Test
  void oneBookInOneBookOut() {
    learn(1);
    plant(book("sharpness", 4));
    ripen();

    breakMarker(bench.player);
    breakMarker(bench.player);

    assertThat(droppedBooks()).hasSize(1);
  }

  @Test
  void onlyThePlanterCanHarvestIt() {
    learn(1);
    plant(book("sharpness", 4));
    ripen();
    FakePlayer other = bench.platform.player("Rival", 3D, Y, 3D);

    BlockBreakEvent stolen = breakMarker(other);

    assertThat(stolen.isCancelled()).isTrue();
    assertThat(droppedBooks()).isEmpty();
    assertThat(seed.planted()).isEqualTo(1);
  }

  @Test
  void outsideTheGrowthAuraNothingIsPlanted() {
    learn(1);
    bench.world.set(new BlockPos(60, Y - 1, 0), FakeBlockState.of("farmland"));
    bench.player.holding(book("sharpness", 4));

    HerbalismG2Tests.click(bench, bench.world.blockAt(60, Y - 1, 0));

    assertThat(seed.planted()).isZero();
  }

  @Test
  void theCountOfPlantedBooksIsLimited() {
    learn(1);
    bench.world.set(new BlockPos(3, Y - 1, 0), FakeBlockState.of("farmland"));

    plant(book("sharpness", 4));
    bench.player.holding(book("sharpness", 4));
    HerbalismG2Tests.click(bench, bench.world.blockAt(3, Y - 1, 0));

    assertThat(seed.planted()).isEqualTo(1);
  }
}
