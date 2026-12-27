package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.AdaptPorts;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Discovery, third ability: Snare Alarm reads out what a snare caught. */
class SnareAlarmTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MarkPort.class);
    hunter.close();
  }

  @Test
  void aCatchIsReadOutAndKeepsBeingShown() {
    hunter.learn(AbilitySlot.THIRD, 1);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);
    FakeLiving zombie = hunter.zombie(0.5D, 30.5D);

    caught(zombie);
    int shown = hunter.bench.player.actionBars().size();
    hunter.tick(AbilitySlot.THIRD);

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Zombie").contains("30"));
    assertThat(hunter.bench.player.actionBars().size()).isGreaterThan(shown);
  }

  @Test
  void theTopLevelReachesAFarCatch() {
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);

    caught(hunter.zombie(0.5D, 100.5D));

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Zombie"));
  }

  @Test
  void aFarCatchAtTheFirstLevelIsNotShown() {
    hunter.learn(AbilitySlot.THIRD, 1);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);

    caught(hunter.zombie(0.5D, 100.5D));

    assertThat(hunter.bench.player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Zombie"));
  }

  @Test
  void withoutOmniscienceNothingIsShown() {
    hunter.learn(AbilitySlot.THIRD, 3);

    caught(hunter.zombie(0.5D, 10.5D));

    assertThat(hunter.bench.player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Zombie"));
  }

  @Test
  void eachCatchKeepsItsOwnOutlineAndPointer() {
    HunterMarks marks = draws();
    PairCooldowns.set(learn(), 0L);
    FakeLiving first = hunter.zombie(0.5D, 20.5D);
    FakeLiving second = hunter.zombie(20.5D, 0.5D);

    caught(first);
    caught(second);

    assertThat(marks.outlined()).containsExactlyInAnyOrder(first.uuid(), second.uuid());
    assertThat(marks.pointedAt()).containsExactlyInAnyOrder(first.location(), second.location());
  }

  @Test
  void everyCatchKeepsBeingPointedAtUntilItIsGone() {
    HunterMarks marks = draws();
    PairCooldowns.set(learn(), 0L);
    FakeLiving first = hunter.zombie(0.5D, 20.5D);
    FakeLiving second = hunter.zombie(20.5D, 0.5D);
    caught(first);
    caught(second);

    first.moveTo(new Loc(hunter.bench.world, 0.5D, SignatureBench.Y, 25.5D));
    hunter.tick(AbilitySlot.THIRD);
    assertThat(marks.pointedAt()).containsExactlyInAnyOrder(first.location(), second.location());

    first.remove();
    hunter.tick(AbilitySlot.THIRD);
    assertThat(marks.pointedAt()).containsExactly(second.location());
    assertThat(marks.outlined()).containsExactly(second.uuid());
  }

  @Test
  void theTextReadoutFollowsTheNewestCatch() {
    PairCooldowns.set(learn(), 0L);
    caught(hunter.zombie(0.5D, 20.5D));
    caught(hunter.mob("husk", 0.5D, 30.5D, EntityTrait.MONSTER));
    int before = hunter.bench.player.actionBars().size();

    hunter.tick(AbilitySlot.THIRD);

    assertThat(hunter.bench.player.actionBars().subList(before, hunter.bench.player.actionBars().size()))
        .singleElement(InstanceOfAssertFactories.STRING).contains("Husk");
  }

  private HunterMarks draws() {
    HunterMarks marks = new HunterMarks();
    AdaptPorts.install(MarkPort.class, marks);
    return marks;
  }

  private SnareAlarm learn() {
    hunter.learn(AbilitySlot.THIRD, 1);
    // Omniscience redraws its readout by the real clock, which would show the line more often than the alarm pulses.
    hunter.bench.upgrade("discovery", Omniscience.class, 1).setInterval(3_600_000L);
    return hunter.bench.handler("hunter", "discovery", AbilitySlot.THIRD, SnareAlarm.class);
  }

  private void caught(LivingRef mob) {
    hunter.snared(mob);
  }
}
