package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Hunter, second ability: Bone Hounds send servants after the mob your trail follows. */
class BoneHoundsTest {
  /** At least one own target pulse of a servant at the default interval. */
  private static final int RETARGET_TICKS = 25;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillHunter.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aServantInRangeGoesAfterTheTrailedMob() {
    bench.ability("tragoul", "hunter", AbilitySlot.SECOND, 1);
    BoneHounds hounds = bench.handler("tragoul", "hunter", AbilitySlot.SECOND, BoneHounds.class);
    StalkersTrail trail = bench.upgrade("hunter", StalkersTrail.class, 1);
    ServantTestRaise.ServantTestMob near = servants.servantAt(4.5D, 0.5D);
    ServantTestRaise.ServantTestMob far = servants.servantAt(24.5D, 0.5D);
    FakeLiving prey = MutationKit.zombie(bench.world, 8.5D, SignatureBench.Y, 0.5D);
    bench.platform.host().track(prey);
    trail.wounds.mark(bench.player, prey, 200L, 32D, 16);

    hounds.onTick();
    bench.advance(1);

    assertThat(near.target()).isEqualTo(prey);
    assertThat(far.target()).isNull();
  }

  @Test
  void aServantKeepsAfterATrailedAnimalThroughItsOwnTargetPulses() {
    bench.ability("tragoul", "hunter", AbilitySlot.SECOND, 1);
    BoneHounds hounds = bench.handler("tragoul", "hunter", AbilitySlot.SECOND, BoneHounds.class);
    StalkersTrail trail = bench.upgrade("hunter", StalkersTrail.class, 1);
    ServantTestRaise.ServantTestMob near = servants.servantAt(4.5D, 0.5D);
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 8.5D, SignatureBench.Y, 0.5D)));
    bench.platform.host().track(cow);
    trail.wounds.mark(bench.player, cow, 200L, 32D, 16);

    hounds.onTick();
    for (int pulse = 0; pulse < 3; pulse++) {
      bench.advance(RETARGET_TICKS);
      assertThat(near.target()).isEqualTo(cow);
    }
  }

  @Test
  void theTopLevelReachesFurther() {
    bench.ability("tragoul", "hunter", AbilitySlot.SECOND, 3);
    BoneHounds hounds = bench.handler("tragoul", "hunter", AbilitySlot.SECOND, BoneHounds.class);
    StalkersTrail trail = bench.upgrade("hunter", StalkersTrail.class, 1);
    ServantTestRaise.ServantTestMob far = servants.servantAt(24.5D, 0.5D);
    FakeLiving prey = MutationKit.zombie(bench.world, 8.5D, SignatureBench.Y, 0.5D);
    bench.platform.host().track(prey);
    trail.wounds.mark(bench.player, prey, 200L, 32D, 16);

    hounds.onTick();
    bench.advance(1);

    assertThat(far.target()).isEqualTo(prey);
  }

  @Test
  void withNoTrailTheServantsAreLeftAlone() {
    bench.ability("tragoul", "hunter", AbilitySlot.SECOND, 3);
    BoneHounds hounds = bench.handler("tragoul", "hunter", AbilitySlot.SECOND, BoneHounds.class);
    bench.upgrade("hunter", StalkersTrail.class, 1);
    ServantTestRaise.ServantTestMob near = servants.servantAt(4.5D, 0.5D);
    MutationKit.zombie(bench.world, 8.5D, SignatureBench.Y, 0.5D);

    hounds.onTick();
    bench.advance(1);

    assertThat(near.target()).isNull();
  }
}
