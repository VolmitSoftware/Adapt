package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Crafting, first ability: Gutting Table adds portions and breaks junk catches down. */
class GuttingTableTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillCrafting.class, "crafting");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void caughtBootsComeUpAsLeather() {
    sea.ability(AbilitySlot.FIRST, 1, GuttingTable.class);

    sea.catchFish("leather_boots", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("leather")).isEqualTo(2);
    assertThat(sea.dropped("leather_boots")).isZero();
  }

  @Test
  void aSurePortionDoublesTheFish() {
    GuttingTable ability = sea.ability(AbilitySlot.FIRST, 3, GuttingTable.class);
    ability.getConfig().portionChanceByLevel = new double[]{1D, 1D, 1D};

    sea.catchFish("salmon", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("salmon")).isEqualTo(2);
  }

  @Test
  void anEnchantedTreasureBowStaysWhole() {
    sea.ability(AbilitySlot.FIRST, 3, GuttingTable.class);
    ItemEntityRef caught = sea.bench.world.dropItem(new Vec3(3D, SignatureBench.Y, 0.5D), FakeItem.of("bow").enchant("power", 2));

    sea.bench.adapt.post(new PlayerFishEvent(sea.bench.player, caught, sea.bobber(3D, SignatureBench.Y, 0.5D, 200),
        PlayerFishEvent.State.CAUGHT_FISH, 1));

    assertThat(sea.dropped("bow")).isEqualTo(1);
    assertThat(sea.dropped("string")).isZero();
  }

  @Test
  void withoutTheAbilityTheBootsStay() {
    sea.mutateOnly();

    sea.catchFish("leather_boots", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("leather_boots")).isEqualTo(1);
  }
}
