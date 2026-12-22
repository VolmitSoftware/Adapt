package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Nether, second ability: servants raised in the Nether wear a wither skull and leave Wither with every hit. */
class WitherServantsTest {
  private static final Id SKULL = Id.minecraft("wither_skeleton_skull");
  private static final Id WITHER = Id.minecraft("wither");

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillNether.class));
    servants = new ServantBench(bench);
  }

  @Test
  void theStatsShowTheCooldownBetweenCrowns() {
    WitherServants wither = (WitherServants) bench.ability("tragoul", "nether", AbilitySlot.SECOND, 3).getSignature();
    StatLines lines = new StatLines();

    wither.addSignatureStats(3, lines);

    assertThat(lines.lines()).hasSize(2);
    assertThat(lines.lines().get(1)).contains("15").contains("Cooldown");
  }

  @Test
  void aServantRaisedInTheNetherLeavesTwoSecondsOfWitherAtTheFirstLevel() {
    bench.ability("tragoul", "nether", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "nether", AbilitySlot.SECOND, WitherServants.class)).isNotNull();
    bench.world.environment(Environment.NETHER, 0L);
    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.empty());
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    strike(servant, zombie);

    assertThat(servant.equipment(EquipmentSlot.HEAD).type()).isEqualTo(SKULL);
    assertThat(servant.equipmentDropChance(EquipmentSlot.HEAD)).isZero();
    assertThat(zombie.effect(WITHER).durationTicks()).isEqualTo(40);
  }

  @Test
  void theTopLevelWithersForFourSeconds() {
    bench.ability("tragoul", "nether", AbilitySlot.SECOND, 3);
    bench.world.environment(Environment.NETHER, 0L);
    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.empty());
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    strike(servant, zombie);

    assertThat(zombie.effect(WITHER).durationTicks()).isEqualTo(80);
  }

  @Test
  void aServantRaisedInTheOverworldDoesNotWitherEvenWithASkull() {
    bench.ability("tragoul", "nether", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise(new FakeItem(SKULL, 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    strike(servant, zombie);

    assertThat(servant.equipment(EquipmentSlot.HEAD).isEmpty()).isTrue();
    assertThat(zombie.hasEffect(WITHER)).isFalse();
  }

  @Test
  void aSkullInTheOffHandIsNotSpent() {
    bench.ability("tragoul", "nether", AbilitySlot.SECOND, 1);
    bench.world.environment(Environment.NETHER, 0L);

    servants.raise(new FakeItem(SKULL, 1));

    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @Test
  void aSecondRaiseInsideTheCooldownStaysPlain() {
    bench.ability("tragoul", "nether", AbilitySlot.SECOND, 1);
    WitherServants wither = bench.handler("tragoul", "nether", AbilitySlot.SECOND, WitherServants.class);
    bench.world.environment(Environment.NETHER, 0L);

    servants.raise(FakeItem.empty());
    ServantTestRaise.ServantTestMob second = servants.raise(FakeItem.empty());

    assertThat(bench.ready(wither)).isFalse();
    assertThat(wither.cooldownMillis(1)).isEqualTo(30_000L);
    assertThat(wither.cooldownMillis(3)).isEqualTo(15_000L);
    assertThat(second.equipment(EquipmentSlot.HEAD).isEmpty()).isTrue();
  }

  private void strike(ServantTestRaise.ServantTestMob servant, FakeLiving victim) {
    bench.adapt.post(new EntityDamageByEntityEvent(victim, servant, servant, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
