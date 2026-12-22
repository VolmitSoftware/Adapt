package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Axes, first ability: Splitting Arrows shred armor in Sundering Cleave's pool and break raised shields. */
class SplittingArrowsTest {
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAxes.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowAddsAStackAtSunderingCleavesValue() {
    bench.ability("ranged", "axes", AbilitySlot.FIRST, 1);
    SunderingCleave sunder = bench.upgrade("axes", SunderingCleave.class, 1);

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(sunder.stacks(bench.player, zombie)).isEqualTo(1);
    assertThat(zombie.attributeValue(Attributes.ARMOR)).isCloseTo(10D - sunder.getShredPerStack(1), within(1.0E-9D));
  }

  @Test
  void withoutSunderingCleaveTheFallbackArmorAndCapApply() {
    bench.ability("ranged", "axes", AbilitySlot.FIRST, 1);

    for (int i = 0; i < 6; i++) {
      archery.hit(archery.loose(), zombie, 2D);
    }

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isCloseTo(10D - (3 * 2D), within(1.0E-9D));
  }

  @Test
  void aLevelChangeRaisesTheFallbackStackCapAndArmor() {
    bench.ability("ranged", "axes", AbilitySlot.FIRST, 3);

    for (int i = 0; i < 8; i++) {
      archery.hit(archery.loose(), zombie, 2D);
    }

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isCloseTo(10D - (5 * 3D), within(1.0E-9D) );
  }

  @Test
  void bowAndAxeStacksShareOneCap() {
    bench.ability("ranged", "axes", AbilitySlot.FIRST, 3);
    SunderingCleave sunder = bench.upgrade("axes", SunderingCleave.class, 1);
    sunder.shred(bench.player, zombie, 2);

    for (int i = 0; i < 6; i++) {
      archery.hit(archery.loose(), zombie, 2D);
    }

    assertThat(sunder.stacks(bench.player, zombie)).isEqualTo(sunder.getMaxStacks(1));
  }

  @Test
  void eachStackAddsFivePercentToTheArrowDamage() {
    bench.ability("ranged", "axes", AbilitySlot.FIRST, 3);

    EntityDamageByEntityEvent first = archery.hit(archery.loose(), zombie, 2D);
    archery.hit(archery.loose(), zombie, 2D);
    EntityDamageByEntityEvent third = archery.hit(archery.loose(), zombie, 2D);

    assertThat(first.damage()).isCloseTo(2D * 1.05D, within(1.0E-9D));
    assertThat(third.damage()).isCloseTo(2D * 1.15D, within(1.0E-9D));
  }

  @Test
  void theShredFadesSixSecondsAfterTheLastHit() {
    bench.ability("ranged", "axes", AbilitySlot.FIRST, 1);
    bench.upgrade("axes", SunderingCleave.class, 1);
    archery.hit(archery.loose(), zombie, 2D);
    assertThat(zombie.attributeValue(Attributes.ARMOR)).isLessThan(10D);

    bench.advance(130);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }

  @Test
  void anArrowOnARaisedShieldDisablesItOnceEveryEightSeconds() {
    bench.ability("ranged", "axes", AbilitySlot.FIRST, 1);
    FakePlayer knight = bench.world.add(new FakePlayer("Knight", new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));
    knight.setBlocking(true);

    archery.hit(archery.loose(), knight, 2D);
    assertThat(knight.cooldownTicks(SHIELD)).isEqualTo(30);

    knight.setCooldown(SHIELD, 0);
    archery.hit(archery.loose(), knight, 2D);
    assertThat(knight.cooldownTicks(SHIELD)).isZero();

    bench.advance(170);
    archery.hit(archery.loose(), knight, 2D);
    assertThat(knight.cooldownTicks(SHIELD)).isEqualTo(30);
  }

  @Test
  void anUnlearnedArcherStripsNothing() {
    bench.kit.mutate("ranged", "axes");

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }
}
