package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingBackpacks;
import art.arcane.adapt.content.adaptation.crafting.upgraded.FieldWorkshop;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Crafting, first ability: pets carry a saddlebag. */
class SaddlebagPetsTest {
  @TempDir
  Path data;

  private final Menus menus = new Menus();
  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(TestPlatform.builder(data).menus(menus).build(), SkillCrafting.class, "crafting", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aBackpackStrapsOnAndOpensAsTheBag() {
    pets.learn(1);
    pets.upgrade("crafting", FieldWorkshop.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.player.holding(BackpackItem.ITEM.create(1));

    click(wolf);

    assertThat(PetSaddlebags.slots(wolf)).isEqualTo(9);
    PetSaddlebags.add(wolf, FakeItem.of("bone"), 9);
    pets.player.holding(FakeItem.empty());
    pets.player.setSneaking(true);
    click(wolf);
    assertThat(menus.view.size()).isEqualTo(9);
    assertThat(menus.view.inventory().item(0).type()).isEqualTo(Id.minecraft("bone"));
    assertThat(menus.skin.cells()).isEqualTo(MenuSkin.dispenserStorage("test:bag", "crafting").cells());
    assertThat(menus.skin.panels()).isEqualTo(MenuSkin.dispenserStorage("test:bag", "crafting").panels());
  }

  @Test
  void paperClickPairsForBothHandsStrapOneFullBag() {
    pets.learn(3);
    pets.upgrade("crafting", FieldWorkshop.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.player.holding(BackpackItem.ITEM.create(1));

    for (Hand hand : List.of(Hand.MAIN_HAND, Hand.OFF_HAND)) {
      pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, wolf, hand, new Vec3(0D, 0.4D, 0D)));
      pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, wolf, hand, null));
    }

    assertThat(PetSaddlebags.slots(wolf)).isEqualTo(27);
    assertThat(pets.player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(pets.player.inventory().contents().stream().filter((ItemRef item) -> item != null && BackpackItem.ITEM.is(item)))
        .isEmpty();
  }

  @Test
  void aBagOfSeveralRowsWearsTheStorageSkinOfItsRows() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 1.5D, 0.5D);
    PetSaddlebags.strap(llama, 27);
    pets.player.setSneaking(true);

    click(llama);

    assertThat(menus.view.size()).isEqualTo(27);
    assertThat(menus.skin.cells()).isEqualTo(MenuSkin.storage("test:bag", "crafting", 3).cells());
    assertThat(menus.skin.kit()).isEqualTo("crafting");
  }

  @Test
  void whatYouPutInABaggedLlamasBagStaysThere() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 1.5D, 0.5D);
    PetSaddlebags.strap(llama, 9);
    pets.player.setSneaking(true);

    click(llama);
    menus.view.inventory().setItem(4, FakeItem.of("cobblestone"));
    menus.close();

    assertThat(PetSaddlebags.contents(llama)).extracting(ItemRef::type).containsExactly(Id.minecraft("cobblestone"));
  }

  @Test
  void whatFetchBringsWhileTheBagIsOpenIsKept() {
    pets.learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetSaddlebags.strap(wolf, 9);
    PetSaddlebags.add(wolf, FakeItem.of("bone"), 9);
    pets.player.setSneaking(true);

    click(wolf);
    PetSaddlebags.add(wolf, FakeItem.of("cobblestone"), 9);
    menus.close();

    assertThat(PetSaddlebags.contents(wolf)).extracting(ItemRef::type)
        .containsExactlyInAnyOrder(Id.minecraft("bone"), Id.minecraft("cobblestone"));
  }

  @Test
  void aBaggedPetDropsItsBagAndContentsWhenItDies() {
    pets.learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetSaddlebags.strap(wolf, 9);
    PetSaddlebags.add(wolf, new FakeItem(Id.minecraft("iron_ingot"), 64), 9);

    EntityDeathEvent death = pets.bench.adapt.post(new EntityDeathEvent(wolf, null, null, null, DamageCause.LAVA,
        List.of(), 0));

    assertThat(death.drops()).extracting(ItemRef::type)
        .contains(Id.minecraft("iron_ingot"));
    assertThat(death.drops()).anyMatch(BackpackItem.ITEM::is);
    assertThat(PetSaddlebags.contents(wolf)).isEmpty();
    assertThat(PetSaddlebags.slots(wolf)).isZero();
  }

  @Test
  void aBiggerBagGivesTheSmallerOneBack() {
    pets.learn(1);
    pets.upgrade("crafting", FieldWorkshop.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.player.holding(BackpackItem.ITEM.create(1));
    click(wolf);
    pets.bench.kit.learn("taming", "crafting", AbilitySlot.FIRST, 2);
    pets.player.holding(BackpackItem.ITEM.create(1));
    click(wolf);
    assertThat(PetSaddlebags.slots(wolf)).isEqualTo(18);

    EntityDeathEvent death = pets.bench.adapt.post(new EntityDeathEvent(wolf, null, null, null, DamageCause.LAVA,
        List.of(), 0));

    long dropped = death.drops().stream().filter(BackpackItem.ITEM::is).count();
    long returned = pets.player.inventory().contents().stream().filter((ItemRef item) -> item != null && BackpackItem.ITEM.is(item))
        .mapToLong(ItemRef::amount).sum();
    assertThat(dropped + returned).isEqualTo(2);
  }

  @Test
  void aStrayWolfTakesNoBag() {
    pets.learn(3);
    pets.upgrade("crafting", FieldWorkshop.class, 1);
    PetMob stray = pets.animal("wolf", 1.5D, 0.5D);
    pets.player.holding(BackpackItem.ITEM.create(1));

    click(stray);

    assertThat(PetSaddlebags.slots(stray)).isZero();
  }

  @Test
  void fetchLeavesABaggedWolfToTheSaddlebag() {
    pets.learn(1);
    OneMind mind = pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetSaddlebags.strap(wolf, 9);
    for (int i = 0; i < 6; i++) {
      pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 4.5D, 61D, 0.5D + i * 0.2D), FakeItem.of("cobblestone")));
    }

    mind.onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aBaggedWolfFetchesIntoItsBag() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("crafting", FieldWorkshop.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetSaddlebags.strap(wolf, 9);
    pets.bench.world.add(new FakeItemEntity(new Loc(pets.bench.world, 2.5D, 61D, 0.5D), FakeItem.of("cobblestone")));

    pets.handler(SaddlebagPets.class).onTick();
    pets.bench.advance(12);

    assertThat(PetSaddlebags.contents(wolf)).extracting(ItemRef::type).contains(Id.minecraft("cobblestone"));
  }

  @Test
  void itNamesBackpacksAndFetchAsWhatItNeeds() {
    pets.learn(1);

    assertThat(pets.handler(SaddlebagPets.class).getRequired()).contains(CraftingBackpacks.ID, TamingFetch.ID);
  }

  @Test
  void aCloseReportedTwiceStowsTheBagOnce() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 1.5D, 0.5D);
    PetSaddlebags.strap(llama, 9);
    PetSaddlebags.add(llama, new FakeItem(Id.minecraft("iron_ingot"), 64), 9);
    pets.player.setSneaking(true);

    click(llama);
    View shown = menus.view;
    menus.close();
    shown.onClose().accept(shown);

    assertThat(bagged(llama, "iron_ingot") + held("iron_ingot")).isEqualTo(64);
  }

  @Test
  void aSecondClickWhileTheBagIsOpenKeepsItInTheFirstWindow() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 1.5D, 0.5D);
    PetSaddlebags.strap(llama, 9);
    PetSaddlebags.add(llama, new FakeItem(Id.minecraft("iron_ingot"), 64), 9);
    pets.player.setSneaking(true);

    click(llama);
    View first = menus.view;
    click(llama);

    assertThat(menus.view).isSameAs(first);
    menus.close();
    assertThat(bagged(llama, "iron_ingot")).isEqualTo(64);
    assertThat(held("iron_ingot")).isZero();
  }

  @Test
  void aPetThatDiesWhileItsBagIsOpenLosesNothing() {
    pets.learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetSaddlebags.strap(wolf, 9);
    PetSaddlebags.add(wolf, new FakeItem(Id.minecraft("iron_ingot"), 64), 9);
    pets.player.setSneaking(true);

    click(wolf);
    EntityDeathEvent death = pets.bench.adapt.post(new EntityDeathEvent(wolf, null, null, null, DamageCause.LAVA,
        new ArrayList<>(), 0));
    wolf.setDead(true);
    menus.close();

    int dropped = death.drops().stream().filter((ItemRef item) -> Id.minecraft("iron_ingot").equals(item.type()))
        .mapToInt(ItemRef::amount).sum();
    assertThat(dropped + held("iron_ingot")).isEqualTo(64);
    assertThat(PetSaddlebags.contents(wolf)).isEmpty();
  }

  @Test
  void aPetUnloadedWhileItsBagIsOpenHandsTheBagToItsOwner() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 1.5D, 0.5D);
    PetSaddlebags.strap(llama, 9);
    PetSaddlebags.add(llama, new FakeItem(Id.minecraft("iron_ingot"), 64), 9);
    pets.player.setSneaking(true);

    click(llama);
    llama.setValid(false);
    menus.close();

    assertThat(held("iron_ingot")).isEqualTo(64);
    assertThat(PetSaddlebags.contents(llama)).isEmpty();
  }

  @Test
  void aBagClosedWhileThePetIsInAnotherRegionIsWrittenOnThePetsRegion() {
    PetMob llama = openBagOfIron();

    pets.bench.platform.scheduler().foreign(llama);
    menus.close();

    assertThat(bagged(llama, "iron_ingot")).as("written from the owner's thread").isZero();
    pets.bench.advance(1);
    assertThat(bagged(llama, "iron_ingot")).isEqualTo(64);
    assertThat(held("iron_ingot") + onGround("iron_ingot")).isZero();
  }

  @Test
  void aCloseReportedTwiceBeforeTheWriteLandsStowsTheBagOnce() {
    PetMob llama = openBagOfIron();

    pets.bench.platform.scheduler().foreign(llama);
    View shown = menus.view;
    menus.close();
    shown.onClose().accept(shown);
    pets.bench.advance(1);

    assertThat(bagged(llama, "iron_ingot") + held("iron_ingot") + onGround("iron_ingot")).isEqualTo(64);
  }

  @Test
  void aPetGoneBeforeItsBagIsWrittenHandsTheBagToItsOwner() {
    PetMob llama = openBagOfIron();

    pets.bench.platform.scheduler().foreign(llama);
    menus.close();
    llama.setValid(false);
    pets.bench.advance(1);

    assertThat(held("iron_ingot")).isEqualTo(64);
    assertThat(bagged(llama, "iron_ingot") + onGround("iron_ingot")).isZero();
  }

  @Test
  void aBagWhosePetAndOwnerAreBothGoneDropsAtTheOwnersFeet() {
    PetMob llama = openBagOfIron();

    pets.bench.platform.scheduler().foreign(llama);
    menus.close();
    llama.setValid(false);
    pets.player.setValid(false);
    pets.bench.advance(1);

    assertThat(onGround("iron_ingot")).isEqualTo(64);
    assertThat(bagged(llama, "iron_ingot") + held("iron_ingot")).isZero();
  }

  @Test
  void aBagRefusedAtStopComesToItsOwner() {
    PetMob llama = openBagOfIron();

    pets.bench.platform.scheduler().foreign(llama);
    pets.bench.platform.scheduler().disabling(true);
    menus.close();

    assertThat(held("iron_ingot")).isEqualTo(64);
    assertThat(bagged(llama, "iron_ingot") + onGround("iron_ingot")).isZero();
  }

  private PetMob openBagOfIron() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 1.5D, 0.5D);
    PetSaddlebags.strap(llama, 9);
    PetSaddlebags.add(llama, new FakeItem(Id.minecraft("iron_ingot"), 64), 9);
    pets.player.setSneaking(true);
    click(llama);
    return llama;
  }

  private int onGround(String type) {
    return pets.bench.world.items().stream().filter((FakeItemEntity item) -> Id.minecraft(type).equals(item.item().type()))
        .mapToInt((FakeItemEntity item) -> item.item().amount()).sum();
  }

  private int bagged(PetMob pet, String type) {
    return PetSaddlebags.contents(pet).stream().filter((ItemRef item) -> Id.minecraft(type).equals(item.type()))
        .mapToInt(ItemRef::amount).sum();
  }

  private int held(String type) {
    return pets.player.inventory().contents().stream()
        .filter((ItemRef item) -> item != null && Id.minecraft(type).equals(item.type())).mapToInt(ItemRef::amount).sum();
  }

  private void click(PetMob pet) {
    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, pet, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }

  /** Opening a storage window over another closes the other first, as Bukkit does. */
  private static final class Menus implements HostMenus {
    private View view;
    private MenuSkin skin;

    void close() {
      View closing = view;
      view = null;
      closing.onClose().accept(closing);
    }

    @Override
    public MenuSession open(PlayerRef viewer, ChestMenu menu) {
      return null;
    }

    @Override
    public MenuSession current(PlayerRef viewer) {
      return null;
    }

    @Override
    public void closeAll() {
      view = null;
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
      if (view != null) {
        close();
      }
      view = new View(viewer, new FakeContainer(size), onClose);
      return view;
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, MenuSkin opened, Consumer<StorageView> onClose) {
      skin = opened;
      return openStorage(viewer, title, size, onClose);
    }

    @Override
    public StorageView currentStorage(PlayerRef viewer) {
      return view;
    }
  }

  private record View(PlayerRef viewer, InventoryRef inventory, Consumer<StorageView> onClose) implements StorageView {
    @Override
    public int size() {
      return inventory.size();
    }

    @Override
    public boolean isOpen() {
      return true;
    }

    @Override
    public void close() {
    }
  }
}
