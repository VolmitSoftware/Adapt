package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Agility, third ability: Slipped Blow dodges a melee blow right after a move and answers with a crit. */
class SlippedBlowTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DuelMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillAgility.class));
    zombie = DuelMob.monster(bench.world, 0.5D, 2.5D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashJustBeforeTheBlowMakesItMissAtTheFirstLevel() throws InterruptedException {
    learn(1);
    assertThat(bench.handler("swords", "agility", AbilitySlot.THIRD, SlippedBlow.class)).isNotNull();
    dash();
    Thread.sleep(250L);

    assertThat(struck(zombie).isCancelled()).isTrue();
  }

  @Test
  void aMoveHalfASecondBeforeTheBlowDodgesNothing() throws InterruptedException {
    learn(1);
    dash();
    Thread.sleep(500L);

    assertThat(struck(zombie).isCancelled()).isFalse();
  }

  @Test
  void theCooldownBlocksASecondDodge() {
    learn(1);
    dash();
    assertThat(struck(zombie).isCancelled()).isTrue();

    assertThat(struck(zombie).isCancelled()).isFalse();
  }

  @Test
  void theNextSwordHitOnTheAttackerIsACriticalWithThirtyPercentMoreOnce() {
    learn(1);
    dash();
    struck(zombie);

    EntityDamageByEntityEvent answer = bench.kit.hit(bench.player, zombie, 10D, false);
    EntityDamageByEntityEvent next = bench.kit.hit(bench.player, zombie, 10D, false);

    assertThat(answer.damage()).isCloseTo(13D, within(1.0E-9D));
    assertThat(next.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theTopLevelAnswersWithSixtyPercentMore() {
    learn(3);
    dash();
    struck(zombie);

    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isCloseTo(16D, within(1.0E-9D));
  }

  @Test
  void theAnswerOnlyCountsAgainstTheAttackerItDodged() {
    learn(1);
    DuelMob other = DuelMob.monster(bench.world, 2.5D, 0.5D);
    dash();
    struck(zombie);

    assertThat(bench.kit.hit(bench.player, other, 10D, false).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theAnswerExpiresAfterItsWindow() throws InterruptedException {
    learn(1);
    bench.handler("swords", "agility", AbilitySlot.THIRD, SlippedBlow.class).getConfig().critWindowMillis = 100L;
    dash();
    struck(zombie);
    Thread.sleep(150L);

    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void projectilesAreNeverDodged() {
    learn(3);
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), zombie.location());
    arrow.setShooter(zombie);
    dash();

    EntityDamageByEntityEvent shot = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, zombie,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));

    assertThat(shot.isCancelled()).isFalse();
  }

  @Test
  void withoutASwordInHandTheBlowLands() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    dash();

    assertThat(struck(zombie).isCancelled()).isFalse();
  }

  private EntityDamageByEntityEvent struck(EntityRef attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  private void learn(int level) {
    bench.ability("swords", "agility", AbilitySlot.THIRD, level);
    learnAgility(Skyrunner.class);
  }

  private <A extends Adaptation<?>> void learnAgility(Class<A> type) {
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(bench.registry.getSkill("agility"))) {
      if (type.isInstance(adaptation)) {
        bench.profile.getData().getSkillLine("agility").setAdaptation(adaptation, 1);
        return;
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName() + " in agility");
  }

  private void dash() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    move();
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }
}
