package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Discovery leading Enchanting, first ability: Lorekeeper raises first-opened structure loot and adds a signature book. */
class LorekeeperTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id MENDING = Id.minecraft("mending");
  private static final Id SMITE = Id.minecraft("smite");
  private static final Id PROTECTION = Id.minecraft("protection");

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private MutationKit kit;
  private InventoryRef chest;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Seeker", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class, SkillEnchanting.class));
    kit = new MutationKit(adapt, adapt.join(player));
    platform.world().set(4, 61, 4, "chest");
    chest = platform.world().blockAt(4, 61, 4).container();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theFirstLevelRaisesBooksToMaximumAndLeavesGear() {
    learnAt(1);
    assertThat(kit.adaptation("discovery", "enchanting", AbilitySlot.FIRST).getSignature()).isInstanceOf(Lorekeeper.class);

    open();

    assertThat(chest.item(3).storedEnchantments()).containsEntry(SHARPNESS, 5).containsEntry(UNBREAKING, 3);
    assertThat(chest.item(7).storedEnchantments()).containsEntry(SMITE, 5);
    assertThat(chest.item(9).enchantmentLevel(PROTECTION)).isEqualTo(2);
    assertThat(chest.item(0)).satisfiesAnyOf((ItemRef item) -> assertThat(item).isNull(), (ItemRef item) -> assertThat(item.isEmpty()).isTrue());
  }

  @Test
  void theSecondLevelRaisesEnchantedGearToo() {
    learnAt(2);

    open();

    assertThat(chest.item(9).enchantmentLevel(PROTECTION)).isEqualTo(4);
    assertThat(chest.item(3).storedEnchantments()).containsEntry(SHARPNESS, 5);
  }

  @Test
  void theTopLevelAddsASignatureBookByStructure() {
    learnAt(3);
    structure("ancient_city");

    open();

    assertThat(chest.item(0).storedEnchantments()).containsExactly(Map.entry(Id.minecraft("swift_sneak"), 3));
  }

  @Test
  void aBastionChestAddsSoulSpeedAndAStrongholdMending() {
    learnAt(3);
    structure("bastion_remnant");
    open();
    assertThat(chest.item(0).storedEnchantments()).containsExactly(Map.entry(Id.minecraft("soul_speed"), 3));

    platform.world().set(6, 61, 6, "chest");
    InventoryRef other = platform.world().blockAt(6, 61, 6).container();
    platform.world().structuresAt(new ChunkPos(0, 0), List.of(structure("stronghold", 5D, 7D)));
    adapt.post(new PlayerLootGenerateEvent(player, new Loc(platform.world(), 6.5D, 61D, 6.5D)));
    other.setItem(3, book(Map.of(SHARPNESS, 1)));
    platform.scheduler().advance(2);

    assertThat(other.item(0).storedEnchantments()).containsExactly(Map.entry(MENDING, 1));
  }

  @Test
  void aChestOutsideEveryMappedStructureAddsOneRandomBookAtMaximum() {
    learnAt(3);

    open();

    ItemRef added = chest.item(0);
    assertThat(added.storedEnchantments()).hasSize(1);
    Map.Entry<Id, Integer> only = added.storedEnchantments().entrySet().iterator().next();
    assertThat(only.getValue()).isEqualTo(Lorekeeper.maximum(only.getKey()));
  }

  @Test
  void nothingRisesWithoutTheMutationOrPastTheVanillaMaximum() {
    open();
    assertThat(chest.item(3).storedEnchantments()).containsEntry(SHARPNESS, 3).containsEntry(UNBREAKING, 2);

    learnAt(3);
    platform.world().set(6, 61, 6, "chest");
    InventoryRef other = platform.world().blockAt(6, 61, 6).container();
    adapt.post(new PlayerLootGenerateEvent(player, new Loc(platform.world(), 6.5D, 61D, 6.5D)));
    other.setItem(3, book(Map.of(SHARPNESS, 5, UNBREAKING, 3, MENDING, 1)));
    platform.scheduler().advance(2);

    assertThat(other.item(3).storedEnchantments()).containsEntry(SHARPNESS, 5).containsEntry(UNBREAKING, 3)
        .containsEntry(MENDING, 1);
    assertThat(Lorekeeper.maximum(UNBREAKING)).isEqualTo(3);
    assertThat(Lorekeeper.maximum(Id.of("modpack", "frenzy"))).isEqualTo(5);
  }

  @Test
  void booksAlreadyInTheChestBeforeTheRollStayAsTheyWere() {
    learnAt(3);
    chest.setItem(5, book(Map.of(SHARPNESS, 1)));

    open();

    assertThat(chest.item(5).storedEnchantments()).containsEntry(SHARPNESS, 1);
    assertThat(chest.item(3).storedEnchantments()).containsEntry(SHARPNESS, 5);
  }

  @Test
  void aChestChangesNothingTheSecondTimeAPlayerOpensIt() {
    learnAt(3);
    structure("ancient_city");
    open();
    assertThat(chest.item(3).storedEnchantments()).containsEntry(SHARPNESS, 5);

    chest.clear(0);
    chest.setItem(3, book(Map.of(SHARPNESS, 2)));
    adapt.post(new PlayerLootGenerateEvent(player, new Loc(platform.world(), 4.5D, 61D, 4.5D)));
    platform.scheduler().advance(2);

    assertThat(chest.item(3).storedEnchantments()).containsEntry(SHARPNESS, 2);
    assertThat(chest.item(0)).satisfiesAnyOf((ItemRef item) -> assertThat(item).isNull(), (ItemRef item) -> assertThat(item.isEmpty()).isTrue());
  }

  @Test
  void onlyTheHalfOfADoubleChestThatRolledIsRead() {
    assertThat(Lorekeeper.half(27, 0, 1)).containsExactly(0, 27);
    assertThat(Lorekeeper.half(54, 0, 2)).containsExactly(0, 27);
    assertThat(Lorekeeper.half(54, 1, 2)).containsExactly(27, 54);
  }

  @Test
  void aChestAPlayerPlacedNeverRolls() {
    learnAt(3);
    structure("ancient_city");

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      open();
    }

    assertThat(chest.item(3).storedEnchantments()).containsEntry(SHARPNESS, 3);
    assertThat(chest.item(0)).satisfiesAnyOf((ItemRef item) -> assertThat(item).isNull(), (ItemRef item) -> assertThat(item.isEmpty()).isTrue());
  }

  private void learnAt(int level) {
    kit.mutate("discovery", "enchanting");
    kit.learn("discovery", "enchanting", AbilitySlot.FIRST, level);
  }

  private void structure(String name) {
    platform.world().structuresAt(new ChunkPos(0, 0), List.of(structure(name, 0D, 16D)));
  }

  private static GeneratedStructure structure(String name, double from, double to) {
    return new GeneratedStructure(Id.minecraft(name), Id.minecraft(name), new Box(from, 50D, from, to, 70D, to));
  }

  /** The chest's loot rolls for the player: the event fires first, then the roll fills the chest. */
  private void open() {
    adapt.post(new PlayerLootGenerateEvent(player, new Loc(platform.world(), 4.5D, 61D, 4.5D)));
    chest.setItem(3, book(Map.of(SHARPNESS, 3, UNBREAKING, 2)));
    chest.setItem(7, book(Map.of(SMITE, 1)));
    chest.setItem(9, FakeItem.tool("diamond_leggings", 495).enchant("protection", 2));
    platform.scheduler().advance(2);
  }

  private static ItemRef book(Map<Id, Integer> enchantments) {
    ItemRef book = FakeItem.of("enchanted_book");
    for (Map.Entry<Id, Integer> enchantment : enchantments.entrySet()) {
      book.setStoredEnchantment(enchantment.getKey(), enchantment.getValue());
    }
    return book;
  }
}
