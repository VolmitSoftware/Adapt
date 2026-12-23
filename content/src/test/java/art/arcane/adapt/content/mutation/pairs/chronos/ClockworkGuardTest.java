package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.BurningCreeper;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Chronos leading Golemancy, second ability: Clockwork Guard stops the mobs your golems hit. */
class ClockworkGuardTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int STOP = 6;

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<GolemancyRuntime> runtime;
  private final Map<UUID, UUID> owners = new HashMap<>();
  private final List<EntityRef> scaled = new CopyOnWriteArrayList<>();
  private final List<Double> factors = new CopyOnWriteArrayList<>();
  private FakeLiving golem;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillGolemancy.class));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.owner(any())).thenAnswer((org.mockito.invocation.InvocationOnMock call) -> {
      EntityRef entity = call.getArgument(0);
      return entity == null ? null : owners.get(entity.uuid());
    });
    golem = golemOf(bench.player, 3.5D);
  }

  @AfterEach
  void stop() {
    runtime.close();
    AdaptPorts.uninstall(TimePort.class);
    bench.close();
  }

  @Test
  void golemHitStopsTheMob() {
    ability(1);
    FakeLiving zombie = zombie(5.5D);

    golemHit(golem, zombie, 6D);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(STOP);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(20);
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aLitCreeperDoesNotExplodeWhileStopped() {
    ability(3);
    BurningCreeper creeper = BurningCreeper.at(bench.world, 5.5D, SignatureBench.Y, 0.5D, 10);

    golemHit(golem, creeper.mob(), 6D);
    creeper.burn(() -> bench.advance(1), 40);

    assertThat(creeper.exploded()).isFalse();
  }

  @Test
  void theStopHoldsTheTicksWhereTheyScale() {
    clockScaling();
    ability(2);
    FakeLiving zombie = zombie(5.5D);

    golemHit(golem, zombie, 6D);

    assertThat(scaled).containsExactly(zombie);
    assertThat(factors).containsExactly(0D);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aLevelChangeLengthensTheStopAndRaisesTheBonus() {
    ClockworkGuard guard = ability(3);
    FakeLiving zombie = zombie(5.5D);

    golemHit(golem, zombie, 6D);
    EntityDamageByEntityEvent follow = golemHit(golem, zombie, 10D);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(40);
    assertThat(follow.damage()).isCloseTo(15D, within(1.0E-9D));
    assertThat(guard.getConfig().freezeTicksByLevel).containsExactly(20, 30, 40);
  }

  @Test
  void sameMobOncePerFourSeconds() {
    ability(1);
    FakeLiving zombie = zombie(5.5D);
    FakeLiving other = zombie(7.5D);

    golemHit(golem, zombie, 6D);
    zombie.removeEffect(SLOWNESS);
    golemHit(golem, zombie, 6D);
    golemHit(golem, other, 6D);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    assertThat(other.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void markedMobTakesBonusFromOwnerAndGolems() {
    ability(1);
    FakeLiving zombie = zombie(5.5D);
    FakeLiving second = golemOf(bench.player, 4.5D);

    EntityDamageByEntityEvent first = golemHit(golem, zombie, 6D);
    assertThat(first.damage()).isCloseTo(6D, within(1.0E-9D));

    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isCloseTo(12.5D, within(1.0E-9D));
    assertThat(golemHit(second, zombie, 8D).damage()).isCloseTo(10D, within(1.0E-9D));
    assertThat(golemHit(golem, zombie, 4D).damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aStrangerAndAStrangersGolemGetNoBonus() {
    ability(1);
    FakeLiving zombie = zombie(5.5D);
    FakePlayer rival = rival();
    FakeLiving rivalGolem = golemOf(rival, 6.5D);

    golemHit(golem, zombie, 6D);

    assertThat(bench.kit.hit(rival, zombie, 10D, false).damage()).isCloseTo(10D, within(1.0E-9D));
    assertThat(golemHit(rivalGolem, zombie, 8D).damage()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void bossesAreSlowedNotStopped() {
    clockScaling();
    ability(2);
    FakeLiving warden = enemy(Id.minecraft("warden"), 6.5D);

    golemHit(golem, warden, 6D);
    assertThat(scaled).containsExactly(warden);
    assertThat(factors.get(0)).isGreaterThan(0D);
    AdaptPorts.uninstall(TimePort.class);
    FakeLiving other = enemy(Id.minecraft("warden"), 8.5D);
    golemHit(golem, other, 6D);

    assertThat(other.effect(SLOWNESS).amplifier()).isEqualTo(3);
    EntityDamageByEntityEvent follow = golemHit(golem, other, 10D);
    assertThat(follow.damage()).isCloseTo(11.75D, within(1.0E-9D));
  }

  @Test
  void playersAreNeverStopped() {
    ability(3);
    FakePlayer rival = rival();

    EntityDamageByEntityEvent hit = golemHit(golem, rival, 6D);

    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
    assertThat(hit.damage()).isCloseTo(6D, within(1.0E-9D));
    assertThat(bench.kit.hit(bench.player, rival, 10D, false).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void otherPlayersGolemsDoNothing() {
    ability(1);
    FakePlayer rival = rival();
    FakeLiving rivalGolem = golemOf(rival, 6.5D);
    FakeLiving wild = new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, 8.5D, SignatureBench.Y, 0.5D));
    bench.world.add(wild);
    FakeLiving zombie = zombie(5.5D);
    FakeLiving other = zombie(9.5D);

    golemHit(rivalGolem, zombie, 6D);
    golemHit(wild, other, 6D);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
    assertThat(other.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void villagersAndOtherCreaturesThatAreNotEnemiesAreLeftAlone() {
    ability(1);
    FakeLiving cow = new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 5.5D, SignatureBench.Y, 3.5D));
    bench.world.add(cow);

    golemHit(golem, cow, 6D);

    assertThat(cow.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void nothingHappensWithoutTheAbility() {
    bench.kit.mutate("chronos", "golemancy");
    FakeLiving zombie = zombie(5.5D);

    golemHit(golem, zombie, 6D);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theStopShowsAClockFaceOnTheMobSizedToItForTheStop() {
    ability(2);
    FakeLiving zombie = zombie(5.5D);
    List<AdaptEffectEvent> cues = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE) {
        cues.add(event);
      }
    });

    golemHit(golem, zombie, 6D);

    assertThat(cues).filteredOn((AdaptEffectEvent event) -> ClockworkGuard.CUE.equals(event.cue())).singleElement()
        .satisfies((AdaptEffectEvent event) -> {
          assertThat(event.entity()).isSameAs(zombie);
          assertThat(event.args().integer("ticks", 0)).isEqualTo(30);
          assertThat(event.args().number("height", 0D)).isEqualTo(zombie.height());
        });
  }

  private ClockworkGuard ability(int level) {
    bench.ability("chronos", "golemancy", AbilitySlot.SECOND, level);
    return bench.handler("chronos", "golemancy", AbilitySlot.SECOND, ClockworkGuard.class);
  }

  private FakeLiving golemOf(FakePlayer owner, double x) {
    FakeLiving body = new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    bench.world.add(body);
    owners.put(body.uuid(), owner.uuid());
    return body;
  }

  private FakeLiving zombie(double x) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
  }

  private FakeLiving enemy(Id type, double x) {
    FakeLiving mob = new FakeLiving(type, new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return bench.world.add(mob);
  }

  private FakePlayer rival() {
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 7.5D)));
    bench.platform.host().track(rival);
    return rival;
  }

  private EntityDamageByEntityEvent golemHit(FakeLiving attacker, FakeLiving victim, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private void clockScaling() {
    AdaptPorts.install(TimePort.class, new TimePort() {
      @Override
      public boolean entitiesAvailable() {
        return true;
      }

      @Override
      public boolean scale(EntityRef entity, double factor, int ticks) {
        scaled.add(entity);
        factors.add(factor);
        return true;
      }
    });
  }
}
