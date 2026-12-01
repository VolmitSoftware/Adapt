package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Taming, third ability: Pet Collar marks pets for a far recall. */
class PetCollarTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillTaming.class, "taming");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aCollarGoesOnYourPet() {
    PetCollar collar = craft.ability(AbilitySlot.THIRD, 1, PetCollar.class);
    FakeLiving wolf = pet(craft.bench.player.uuid());

    put(collar, wolf);

    assertThat(PetCollar.pets(craft.bench.player)).containsExactly(wolf.uuid().toString());
    assertThat(craft.bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void theFirstLevelCollarsOnePet() {
    PetCollar collar = craft.ability(AbilitySlot.THIRD, 1, PetCollar.class);
    put(collar, pet(craft.bench.player.uuid()));
    put(collar, pet(craft.bench.player.uuid()));

    assertThat(PetCollar.pets(craft.bench.player)).hasSize(1);
  }

  @Test
  void aCollaredPetThatDiesFreesItsSlot() {
    PetCollar collar = craft.ability(AbilitySlot.THIRD, 1, PetCollar.class);
    FakeLiving first = pet(craft.bench.player.uuid());
    put(collar, first);
    craft.bench.adapt.post(new EntityDeathEvent(first, null, null, null, DamageCause.ENTITY_ATTACK, List.of(), 0));
    first.remove();
    FakeLiving second = pet(craft.bench.player.uuid());

    put(collar, second);

    assertThat(PetCollar.pets(craft.bench.player)).containsExactly(second.uuid().toString());
  }

  @Test
  void aCollaredPetGivenAwayFreesItsSlot() {
    PetCollar collar = craft.ability(AbilitySlot.THIRD, 1, PetCollar.class);
    FakeLiving first = pet(craft.bench.player.uuid());
    craft.bench.platform.host().track(first);
    put(collar, first);
    first.setTameOwner(UUID.randomUUID());
    FakeLiving second = pet(craft.bench.player.uuid());

    put(collar, second);

    assertThat(PetCollar.pets(craft.bench.player)).containsExactly(second.uuid().toString());
  }

  @Test
  void someoneElsesPetTakesNoCollar() {
    PetCollar collar = craft.ability(AbilitySlot.THIRD, 3, PetCollar.class);

    put(collar, pet(UUID.randomUUID()));

    assertThat(PetCollar.pets(craft.bench.player)).isEmpty();
  }

  private FakeLiving pet(UUID owner) {
    FakeLiving wolf = craft.bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(craft.bench.world, 1D, 61D, 2D)));
    wolf.setTameOwner(owner);
    return wolf;
  }

  private void put(PetCollar collar, FakeLiving pet) {
    craft.bench.player.holding(collar.collar());
    craft.bench.adapt.post(new PlayerInteractEntityEvent(craft.bench.player, pet, Hand.MAIN_HAND, pet.location().position()));
  }
}
