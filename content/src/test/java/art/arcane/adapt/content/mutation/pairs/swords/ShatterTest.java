package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Pickaxe, third ability: Shatter stuns on a critical hit, hits harder with Efficiency and breaks rock behind. */
class ShatterTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean mutated;
  private FakeItem pickaxe;
  private FakeLiving zombie;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillPickaxes.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    pickaxe = FakeItem.tool("iron_pickaxe", 250);
    bench.player.inventory().setItem(1, pickaxe);
    zombie = Kills.zombie(bench, 0.5D, 2.5D);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    bench.close();
  }

  @Test
  void aCriticalHitStunsAndAddsTheLevelBonus() {
    learn(1);

    EntityDamageByEntityEvent hit = crit(zombie, 10D);

    assertThat(hit.damage()).isCloseTo(10D * 1.4D, within(1.0E-6D));
    assertThat(Roots.rooted(zombie)).isTrue();
    assertThat(zombie.hasEffect(SLOWNESS)).isTrue();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(4);
  }

  @Test
  void aLevelChangeScalesTheBonus() {
    learn(1);
    double first = crit(zombie, 10D).damage();
    clock.advance(6_000L);
    learn(3);

    double top = crit(zombie, 10D).damage();

    assertThat(first).isCloseTo(14D, within(1.0E-6D));
    assertThat(top).isCloseTo(18D, within(1.0E-6D));
  }

  @Test
  void pickaxeEfficiencyAddsATenthEach() {
    learn(1);
    pickaxe.enchant("efficiency", 5);

    assertThat(crit(zombie, 10D).damage()).isCloseTo(10D * (1D + 0.4D + 0.5D), within(1.0E-6D));
  }

  @Test
  void aCriticalStunsWithNoWallBehind() {
    learn(1);

    crit(zombie, 10D);

    assertThat(Roots.rooted(zombie)).isTrue();
  }

  @Test
  void aPlainHitDoesNothing() {
    learn(1);

    EntityDamageByEntityEvent hit = bench.kit.hit(bench.player, zombie, 10D, false);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void aPlayerIsOnlySlowedForAShortWhile() {
    learn(1);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D)));

    EntityDamageByEntityEvent hit = crit(rival, 10D);

    assertThat(Roots.rooted(rival)).isFalse();
    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(hit.damage()).isGreaterThan(10D);
  }

  @Test
  void aSecondCriticalOnTheSameCreatureWaitsFiveSeconds() {
    learn(1);
    crit(zombie, 10D);

    assertThat(crit(zombie, 10D).damage()).isEqualTo(10D);

    clock.advance(5_001L);

    assertThat(crit(zombie, 10D).damage()).isCloseTo(14D, within(1.0E-6D));
  }

  @Test
  void naturalStoneBehindTheCreatureBreaks() {
    learn(1);
    bench.world.set(0, 61, 4, "stone");
    bench.world.set(0, 62, 4, "stone");

    crit(zombie, 10D);

    assertThat(bench.world.blockAt(0, 61, 4).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 62, 4).isAir()).isTrue();
    assertThat(pickaxe.damage()).isEqualTo(2);
  }

  @Test
  void aPlacedBlockBehindTheCreatureStays() {
    learn(1);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    bench.world.set(0, 61, 4, "stone");
    XpProvenance.recordPlacement(bench.world.blockAt(0, 61, 4), bench.player);

    crit(zombie, 10D);

    assertThat(bench.world.blockAt(0, 61, 4).isAir()).isFalse();
    assertThat(pickaxe.damage()).isZero();
  }

  @Test
  void obsidianBehindTheCreatureStays() {
    learn(1);
    bench.world.set(0, 61, 4, "obsidian");

    crit(zombie, 10D);

    assertThat(bench.world.blockAt(0, 61, 4).isAir()).isFalse();
  }

  @Test
  void aFarmedCreatureIsStillStunnedAndNoWallMeansNoBreak() {
    learn(1);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);

    EntityDamageByEntityEvent hit = crit(zombie, 10D);

    assertThat(hit.damage()).isCloseTo(14D, within(1.0E-6D));
    assertThat(pickaxe.damage()).isZero();
  }

  private EntityDamageByEntityEvent crit(FakeLiving target, double damage) {
    EntityDamageByEntityEvent hit = bench.kit.hit(bench.player, target, damage, true);
    assertThat(CritMarks.isCritical(hit)).isTrue();
    return hit;
  }

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("swords", "pickaxe", AbilitySlot.THIRD, level);
    } else {
      bench.ability("swords", "pickaxe", AbilitySlot.THIRD, level);
      mutated = true;
    }
    assertThat(bench.handler("swords", "pickaxe", AbilitySlot.THIRD, Shatter.class)).isNotNull();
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
