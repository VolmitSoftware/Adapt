package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Kinetics, first ability: Stomp Harvest harvests the field you land in. */
class StompHarvestTest {
  private static final Id WHEAT = Id.minecraft("wheat");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillKinetics.class));
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("farmland"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHighLandingHarvestsTheRipeCropsInReach() {
    bench.ability("herbalism", "kinetics", AbilitySlot.FIRST, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    BlockRef near = HerbalismG1Fixtures.wheat(bench, 3, 61, 0, 7);
    BlockRef far = HerbalismG1Fixtures.wheat(bench, 5, 61, 0, 7);

    land(6F);

    assertThat(near.type()).isNotEqualTo(WHEAT);
    assertThat(far.type()).isEqualTo(WHEAT);
    assertThat(bench.count(WHEAT)).isEqualTo(1);
  }

  @Test
  void theTopLevelStompsFromLowerAndFarther() {
    bench.ability("herbalism", "kinetics", AbilitySlot.FIRST, 3);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    BlockRef far = HerbalismG1Fixtures.wheat(bench, 5, 61, 0, 7);

    land(4F);

    assertThat(far.type()).isNotEqualTo(WHEAT);
  }

  @Test
  void aShortHopHarvestsNothing() {
    bench.ability("herbalism", "kinetics", AbilitySlot.FIRST, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    BlockRef near = HerbalismG1Fixtures.wheat(bench, 2, 61, 0, 7);

    land(4F);

    assertThat(near.type()).isEqualTo(WHEAT);
  }

  @Test
  void farmlandTrampledBeforeTheFallDamageStillHarvests() {
    bench.ability("herbalism", "kinetics", AbilitySlot.FIRST, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    BlockRef near = HerbalismG1Fixtures.wheat(bench, 2, 61, 0, 7);

    bench.player.setFallDistance(6F);
    trample();
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("dirt"));
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 3F,
        FinalDamage.IDENTITY));

    assertThat(near.type()).isNotEqualTo(WHEAT);
  }

  private void trample() {
    BlockRef farmland = bench.world.blockAt(0, SignatureBench.Y - 1, 0);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.PHYSICAL, null, FakeItem.empty(), farmland,
        null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private void land(float blocks) {
    bench.player.setFallDistance(blocks);
    trample();
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), blocks - 3F,
        FinalDamage.IDENTITY));
  }
}
