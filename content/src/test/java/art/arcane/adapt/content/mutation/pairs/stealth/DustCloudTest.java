package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Excavation, first ability: Dust Cloud throws soil as a Smoke Pellet. */
class DustCloudTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void withNoGunpowderDirtIsThrownAsABlindingCloud() {
    bench.ability("stealth", "excavation", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "excavation", AbilitySlot.FIRST, DustCloud.class)).isNotNull();
    StealthPairMob mob = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    PairTests.throwPellet(bench, "dirt");
    bench.advance(1);

    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(3);
    assertThat(mob.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  @Test
  void stoneInHandThrowsNothing() {
    bench.ability("stealth", "excavation", AbilitySlot.FIRST, 3);

    PairTests.throwPellet(bench, "stone");

    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(4);
  }
}
