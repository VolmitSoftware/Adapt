package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Taming, first ability: Hod Carrier calls your pack animal when your blocks run out. */
class HodCarrierTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "taming", SkillTaming.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void placingYourLastBlockCallsYourDonkeyOver() {
    rig.learn(AbilitySlot.FIRST, 1, HodCarrier.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 1);
    RigMob donkey = packAnimal("donkey", 6.5D);
    rig.bench.player.holding(FakeItem.empty());

    rig.place(1, SignatureBench.Y, 0, "stone");
    rig.bench.advance(5);

    assertThat(donkey.pathedTo()).isNotNull();
  }

  @Test
  void aFartherLlamaIsOutOfReachAtTheFirstLevel() {
    rig.learn(AbilitySlot.FIRST, 1, HodCarrier.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 1);
    RigMob llama = packAnimal("llama", 12.5D);
    rig.bench.player.holding(FakeItem.empty());

    rig.place(1, SignatureBench.Y, 0, "stone");
    rig.bench.advance(5);

    assertThat(llama.pathedTo()).isNull();
  }

  @Test
  void aFartherLlamaAnswersAtTheSecondLevel() {
    rig.learn(AbilitySlot.FIRST, 2, HodCarrier.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 1);
    RigMob llama = packAnimal("llama", 12.5D);
    rig.bench.player.holding(FakeItem.empty());

    rig.place(1, SignatureBench.Y, 0, "stone");
    rig.bench.advance(5);

    assertThat(llama.pathedTo()).isNotNull();
  }

  @Test
  void blocksLeftInYourHandCallNobody() {
    rig.learn(AbilitySlot.FIRST, 3, HodCarrier.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 1);
    RigMob donkey = packAnimal("donkey", 6.5D);
    FakeItem stack = FakeItem.of("stone");
    stack.setAmount(10);
    rig.bench.player.holding(stack);

    rig.place(1, SignatureBench.Y, 0, "stone");
    rig.bench.advance(5);

    assertThat(donkey.pathedTo()).isNull();
  }

  @Test
  void withoutSupplyLineNobodyIsCalled() {
    rig.learn(AbilitySlot.FIRST, 3, HodCarrier.class);
    RigMob donkey = packAnimal("donkey", 6.5D);
    rig.bench.player.holding(FakeItem.empty());

    rig.place(1, SignatureBench.Y, 0, "stone");
    rig.bench.advance(5);

    assertThat(donkey.pathedTo()).isNull();
  }

  private RigMob packAnimal(String type, double z) {
    RigMob animal = new RigMob(Id.minecraft(type), new Loc(rig.bench.world, 0.5D, SignatureBench.Y, z));
    animal.trait(EntityTrait.TAMEABLE);
    animal.setTameOwner(rig.bench.player.uuid());
    return rig.bench.world.add(animal);
  }
}
