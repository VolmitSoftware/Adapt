package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Excavation, second ability: a pack animal carries your spilled drops. */
class PackMuleTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillExcavation.class, "excavation", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aSpilledDropGoesIntoYourMulesBag() {
    pets.learn(1);
    PetMob mule = pets.pet("mule", 3.5D, 0.5D);
    dig();

    ItemSpawnEvent spill = spill();

    assertThat(spill.isCancelled()).isTrue();
    assertThat(PetSaddlebags.contents(mule)).hasSize(1);
  }

  @Test
  void aMuleDropsWhatItCarriesWhenItDies() {
    pets.learn(1);
    PetMob mule = pets.pet("mule", 3.5D, 0.5D);
    dig();
    spill();

    EntityDeathEvent death = pets.bench.adapt.post(new EntityDeathEvent(mule, null, null, null, DamageCause.LAVA,
        List.of(), 0));

    assertThat(death.drops()).extracting(ItemRef::type).containsExactly(Id.minecraft("dirt"));
    assertThat(PetSaddlebags.contents(mule)).isEmpty();
  }

  @Test
  void withoutAMuleTheDropFalls() {
    pets.learn(3);
    dig();

    assertThat(spill().isCancelled()).isFalse();
  }

  private void dig() {
    pets.player.holding(FakeItem.of("iron_shovel"));
    pets.bench.world.set(new BlockPos(1, 60, 1), FakeBlockState.of("dirt"));
    pets.bench.breakBlock(pets.bench.world.blockAt(1, 60, 1));
  }

  private ItemSpawnEvent spill() {
    Loc at = new Loc(pets.bench.world, 1.5D, 60.5D, 1.5D);
    return pets.bench.adapt.post(new ItemSpawnEvent(pets.bench.world.add(new FakeItemEntity(at, FakeItem.of("dirt"))), at));
  }
}
