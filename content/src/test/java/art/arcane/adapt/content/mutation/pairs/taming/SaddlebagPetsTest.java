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

  private void click(PetMob pet) {
    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, pet, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }

  private static final class Menus implements HostMenus {
    private View view;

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
      view = new View(viewer, new FakeContainer(size), onClose);
      return view;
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
