package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeGemPolish;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Trag'oul, third ability: Grave Robber drops a bone globe from polished skulls. */
class GraveRobberTest {
  private static final Id GLOBE = Id.minecraft("snowball");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillTragOul.class));
    bench.kit.mutate("pickaxe", "tragoul");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", PickaxeGemPolish.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopLevelAlwaysDropsAGlobe() {
    bench.kit.learn("pickaxe", "tragoul", AbilitySlot.THIRD, 3);

    bench.breakBlock(bench.world.set(2, 60, 2, "skeleton_skull").blockAt(2, 60, 2));

    assertThat(bench.count(GLOBE)).isEqualTo(1);
  }

  @Test
  void theGlobePaysBoneHarvestsBuffWhenPickedUp() {
    bench.kit.learn("pickaxe", "tragoul", AbilitySlot.THIRD, 3);

    bench.breakBlock(bench.world.set(2, 60, 2, "skeleton_skull").blockAt(2, 60, 2));
    FakeItemEntity globe = bench.world.items().stream()
        .filter((FakeItemEntity item) -> item.isValid() && item.item().type().equals(GLOBE)).findFirst().orElseThrow();
    double speed = bench.player.attributeValue(Attributes.MOVEMENT_SPEED);
    double jump = bench.player.attributeValue(Attributes.JUMP_STRENGTH);
    EntityPickupItemEvent pickup = bench.adapt.post(new EntityPickupItemEvent(bench.player, globe, 0));

    assertThat(pickup.isCancelled()).isTrue();
    assertThat(globe.isValid()).isFalse();
    boolean buffed = !bench.player.effects().isEmpty()
        || bench.player.attributeValue(Attributes.MOVEMENT_SPEED) > speed
        || bench.player.attributeValue(Attributes.JUMP_STRENGTH) > jump;
    assertThat(buffed).as("a bone buff: a potion effect, or the speed or jump attribute boost").isTrue();
  }

  @Test
  void stoneDropsNoGlobe() {
    bench.kit.learn("pickaxe", "tragoul", AbilitySlot.THIRD, 3);

    bench.breakBlock(bench.world.set(2, 60, 2, "stone").blockAt(2, 60, 2));

    assertThat(bench.count(GLOBE)).isZero();
  }
}
