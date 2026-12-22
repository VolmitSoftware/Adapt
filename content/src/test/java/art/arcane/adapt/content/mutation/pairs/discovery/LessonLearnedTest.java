package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Blocking, third ability: Lesson Learned cancels the saved hit and pays with the shield. */
class LessonLearnedTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBlocking.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(30);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveWithAShieldInHandCancelsTheHitAndWearsTheShieldInsteadOfTheLevels() {
    learn(1);
    bench.player.holding(FakeItem.tool("shield", 336));
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "lesson_learned");

    EntityDamageEvent hit = nearlyFatal();

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.level()).isEqualTo(30);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(40);
    assertThat(cues).hasSize(1);
  }

  @Test
  void theOffHandShieldPaysToo() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));

    EntityDamageEvent hit = nearlyFatal();

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(40);
  }

  @Test
  void theTopLevelWearsTheShieldLess() {
    learn(3);
    bench.player.holding(FakeItem.tool("shield", 336));

    nearlyFatal();

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(20);
  }

  @Test
  void withoutAShieldTheSaveTakesLevelsAndOnlyReducesTheHit() {
    learn(3);

    EntityDamageEvent hit = nearlyFatal();

    assertThat(hit.isCancelled()).isFalse();
    assertThat(hit.damage()).isLessThan(15D);
    assertThat(bench.player.level()).isLessThan(30);
  }

  @Test
  void aShieldTooWornToPayFallsBackToTheNormalSave() {
    learn(1);
    FakeItem shield = FakeItem.tool("shield", 336);
    shield.setDamage(336 - 40);
    bench.player.holding(shield);

    EntityDamageEvent hit = nearlyFatal();

    assertThat(hit.isCancelled()).isFalse();
    assertThat(bench.player.level()).isLessThan(30);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(336 - 40);
  }

  @Test
  void aFallStillUsesTheNormalSave() {
    learn(1);
    bench.player.holding(FakeItem.tool("shield", 336));

    EntityDamageEvent hit = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 15D,
        FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isFalse();
    assertThat(bench.player.level()).isLessThan(30);
    assertThat(bench.player.inventory().mainHand().damage()).isZero();
  }

  @Test
  void aSecondSaveInsideTheCancelCooldownPaysInLevels() {
    learn(1);
    bench.player.holding(FakeItem.tool("shield", 336));
    nearlyFatal();

    bench.advance(20 * 20);
    saveReady();
    EntityDamageEvent second = nearlyFatal();

    assertThat(second.isCancelled()).isFalse();
    assertThat(bench.player.level()).isLessThan(30);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(40);
  }

  @Test
  void theCancelCooldownShortensWithTheLevel() {
    learn(1);
    LessonLearned first = bench.handler("discovery", "blocking", AbilitySlot.THIRD, LessonLearned.class);

    assertThat(first.cooldownMillis(1)).isEqualTo(30_000L);
    assertThat(first.cooldownMillis(3)).isEqualTo(20_000L);
  }

  @Test
  void theNextBlockAfterASaveIsAPerfectGuard() {
    learn(1);
    bench.player.holding(FakeItem.tool("shield", 336));
    nearlyFatal();
    bench.player.setBlocking(true);
    List<AdaptEffectEvent> parries = parryCues();

    EntityDamageByEntityEvent strike = struck();

    assertThat(strike.isCancelled()).isTrue();
    assertThat(parries).hasSize(1);
    assertThat(struck().isCancelled()).isFalse();
  }

  @Test
  void aHitWithTheShieldDownIsNotGuarded() {
    learn(1);
    bench.player.holding(FakeItem.tool("shield", 336));
    nearlyFatal();

    assertThat(struck().isCancelled()).isFalse();
  }

  @Test
  void theGuardWindowRunsOut() {
    learn(1);
    bench.handler("discovery", "blocking", AbilitySlot.THIRD, LessonLearned.class).getConfig().guardWindowMillis = -1L;
    bench.player.holding(FakeItem.tool("shield", 336));
    nearlyFatal();
    bench.player.setBlocking(true);

    assertThat(struck().isCancelled()).isFalse();
  }

  @Test
  void aPlayerWhoHasNotLearnedItPaysInLevels() {
    bench.kit.mutate("discovery", "blocking");
    bench.player.holding(FakeItem.tool("shield", 336));

    EntityDamageEvent hit = nearlyFatal();

    assertThat(hit.isCancelled()).isFalse();
    assertThat(bench.player.level()).isLessThan(30);
    assertThat(bench.player.inventory().mainHand().damage()).isZero();
  }

  private void learn(int level) {
    bench.ability("discovery", "blocking", AbilitySlot.THIRD, level);
    assertThat(bench.handler("discovery", "blocking", AbilitySlot.THIRD, LessonLearned.class)).isNotNull();
  }

  private EntityDamageByEntityEvent struck() {
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 0.5D, 2.5D);
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  private List<AdaptEffectEvent> parryCues() {
    List<AdaptEffectEvent> cues = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && Id.adapt("blocking/parry").equals(event.cue())) {
        cues.add(event);
      }
    });
    return cues;
  }

  private void saveReady() {
    DiscoveryXpResist resist = bench.registry.getAdaptation(DiscoveryXpResist.ID) instanceof DiscoveryXpResist found ? found : null;
    assertThat(resist).isNotNull();
    resist.clearCooldown(bench.player.uuid());
  }

  private EntityDamageEvent nearlyFatal() {
    return DiscoveryBench.nearlyFatal(bench);
  }
}
