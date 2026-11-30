package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsCrescentGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Golemancy, second ability: Shared Crescent shields your nearest golem on a sword kill. */
class SharedCrescentTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillGolemancy.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSwordKillShieldsTheNearestGolem() {
    learn(1, true);
    FakeLiving golem = golem(3.5D);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(golem.absorption()).isGreaterThan(0D);
  }

  @Test
  void theTopLevelSharesAllOfIt() {
    learn(3, true);
    FakeLiving golem = golem(3.5D);
    SwordsCrescentGuard guard = PairAbility.owned(SwordsCrescentGuard.ID, SwordsCrescentGuard.class);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(golem.absorption()).isEqualTo(SwordsCrescentGuard.absorptionPoints(
        guard.getAbsorptionAmplifier(guard.getMaxLevel())));
  }

  @Test
  void aFarGolemOrMissingCrescentGuardGetsNothing() {
    learn(3, false);
    FakeLiving near = golem(3.5D);
    FakeLiving far = golem(30.5D);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(near.absorption()).isZero();
    assertThat(far.absorption()).isZero();
  }

  private void learn(int level, boolean crescent) {
    bench.ability("swords", "golemancy", AbilitySlot.SECOND, level);
    assertThat(bench.handler("swords", "golemancy", AbilitySlot.SECOND, SharedCrescent.class)).isNotNull();
    SwordsCrescentGuard guard = PairAbility.owned(SwordsCrescentGuard.ID, SwordsCrescentGuard.class);
    if (crescent) {
      Kills.original(bench, "swords", SwordsCrescentGuard.ID, SwordsCrescentGuard.class, guard.getMaxLevel());
    } else {
      ((AdaptationConfig) guard.getConfig()).enabled = false;
    }
  }

  private FakeLiving golem(double x) {
    FakeLiving golem = new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    golem.trait(EntityTrait.GOLEM);
    golem.setTameOwner(bench.player.uuid());
    return bench.world.add(golem);
  }
}
