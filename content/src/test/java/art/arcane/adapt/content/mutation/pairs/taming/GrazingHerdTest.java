package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityBreedEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Herbalism, second ability: Wildgrowth pulses age the herd and breeding in the aura can twin. */
class GrazingHerdTest {
  private static final Id COW = Id.minecraft("cow");

  @TempDir
  Path data;

  private PetBench pets;
  private Wildgrowth wildgrowth;
  private AnimalOps animals;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillHerbalism.class, "herbalism", AbilitySlot.SECOND);
    animals = pets.bench.platform.host().animals();
    pets.bench.world.spawns(COW, (Loc at) -> {
      PetMob calf = new PetMob(COW, at);
      calf.trait(EntityTrait.ANIMAL);
      return calf;
    });
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private void ready(int level) {
    pets.learn(level);
    wildgrowth = pets.upgrade("herbalism", Wildgrowth.class, 1);
    pets.player.setFoodLevel(20);
    pets.player.setSaturation(10F);
  }

  /** Ticks Wildgrowth until {@code done} holds, since a pulse starts on its own schedule. */
  private void pulseUntil(BooleanSupplier done) throws InterruptedException {
    long deadline = System.currentTimeMillis() + 8_000L;
    while (!done.getAsBoolean() && System.currentTimeMillis() < deadline) {
      wildgrowth.onTick();
      pets.bench.advance(1);
      Thread.sleep(10L);
    }
  }

  private PetMob baby(double x) {
    PetMob calf = pets.animal("cow", x, 0.5D);
    animals.setAge(calf, -24000);
    return calf;
  }

  private PetMob adult(double x, int wait) {
    PetMob cow = pets.animal("cow", x, 0.5D);
    animals.setAge(cow, wait);
    return cow;
  }

  @Test
  void aPulseAgesBabiesAndShortensTheBreedingWaitAtLevelOne() throws InterruptedException {
    ready(1);
    PetMob calf = baby(2.5D);
    PetMob cow = adult(3.5D, 6000);

    pulseUntil(() -> animals.age(calf) != -24000);

    assertThat(animals.age(calf)).isEqualTo(-24000 + 400);
    assertThat(animals.age(cow)).isEqualTo(6000 - 400);
  }

  @Test
  void aHigherLevelAgesThemMore() throws InterruptedException {
    ready(3);
    PetMob calf = baby(2.5D);

    pulseUntil(() -> animals.age(calf) != -24000);

    assertThat(animals.age(calf)).isEqualTo(-24000 + 1200);
  }

  @Test
  void aWaitNeverDropsBelowZeroAndABabyNeverPastAdult() throws InterruptedException {
    ready(3);
    PetMob calf = baby(2.5D);
    animals.setAge(calf, -100);
    PetMob cow = adult(3.5D, 300);

    pulseUntil(() -> animals.age(cow) != 300);

    assertThat(animals.age(calf)).isEqualTo(0);
    assertThat(animals.age(cow)).isEqualTo(0);
  }

  @Test
  void anotherPlayersTamedAnimalIsSkipped() throws InterruptedException {
    ready(1);
    PlayerRef stranger = pets.bench.platform.player("Stranger", 5.5D, 61D, 5.5D);
    PetMob theirs = PetMob.animal(pets.bench.platform, Id.minecraft("wolf"), 2.5D, 0.5D);
    theirs.trait(EntityTrait.TAMEABLE);
    theirs.setTameOwner(stranger.uuid());
    animals.setAge(theirs, -24000);
    PetMob mine = pets.pet("cat", 3.5D, 0.5D);
    animals.setAge(mine, -24000);
    PetMob wild = baby(4.5D);

    pulseUntil(() -> animals.age(wild) != -24000);

    assertThat(animals.age(theirs)).isEqualTo(-24000);
    assertThat(animals.age(mine)).isEqualTo(-24000 + 400);
  }

  @Test
  void animalsWhereYouMayNotInteractAreSkipped() throws InterruptedException {
    ready(1);
    PetMob calf = baby(2.5D);
    Protector claims = new Claims();
    AdaptApi.protection().register(claims);
    try {
      pulseUntil(() -> animals.age(calf) != -24000);
    } finally {
      AdaptApi.protection().unregister(claims);
    }

    assertThat(animals.age(calf)).isEqualTo(-24000);
  }

  @Test
  void aCrowdedHerdStopsTheEffect() throws InterruptedException {
    ready(1);
    PetMob calf = baby(2.5D);
    for (int i = 0; i < 24; i++) {
      pets.animal("cow", 4.5D + (i % 6), 2.5D + (i / 6));
    }

    pulseUntil(() -> animals.age(calf) != -24000);

    assertThat(animals.age(calf)).isEqualTo(-24000);
  }

  @Test
  void breedingInsideTheAuraBringsATwinWhenTheChanceHits() {
    ready(3);
    pets.player.setFoodLevel(20);
    PetMob mother = adult(2.5D, 0);
    PetMob father = adult(3.5D, 0);
    PetMob child = baby(3D);
    int before = cows();
    for (int i = 0; i < 40; i++) {
      pets.bench.adapt.post(new EntityBreedEvent(child, mother, father, pets.player, null, 0));
    }

    assertThat(cows() - before).isBetween(15, 40);
  }

  @Test
  void aLevelOneChanceOfAQuarterGivesFewerTwinsThanLevelThree() {
    ready(1);
    PetMob mother = adult(2.5D, 0);
    PetMob father = adult(3.5D, 0);
    PetMob child = baby(3D);
    int before = cows();
    for (int i = 0; i < 40; i++) {
      pets.bench.adapt.post(new EntityBreedEvent(child, mother, father, pets.player, null, 0));
    }

    assertThat(cows() - before).isBetween(1, 22);
  }

  @Test
  void breedingOutsideTheAuraNeverTwins() {
    ready(3);
    PetMob mother = adult(60.5D, 0);
    PetMob father = adult(61.5D, 0);
    PetMob child = baby(61D);
    int before = cows();
    for (int i = 0; i < 20; i++) {
      pets.bench.adapt.post(new EntityBreedEvent(child, mother, father, pets.player, null, 0));
    }

    assertThat(cows()).isEqualTo(before);
  }

  @Test
  void aTwinIsABabyStampedAsBred() {
    ready(3);
    PetMob mother = adult(2.5D, 0);
    PetMob father = adult(3.5D, 0);
    PetMob child = baby(3D);
    int start = cows();
    for (int i = 0; i < 40 && cows() == start; i++) {
      pets.bench.adapt.post(new EntityBreedEvent(child, mother, father, pets.player, null, 0));
    }

    List<EntityRef> twins = cowsAround().stream().filter((EntityRef e) -> e != child && e != mother && e != father)
        .toList();
    assertThat(twins).hasSize(1);
    assertThat(animals.age(twins.getFirst())).isEqualTo(-24000);
    assertThat(MobOrigin.isFarmed(pets.bench.registry.getSkill("taming"), twins.getFirst())).isTrue();
  }

  private List<EntityRef> cowsAround() {
    return pets.bench.world.entitiesIn(Box.around(pets.player.location().position(), 120D, 120D, 120D),
        (EntityRef e) -> e.type().equals(COW));
  }

  private int cows() {
    return cowsAround().size();
  }

  private static final class Claims implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return false;
    }
  }
}
