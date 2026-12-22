package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.adaptation.taming.TamingMountedTactics;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Golemancy, second ability: ride your iron golem, steer it directly and trample what it hits. */
class IronSteedTest {
  private static final double HORSE = 0.485D;

  @TempDir
  Path data;

  private PetBench pets;
  private GolemYard yard;
  private Clock clock;
  private final List<String> calls = new ArrayList<>();
  private final List<Double> speeds = new ArrayList<>();

  /** A wall clock that only moves when told to. */
  private static final class Clock implements AdaptClock {
    private long millis = System.currentTimeMillis();

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillGolemancy.class, "golemancy", AbilitySlot.SECOND);
    yard = new GolemYard(pets);
    clock = new Clock();
    TestCores.setField(pets.bench.adapt.core(), "systemClock", clock);
    AdaptPorts.install(MotionPort.class, new MotionPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public void grant(PlayerRef who, Id kernel, MotionTuning tuning) {
        calls.add("grant " + kernel);
        speeds.add(tuning.scalar("speed", -1D));
      }

      @Override
      public void revoke(PlayerRef who, Id kernel) {
        calls.add("revoke " + kernel);
      }
    });
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MotionPort.class);
    yard.close();
    pets.close();
  }

  private void ready(int level) {
    pets.learn(level);
    pets.upgrade("golemancy", Forgemaster.class, 1);
    pets.upgrade("taming", Alpha.class, 1);
  }

  private void saddle(PetMob golem) {
    pets.player.holding(FakeItem.of("saddle"));
    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, golem, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }

  private PetMob ahead(PetMob golem, String type, double blocks) {
    Vec3 look = golem.location().direction().withY(0D).normalize();
    return pets.enemy(type, golem.location().x() + look.x() * blocks, golem.location().z() + look.z() * blocks);
  }

  @Test
  void aSaddleOnYourGolemSeatsYouAndSendsTheMountCueOnce() {
    ready(1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();
    try (TamingCueSpy cues = new TamingCueSpy()) {
      saddle(golem);
      pets.bench.advance(40);

      assertThat(golem.passengers()).contains(pets.player);
      assertThat(cues.named("steed_mount")).hasSize(1);
    }
  }

  @Test
  void ridingHandsTheClientKernelHorseSpeedByLevel() {
    ready(1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();

    saddle(golem);
    pets.bench.advance(2);

    assertThat(calls).contains("grant " + TamingDeclarations.KERNEL_STEED);
    assertThat(speeds.getFirst()).isCloseTo(HORSE * 0.9D, within(1.0E-9D));
  }

  @Test
  void aHigherLevelRidesFaster() {
    ready(3);
    PetMob golem = yard.golem(0.5D, 0.5D).body();

    saddle(golem);
    pets.bench.advance(2);

    assertThat(speeds.getFirst()).isCloseTo(HORSE * 1.2D, within(1.0E-9D));
  }

  @Test
  void theGolemStepsUpAndTheKernelIsRevokedOnDismount() {
    ready(1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();
    saddle(golem);
    pets.bench.advance(2);

    golem.eject();
    pets.bench.advance(2);

    assertThat(calls).contains("revoke " + TamingDeclarations.KERNEL_STEED);
    assertThat(golem.attributeValue(Attributes.STEP_HEIGHT)).isNotEqualTo(1.5D);
  }

  @Test
  void runningIntoAHostileThrowsItOnceUntilTheGateReopens() {
    ready(1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();
    saddle(golem);
    PetMob zombie = ahead(golem, "zombie", 1D);

    // Keep the target alive even if both tramples deal the maximum 21.5 damage.
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 50D);
    zombie.setHealth(50D);
    pets.bench.advance(2);
    double first = zombie.damageTaken();

    assertThat(first).isBetween(7.5D, 21.5D);
    assertThat(zombie.velocity().y()).isPositive();

    pets.bench.advance(20);
    assertThat(zombie.damageTaken()).isEqualTo(first);

    clock.millis += 2_001L;
    pets.bench.advance(2);
    assertThat(zombie.damageTaken()).isGreaterThan(first);
  }

  @Test
  void trampleSendsItsCueAndStatAtTheCreature() {
    ready(1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();
    saddle(golem);
    PetMob zombie = ahead(golem, "zombie", 1D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      pets.bench.advance(2);

      assertThat(cues.named("steed_trample")).anyMatch((TamingCueSpy.Sent sent) -> "hit".equals(sent.args().text("kind", "")));
    }
    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void petsAndPeacefulAnimalsAreLeftAlone() {
    ready(1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();
    saddle(golem);
    Vec3 look = golem.location().direction().withY(0D).normalize();
    PetMob wolf = pets.wolf(0.5D + look.x(), 0.5D + look.z());
    PetMob cow = pets.animal("cow", 0.5D + look.x(), 0.5D + look.z());

    pets.bench.advance(4);

    assertThat(wolf.damageTaken()).isZero();
    assertThat(cow.damageTaken()).isZero();
  }

  @Test
  void aCreatureBehindTheGolemIsNotTrampled() {
    ready(1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();
    saddle(golem);
    PetMob zombie = ahead(golem, "zombie", -1.5D);

    pets.bench.advance(4);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void someoneElsesGolemWillNotCarryYou() {
    ready(3);
    PetMob golem = pets.animal("iron_golem", 1.5D, 0.5D);

    saddle(golem);

    assertThat(golem.passengers()).isEmpty();
  }

  @Test
  void withoutAlphaTheSaddleDoesNothing() {
    pets.learn(1);
    pets.upgrade("golemancy", Forgemaster.class, 1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();

    saddle(golem);

    assertThat(golem.passengers()).isEmpty();
  }

  @Test
  void mountedTacticsBoostsTheRidersBlowsAtItsTopLevelThroughAlpha() {
    ready(1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();
    saddle(golem);
    PetMob zombie = pets.enemy("zombie", 8.5D, 8.5D);
    TamingMountedTactics tactics = (TamingMountedTactics) AdaptApi.content().adaptation(TamingMountedTactics.ID).orElseThrow();

    EntityDamageByEntityEvent hit = pets.bench.adapt.post(new EntityDamageByEntityEvent(zombie, pets.player, pets.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 10D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isCloseTo(10D * (1D + tactics.getMountedDamageBonus(tactics.getMaxLevel())), within(1.0E-9D));
  }

  @Test
  void theGolemTakesTheMountedDamageReduction() {
    ready(1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();
    saddle(golem);
    PetMob zombie = pets.enemy("zombie", 8.5D, 8.5D);
    TamingMountedTactics tactics = (TamingMountedTactics) AdaptApi.content().adaptation(TamingMountedTactics.ID).orElseThrow();

    EntityDamageByEntityEvent hit = pets.bench.adapt.post(new EntityDamageByEntityEvent(golem, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isCloseTo(10D * (1D - tactics.getMountedDamageReduction(tactics.getMaxLevel())), within(1.0E-9D));
  }

  @Test
  void withoutTheRiderOnBoardTheGolemTakesFullDamage() {
    ready(1);
    PetMob golem = yard.golem(0.5D, 0.5D).body();
    PetMob zombie = pets.enemy("zombie", 8.5D, 8.5D);

    EntityDamageByEntityEvent hit = pets.bench.adapt.post(new EntityDamageByEntityEvent(golem, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isEqualTo(10D);
  }
}
