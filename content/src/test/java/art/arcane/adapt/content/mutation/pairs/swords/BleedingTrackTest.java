package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Hunter, first ability: Bleeding Track trails a bleeding target and rewards hits from behind. */
class BleedingTrackTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillHunter.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitFromBehindOnATrailedTargetDealsMore() {
    learn(1);
    TargetingMob zombie = facing(-90F);
    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isCloseTo(4.6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelDealsTheMost() {
    learn(3);
    TargetingMob zombie = facing(-90F);
    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isCloseTo(5.6D, within(1.0E-9D));
  }

  @Test
  void aHitFromTheFrontDealsNothingExtra() {
    learn(3);
    TargetingMob zombie = facing(90F);
    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  @Test
  void withoutABleedThereIsNoTrail() {
    bench.ability("swords", "hunter", AbilitySlot.FIRST, 3);
    TargetingMob zombie = facing(-90F);
    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  private TargetingMob facing(float yaw) {
    TargetingMob zombie = TargetingMob.monster(bench, 2.5D, 0.5D);
    Loc at = zombie.location();
    zombie.moveTo(at.withRotation(yaw, 0F));
    return zombie;
  }

  private void learn(int level) {
    bench.ability("swords", "hunter", AbilitySlot.FIRST, level);
    assertThat(bench.handler("swords", "hunter", AbilitySlot.FIRST, BleedingTrack.class)).isNotNull();
    bench.upgrade("swords", Witherblade.class, 1);
  }
}
