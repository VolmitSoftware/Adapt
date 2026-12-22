package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.golemancy.BreakerRules;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Enchanting leading Golemancy, second ability: Golem Tooling writes tool books onto your golems. */
class GolemToolingTest {
  private static final int XP_LEVELS = 20;

  @TempDir
  Path data;

  private SignatureBench bench;
  private GolemRig golems;
  private PlacedBlocks placed;
  private boolean mutated;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillGolemancy.class));
    golems = new GolemRig(bench);
    placed = PlacedBlocks.install();
    bench.player.setLevel(XP_LEVELS);
  }

  @AfterEach
  void stop() {
    placed.uninstall();
    golems.close();
    bench.close();
  }

  @Test
  void fortuneOnABreakerGolemAppliesToNaturalOre() {
    GolemTooling tooling = learn(1);
    TestMob breaker = golems.golem("iron_golem", GolemBody.IRON, 2D, GolemCoreType.BREAKER);

    use(breaker, Moves.book("fortune", 3));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(bench.player.level()).isEqualTo(XP_LEVELS - 3);
    assertThat(tooling.miningBonus(context(breaker), ore(4, false)).fortune()).isEqualTo(3);
  }

  @Test
  void placedOreGetsNoFortune() {
    GolemTooling tooling = learn(1);
    TestMob breaker = golems.golem("iron_golem", GolemBody.IRON, 2D, GolemCoreType.BREAKER);
    use(breaker, Moves.book("fortune", 3));

    assertThat(tooling.miningBonus(context(breaker), ore(4, true))).isEqualTo(BreakerRules.ToolBonus.NONE);
  }

  @Test
  void cropsNeverGetFortune() {
    GolemTooling tooling = learn(1);
    TestMob breaker = golems.golem("iron_golem", GolemBody.IRON, 2D, GolemCoreType.BREAKER);
    use(breaker, Moves.book("fortune", 3));
    bench.world.set(new BlockPos(5, SignatureBench.Y, 0), FakeBlockState.of("wheat").with("age", "7"));
    BlockRef wheat = bench.world.blockAt(5, SignatureBench.Y, 0);

    assertThat(tooling.miningBonus(context(breaker), wheat).fortune()).isZero();
  }

  @Test
  void silkTouchCarriesAnyBlockAndReplacesFortune() {
    GolemTooling tooling = learn(2);
    TestMob breaker = golems.golem("iron_golem", GolemBody.IRON, 2D, GolemCoreType.BREAKER);
    use(breaker, Moves.book("fortune", 3));

    use(breaker, Moves.book("silk_touch", 1));

    BreakerRules.ToolBonus bonus = tooling.miningBonus(context(breaker), ore(4, true));
    assertThat(bonus.silkTouch()).isEqualTo(1);
    assertThat(bonus.fortune()).isZero();
  }

  @Test
  void fireAspectOnAGuardianGolemIgnitesWhatItPunches() {
    learn(1);
    TestMob guard = golems.golem("iron_golem", GolemBody.IRON, 2D, GolemCoreType.GUARDIAN);
    use(guard, Moves.book("fire_aspect", 2));
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    Moves.hit(bench, guard, zombie, 5D);

    assertThat(zombie.fireTicks()).isEqualTo(2 * 4 * 20);
  }

  @Test
  void knockbackThrowsWhatTheGolemPunchesAwayFromIt() {
    learn(1);
    TestMob guard = golems.golem("iron_golem", GolemBody.IRON, 2D, GolemCoreType.GUARDIAN);
    use(guard, Moves.book("knockback", 2));
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    Moves.hit(bench, guard, zombie, 5D);

    assertThat(zombie.velocity().x()).isCloseTo(2 * 0.4D, within(1.0E-9D));
    assertThat(zombie.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void powerOnAFrostGolemAddsDamageToItsSnowballs() {
    learn(1);
    TestMob frost = golems.golem("snow_golem", GolemBody.FROST, 2D);
    use(frost, Moves.book("power", 2));
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    assertThat(Moves.hit(bench, frost, zombie, 2D).damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void thornsHurtWhateverHitsTheGolem() {
    learn(1);
    TestMob guard = golems.golem("iron_golem", GolemBody.IRON, 2D, GolemCoreType.GUARDIAN);
    use(guard, Moves.book("thorns", 3));
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    Moves.hit(bench, zombie, guard, 4D);

    assertThat(zombie.health()).isCloseTo(17D, within(1.0E-9D));
  }

  @Test
  void slotsGrowWithTheLevel() {
    learn(1);
    TestMob guard = golems.golem("iron_golem", GolemBody.IRON, 2D, GolemCoreType.GUARDIAN);
    use(guard, Moves.book("fire_aspect", 1));
    use(guard, Moves.book("knockback", 1));
    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
    assertThat(GolemTooling.level(guard, Id.minecraft("knockback"))).isZero();

    learn(3);
    use(guard, Moves.book("knockback", 1));
    use(guard, Moves.book("thorns", 1));
    assertThat(GolemTooling.level(guard, Id.minecraft("thorns"))).isEqualTo(1);
  }

  @Test
  void aBookWithoutEnoughLevelsOrOnAWrongGolemIsKept() {
    learn(3);
    TestMob guard = golems.golem("iron_golem", GolemBody.IRON, 2D, GolemCoreType.GUARDIAN);
    bench.player.setLevel(2);
    use(guard, Moves.book("fire_aspect", 1));
    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();

    bench.player.setLevel(XP_LEVELS);
    use(guard, Moves.book("fortune", 1));
    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
    assertThat(bench.player.level()).isEqualTo(XP_LEVELS);
  }

  @Test
  void onlyYourOwnGolemsTakeBooks() {
    learn(3);
    TestMob stranger = TestMob.spawn(bench.platform, "iron_golem", 3D, 0D);

    use(stranger, Moves.book("fire_aspect", 1));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
    assertThat(bench.player.level()).isEqualTo(XP_LEVELS);
  }

  private GolemTooling learn(int level) {
    if (mutated) {
      bench.kit.learn("enchanting", "golemancy", AbilitySlot.SECOND, level);
    } else {
      bench.ability("enchanting", "golemancy", AbilitySlot.SECOND, level);
      mutated = true;
    }
    return bench.handler("enchanting", "golemancy", AbilitySlot.SECOND, GolemTooling.class);
  }

  private GolemContext context(TestMob golem) {
    GolemContext context = mock(GolemContext.class);
    when(context.golem()).thenReturn(golem);
    when(context.owner()).thenReturn(bench.player);
    return context;
  }

  private BlockRef ore(int x, boolean player) {
    bench.world.set(x, SignatureBench.Y, 0, "diamond_ore");
    BlockRef block = bench.world.blockAt(x, SignatureBench.Y, 0);
    if (player) {
      XpProvenance.recordPlacement(block, bench.player);
    }
    return block;
  }

  private void use(TestMob target, ItemRef book) {
    bench.player.inventory().setMainHand(book);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, target, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }
}
