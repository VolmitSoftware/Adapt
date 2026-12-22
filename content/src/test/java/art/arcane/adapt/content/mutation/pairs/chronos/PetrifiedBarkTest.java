package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.mutation.engine.MutationEngine;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Axes, third ability: Petrified Bark turns crowd cleaves into absorption and held-back blows. */
class PetrifiedBarkTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAxes.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aThreeTargetCleaveGrantsHearts() {
    arm(1);
    List<FakeLiving> pack = pack(3);

    cleave(pack.get(0));

    assertThat(bench.player.absorption()).isEqualTo(4D);
  }

  @Test
  void theTopLevelGrantsMore() {
    arm(3);
    List<FakeLiving> pack = pack(3);

    cleave(pack.get(0));

    assertThat(bench.player.absorption()).isEqualTo(8D);
  }

  @Test
  void twoTargetsGrantNothing() {
    arm(3);
    List<FakeLiving> pack = pack(2);

    cleave(pack.get(0));

    assertThat(bench.player.absorption()).isZero();
  }

  @Test
  void heartsCapAtTheLevelMax() throws ReflectiveOperationException {
    arm(1);
    List<FakeLiving> pack = pack(3);

    cleave(pack.get(0));
    endCooldown();
    pass(20);
    cleave(pack.get(0));
    endCooldown();
    pass(20);
    cleave(pack.get(0));

    assertThat(bench.player.absorption()).isEqualTo(8D);
  }

  @Test
  void theInternalCooldownHolds() {
    arm(1);
    List<FakeLiving> pack = pack(3);

    cleave(pack.get(0));
    pass(20);
    cleave(pack.get(0));

    assertThat(bench.player.absorption()).isEqualTo(4D);
  }

  @Test
  void farmedMobsDoNotCount() {
    arm(1);
    List<FakeLiving> pack = pack(3);
    MobOrigin.record(pack.get(2), CreatureSpawnEvent.Reason.SPAWNER);

    cleave(pack.get(0));

    assertThat(bench.player.absorption()).isZero();
  }

  @Test
  void theBarkFadesSixSecondsAfterTheLastGrant() {
    arm(1);
    List<FakeLiving> pack = pack(3);

    cleave(pack.get(0));
    pass(100);
    double held = bench.player.absorption();
    pass(30);

    assertThat(held).isEqualTo(4D);
    assertThat(bench.player.absorption()).isZero();
  }

  @Test
  void aCleavedCreaturesNextAttackIsHeldBack() {
    arm(1);
    List<FakeLiving> pack = pack(3);
    FakeLiving bystander = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 0.5D);

    cleave(pack.get(0));
    boolean first = bite(pack.get(1)).isCancelled();
    pass(10);
    boolean second = bite(pack.get(1)).isCancelled();
    pass(25);
    boolean later = bite(pack.get(1)).isCancelled();
    boolean other = bite(bystander).isCancelled();

    assertThat(first).isTrue();
    assertThat(second).isTrue();
    assertThat(later).isFalse();
    assertThat(other).isFalse();
  }

  private void arm(int level) {
    bench.ability("chronos", "axes", AbilitySlot.THIRD, level);
    bench.upgrade("axes", SunderingCleave.class, 1);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  private List<FakeLiving> pack(int size) {
    double[][] spots = {{0.5D, 2.5D}, {1.0D, 3.0D}, {0.0D, 3.0D}, {0.5D, 3.5D}};
    List<FakeLiving> pack = new ArrayList<>();
    for (int index = 0; index < size; index++) {
      pack.add(MutationKit.zombie(bench.world, spots[index][0], SignatureBench.Y, spots[index][1]));
    }
    return pack;
  }

  private void cleave(FakeLiving primary) {
    bench.adapt.post(new EntityDamageByEntityEvent(primary, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 10D, false, FinalDamage.IDENTITY));
    pass(2);
  }

  @SuppressWarnings("unchecked")
  private void endCooldown() throws ReflectiveOperationException {
    Field field = MutationEngine.class.getDeclaredField("readyAt");
    field.setAccessible(true);
    ((Map<UUID, Map<String, Long>>) field.get(MutationEngine.current())).remove(bench.player.uuid());
  }

  private void pass(int ticks) {
    clock.advance(ticks * 50L);
    bench.advance(ticks);
  }

  private EntityDamageByEntityEvent bite(FakeLiving mob) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, mob, mob, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));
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
