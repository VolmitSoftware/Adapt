package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Axes, first ability: Return Stroke drags what a Worldsplitter throw struck back to the thrower. */
class ReturnStrokeTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double FAR = 12.5D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private AxeThrowRig rig;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAxes.class));
    rig = new AxeThrowRig(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void struckMobsArePulledOnReturn() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 1);
    FakeLiving direct = rig.zombie(0.5D, FAR);
    FakeLiving smashed = rig.zombie(2.5D, FAR);

    rig.strike(direct);

    assertThat(direct.velocity().z()).isNegative();
    assertThat(smashed.velocity().z()).isNegative();
    assertThat(direct.hasEffect(SLOWNESS)).isTrue();
    assertThat(direct.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(direct.effect(SLOWNESS).durationTicks()).isEqualTo(30);
  }

  @Test
  void theReturnIsHeardThoughTheThrownAxeIsGoneBeforeItsSmashResolves() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 3);
    List<FakeLiving> crowd = crowd(5);
    bench.platform.scheduler().regionTasksWait(true);

    ProjectileRef axe = rig.land(crowd.get(0));
    assertThat(axe.isValid()).isFalse();
    bench.adapt.post(new EntityRemoveEvent(axe, EntityRemoveEvent.Cause.UNKNOWN));
    bench.advance(25);

    assertThat(crowd).allSatisfy((FakeLiving zombie) -> {
      assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
      assertThat(zombie.velocity().z()).isNegative();
    });
  }

  @Test
  void theTopLevelSlowsLongerAndPullsMore() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 3);
    List<FakeLiving> crowd = crowd(7);

    rig.strike(crowd.get(0));

    assertThat(crowd.get(0).effect(SLOWNESS).durationTicks()).isEqualTo(50);
    assertThat(crowd.stream().filter((FakeLiving zombie) -> zombie.hasEffect(SLOWNESS)).count()).isEqualTo(7L);
  }

  @Test
  void theTargetCapHolds() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 1);
    List<FakeLiving> crowd = crowd(6);

    rig.strike(crowd.get(0));

    assertThat(crowd.stream().filter((FakeLiving zombie) -> zombie.hasEffect(SLOWNESS)).count()).isEqualTo(3L);
  }

  @Test
  void aMissDragsNothing() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 3);
    FakeLiving bystander = rig.zombie(0.5D, FAR);

    rig.miss(FAR + 20D);

    assertThat(bystander.hasEffect(SLOWNESS)).isFalse();
    assertThat(bystander.velocity().z()).isZero();
  }

  @Test
  void bossesAndGiantsStay() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 3);
    FakeLiving direct = rig.zombie(0.5D, FAR);
    FakeLiving boss = rig.zombie(1.5D, FAR);
    boss.trait(EntityTrait.BOSS);
    FakeLiving giant = new FakeLiving(Id.minecraft("giant"), new Loc(bench.world, 2.5D, SignatureBench.Y, FAR)) {
      @Override
      public double height() {
        return 4D;
      }
    };
    giant.trait(EntityTrait.ENEMY);
    giant.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    giant.setHealth(20D);
    bench.world.add(giant);

    rig.strike(direct);

    assertThat(direct.hasEffect(SLOWNESS)).isTrue();
    assertThat(boss.hasEffect(SLOWNESS)).isFalse();
    assertThat(boss.velocity().z()).isZero();
    assertThat(giant.hasEffect(SLOWNESS)).isFalse();
    assertThat(giant.velocity().z()).isZero();
  }

  @Test
  void playersArePulledHalfwayWherePvpIsOn() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 1);
    FakeLiving direct = rig.zombie(0.5D, FAR);
    FakePlayer rival = rival(1.5D);

    rig.strike(direct);

    assertThat(rival.velocity().z()).isNegative();
    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
    assertThat(Math.abs(rival.velocity().z())).isLessThan(Math.abs(direct.velocity().z()));
  }

  @Test
  void playersStayWhereTheRegionForbidsPvp() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 1);
    Protector noPvp = new NoPvp();
    AdaptApi.protection().register(noPvp);
    try {
      FakeLiving direct = rig.zombie(0.5D, FAR);
      FakePlayer safe = rival(1.5D);

      rig.strike(direct);

      assertThat(safe.velocity().z()).isZero();
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }
  }

  @Test
  void petsAndVillagersAreNeverPulled() {
    bench.ability("chronos", "axes", AbilitySlot.FIRST, 3);
    FakeLiving direct = rig.zombie(0.5D, FAR);
    FakeLiving wolf = animal("wolf", 1.5D, EntityTrait.ANIMAL, EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    FakeLiving villager = animal("villager", 2.5D, EntityTrait.VILLAGER);
    FakeLiving cow = animal("cow", 3.5D, EntityTrait.ANIMAL);

    rig.strike(direct);

    for (FakeLiving spared : List.of(wolf, villager, cow)) {
      assertThat(spared.hasEffect(SLOWNESS)).isFalse();
      assertThat(spared.velocity().z()).isZero();
    }
  }

  private List<FakeLiving> crowd(int size) {
    List<FakeLiving> crowd = new java.util.ArrayList<>();
    for (int index = 0; index < size; index++) {
      crowd.add(rig.zombie(0.5D + (index % 4) * 0.8D - 1D, FAR + (index / 4) * 0.8D));
    }
    return crowd;
  }

  private FakePlayer rival(double x) {
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, x, SignatureBench.Y, FAR)));
    rival.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    rival.setHealth(20D);
    bench.platform.host().track(rival);
    return rival;
  }

  private FakeLiving animal(String type, double x, EntityTrait... traits) {
    FakeLiving living = bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, FAR)));
    for (EntityTrait trait : traits) {
      living.trait(trait);
    }
    living.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    living.setHealth(20D);
    return living;
  }

  /** A claim where players may not hurt each other. */
  private static final class NoPvp implements Protector {
    @Override
    public String name() {
      return "peace";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVP;
    }
  }
}
