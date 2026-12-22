package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Golemancy, second ability: Granary Fed golems eat crops and work and hit harder while fed. */
class GranaryFedTest {
  private static final Id CARROT = Id.minecraft("carrot");
  private static final int SECONDS = 20;

  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean mutated;
  private GranaryGolems golems;
  private GranaryFed fed;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillGolemancy.class));
    golems = new GranaryGolems(bench);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void aFedGolemWorksThirtyPercentFasterAndHitsTwentyPercentHarder() {
    learn(1);
    InventoryRef chest = stocked(10);
    FakeMob body = golems.golem(bench.player.uuid(), 3D, chest);

    fed.feedAll(bench.player);

    assertThat(count(chest)).isEqualTo(9);
    assertThat(damage(body)).isCloseTo(12D, within(1.0E-6D));
    assertThat(GolemWorkSpeed.intervalMultiplier(handle(body))).isCloseTo(1D / 1.3D, within(1.0E-6D));
  }

  @Test
  void levelThreeAddsSixtyPercentWorkAndHalfAgainDamage() {
    learn(3);
    FakeMob body = golems.golem(bench.player.uuid(), 3D, stocked(10));

    fed.feedAll(bench.player);

    assertThat(damage(body)).isCloseTo(15D, within(1.0E-6D));
    assertThat(GolemWorkSpeed.intervalMultiplier(handle(body))).isCloseTo(1D / 1.6D, within(1.0E-6D));
  }

  @Test
  void aGolemEatsOneCropPerMinute() {
    learn(1);
    InventoryRef chest = stocked(10);
    golems.golem(bench.player.uuid(), 3D, chest);

    fed.feedAll(bench.player);
    for (int check = 0; check < 2; check++) {
      golems.pass(SECONDS * 20);
      fed.feedAll(bench.player);
    }
    assertThat(count(chest)).isEqualTo(9);

    golems.pass(SECONDS * 20);
    fed.feedAll(bench.player);
    assertThat(count(chest)).isEqualTo(8);
  }

  @Test
  void aFightingGolemEatsTwiceAsOften() {
    learn(1);
    InventoryRef chest = stocked(10);
    FakeMob body = golems.golem(bench.player.uuid(), 3D, chest);
    body.setTarget(bench.world.add(new FakeMob(Id.minecraft("zombie"), body.location())));

    fed.feedAll(bench.player);
    golems.pass(SECONDS * 20);
    fed.feedAll(bench.player);

    assertThat(count(chest)).isEqualTo(8);
  }

  @Test
  void theBonusEndsWhenTheGranaryIsEmpty() {
    learn(1);
    InventoryRef chest = stocked(1);
    FakeMob body = golems.golem(bench.player.uuid(), 3D, chest);
    fed.feedAll(bench.player);

    golems.pass(61 * 20);
    fed.feedAll(bench.player);

    assertThat(damage(body)).isCloseTo(10D, within(1.0E-6D));
    assertThat(GolemWorkSpeed.intervalMultiplier(handle(body))).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void onlyYourOwnGolemsEat() {
    learn(3);
    InventoryRef chest = stocked(10);
    FakeMob theirs = golems.golem(UUID.randomUUID(), 3D, chest);

    fed.feedAll(bench.player);

    assertThat(count(chest)).isEqualTo(10);
    assertThat(damage(theirs)).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void withoutForgemasterNothingIsEaten() {
    bench.ability("herbalism", "golemancy", AbilitySlot.SECOND, 3);
    fed = bench.handler("herbalism", "golemancy", AbilitySlot.SECOND, GranaryFed.class);
    InventoryRef chest = stocked(10);
    golems.golem(bench.player.uuid(), 3D, chest);

    fed.feedAll(bench.player);

    assertThat(count(chest)).isEqualTo(10);
  }

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("herbalism", "golemancy", AbilitySlot.SECOND, level);
    } else {
      bench.ability("herbalism", "golemancy", AbilitySlot.SECOND, level);
      mutated = true;
    }
    bench.upgrade("golemancy", Forgemaster.class, 1);
    fed = bench.handler("herbalism", "golemancy", AbilitySlot.SECOND, GranaryFed.class);
  }

  private InventoryRef stocked(int carrots) {
    InventoryRef chest = golems.chest(2, 0);
    chest.addItem(new FakeItem(CARROT, carrots));
    return chest;
  }

  private GolemHandle handle(FakeMob body) {
    return golems.golems.stream().filter((GolemHandle h) -> h.entity() == body).findFirst().orElseThrow();
  }

  private static double damage(FakeMob golem) {
    return AdaptAttributeService.get().value(golem, Attributes.ATTACK_DAMAGE);
  }

  private static int count(InventoryRef inventory) {
    int total = 0;
    for (ItemRef item : inventory.contents()) {
      if (item != null && !item.isEmpty() && CARROT.equals(item.type())) {
        total += item.amount();
      }
    }
    return total;
  }
}
