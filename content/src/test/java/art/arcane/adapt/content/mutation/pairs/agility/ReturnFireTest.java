package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Ranged, third ability: Return Fire answers a dodged shot with a locked, harder, piercing arrow. */
class ReturnFireTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<Outline> outlines = Collections.synchronizedList(new ArrayList<>());

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRanged.class));
    AdaptPorts.install(MarkPort.class, new MarkPort() {
      @Override
      public boolean renders(PlayerRef viewer) {
        return true;
      }

      @Override
      public boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style, int ticks) {
        outlines.add(new Outline(viewer, entity, style.throughWalls(), ticks));
        return true;
      }
    });
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MarkPort.class);
    bench.close();
  }

  @Test
  void aDodgeOutlinesTheShooterForTheOwnerThroughWalls() {
    learn(1);
    AgilityMob skeleton = dodgedShotFrom();

    assertThat(outlines).containsExactly(new Outline(bench.player, skeleton, true, 80));
  }

  @Test
  void aHigherLevelHoldsTheOutlineLonger() {
    learn(3);
    dodgedShotFrom();

    assertThat(outlines.getFirst().ticks()).isEqualTo(160);
  }

  @Test
  void theNextShotLocksOnHitsHarderAndPierces() {
    learn(1);
    dodgedShotFrom();

    FakeProjectile arrow = loose();

    assertThat(arrow.velocity().x()).isGreaterThan(0D);
    assertThat(arrow.damage()).isCloseTo(3D, within(1.0E-9D));
    assertThat(arrow.pierceLevel()).isEqualTo(1);
  }

  @Test
  void theSecondShotIsNormal() {
    learn(2);
    dodgedShotFrom();
    loose();
    bench.advance(1);

    FakeProjectile second = loose();

    assertThat(second.velocity().x()).isZero();
    assertThat(second.damage()).isCloseTo(2D, within(1.0E-9D));
    assertThat(second.pierceLevel()).isZero();
  }

  @Test
  void aPlayerShooterIsNotOutlinedThroughWalls() {
    learn(1);
    AgilityParents.catReflexesAlwaysDodge(bench);
    bench.player.setSprinting(true);
    FakePlayer archer = bench.world.add(new FakePlayer("Archer", new Loc(bench.world, 10.5D, SignatureBench.Y, 0.5D)));
    AgilityParents.shot(bench, archer);

    assertThat(outlines).isNotEmpty().allSatisfy((Outline outline) -> assertThat(outline.throughWalls()).isFalse());
  }

  @Test
  void anArrowWithoutADodgeFliesStraight() {
    learn(3);
    AgilityMob.at(bench, "skeleton", 10.5D, 0.5D);

    FakeProjectile arrow = loose();

    assertThat(arrow.velocity().x()).isZero();
    assertThat(arrow.damage()).isCloseTo(2D, within(1.0E-9D));
  }

  private AgilityMob dodgedShotFrom() {
    AgilityParents.catReflexesAlwaysDodge(bench);
    bench.player.setSprinting(true);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 10.5D, 0.5D);
    AgilityParents.shot(bench, skeleton);
    return skeleton;
  }

  private FakeProjectile loose() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.eyeLocation()));
    arrow.setShooter(bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 2D));
    arrow.setDamage(2D);
    bench.adapt.post(new EntityShootBowEvent(bench.player, FakeItem.of("bow"), FakeItem.of("arrow"), arrow,
        Hand.MAIN_HAND, 1F, true));
    bench.handler("agility", "ranged", AbilitySlot.THIRD, ReturnFire.class).onTick();
    bench.advance(1);
    return arrow;
  }

  private void learn(int level) {
    bench.ability("agility", "ranged", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }

  private record Outline(PlayerRef viewer, EntityRef target, boolean throughWalls, int ticks) {
  }
}
