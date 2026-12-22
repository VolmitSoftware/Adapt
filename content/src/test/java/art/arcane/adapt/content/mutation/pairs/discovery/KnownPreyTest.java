package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Hunter, third ability: Known Prey raises and carries Apex Predator's ramp across a studied species. */
class KnownPreyTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private ApexPredator apex;
  private KnownPrey known;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstHitOnAStudiedSpeciesStartsAtTheLevelsStacks() {
    learn(1);
    FakeLiving zombie = study(zombie(2.5D));

    hit(zombie);

    assertThat(stacks(zombie)).isEqualTo(2);
  }

  @Test
  void theTopLevelStartsHigher() {
    learn(3);
    FakeLiving zombie = study(zombie(2.5D));

    hit(zombie);

    assertThat(stacks(zombie)).isEqualTo(4);
  }

  @Test
  void anUnstudiedSpeciesStartsAtOne() {
    learn(3);
    FakeLiving zombie = zombie(2.5D);

    hit(zombie);

    assertThat(stacks(zombie)).isEqualTo(1);
  }

  @Test
  void switchingToTheSameStudiedSpeciesKeepsTheStacks() {
    learn(1);
    FakeLiving first = study(zombie(2.5D));
    FakeLiving second = zombie(-1.5D);
    hit(first);
    hit(first);
    int held = stacks(first);

    hit(second);

    assertThat(stacks(second)).isEqualTo(held + 1);
  }

  @Test
  void switchingSpeciesStartsOver() {
    learn(1);
    FakeLiving zombie = study(zombie(2.5D));
    FakeLiving skeleton = study(mob("skeleton", -1.5D));
    hit(zombie);
    hit(zombie);
    hit(zombie);

    hit(skeleton);

    assertThat(stacks(skeleton)).isEqualTo(2);
  }

  @Test
  void stacksStillFallOffAfterTheNormalGap() throws ReflectiveOperationException, InterruptedException {
    learn(1);
    Field decay = ApexPredator.Config.class.getDeclaredField("decayMillis");
    decay.setAccessible(true);
    decay.setLong(apex.getConfig(), 5L);
    FakeLiving first = study(zombie(2.5D));
    FakeLiving second = zombie(-1.5D);
    hit(first);
    hit(first);
    Thread.sleep(20L);

    hit(second);

    assertThat(stacks(second)).isEqualTo(2);
  }

  @Test
  void aPlayerTargetNeverCarriesOrStartsHigh() {
    learn(3);
    FakeLiving zombie = study(zombie(2.5D));
    FakePlayer other = bench.platform.player("Other", 3D, SignatureBench.Y, 0D);

    assertThat(known.carry(bench.player, zombie, other)).isFalse();
    assertThat(known.start(bench.player, other, 1)).isEqualTo(1);
  }

  @Test
  void theCapIsUnchanged() {
    learn(3);
    int cap = apex.getRampCap(1);
    FakeLiving first = study(zombie(2.5D));
    for (int i = 0; i < cap + 3; i++) {
      hit(first);
    }
    FakeLiving second = zombie(-1.5D);

    hit(second);

    assertThat(stacks(second)).isEqualTo(cap);
  }

  private void learn(int level) {
    bench.ability("discovery", "hunter", AbilitySlot.THIRD, level);
    known = bench.handler("discovery", "hunter", AbilitySlot.THIRD, KnownPrey.class);
    apex = bench.upgrade("hunter", ApexPredator.class, 1);
    bench.upgrade("discovery", ExplorersLuck.class, 3);
  }

  private FakeLiving study(FakeLiving creature) {
    SpeciesNotes.record(PlayerApi.profile(bench.profile), creature.type(), 1D, 10D);
    return creature;
  }

  private FakeLiving zombie(double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
    bench.platform.host().track(zombie);
    return zombie;
  }

  private FakeLiving mob(String type, double z) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(bench.world, 0.5D, SignatureBench.Y, z));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    bench.platform.host().track(bench.world.add(mob));
    return mob;
  }

  private void hit(FakeLiving target) {
    bench.kit.hit(bench.player, target, 5D, false);
  }

  private int stacks(FakeLiving target) {
    return apex.ramps.stacks(bench.player.uuid(), target.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }
}
