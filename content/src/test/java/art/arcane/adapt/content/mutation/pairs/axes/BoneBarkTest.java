package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Trag'Oul, third ability: Bone Bark cuts a heavy hit with a plate from an axe kill, or with a Bark Hide stack. */
class BoneBarkTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillTragOul.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHeavyHitSpendsBarkAndIsCut() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    bark();
    int stacks = AxesKit.barkStacks(axes.bench.player);

    double hurt = hit(10D).damage();

    assertThat(hurt).isCloseTo(6.5D, within(1.0E-9D));
    assertThat(AxesKit.barkStacks(axes.bench.player)).isEqualTo(stacks - 1);
  }

  @Test
  void theTopLevelCutsHeavyBlowsAndLeavesLightHitsAlone() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 3);
    bark();

    assertThat(hit(2D).damage()).isEqualTo(2D);
    assertThat(hit(10D).damage()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void bonesInTheInventoryNoLongerStopTheCut() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 3);
    bark();
    axes.bench.player.inventory().setItem(10, new FakeItem(Id.minecraft("bone"), 4));

    assertThat(hit(10D).damage()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void anAxeKillLeavesAPlateThatCutsTheNextHeavyHitWithoutAbsorption() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    axes.kill(zombie());
    double absorption = axes.bench.player.absorption();

    assertThat(hit(10D).damage()).isCloseTo(6.5D, within(1.0E-9D));
    assertThat(axes.bench.player.absorption()).isEqualTo(absorption);
  }

  @Test
  void anAxeKillFormsThePlateFromTheCorpse() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    List<AdaptEffectEvent> plates = axes.cues(AxesDeclarations.CUE_BONE_PLATE_FORM);

    axes.kill(zombie());

    assertThat(plates).hasSize(1);
    assertThat(plates.get(0).entity().uuid()).isEqualTo(axes.bench.player.uuid());
    assertThat(plates.get(0).args().has("from")).isTrue();
  }

  @Test
  void thePlateThatTakesTheBlowBreaksApartRoundTheBody() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    axes.kill(zombie());
    assertThat(shards("bone_block")).isZero();

    hit(10D);
    assertThat(shards("bone_block")).isPositive();
    assertThat(shards("oak_wood")).isZero();
  }

  @Test
  void spentBarkBreaksApartAsBark() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    bark();

    hit(10D);

    assertThat(shards("oak_wood")).isPositive();
    assertThat(shards("bone_block")).isZero();
  }

  @Test
  void twoKillsStillGiveOnlyOnePlate() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    axes.kill(zombie());
    axes.kill(zombie());

    assertThat(hit(10D).damage()).isCloseTo(6.5D, within(1.0E-9D));
    assertThat(hit(10D).damage()).isEqualTo(10D);
  }

  @Test
  void threePlatesAtTheTopLevelEachCatchOneBlow() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 3);
    for (int n = 0; n < 4; n++) {
      axes.kill(zombie());
    }
    assertThat(hit(3D).damage()).isEqualTo(3D);
    for (int n = 0; n < 3; n++) {
      assertThat(hit(4D).damage()).isCloseTo(1.8D, within(1.0E-9D));
    }
    assertThat(hit(4D).damage()).isEqualTo(4D);
  }

  @Test
  void aPlateRunsOut() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    axes.bench.handler("axes", "tragoul", AbilitySlot.THIRD, BoneBark.class).getConfig().chargeMillis = -1L;
    axes.kill(zombie());

    assertThat(hit(10D).damage()).isEqualTo(10D);
  }

  @Test
  void aKillOnASpawnerMobLeavesNoPlate() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    FakeLiving farmed = zombie();
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);
    axes.kill(farmed);

    assertThat(hit(10D).damage()).isEqualTo(10D);
  }

  @Test
  void aSwordKillLeavesNoPlate() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    axes.bench.player.holding(FakeItem.tool("iron_sword", 250));
    axes.kill(zombie());

    assertThat(hit(10D).damage()).isEqualTo(10D);
  }

  @Test
  void aPlateIsSpentBeforeBark() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    bark();
    int stacks = AxesKit.barkStacks(axes.bench.player);
    axes.kill(zombie());

    assertThat(hit(10D).damage()).isCloseTo(6.5D, within(1.0E-9D));
    assertThat(AxesKit.barkStacks(axes.bench.player)).isEqualTo(stacks);
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  private void bark() {
    for (int i = 0; i < 3; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
  }

  private long shards(String block) {
    return axes.bench.world.blockDisplays().stream()
        .filter((FakeWorld.DisplayRequest part) -> part.block().type().equals(Id.minecraft(block))).count();
  }

  private EntityDamageEvent hit(double damage) {
    return axes.bench.adapt.post(new EntityDamageEvent(axes.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, FinalDamage.IDENTITY));
  }
}
