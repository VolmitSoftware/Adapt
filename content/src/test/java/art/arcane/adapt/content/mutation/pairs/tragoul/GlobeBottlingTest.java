package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Brewing, third ability: Globe Bottling fills a bottle from a globe you walk over. */
class GlobeBottlingTest {
  private static final Id BOTTLE = Id.minecraft("glass_bottle");
  private static final Id POTION = Id.minecraft("potion");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBloodGlobeFillsABottleWithHealingTwoAtTheTopLevel() {
    bench.ability("tragoul", "brewing", AbilitySlot.THIRD, 3);
    assertThat(bench.handler("tragoul", "brewing", AbilitySlot.THIRD, GlobeBottling.class)).isNotNull();
    bench.player.inventory().addItem(FakeItem.of("glass_bottle"));
    FakeItemEntity globe = globe("magma_cream");

    EntityPickupItemEvent pickup = bench.adapt.post(new EntityPickupItemEvent(bench.player, globe, 0));

    assertThat(pickup.isCancelled()).isTrue();
    assertThat(globe.isValid()).isFalse();
    assertThat(bench.count(BOTTLE)).isZero();
    assertThat(potion().potionContents().orElseThrow().potion()).isEqualTo(Id.minecraft("strong_healing"));
  }

  @Test
  void aBoneGlobeFillsABottleWithResistance() {
    bench.ability("tragoul", "brewing", AbilitySlot.THIRD, 3);
    bench.player.inventory().addItem(FakeItem.of("glass_bottle"));

    bench.adapt.post(new EntityPickupItemEvent(bench.player, globe("snowball"), 0));

    assertThat(potion().potionContents().orElseThrow().customEffects().get(0).type())
        .isEqualTo(Id.minecraft("resistance"));
  }

  @Test
  void aSecondGlobeRightAfterIsNotBottled() {
    bench.ability("tragoul", "brewing", AbilitySlot.THIRD, 3);
    bench.player.inventory().addItem(FakeItem.of("glass_bottle").copyWithAmount(2));
    bench.adapt.post(new EntityPickupItemEvent(bench.player, globe("magma_cream"), 0));

    bench.adapt.post(new EntityPickupItemEvent(bench.player, globe("magma_cream"), 0));

    assertThat(bench.count(BOTTLE)).isEqualTo(1);
    assertThat(bench.count(POTION)).isEqualTo(1);
  }

  @Test
  void oneGlobeCannotFillTwoBottlesOnRepeatedPickup() {
    bench.ability("tragoul", "brewing", AbilitySlot.THIRD, 3);
    bench.player.inventory().addItem(FakeItem.of("glass_bottle").copyWithAmount(2));
    FakeItemEntity spent = globe("snowball");
    spent.remove();

    bench.adapt.post(new EntityPickupItemEvent(bench.player, spent, 0));

    assertThat(bench.count(BOTTLE)).isEqualTo(2);
    assertThat(bench.count(POTION)).isZero();
  }

  @Test
  void withoutABottleTheGlobeIsLeftAlone() {
    bench.ability("tragoul", "brewing", AbilitySlot.THIRD, 3);
    FakeItemEntity globe = globe("magma_cream");

    bench.adapt.post(new EntityPickupItemEvent(bench.player, globe, 0));

    assertThat(globe.isValid()).isTrue();
    assertThat(bench.count(POTION)).isZero();
  }

  private FakeItemEntity globe(String type) {
    FakeItemEntity globe = bench.world.add(new FakeItemEntity(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D),
        FakeItem.of(type)));
    globe.data().set(TragoulBoneHarvest.GLOBE_KEY, (byte) 1);
    return globe;
  }

  private ItemRef potion() {
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && POTION.equals(item.type())) {
        return item;
      }
    }
    throw new AssertionError("no potion in the inventory");
  }
}
