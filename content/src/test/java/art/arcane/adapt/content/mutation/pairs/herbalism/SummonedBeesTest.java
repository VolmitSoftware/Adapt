package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.adaptation.herbalism.HerbalismBeeShepherd;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Bees conjured out of a plant for a while: tagged, temporary, capped per player and never anyone's to keep. */
class SummonedBeesTest {
  private static final Id BEE = Id.minecraft("bee");
  private static final int LIFE_TICKS = 100;

  @TempDir
  Path data;

  private SignatureBench bench;
  private BlockRef grass;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillStealth.class));
    bench.world.spawns(BEE, (Loc at) -> new HerbalismG1Mob(BEE, at));
    grass = bench.world.set(2, SignatureBench.Y - 1, 0, "grass_block").blockAt(2, SignatureBench.Y - 1, 0);
  }

  @AfterEach
  void stop() {
    SummonedBees.forget(bench.player.uuid());
    bench.close();
  }

  @Test
  void withoutWildBeesThePlantGivesTaggedTemporaryBees() {
    List<MobRef> bees = SummonedBees.muster(bench.player, grass, 16D, 2, LIFE_TICKS);

    assertThat(bees).hasSize(2);
    assertThat(bees).allSatisfy((MobRef bee) -> {
      assertThat(SummonedBees.isSummoned(bee)).isTrue();
      assertThat(bee.isPersistent()).isFalse();
      assertThat(bee.isInvulnerable()).isTrue();
    });
  }

  @Test
  void wildBeesAnswerFirst() {
    HerbalismG1Mob wild = HerbalismG1Mob.animal(bench.platform, BEE, 1.5D, 1.5D);

    List<MobRef> bees = SummonedBees.muster(bench.player, grass, 16D, 2, LIFE_TICKS);

    assertThat(bees).hasSize(2).contains(wild);
    assertThat(SummonedBees.isSummoned(wild)).isFalse();
    assertThat(bees.stream().filter(SummonedBees::isSummoned).count()).isEqualTo(1L);
  }

  @Test
  void withoutAPlantOnlyWildBeesCome() {
    assertThat(SummonedBees.muster(bench.player, null, 16D, 3, LIFE_TICKS)).isEmpty();
  }

  @Test
  void aPlayerKeepsAtMostEightAtOnce() {
    assertThat(SummonedBees.muster(bench.player, grass, 16D, 10, LIFE_TICKS)).hasSize(SummonedBees.MAX_PER_PLAYER);

    assertThat(SummonedBees.muster(bench.player, grass, 0D, 4, LIFE_TICKS)).isEmpty();
  }

  @Test
  void theyAreGoneWhenTheirTimeIsUp() {
    List<MobRef> bees = SummonedBees.muster(bench.player, grass, 16D, 2, LIFE_TICKS);

    bench.advance(LIFE_TICKS + 1);

    assertThat(bees).noneMatch(MobRef::isValid);
  }

  @Test
  void theyAreGoneWhenThePlayerLeaves() {
    List<MobRef> bees = SummonedBees.muster(bench.player, grass, 16D, 2, LIFE_TICKS);

    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(bees).noneMatch(MobRef::isValid);
  }

  @Test
  void theyNeverTargetAPlayer() {
    MobRef bee = SummonedBees.muster(bench.player, grass, 16D, 1, LIFE_TICKS).get(0);

    EntityTargetEvent target = bench.adapt.post(new EntityTargetEvent(bee, bench.player, EntityTargetEvent.Reason.UNKNOWN));

    assertThat(target.isCancelled()).isTrue();
  }

  @Test
  void beeShepherdAndWildgrowthCountOnlyWildBees() {
    HerbalismG1Mob wild = HerbalismG1Mob.animal(bench.platform, BEE, 1.5D, 1.5D);
    MobRef conjured = SummonedBees.muster(bench.player, grass, 0D, 1, LIFE_TICKS).get(0);

    assertThat(HerbalismBeeShepherd.isWildBee(wild)).isTrue();
    assertThat(HerbalismBeeShepherd.isWildBee(conjured)).isFalse();
  }
}
