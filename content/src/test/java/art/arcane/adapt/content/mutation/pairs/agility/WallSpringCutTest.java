package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSwords;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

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

  private void learn(int level) {
    bench.ability("agility", "swords", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
