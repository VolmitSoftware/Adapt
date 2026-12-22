package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.TemporaryGolem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.testkit.FakeLiving;
import org.mockito.Mockito;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ClaySentinelTest {
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");

  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<ClayMob> raised = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillGolemancy.class));
    bench.player.holding(Ground.shovel());
    bench.world.spawns(IRON_GOLEM, (Loc at) -> {
      ClayMob body = new ClayMob(IRON_GOLEM, at);
      raised.add(body);
      return body;
    });
    for (int x = -4; x <= 6; x++) {
      for (int z = -4; z <= 6; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    TemporaryGolem.clear();
    bench.close();
  }

  private ClaySentinel learn(int level) {
    Ground.setUp(bench, "golemancy", AbilitySlot.THIRD, level, Map.of());
    return bench.handler("excavation", "golemancy", AbilitySlot.THIRD, ClaySentinel.class);
  }

  private void soil(int amount) {
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("dirt"), amount));
  }

  private int dirt() {
    return bench.count(Id.minecraft("dirt"));
  }

  private PlayerSwapHandItemsEvent press() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }

  @Test
  void theSpadeKeyRaisesASentinelForThirtyTwoSoil() {
    learn(1);
    soil(40);

    PlayerSwapHandItemsEvent event = press();

    assertThat(event.isCancelled()).isTrue();
    assertThat(raised).hasSize(1);
    assertThat(TemporaryGolem.is(raised.get(0))).isTrue();
    assertThat(dirt()).isEqualTo(8);
  }

  @Test
  void withoutEnoughSoilNothingRisesAndNothingIsSpent() {
    learn(1);
    soil(31);

    press();

    assertThat(raised).isEmpty();
    assertThat(dirt()).isEqualTo(31);
  }

  @Test
  void aSneakingPressOrNoShovelDoesNothing() {
    learn(1);
    soil(64);
    bench.player.setSneaking(true);
    press();
    bench.player.setSneaking(false);
    bench.player.holding(FakeItem.of("stick"));
    press();

    assertThat(raised).isEmpty();
    assertThat(dirt()).isEqualTo(64);
  }

  @Test
  void onlyOneStandsAtATime() {
    learn(1);
    soil(96);

    press();
    press();

    assertThat(raised).hasSize(1);
    assertThat(dirt()).isEqualTo(64);
  }

  private void raisedAt(int level, double health, double attack) {
    learn(level);
    soil(32);
    press();

    assertThat(raised).hasSize(1);
    assertThat(raised.get(0).attributeBase(Attributes.MAX_HEALTH)).isCloseTo(health, within(1.0E-9D));
    assertThat(raised.get(0).attributeBase(Attributes.ATTACK_DAMAGE)).isCloseTo(attack, within(1.0E-9D));
  }

  @Test
  void levelOneRaisesFortyHealthAndSevenAttack() {
    raisedAt(1, 40D, 7D);
  }

  @Test
  void levelTwoRaisesSixtyHealthAndTenAttack() {
    raisedAt(2, 60D, 10D);
  }

  @Test
  void levelThreeRaisesEightyHealthAndThirteenAttack() {
    raisedAt(3, 80D, 13D);
  }

  @Test
  void leavingTheServerRemovesIt() {
    learn(1);
    soil(32);
    press();

    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(raised.get(0).isValid()).isFalse();
  }

  @Test
  void theCooldownStartsWhenItCrumblesNotWhenItRises() {
    learn(1);
    soil(96);
    press();
    bench.advance(2000);
    press();
    assertThat(raised).as("still standing, so no second").hasSize(1);

    raised.get(0).remove();
    bench.advance(30);
    press();
    assertThat(raised).as("cooldown runs from the crumble").hasSize(1);
    assertThat(dirt()).isEqualTo(64);
  }

  @Test
  void aSecondOneRisesOnceTheCooldownHasPassed() {
    ClaySentinel sentinel = learn(3);
    Ground.configure(sentinel, "cooldownMillisByLevel", new long[]{1L, 1L, 1L});
    soil(96);
    press();
    raised.get(0).remove();
    bench.advance(30);
    sleep(20L);

    press();

    assertThat(raised).hasSize(2);
  }

  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  @Test
  void itDropsNothing() {
    learn(1);
    soil(32);
    press();

    assertThat(TemporaryGolem.is(raised.get(0))).isTrue();
    assertThat(bench.world.items()).isEmpty();
  }

  /** An iron golem body the tests can read, with the goal list the temporary golem fills. */
  private static final class ClayMob extends FakeLiving implements MobRef {
    private final MobGoalsRef goals = Mockito.mock(MobGoalsRef.class);
    private LivingRef target;
    private Loc pathedTo;

    ClayMob(Id type, Loc at) {
      super(type, at);
    }

  @Override
  public LivingRef target() {
    return target;
  }

  @Override
  public void setTarget(LivingRef target) {
    this.target = target;
  }

  @Override
  public boolean isAware() {
    return true;
  }

  @Override
  public void setAware(boolean aware) {
  }

  @Override
  public boolean pathTo(Loc destination, double speed) {
    pathedTo = destination;
    return true;
  }

  @Override
  public boolean hasPath() {
    return pathedTo != null;
  }

  @Override
  public void stopPathing() {
    pathedTo = null;
  }

  @Override
  public void lookAt(Loc target) {
  }

  @Override
  public boolean rangedAttack(LivingRef target) {
    return false;
  }

  @Override
  public boolean isPlayerCreated() {
    return false;
  }

  @Override
  public void setPlayerCreated(boolean created) {
  }

  @Override
  public int weatheringStage() {
    return 0;
  }

  @Override
  public boolean isWaxed() {
    return false;
  }

  @Override
  public void setWeathering(int stage, boolean waxed) {
  }

  @Override
  public CopperGolemState copperGolemState() {
    return CopperGolemState.IDLE;
  }

  @Override
  public void setCopperGolemState(CopperGolemState state) {
  }

  @Override
  public void setBurnsInDaylight(boolean burns) {
  }

  @Override
  public MobGoalsRef goals() {
    return goals;
  }
}
}
