package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.GolemFrostFrame;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Herbalism leading Golemancy, third ability: Straw Frame builds straw golems from hay outside the binding cap. */
class StrawFrameTest {
  private static final Id SNOW_GOLEM = Id.minecraft("snow_golem");
  private static final Id PUMPKIN = Id.minecraft("carved_pumpkin");

  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean mutated;
  private GranaryGolems golems;
  private StrawFrame frame;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillGolemancy.class));
    golems = new GranaryGolems(bench);
    bench.world.spawns(SNOW_GOLEM, (Loc at) -> {
      FakeMob golem = new FakeMob(SNOW_GOLEM, at) {
        @Override
        public double maxHealth() {
          return 40D;
        }
      };
      golem.setAttributeBase(Attributes.MAX_HEALTH, 40D);
      return golem;
    });
    when(golems.registry.bindBlock(any(PlayerRef.class), any(MobRef.class), any(GolemBody.class), any(GolemCoreType.class)))
        .thenReturn(Optional.empty());
    when(golems.registry.bind(any(PlayerRef.class), any(MobRef.class), any(GolemBody.class), any(GolemCoreType.class)))
        .thenAnswer(invocation -> golems.adopt(bench.player.uuid(), invocation.getArgument(1), GolemBody.FROST, null));
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void aPumpkinOnTwoHayBalesRisesAsABoundStrawGolem() {
    learn(1);

    build(0);

    assertThat(golems.golems).singleElement().satisfies((GolemHandle golem) -> {
      assertThat(golem.entity().type()).isEqualTo(SNOW_GOLEM);
      assertThat(StrawFrame.strawLevel(golem.entity())).isEqualTo(1);
    });
    for (int y = 0; y < 3; y++) {
      assertThat(bench.world.blockAt(0, SignatureBench.Y + y, 0).type()).isEqualTo(Id.minecraft("air"));
    }
  }

  @Test
  void aSnowStackOrALoneBaleBuildsNothing() {
    learn(3);
    bench.world.set(new BlockPos(0, SignatureBench.Y, 0), FakeBlockState.of("snow_block"));
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 0), FakeBlockState.of("hay_block"));

    place(0);

    assertThat(golems.golems).isEmpty();
  }

  @Test
  void theExtraCountCapsStrawGolemsAndLevelsRaiseIt() {
    learn(1);
    for (int x = 0; x < 3; x++) {
      build(x * 3);
    }
    assertThat(golems.golems).hasSize(2);

    learn(2);
    build(12);
    assertThat(golems.golems).hasSize(3);
  }

  @Test
  void strawGolemsSkipTheBindingCapButTheHardCapStillCounts() {
    learn(1);
    build(0);
    build(3);
    FakeMob iron = golems.golem(bench.player.uuid(), 9D, null);
    GolemHandle ironHandle = golems.golems.get(2);

    assertThat(golems.golems.subList(0, 2)).allSatisfy((GolemHandle golem) ->
        assertThat(frame.exempt(bench.player, golem)).isEqualTo(1));
    assertThat(frame.exempt(bench.player, ironHandle)).isZero();
    assertThat(iron.type()).isEqualTo(GolemBody.IRON.entityType());

    when(golems.registry.bindBlock(any(PlayerRef.class), any(MobRef.class), any(GolemBody.class), any(GolemCoreType.class)))
        .thenReturn(Optional.of(GolemRegistry.BindBlock.PLAYER_CAP));
    learn(3);
    build(12);
    assertThat(golems.golems).hasSize(3);
    assertThat(bench.world.blockAt(12, SignatureBench.Y + 2, 0).type()).isEqualTo(PUMPKIN);
  }

  @Test
  void strawGolemsNeverThrowSnowballsOrMeltAndBurnThreeTimesOver() {
    learn(1);
    build(0);
    MobRef golem = golems.golems.get(0).entity();

    GolemFrostFrame.Variant straw = GolemFrostFrame.variantOf(golem).orElseThrow();
    assertThat(straw.ranged()).isFalse();
    assertThat(straw.heatImmune()).isTrue();
    assertThat(damage(golem, DamageCause.MELTING, 1D).isCancelled()).isTrue();
    assertThat(damage(golem, DamageCause.DROWNING, 1D).isCancelled()).isTrue();
    assertThat(damage(golem, DamageCause.FIRE_TICK, 2D).damage()).isCloseTo(6D, within(1.0E-6D));
  }

  @Test
  void healthAndMeleeFollowTheBuildLevel() {
    learn(1);
    build(0);
    learn(3);
    build(3);

    GolemFrostFrame.Variant low = GolemFrostFrame.variantOf(golems.golems.get(0).entity()).orElseThrow();
    GolemFrostFrame.Variant high = GolemFrostFrame.variantOf(golems.golems.get(1).entity()).orElseThrow();
    assertThat(low.health(0)).isEqualTo(40D);
    assertThat(low.melee(0)).isEqualTo(6D);
    assertThat(high.health(0)).isEqualTo(80D);
    assertThat(high.melee(0)).isEqualTo(10D);
  }

  @Test
  void aDeadStrawGolemDropsItsTwoHayBalesOnly() {
    learn(1);
    build(0);
    MobRef golem = golems.golems.get(0).entity();
    List<ItemRef> snowballs = List.of(new FakeItem(Id.minecraft("snowball"), 7));

    EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(golem, null, null, null, DamageCause.ENTITY_ATTACK,
        snowballs, 0));

    assertThat(death.drops()).singleElement().satisfies((ItemRef item) -> {
      assertThat(item.type()).isEqualTo(StrawFrame.HAY);
      assertThat(item.amount()).isEqualTo(2);
    });
  }

  @Test
  void strawGolemsTakeWorkerCoresOnly() {
    learn(1);
    build(0);
    MobRef golem = golems.golems.get(0).entity();

    assertThat(GolemFrostFrame.allowsCore(golem, GolemCoreType.HARVESTER)).isTrue();
    assertThat(GolemFrostFrame.allowsCore(golem, GolemCoreType.GATHERER)).isTrue();
    assertThat(GolemFrostFrame.allowsCore(golem, GolemCoreType.RANCHER)).isTrue();
    assertThat(GolemFrostFrame.allowsCore(golem, GolemCoreType.GUARDIAN)).isFalse();
  }

  @Test
  void strawGolemsHealOnLivingGroundOnly() {
    learn(1);
    build(0);
    build(3);
    FakeMob grass = (FakeMob) golems.golems.get(0).entity();
    FakeMob stone = (FakeMob) golems.golems.get(1).entity();
    grass.setHealth(30D);
    stone.setHealth(30D);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("grass_block"));
    bench.world.set(new BlockPos(3, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));

    frame.tend(bench.player);

    assertThat(grass.health()).isCloseTo(31D, within(1.0E-6D));
    assertThat(stone.health()).isCloseTo(30D, within(1.0E-6D));
  }

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("herbalism", "golemancy", AbilitySlot.THIRD, level);
    } else {
      bench.ability("herbalism", "golemancy", AbilitySlot.THIRD, level);
      mutated = true;
    }
    bench.upgrade("golemancy", Forgemaster.class, 1);
    frame = bench.handler("herbalism", "golemancy", AbilitySlot.THIRD, StrawFrame.class);
  }

  private void build(int x) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of("hay_block"));
    bench.world.set(new BlockPos(x, SignatureBench.Y + 1, 0), FakeBlockState.of("hay_block"));
    place(x);
    bench.advance(1);
  }

  private void place(int x) {
    bench.world.set(new BlockPos(x, SignatureBench.Y + 2, 0), FakeBlockState.of("carved_pumpkin"));
    BlockRef head = bench.world.blockAt(x, SignatureBench.Y + 2, 0);
    bench.adapt.post(new BlockPlaceEvent(bench.player, head, FakeBlockState.of("air"), head.relative(0, -1, 0),
        new FakeItem(PUMPKIN, 1), Hand.MAIN_HAND));
  }

  private EntityDamageEvent damage(EntityRef golem, DamageCause cause, double amount) {
    return bench.adapt.post(new EntityDamageEvent(golem, cause, Id.minecraft("generic"), amount, (double base) -> base));
  }
}
