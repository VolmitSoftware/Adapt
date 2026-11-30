package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Excavation, third ability: Stalled Graves raises grave mobs held in time. */
class StalledGravesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final DataKey<Byte> GRAVE_MOB = DataKey.adapt("excavation_grave_mob", DataCodecs.BYTE);

  @Test
  void aShovelDigInGraveSoilRaisesAGraveMob() {
    StalledGraves graves = learn(1);
    graves.getConfig().graveChance = 1D;
    bench.player.holding(FakeItem.tool("iron_shovel", 250));
    bench.world.set(2, 60, 0, "dirt");

    bench.breakBlock(bench.world.blockAt(2, 60, 0));

    assertThat(graveMobs()).isEqualTo(1);
  }

  @Test
  void aRisenMobIsHeldThenLetLoose() {
    StalledGraves graves = learn(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    graves.hold(bench.player, zombie, 80);
    boolean heldAi = zombie.hasAi();
    bench.advance(80);

    assertThat(heldAi).isFalse();
    assertThat(zombie.hasAi()).isTrue();
  }

  @Test
  void aPickaxeDigRaisesNothing() {
    StalledGraves graves = learn(1);
    graves.getConfig().graveChance = 1D;
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.world.set(2, 60, 0, "dirt");

    bench.breakBlock(bench.world.blockAt(2, 60, 0));

    assertThat(graveMobs()).isZero();
  }

  private StalledGraves learn(int level) {
    bench.ability("chronos", "excavation", AbilitySlot.THIRD, level);
    return bench.handler("chronos", "excavation", AbilitySlot.THIRD, StalledGraves.class);
  }

  private long graveMobs() {
    return bench.world.entities().stream().filter((EntityRef entity) -> entity.data().has(GRAVE_MOB)).count();
  }
}
