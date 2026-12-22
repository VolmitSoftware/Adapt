package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.pairs.swords.SwordsKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Swords, first ability: Wall Spring Cut arms a cyclone cut off a wall jump. */
class WallSpringCutTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aWallJumpTowardAZombieArmsACycloneCut() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_sword"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 4.5D);
    AgilityMob bystander = AgilityMob.at(bench, "zombie", 1.5D, 5.5D);

    wallJump();
    bench.kit.hit(bench.player, zombie, 6D, false);

    assertThat(bystander.damageTaken()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aSwingWithoutTheWallJumpIsPlain() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_sword"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 4.5D);
    AgilityMob bystander = AgilityMob.at(bench, "zombie", 1.5D, 5.5D);

    bench.kit.hit(bench.player, zombie, 6D, false);

    assertThat(bystander.damageTaken()).isZero();
  }

  private void wallJump() {
    bench.world.set(1, SignatureBench.Y, 0, "stone");
    AgilityParents.sprintJump(bench);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    assertThat(AgilityMoves.latched(bench.player)).isTrue();
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
  }

  @Test
  void aSlideBuildsOneStackAndGuardsItAgainstAnImmediateHit() {
    learn(1);
    AgilityParents.learn(bench, "swords", TempestFlow.class, 1);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    bench.player.holding(FakeItem.of("iron_sword"));
    AgilityParents.slide(bench);
    assertThat(SwordsKit.flowStacks(bench.player)).isOne();
    AgilityParents.struck(bench, AgilityMob.at(bench, "zombie", 0.5D, 3D));
    assertThat(SwordsKit.flowStacks(bench.player)).isOne();
  }

  @Test
  void aFullFlowCutsNearbyMobsWithoutAWallOrASecondRefund() {
    learn(3);
    TempestFlow flow = AgilityParents.learn(bench, "swords", TempestFlow.class, 1);
    bench.player.holding(FakeItem.of("iron_sword"));
    flow.addStacks(bench.player, SwordsKit.flowCap(bench.player));
    AgilityMob primary = AgilityMob.at(bench, "husk", 0.5D, 2.5D);
    AgilityMob close = AgilityMob.at(bench, "husk", 3.5D, 2.5D);
    AgilityMob distant = AgilityMob.at(bench, "husk", 4.5D, 2.5D);
    bench.kit.hit(bench.player, primary, 6D, false);
    assertThat(close.damageTaken()).isEqualTo(6D);
    assertThat(distant.damageTaken()).isZero();
  }

  private void learn(int level) {
    bench.ability("agility", "swords", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
