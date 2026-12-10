package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.platform.event.player.UseResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class GroundHeaveTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillAgility.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FakeLiving learn(int level) {
    Ground.setUp(bench, "agility", AbilitySlot.THIRD, level, Map.of(ExcavationEarthMover.class, 1));
    if (level > 0) {
      assertThat(bench.handler("excavation", "agility", AbilitySlot.THIRD, GroundHeave.class)).isNotNull();
    }
    return Ground.hostile(bench, Ground.find(bench, ExcavationEarthMover.class), 2.5D, 61D, 0.5D);
  }

  private FakeLiving extra(double x, double z) {
    return Ground.hostile(bench, Ground.find(bench, ExcavationEarthMover.class), x, 61D, z);
  }

  private EntityDamageEvent fall(FakeLiving mob, double damage) {
    return bench.adapt.post(new EntityDamageEvent(mob, DamageCause.FALL, Id.minecraft("fall"), damage, FinalDamage.IDENTITY));
  }

  @Test
  void aimingAtYourFeetThrowsYouUp() {
    learn(1);
    bench.player.teleport(bench.player.location().withRotation(0F, 85F), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    Ground.sneakUseAir(bench);

    assertThat(bench.player.velocity().y()).isCloseTo(Math.sqrt(0.64D), within(1.0E-9D));
  }

  @Test
  void aimingAtADeniedBlockUnderfootStillThrowsYouUp() {
    learn(1);
    bench.player.teleport(bench.player.location().withRotation(0F, 85F), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    Ground.sneakUseDeniedBlock(bench, UseResult.DEFAULT);

    assertThat(bench.player.velocity().y()).isCloseTo(Math.sqrt(0.64D), within(1.0E-9D));
  }

  @Test
  void aDeniedItemUseDoesNotThrowYou() {
    learn(1);
    bench.player.teleport(bench.player.location().withRotation(0F, 85F), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    Ground.sneakUseDeniedBlock(bench, UseResult.DENY);

    assertThat(bench.player.velocity().y()).isLessThan(0.5D);
  }

  @Test
  void theTopLevelThrowsHigher() {
    learn(3);
    bench.player.teleport(bench.player.location().withRotation(0F, 85F), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    Ground.sneakUseAir(bench);

    assertThat(bench.player.velocity().y()).isCloseTo(Math.sqrt(1.28D), within(1.0E-9D));
  }

  @Test
  void lookingAheadOnlyWavesAtMobs() {
    learn(3);
    bench.player.teleport(bench.player.location().withRotation(0F, 0F), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    Ground.sneakUseAir(bench);

    assertThat(bench.player.velocity().y()).isLessThan(0.5D);
  }

  @Test
  void aHeaveAtYourFeetIsTheOnlyThingTheClickDoes() {
    learn(1);
    Ground.landshaper(bench);
    BlockRef underfoot = bench.world.set(0, 60, 0, "dirt").blockAt(0, 60, 0);
    bench.player.teleport(bench.player.location().withRotation(0F, 85F), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    PlayerInteractEvent click = Ground.sneakUse(bench, underfoot);

    assertThat(bench.player.velocity().y()).isCloseTo(Math.sqrt(0.64D), within(1.0E-9D));
    assertThat(click.isCancelled()).isTrue();
    assertThat(bench.profile.getData().getStat("excavation.landshaper.slams")).isZero();
  }

  @Test
  void aClickAheadStillSlamsWithLandshaper() {
    learn(1);
    Ground.landshaper(bench);
    BlockRef ahead = bench.world.set(0, 60, 1, "dirt").blockAt(0, 60, 1);
    bench.player.teleport(bench.player.location().withRotation(0F, 30F), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    Ground.sneakUse(bench, ahead);

    assertThat(bench.player.velocity().y()).isLessThan(0.5D);
    assertThat(bench.profile.getData().getStat("excavation.landshaper.slams")).isEqualTo(1D);
  }
}
