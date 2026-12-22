package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.testkit.FakeClouds;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The drunk-brew ledger counts a brew only until its own end tick, and doses leave a hit record. */
class BrewsHooksTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class));
    BrewTestKit.registries(bench.platform);
    Brews.clear();
  }

  @AfterEach
  void stop() {
    Brews.clear();
    bench.close();
  }

  @Test
  void aDrunkBrewStopsCountingAtItsOwnEndTickEvenWhileABeaconKeepsTheEffect() {
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(BrewTestKit.SPEED, 40, 1));
    BrewTestKit.drink(bench, potion);
    bench.player.addEffect(EffectInstance.of(BrewTestKit.SPEED, 40, 1));

    assertThat(Brews.runningBrews(bench.player)).extracting(EffectInstance::type).containsExactly(BrewTestKit.SPEED);
    assertThat(Brews.ownBrew(bench.player, BrewTestKit.SPEED)).isEqualTo(EffectInstance.of(BrewTestKit.SPEED, 40, 1));

    bench.player.addEffect(EffectInstance.of(BrewTestKit.SPEED, 2_000, 1));
    bench.advance(41);

    assertThat(Brews.runningBrews(bench.player)).isEmpty();
    assertThat(Brews.ownBrew(bench.player, BrewTestKit.SPEED)).isNull();
  }

  @Test
  void holdBrewMovesTheEndTickOfAnOwnBrewOnly() {
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(BrewTestKit.SPEED, 40, 0)));
    bench.player.addEffect(EffectInstance.of(BrewTestKit.SPEED, 400, 0));

    assertThat(Brews.holdBrew(bench.player, BrewTestKit.STRENGTH, 400)).isFalse();
    assertThat(Brews.holdBrew(bench.player, BrewTestKit.SPEED, 400)).isTrue();
    bench.advance(100);

    assertThat(Brews.runningBrews(bench.player)).hasSize(1);
  }

  @Test
  void beneficialAndHarmfulFollowTheEffectCategory() {
    assertThat(Brews.beneficial(BrewTestKit.SPEED)).isTrue();
    assertThat(Brews.beneficial(BrewTestKit.POISON)).isFalse();
    assertThat(Brews.harmful(BrewTestKit.POISON)).isTrue();
  }

  @Test
  void aDoseRecordsAHitWithTheHarmfulEffectsItLeft() {
    Adaptation<?> gate = AdaptApi.content().adaptation(WitchsShelf.ID).orElseThrow();
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D)));

    Brews.dose(gate, bench.player, zombie, List.of(EffectInstance.of(BrewTestKit.POISON, 100, 0),
        EffectInstance.of(BrewTestKit.SPEED, 100, 0)));

    BrewHits.Hit hit = BrewHits.lastHit(zombie, bench.player.uuid());
    assertThat(hit).isNotNull();
    assertThat(hit.harmfulUntil()).containsOnlyKeys(BrewTestKit.POISON);
    assertThat(zombie.effect(BrewTestKit.POISON)).isNotNull();
  }

  @Test
  void aBurstScalesLengthByDistanceSkipsTheThrowerAndLeavesOutCreaturesPastTheRadius() {
    Adaptation<?> gate = AdaptApi.content().adaptation(WitchsShelf.ID).orElseThrow();
    Loc at = new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    bench.player.moveTo(at);
    FakeLiving near = bench.world.add(new FakeLiving(Id.minecraft("zombie"), at.add(2D, 0D, 0D)));
    FakeLiving edge = bench.world.add(new FakeLiving(Id.minecraft("zombie"), at.add(3.9D, 0D, 0D)));
    FakeLiving far = bench.world.add(new FakeLiving(Id.minecraft("zombie"), at.add(4.5D, 0D, 0D)));

    List<LivingRef> reached = Brews.burst(gate, bench.player, at, 4D,
        List.of(EffectInstance.of(BrewTestKit.POISON, 400, 1)), false);

    assertThat(reached).containsExactly(near);
    assertThat(near.effect(BrewTestKit.POISON).durationTicks()).isEqualTo(200);
    assertThat(near.effect(BrewTestKit.POISON).amplifier()).isEqualTo(1);
    assertThat(edge.effect(BrewTestKit.POISON)).isNull();
    assertThat(far.effect(BrewTestKit.POISON)).isNull();
    assertThat(bench.player.effect(BrewTestKit.POISON)).isNull();
    assertThat(BrewHits.lastHit(near, bench.player.uuid())).isNotNull();
  }

  @Test
  void aLingeringBurstLeavesACloudStampedWithTheThrowerAndDosesNobodyItself() {
    Adaptation<?> gate = AdaptApi.content().adaptation(WitchsShelf.ID).orElseThrow();
    Loc at = new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    FakeLiving near = bench.world.add(new FakeLiving(Id.minecraft("zombie"), at.add(1D, 0D, 0D)));
    try (FakeClouds clouds = FakeClouds.install()) {
      List<LivingRef> reached = Brews.burst(gate, bench.player, at, 3D,
          List.of(EffectInstance.of(BrewTestKit.POISON, 400, 0)), true);

      assertThat(reached).isEmpty();
      assertThat(near.effect(BrewTestKit.POISON)).isNull();
      assertThat(clouds.spawned()).hasSize(1);
      EntityRef cloud = clouds.spawned().get(0);
      assertThat(Brews.cloudBrewer(cloud)).isEqualTo(bench.player.uuid());
      assertThat(clouds.radius(cloud)).isEqualTo(3D);
      assertThat(clouds.contents(cloud).customEffects()).extracting(EffectInstance::type).containsExactly(BrewTestKit.POISON);
    }
  }
}
