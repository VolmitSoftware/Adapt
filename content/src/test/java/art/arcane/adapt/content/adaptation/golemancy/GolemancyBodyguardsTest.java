package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemWorkStatus;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class GolemancyBodyguardsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Skill<?> golemancy;
  private final List<GolemHandle> golems = new ArrayList<>();
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillGolemancy.class, SkillTragOul.class));
    golemancy = bench.registry.getSkill("golemancy");
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(any(UUID.class))).thenAnswer(invocation -> {
      UUID owner = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle handle) -> owner.equals(handle.owner())).toList();
    });
    when(registry.loaded()).thenAnswer(invocation -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
    runtime.when(() -> GolemancyRuntime.brain(any(EntityRef.class))).thenReturn(Optional.of(mock(GolemBrain.class)));
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenAnswer(invocation -> {
      EntityRef entity = invocation.getArgument(0);
      return golems.stream().filter((GolemHandle handle) -> handle.entity() == entity).findFirst();
    });
    PlayerSkillLine line = bench.profile.getData().getSkillLine("golemancy");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(bench.profile.getData(), golemancy)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(300L);
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  @Test
  void bodyguardsIsABoughtSixthMasteryOverGuardianCoreAndBoneFrameAndTheCapstoneNamesItsRange() {
    assertThat(golemancy.getMasteries()).extracting((Mastery mastery) -> mastery.id()).endsWith(Bodyguards.ID).hasSize(6);
    Mastery bodyguards = Masteries.group(golemancy, Bodyguards.ID);
    assertThat(bodyguards.inherited()).isFalse();
    assertThat(bodyguards.members()).containsExactly(GolemGuardianCore.ID, GolemBoneFrame.ID);
    assertThat(Masteries.perk(golemancy, bodyguards)).contains("20%");
    assertThat(Masteries.capstoneText(golemancy)).contains("48", "24");
    assertThat(SkillHost.of(golemancy).masterworkPerk()).contains("24 blocks");
  }

  @Test
  void aCreatureHitNearAGuardianIsSlowedAndTheGuardianGoesAfterIt() {
    buy(Bodyguards.ID);
    ServantTestRaise.ServantTestMob guardian = golem(GolemCoreType.GUARDIAN, 4.5D);
    FakeLiving cow = creature("cow", 6.5D);

    hit(cow);

    assertThat(slow(cow)).isCloseTo(-0.2D, within(1.0E-9D));
    assertThat(guardian.target()).isSameAs(cow);
  }

  @Test
  void withoutBodyguardsAHitCreatureIsNeitherSlowedNorAttacked() {
    ServantTestRaise.ServantTestMob guardian = golem(GolemCoreType.GUARDIAN, 4.5D);
    FakeLiving cow = creature("cow", 6.5D);

    hit(cow);

    assertThat(cow.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
    assertThat(guardian.target()).isNull();
  }

  @Test
  void aCreatureFarFromEveryGuardIsLeftAlone() {
    buy(Bodyguards.ID);
    ServantTestRaise.ServantTestMob guardian = golem(GolemCoreType.GUARDIAN, 4.5D);
    FakeLiving cow = creature("cow", 20.5D);

    hit(cow);

    assertThat(cow.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
    assertThat(guardian.target()).isNull();
  }

  @Test
  void aGolemWithAnotherCoreIsNoGuard() {
    buy(Bodyguards.ID);
    ServantTestRaise.ServantTestMob harvester = golem(GolemCoreType.HARVESTER, 4.5D);
    FakeLiving cow = creature("cow", 6.5D);

    hit(cow);

    assertThat(cow.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
    assertThat(harvester.target()).isNull();
  }

  @Test
  void aCreatureHitNearASkeletalServantIsSlowedAndTheServantGoesAfterIt() {
    buy(Bodyguards.ID);
    learn(golemancy, GolemBoneFrame.class);
    ServantTestRaise.ServantTestMob servant = servant(4.5D);
    FakeLiving cow = creature("cow", 6.5D);

    hit(cow);

    assertThat(slow(cow)).isCloseTo(-0.2D, within(1.0E-9D));
    assertThat(servant.target()).isSameAs(cow);
  }

  @Test
  void aServantIsNoGuardWithoutBodyguards() {
    learn(golemancy, GolemBoneFrame.class);
    servant(4.5D);
    FakeLiving cow = creature("cow", 6.5D);

    hit(cow);

    assertThat(cow.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
  }

  @Test
  void theCapstoneCarriesPresenceToAGolemPastTheMasterworkRange() {
    ServantTestRaise.ServantTestMob golem = golem(GolemCoreType.GUARDIAN, 36.5D);
    assertThat(hitBy(golem, 38.5D)).isCloseTo(8D, within(1.0E-9D));

    capstone();

    assertThat(hitBy(golem, 38.5D)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theCapstoneStillStopsAtItsOwnRange() {
    capstone();
    ServantTestRaise.ServantTestMob golem = golem(GolemCoreType.GUARDIAN, 52.5D);

    assertThat(hitBy(golem, 54.5D)).isCloseTo(8D, within(1.0E-9D));
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(bench.profile.getData(), golemancy, Masteries.group(golemancy, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    for (Mastery mastery : golemancy.getMasteries()) {
      if (!bench.profile.getData().hasMastery(mastery.id())) {
        buy(mastery.id());
      }
    }
    assertThat(Masteries.buyCapstone(bench.profile.getData(), golemancy)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void learn(Skill<?> skill, Class<? extends Adaptation<?>> type) {
    Adaptation<?> adaptation = skill.getAdaptations().stream().filter(type::isInstance).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine(skill.getName()).setAdaptation(adaptation, 1);
  }

  private ServantTestRaise.ServantTestMob servant(double x) {
    Skill<?> tragoul = bench.registry.getSkill("tragoul");
    learn(tragoul, TragoulSkeletalServant.class);
    TragoulSkeletalServant pack = tragoul.getAdaptations().stream().filter(TragoulSkeletalServant.class::isInstance)
        .map(TragoulSkeletalServant.class::cast).findFirst().orElseThrow();
    return ServantTestRaise.raise(pack, bench.player, new Loc(bench.world, x, SignatureBench.Y, 0.5D), 600);
  }

  private ServantTestRaise.ServantTestMob golem(GolemCoreType core, double x) {
    ServantTestRaise.ServantTestMob mob = bench.world.add(new ServantTestRaise.ServantTestMob(GolemBody.IRON.entityType(),
        new Loc(bench.world, x, SignatureBench.Y, 0.5D)));
    mob.setAttributeBase(Attributes.MAX_HEALTH, 100D);
    mob.setHealth(100D);
    bench.platform.host().track(mob);
    GolemState state = mock(GolemState.class);
    when(state.cores()).thenReturn(List.of(core));
    when(state.body()).thenReturn(GolemBody.IRON);
    when(state.mode()).thenReturn(GolemMode.defaultFor(core));
    when(state.owner()).thenReturn(bench.player.uuid());
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.id()).thenReturn(UUID.randomUUID());
    when(handle.entityId()).thenReturn(mob.uuid());
    when(handle.owner()).thenReturn(bench.player.uuid());
    when(handle.entity()).thenReturn(mob);
    when(handle.state()).thenReturn(state);
    when(handle.body()).thenReturn(GolemBody.IRON);
    when(handle.core()).thenReturn(core);
    when(handle.workStatus()).thenReturn(GolemWorkStatus.WORKING);
    golems.add(handle);
    return mob;
  }

  private FakeLiving creature(String type, double x) {
    FakeLiving creature = bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, 0.5D)));
    creature.setHealth(10D);
    bench.platform.host().track(creature);
    return creature;
  }

  private void hit(FakeLiving target) {
    bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));
    bench.advance(2);
  }

  /** The damage a hit of 8 by {@code golem} deals to a zombie at {@code x}. */
  private double hitBy(ServantTestRaise.ServantTestMob golem, double x) {
    FakeLiving zombie = creature("zombie", x);
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return bench.adapt.post(new EntityDamageByEntityEvent(zombie, golem, golem, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 8D,
        false, FinalDamage.IDENTITY)).damage();
  }

  private double slow(FakeLiving target) {
    return target.modifiers(Attributes.MOVEMENT_SPEED).stream().mapToDouble(AttributeMod::amount).sum();
  }
}
