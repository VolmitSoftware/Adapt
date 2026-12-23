package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.herbalism.HerbalismCueSpy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Hunter, third ability: Next Quarry turns each natural kill into charges, speed and a new mark. */
class NextQuarryTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner sky;
  private Slipstream stream;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillHunter.class));
    bench.player.setOnGround(false);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNaturalKillRefillsTheChargesAndTheSlide() {
    learn(1);
    spendSlide();
    AgilityMob zombie = hostile(0.5D, 3.5D);

    kill(zombie);

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1));
    assertThat(slideReady()).isTrue();
  }

  @Test
  void theKillHoldsTopSpeedForTheLevelTime() {
    learn(1);
    kill(hostile(0.5D, 3.5D));
    assertThat(filledUntil() - System.currentTimeMillis()).isBetween(2_000L, 3_000L);

    sky.charges.put(bench.player.uuid(), 0);
    bench.kit.learn("agility", "hunter", AbilitySlot.THIRD, 3);
    kill(hostile(0.5D, 3.5D));
    assertThat(filledUntil() - System.currentTimeMillis()).isBetween(4_000L, 5_000L);
  }

  @Test
  void aKillInASprintKeepsTheRunAtTopSpeed() {
    learn(1);
    bench.player.setSprinting(true);
    bench.adapt.post(new PlayerMoveEvent(bench.player, bench.player.location(), bench.player.location()));

    kill(hostile(0.5D, 3.5D));
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerMoveEvent(bench.player, bench.player.location(), bench.player.location()));

    assertThat(stream.atFullSpeed(bench.player)).isTrue();
  }

  @Test
  void theHornCueStaysLongEnoughToRead() {
    learn(1);
    AtomicBoolean ended = new AtomicBoolean();
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      cues.attachWith(new FxAttach() {
        @Override
        public void update(FxArgs args) {
        }

        @Override
        public void end() {
          ended.set(true);
        }

        @Override
        public boolean active() {
          return !ended.get();
        }
      });

      kill(hostile(0.5D, 3.5D));

      assertThat(cues.sent("agility/next_quarry")).isTrue();
      bench.advance(12);
      assertThat(ended).isFalse();
      bench.advance(8);
      assertThat(ended).isTrue();
    }
  }

  @Test
  void aSpawnerKillGivesNothing() {
    learn(3);
    spendSlide();
    AgilityMob farmed = hostile(0.5D, 3.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    kill(farmed);

    assertThat(sky.charges.get(bench.player.uuid())).isZero();
    assertThat(slideReady()).isFalse();
    assertThat(filledUntil()).isZero();
  }

  @Test
  void theNearestHostileWithinSixteenBlocksBecomesTheQuarry() {
    learn(1);
    bench.kit.learn("agility", "hunter", AbilitySlot.FIRST, 1);
    AgilityMob dead = hostile(0.5D, 3.5D);
    AgilityMob far = hostile(0.5D, 12.5D);
    AgilityMob near = hostile(4.5D, 4.5D);
    hostile(0.5D, 30.5D);

    kill(dead);

    assertThat(chase().quarry(bench.player)).isSameAs(near);
    assertThat(chase().quarry(bench.player)).isNotSameAs(far);
  }

  @Test
  void nothingWithinSixteenBlocksLeavesTheOldMarkAlone() {
    learn(1);
    bench.kit.learn("agility", "hunter", AbilitySlot.FIRST, 1);
    AgilityMob dead = hostile(0.5D, 3.5D);
    hostile(0.5D, 30.5D);

    kill(dead);

    assertThat(chase().quarry(bench.player)).isNull();
    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1));
  }

  @Test
  void aPassiveAnimalIsNotMarkedAsTheNextQuarry() {
    learn(1);
    bench.kit.learn("agility", "hunter", AbilitySlot.FIRST, 1);
    AgilityMob dead = hostile(0.5D, 3.5D);
    AgilityMob.at(bench, "cow", 2.5D, 2.5D);

    kill(dead);

    assertThat(chase().quarry(bench.player)).isNull();
  }

  private AgilityMob hostile(double x, double z) {
    AgilityMob mob = AgilityMob.at(bench, "zombie", x, z);
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return mob;
  }

  private void kill(AgilityMob victim) {
    victim.setDead(true);
    bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
  }

  private void spendSlide() {
    ((Cooldowns) CraftingGear.field(stream, "slideCooldown")).mark(bench.player.uuid(), 60_000L);
  }

  private boolean slideReady() {
    return ((Cooldowns) CraftingGear.field(stream, "slideCooldown")).isReady(bench.player.uuid(), 60_000L);
  }

  private long filledUntil() {
    Long until = (Long) ((Map<?, ?>) CraftingGear.field(stream, "filledUntil")).get(bench.player.uuid());
    return until == null ? 0L : until;
  }

  private RunItDown chase() {
    return bench.handler("agility", "hunter", AbilitySlot.FIRST, RunItDown.class);
  }

  private void learn(int level) {
    bench.ability("agility", "hunter", AbilitySlot.THIRD, level);
    sky = bench.upgrade("agility", Skyrunner.class, 1);
    stream = AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    sky.charges.put(bench.player.uuid(), 0);
  }
}
