package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.taming.TamingBeastRecall;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Taming, third ability: Pet Collar marks pets for a far recall. */
class PetCollarTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillTaming.class, "taming");
    floor();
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
    craft.bench.advance(4);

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
    craft.bench.advance(4);

    put(collar, second);

    assertThat(PetCollar.pets(craft.bench.player)).containsExactly(second.uuid().toString());
  }

  @Test
  void someoneElsesPetTakesNoCollar() {
    PetCollar collar = craft.ability(AbilitySlot.THIRD, 3, PetCollar.class);

    put(collar, pet(UUID.randomUUID()));

    assertThat(PetCollar.pets(craft.bench.player)).isEmpty();
  }

  @Test
  void theCollarClicksItemUseRecallsNothing() {
    FakeLiving wolf = collaredFarAway();

    recallClick();
    craft.bench.advance(1);
    recallClick();
    craft.bench.advance(1);

    assertThat(wolf.location().distanceSquared(craft.bench.player.location())).isGreaterThan(100D);
  }

  @Test
  void aRecallClickFourTicksAfterTheCollarRecalls() {
    FakeLiving wolf = collaredFarAway();

    craft.bench.advance(4);
    recallClick();
    craft.bench.advance(1);

    assertThat(wolf.location().distanceSquared(craft.bench.player.location())).isLessThan(4D);
  }

  @Test
  void aCalledPetLandsAheadOfThePlayerFacingThem() {
    FakeLiving wolf = collaredFarAway();
    List<AdaptEffectEvent> calls = craft.cues(CraftingPairCues.COLLAR_CALL);
    craft.bench.advance(4);

    recallClick();
    craft.bench.advance(1);

    Loc player = craft.bench.player.location();
    assertThat(wolf.location().distance(player)).isBetween(1D, 2.1D);
    assertThat(wolf.location().blockX() == player.blockX() && wolf.location().blockZ() == player.blockZ()).isFalse();
    Vec3 toPlayer = player.position().subtract(wolf.location().position());
    assertThat(wolf.location().direction().x() * toPlayer.x() + wolf.location().direction().z() * toPlayer.z()).isPositive();
    assertThat(calls).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.args().id("ground", null)).isEqualTo(Id.minecraft("stone"));
      assertThat(event.args().number("neck", 0D)).isCloseTo(wolf.height() * 0.8D, within(1.0E-9D));
    });
  }

  @Test
  void twoCalledPetsLandOnDifferentBlocks() {
    PetCollar collar = craft.ability(AbilitySlot.THIRD, 3, PetCollar.class);
    craft.learn("taming", "tame/beast_recall", 1, TamingBeastRecall.class);
    FakeLiving first = tracked();
    FakeLiving second = tracked();
    put(collar, first);
    craft.bench.advance(4);
    put(collar, second);
    first.teleport(new Loc(craft.bench.world, 40D, 61D, 40D), TeleportCause.PLUGIN);
    second.teleport(new Loc(craft.bench.world, -40D, 61D, -40D), TeleportCause.PLUGIN);
    craft.bench.player.holding(collar.collar());
    craft.bench.player.setSneaking(true);
    craft.bench.advance(4);

    recallClick();
    craft.bench.advance(1);

    assertThat(first.location().distance(craft.bench.player.location())).isLessThan(2.5D);
    assertThat(second.location().distance(craft.bench.player.location())).isLessThan(2.5D);
    assertThat(first.location().blockX() == second.location().blockX() && first.location().blockZ() == second.location().blockZ())
        .isFalse();
  }

  private FakeLiving tracked() {
    FakeLiving wolf = pet(craft.bench.player.uuid());
    craft.bench.platform.host().track(wolf);
    return wolf;
  }

  @Test
  void withNoSafeGroundThePetStaysWhereItIs() {
    FakeLiving wolf = collaredFarAway();
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 4; z++) {
        craft.bench.world.set(x, SignatureBench.Y - 1, z, "air");
      }
    }
    craft.bench.advance(4);

    recallClick();
    craft.bench.advance(1);

    assertThat(wolf.location().distanceSquared(craft.bench.player.location())).isGreaterThan(100D);
  }

  private void floor() {
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 4; z++) {
        craft.bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
  }

  /** A sneaking collar click from a stack of two, the pet then sent far off. */
  private FakeLiving collaredFarAway() {
    PetCollar collar = craft.ability(AbilitySlot.THIRD, 1, PetCollar.class);
    craft.learn("taming", "tame/beast_recall", 1, TamingBeastRecall.class);
    FakeLiving wolf = pet(craft.bench.player.uuid());
    craft.bench.platform.host().track(wolf);
    ItemRef stack = collar.collar();
    stack.setAmount(2);
    craft.bench.player.holding(stack);
    craft.bench.player.setSneaking(true);
    craft.bench.adapt.post(new PlayerInteractEntityEvent(craft.bench.player, wolf, Hand.MAIN_HAND, wolf.location().position()));
    assertThat(PetCollar.pets(craft.bench.player)).containsExactly(wolf.uuid().toString());
    wolf.teleport(new Loc(craft.bench.world, 40D, 61D, 40D), TeleportCause.PLUGIN);
    return wolf;
  }

  private void recallClick() {
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        craft.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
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
