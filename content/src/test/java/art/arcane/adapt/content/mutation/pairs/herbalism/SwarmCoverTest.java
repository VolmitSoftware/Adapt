package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Stealth, first ability: Swarm Cover raises bees from the plants around a sneaking player. */
class SwarmCoverTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id BEE = Id.minecraft("bee");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillStealth.class));
    bench.world.spawns(BEE, (Loc at) -> new HerbalismG1Mob(BEE, at));
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    SummonedBees.forget(bench.player.uuid());
    bench.close();
  }

  @Test
  void aSneakingPlayerInGrassBlindsTheMob() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 1);
    grass();
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);

    EntityTargetEvent target = aggro(zombie);

    assertThat(target.isCancelled()).isTrue();
    assertThat(zombie.effect(BLINDNESS).durationTicks()).isEqualTo(20);
    List<EntityRef> summoned = summoned();
    assertThat(summoned).hasSize(1);
    assertThat(summoned.get(0).velocity().x()).as("pushed toward the mob at x 6.5").isPositive();
  }

  @Test
  void theTopLevelSendsFourBeesForThreeSeconds() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 3);
    grass();
    List<HerbalismG1Mob> bees = List.of(HerbalismG1Mob.animal(bench.platform, BEE, 2.5D, 0.5D),
        HerbalismG1Mob.animal(bench.platform, BEE, 1.5D, 1.5D), HerbalismG1Mob.animal(bench.platform, BEE, 0.5D, 2.5D),
        HerbalismG1Mob.animal(bench.platform, BEE, -1.5D, 0.5D));
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);

    aggro(zombie);

    assertThat(zombie.effect(BLINDNESS).durationTicks()).isEqualTo(60);
    assertThat(bees.stream().filter((HerbalismG1Mob bee) -> bee.velocity().lengthSquared() > 0D).count()).isEqualTo(4L);
    assertThat(summoned()).as("wild bees answer before any rise from the grass").isEmpty();
  }

  @Test
  void standingUpTheMobKeepsItsTarget() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 3);
    bench.player.setSneaking(false);
    bench.player.holding(new FakeItem(Id.minecraft("dandelion"), 1));
    grass();
    HerbalismG1Mob.animal(bench.platform, BEE, 2.5D, 0.5D);
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);

    assertThat(aggro(zombie).isCancelled()).as("a held flower no longer calls the bees").isFalse();
  }

  @Test
  void withNoPlantsNearbyTheMobKeepsItsTarget() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 3);
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);

    assertThat(aggro(zombie).isCancelled()).isFalse();
    assertThat(summoned()).isEmpty();
  }

  @Test
  void summonedBeesAreGoneAfterTheSwarm() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 3);
    grass();
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);
    aggro(zombie);
    List<EntityRef> summoned = summoned();
    assertThat(summoned).hasSize(4);

    bench.advance(61);

    assertThat(summoned).noneMatch(EntityRef::isValid);
  }

  @Test
  void aMobTargetingDuringTheCooldownKeepsItsTarget() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 3);
    grass();
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);
    HerbalismG1Mob skeleton = HerbalismG1Mob.monster(bench.platform, Id.minecraft("skeleton"), -6.5D, 0.5D);
    assertThat(aggro(zombie).isCancelled()).isTrue();

    assertThat(aggro(skeleton).isCancelled()).isFalse();
  }

  @Test
  void musterSendsOneQuietBeesRisePerConjuredBeeAndASettleBeforeItGoes() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 1);
    grass();
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      aggro(zombie);

      assertThat(spy.named("bees_rise")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        assertThat(sent.args().id("plant", null)).isNotNull();
        assertThat(sent.args().flag("sound")).isFalse();
      });
      bench.advance(200);
      assertThat(spy.named("bees_settle")).hasSize(1);
    }
  }

  @Test
  void wildBeesSendNoBeesRise() {
    bench.ability("herbalism", "stealth", AbilitySlot.FIRST, 1);
    grass();
    HerbalismG1Mob.animal(bench.platform, BEE, 2.5D, 0.5D);
    HerbalismG1Mob zombie = HerbalismG1Mob.monster(bench.platform, Id.minecraft("zombie"), 6.5D, 0.5D);

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      aggro(zombie);

      assertThat(spy.sent("bees_rise")).isFalse();
    }
  }

  private void grass() {
    bench.world.set(2, SignatureBench.Y - 1, 0, "grass_block");
  }

  private List<EntityRef> summoned() {
    return bench.world.entities().stream().filter((EntityRef entity) -> entity.isValid() && SummonedBees.isSummoned(entity))
        .toList();
  }

  private EntityTargetEvent aggro(HerbalismG1Mob mob) {
    return bench.adapt.post(new EntityTargetEvent(mob, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
