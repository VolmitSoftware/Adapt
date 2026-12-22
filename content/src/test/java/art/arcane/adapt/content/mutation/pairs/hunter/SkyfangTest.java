package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.adaptation.AdaptationTeleportPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Agility, first ability: Skyfang dives a Skyrunner air dash onto a creature and opens the ramp. */
class SkyfangTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private Skyrunner sky;
  private ApexPredator apex;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "agility", SkillAgility.class);
    hunter.mutateOnly();
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
    sky = hunter.bench.upgrade("agility", Skyrunner.class, 1);
    hunter.bench.player.setOnGround(false);
  }

  @AfterEach
  void stop() {
    AgilityDash.homeOn(hunter.bench.player, null);
    hunter.close();
  }

  @Test
  void aDashAtACreatureOpensTheRampAtTheLevelShareAndGivesBackACharge() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    dive();
    hunter.hit(zombie, 1D);

    assertThat(stacks(zombie)).isEqualTo((int) Math.ceil(apex.getRampCap(3) * 0.4D));
    assertThat(sky.charges.get(hunter.bench.player.uuid())).isEqualTo(1);
  }

  @Test
  void theTopLevelOpensTheRampFurther() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    dive();
    hunter.hit(zombie, 1D);

    assertThat(stacks(zombie)).isEqualTo((int) Math.ceil(apex.getRampCap(3) * 0.8D));
  }

  @Test
  void aimingAtACreatureSendsTheHomingTargetToTheDashKernel() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    hunter.zombie(0.5D, 6.5D);
    sky.charges.put(hunter.bench.player.uuid(), 1);

    handler().aim(hunter.bench.player);

    Map<String, Double> scalars = new HashMap<>();
    AgilityDash.homingScalars(hunter.bench.player, scalars);
    assertThat(scalars).containsEntry("homeX", 0.5D).containsEntry("homeZ", 6.5D);
  }

  @Test
  void theServerDashBendsTowardThePrey() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    hunter.zombie(0.5D, 6.5D);
    hunter.bench.player.setVelocity(new Vec3(0.6D, 0D, 0.2D));

    dive();
    hunter.bench.advance(1);

    Vec3 velocity = hunter.bench.player.velocity();
    assertThat(velocity.z()).isGreaterThan(0.6D);
    assertThat(Math.abs(velocity.x())).isLessThan(1.0E-6D);
  }

  @Test
  void aCreatureOutsideTheConeIsNotDivedOn() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob zombie = hunter.zombie(6.5D, 0.5D);

    dive();
    hunter.hit(zombie, 1D);

    assertThat(stacks(zombie)).isEqualTo(1);
    assertThat(sky.charges.get(hunter.bench.player.uuid())).isZero();
  }

  @Test
  void theChargeComesBackOnlyOnAHitOnThePrey() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    hunter.zombie(0.5D, 6.5D);
    HunterMob bystander = hunter.zombie(-3.5D, 0.5D);

    dive();
    hunter.hit(bystander, 1D);

    assertThat(sky.charges.get(hunter.bench.player.uuid())).isZero();
    assertThat(stacks(bystander)).isEqualTo(1);
  }

  @Test
  void aPlayerTargetGetsTwoStacksAndNoCharge() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D,
        SignatureBench.Y, 6.5D)));
    rival.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    rival.setHealth(20D);
    hunter.bench.platform.host().track(rival);

    dive();
    hunter.bench.kit.hit(hunter.bench.player, rival, 1D, false);

    assertThat(stacks(rival)).isEqualTo(3);
    assertThat(sky.charges.get(hunter.bench.player.uuid())).isZero();
  }

  @Test
  void theCooldownBlocksASecondDive() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    HunterMob first = hunter.zombie(0.5D, 6.5D);
    dive();
    hunter.hit(first, 1D);
    first.setDead(true);
    HunterMob second = hunter.zombie(0.5D, 8.5D);

    sky.charges.put(hunter.bench.player.uuid(), 1);
    handler().aim(hunter.bench.player);
    Map<String, Double> scalars = new HashMap<>();
    AgilityDash.homingScalars(hunter.bench.player, scalars);
    dive();
    hunter.hit(second, 1D);

    assertThat(scalars).isEmpty();
    assertThat(stacks(second)).isEqualTo(1);
  }

  @Test
  void anArrivalInsideAClaimIsRefused() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);
    AdaptPorts.install(AdaptationTeleportPort.class, new AdaptationTeleportPort() {
      @Override
      public Loc announce(PlayerRef player, Adaptation<?> adaptation, Loc from, Loc to) {
        return null;
      }
    });

    try {
      sky.charges.put(hunter.bench.player.uuid(), 1);
      handler().aim(hunter.bench.player);
      Map<String, Double> scalars = new HashMap<>();
      AgilityDash.homingScalars(hunter.bench.player, scalars);
      dive();
      hunter.hit(zombie, 1D);

      assertThat(scalars).isEmpty();
      assertThat(stacks(zombie)).isEqualTo(1);
    } finally {
      AdaptPorts.uninstall(AdaptationTeleportPort.class);
    }
  }

  @Test
  void withoutApexPredatorNothingDives() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    hunter.bench.profile.getData().getSkillLine("hunter").setAdaptation(apex, 0);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    dive();
    hunter.hit(zombie, 1D);

    assertThat(sky.charges.get(hunter.bench.player.uuid())).isZero();
  }

  @Test
  void withoutSkyrunnerNothingDives() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);
    sky.charges.put(hunter.bench.player.uuid(), 0);
    hunter.bench.profile.getData().getSkillLine("agility").setAdaptation(sky, 0);

    handler().dashed(hunter.bench.player);
    hunter.hit(zombie, 1D);

    assertThat(stacks(zombie)).isEqualTo(1);
  }

  /** The player has spent a mid-air charge on a Skyrunner air dash. */
  private void dive() {
    sky.charges.put(hunter.bench.player.uuid(), 0);
    handler().dashed(hunter.bench.player);
  }

  private Skyfang handler() {
    return hunter.bench.handler("hunter", "agility", AbilitySlot.FIRST, Skyfang.class);
  }

  private int stacks(EntityRef target) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), target.uuid(), apex.getDecayMillis(),
        System.currentTimeMillis());
  }
}
