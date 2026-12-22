package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.GolemMending;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/** Discovery leading Golemancy, second ability: Breach Team sends following golems into each new structure first. */
class BreachTeamTest {
  private static final long MINUTE = 60_000L;
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillGolemancy.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNewStructureBuffsFollowingGolemsAndLeavesWorkingOnesAlone() {
    BreachTeam team = learn(1);
    structure(-10D, 10D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob follower = golems.golem(2.5D, 0.5D);
      DiscoveryMob worker = golems.golem(3.5D, 0.5D, GolemMode.WORK);
      double shove = follower.attributeValue(Attributes.KNOCKBACK_RESISTANCE);

      tick(team);

      assertThat(follower.attributeValue(Attributes.ATTACK_DAMAGE)).isCloseTo(15D * 1.4D, within(1.0E-6D));
      assertThat(follower.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isEqualTo(shove + 1D);
      assertThat(follower.hasEffect(RESISTANCE)).isTrue();
      assertThat(worker.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(15D);
      assertThat(worker.hasEffect(RESISTANCE)).isFalse();
    }
  }

  @Test
  void aHigherLevelHitsHarderAndLastsLonger() {
    BreachTeam team = learn(3);
    structure(-10D, 10D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(2.5D, 0.5D);

      tick(team);

      assertThat(team.durationMillis(3)).isGreaterThan(team.durationMillis(1));
      assertThat(team.resistance(3)).isGreaterThan(team.resistance(1));
      assertThat(golem.attributeValue(Attributes.ATTACK_DAMAGE)).isCloseTo(15D * 1.8D, within(1.0E-6D));
    }
  }

  @Test
  void steppingBackInWithinFiveMinutesDoesNothing() {
    BreachTeam team = learn(1);
    structure(-10D, 10D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(2.5D, 0.5D);
      tick(team);
      clock.advance(1_000L);
      team.onTick();
      bench.advance(2);
      golem.setAttributeBase(Attributes.ATTACK_DAMAGE, 15D);
      bench.advance(2);

      long remaining = team.durationMillis(1);
      clock.advance(remaining + 1_000L);
      team.onTick();
      bench.advance(2);
      clock.advance(MINUTE);
      team.onTick();
      bench.advance(2);

      assertThat(golem.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(15D);
      assertThat(golem.hasEffect(RESISTANCE)).isFalse();
    }
  }

  @Test
  void theBuffEndsWhenAGolemLeavesTheBounds() {
    BreachTeam team = learn(1);
    structure(-10D, 10D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(2.5D, 0.5D);
      tick(team);
      assertThat(golem.hasEffect(RESISTANCE)).isTrue();

      golem.teleport(new Loc(bench.world, 40.5D, SignatureBench.Y, 0.5D), TeleportCause.PLUGIN);
      clock.advance(600L);
      team.onTick();
      bench.advance(2);

      assertThat(golem.hasEffect(RESISTANCE)).isFalse();
      assertThat(golem.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(15D);
    }
  }

  @Test
  void hostilesNearAGolemTurnOnItForTheFirstFiveSeconds() {
    BreachTeam team = learn(1);
    structure(-10D, 10D);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 6.5D, 0.5D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(2.5D, 0.5D);

      tick(team);
      assertThat(zombie.target()).isEqualTo(golem);

      zombie.setTarget(null);
      clock.advance(6_000L);
      team.onTick();
      bench.advance(2);
      assertThat(zombie.target()).isNull();
    }
  }

  @Test
  void followingGolemsChargeTheNearestHostileInsideTheBounds() {
    BreachTeam team = learn(1);
    structure(-10D, 10D);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 6.5D, 0.5D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(2.5D, 0.5D);

      tick(team);
      clock.advance(600L);
      team.onTick();
      bench.advance(2);

      verify(golems.brain(golem)).command(eq(zombie), anyLong());
    }
  }

  @Test
  void aFallenGolemsCoreDropsAtYourFeetInsideTheBoundsOnly() throws Exception {
    BreachTeam team = learn(1);
    structure(-10D, 10D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(2.5D, 0.5D);
      tick(team);
      GolemHandle handle = golems.handle(golem);
      Loc fell = new Loc(bench.world, 5.5D, SignatureBench.Y, 5.5D);
      Loc outside = new Loc(bench.world, 40.5D, SignatureBench.Y, 5.5D);

      assertThat(drop(handle, fell)).isEqualTo(bench.player.location());
      assertThat(drop(handle, outside)).isSameAs(outside);
    }
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNothing() {
    bench.kit.mutate("discovery", "golemancy");
    BreachTeam team = bench.handler("discovery", "golemancy", AbilitySlot.SECOND, BreachTeam.class);
    structure(-10D, 10D);
    try (DiscoveryGolems golems = new DiscoveryGolems(bench)) {
      DiscoveryMob golem = golems.golem(2.5D, 0.5D);

      tick(team);

      assertThat(golem.hasEffect(RESISTANCE)).isFalse();
    }
  }

  private BreachTeam learn(int level) {
    bench.ability("discovery", "golemancy", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "golemancy", AbilitySlot.SECOND, BreachTeam.class);
  }

  private void structure(double minX, double maxX) {
    Id mineshaft = Id.minecraft("mineshaft");
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(mineshaft, mineshaft,
        new Box(minX, 0D, -10D, maxX, 120D, 10D))));
  }

  private void tick(BreachTeam team) {
    clock.advance(600L);
    team.onTick();
    bench.advance(2);
  }

  @SuppressWarnings("unchecked")
  private static Loc drop(GolemHandle handle, Loc fell) throws Exception {
    Field field = GolemMending.class.getDeclaredField("CORE_DROPS");
    field.setAccessible(true);
    Loc chosen = fell;
    for (BiFunction<GolemHandle, Loc, Loc> relocate : (List<BiFunction<GolemHandle, Loc, Loc>>) field.get(null)) {
      Loc next = relocate.apply(handle, chosen);
      if (next != null) {
        chosen = next;
      }
    }
    return chosen;
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
