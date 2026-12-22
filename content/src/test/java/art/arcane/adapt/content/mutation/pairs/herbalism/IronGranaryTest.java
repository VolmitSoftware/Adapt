package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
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

/** Herbalism leading Golemancy, first ability: Iron Granary pays part of each golem hit in crops. */
class IronGranaryTest {
  private static final Id WHEAT = Id.minecraft("wheat");

  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean mutated;
  private GranaryGolems golems;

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
  void levelOnePaysHalfTheHitForOneCropPerFourDamage() {
    learn(1);
    InventoryRef chest = stocked(10);
    FakeMob golem = golems.golem(bench.player.uuid(), 3D, chest);

    EntityDamageEvent hit = hit(golem, 8D);

    assertThat(hit.damage()).isCloseTo(4D, within(1.0E-6D));
    assertThat(count(chest)).isEqualTo(9);
  }

  @Test
  void levelThreePaysEightyPercent() {
    learn(3);
    InventoryRef chest = stocked(10);
    FakeMob golem = golems.golem(bench.player.uuid(), 3D, chest);

    EntityDamageEvent hit = hit(golem, 10D);

    assertThat(hit.damage()).isCloseTo(2D, within(1.0E-6D));
    assertThat(count(chest)).isEqualTo(8);
  }

  @Test
  void eachCropPaysFourDamageRoundedUp() {
    learn(1);
    InventoryRef chest = stocked(10);
    FakeMob golem = golems.golem(bench.player.uuid(), 3D, chest);

    EntityDamageEvent hit = hit(golem, 20D);

    assertThat(hit.damage()).isCloseTo(10D, within(1.0E-6D));
    assertThat(count(chest)).isEqualTo(7);
  }

  @Test
  void aShortChestPaysOnlyWhatItHolds() {
    learn(1);
    InventoryRef chest = stocked(1);
    FakeMob golem = golems.golem(bench.player.uuid(), 3D, chest);

    EntityDamageEvent hit = hit(golem, 20D);

    assertThat(hit.damage()).isCloseTo(16D, within(1.0E-6D));
    assertThat(count(chest)).isZero();
  }

  @Test
  void theHomeChestPaysAtAnyDistance() {
    learn(1);
    InventoryRef chest = stocked(4);
    FakeMob golem = golems.golem(bench.player.uuid(), 400D, chest);

    EntityDamageEvent hit = hit(golem, 8D);

    assertThat(hit.damage()).isCloseTo(4D, within(1.0E-6D));
    assertThat(count(chest)).isEqualTo(3);
  }

  @Test
  void yourInventoryPaysOnlyWithinSixteenBlocks() {
    learn(1);
    bench.player.inventory().addItem(new FakeItem(WHEAT, 5));
    FakeMob near = golems.golem(bench.player.uuid(), 10D, null);
    FakeMob far = golems.golem(bench.player.uuid(), 30D, null);

    EntityDamageEvent close = hit(near, 8D);
    EntityDamageEvent away = hit(far, 8D);

    assertThat(close.damage()).isCloseTo(4D, within(1.0E-6D));
    assertThat(away.damage()).isCloseTo(8D, within(1.0E-6D));
    assertThat(bench.count(WHEAT)).isEqualTo(4);
  }

  @Test
  void withNoProduceTheGolemTakesTheFullHit() {
    learn(3);
    FakeMob golem = golems.golem(bench.player.uuid(), 3D, golems.chest(2, 0));

    assertThat(hit(golem, 12D).damage()).isCloseTo(12D, within(1.0E-6D));
  }

  @Test
  void anotherPlayersGolemIsNotCovered() {
    learn(3);
    InventoryRef chest = stocked(10);
    FakeMob golem = golems.golem(UUID.randomUUID(), 3D, chest);

    assertThat(hit(golem, 12D).damage()).isCloseTo(12D, within(1.0E-6D));
    assertThat(count(chest)).isEqualTo(10);
  }

  @Test
  void withoutIronStomachNothingIsPaid() {
    bench.ability("herbalism", "golemancy", AbilitySlot.FIRST, 3);
    bench.upgrade("golemancy", Forgemaster.class, 1);
    InventoryRef chest = stocked(10);
    FakeMob golem = golems.golem(bench.player.uuid(), 3D, chest);

    assertThat(hit(golem, 12D).damage()).isCloseTo(12D, within(1.0E-6D));
    assertThat(count(chest)).isEqualTo(10);
  }

  @Test
  void theShareNeverCoversTheWholeHit() {
    assertThat(IronGranary.absorbed(10D, 2D)).isLessThan(10D);
  }

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("herbalism", "golemancy", AbilitySlot.FIRST, level);
    } else {
      bench.ability("herbalism", "golemancy", AbilitySlot.FIRST, level);
      mutated = true;
    }
    bench.upgrade("herbalism", IronStomach.class, 1);
    bench.upgrade("golemancy", Forgemaster.class, 1);
  }

  private InventoryRef stocked(int wheat) {
    InventoryRef chest = golems.chest(2, 0);
    chest.addItem(new FakeItem(WHEAT, wheat));
    return chest;
  }

  private static int count(InventoryRef inventory) {
    int total = 0;
    for (ItemRef item : inventory.contents()) {
      if (item != null && !item.isEmpty() && WHEAT.equals(item.type())) {
        total += item.amount();
      }
    }
    return total;
  }

  private EntityDamageEvent hit(FakeMob golem, double damage) {
    return bench.adapt.post(new EntityDamageEvent(golem, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage,
        (double base) -> base));
  }
}
