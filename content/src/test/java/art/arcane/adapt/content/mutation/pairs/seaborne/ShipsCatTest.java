package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Taming, third ability: Ship's Cat brings its own catch while you fish. */
class ShipsCatTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillTaming.class, "taming");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void yourCatNearbyBringsAFish() {
    sea.ability(AbilitySlot.THIRD, 1, ShipsCat.class);
    FakeLiving cat = cat();
    cat.setTameOwner(sea.bench.player.uuid());
    int before = sea.bench.world.items().size();

    sea.catchFish("bowl", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 2);
  }

  @Test
  void aStrayCatBringsNothing() {
    sea.ability(AbilitySlot.THIRD, 3, ShipsCat.class);
    cat();
    int before = sea.bench.world.items().size();

    sea.catchFish("bowl", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 1);
  }

  private FakeLiving cat() {
    return sea.bench.world.add(new FakeLiving(Id.minecraft("cat"), new Loc(sea.bench.world, 2.5D, SignatureBench.Y, 0.5D)));
  }
}
