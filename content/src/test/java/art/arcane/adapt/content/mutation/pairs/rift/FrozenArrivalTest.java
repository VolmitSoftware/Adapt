package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftEnderTaglock;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Chronos, third ability: Frozen Arrival holds a mob Ender Taglock sends away once it lands. */
class FrozenArrivalTest {
  private static final Id PEARL = Id.minecraft("ender_pearl");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSentMobArrivesUnableToAttackAtTheFirstLevel() {
    bench.ability("rift", "chronos", AbilitySlot.THIRD, 1);
    taglock();
    assertThat(bench.handler("rift", "chronos", AbilitySlot.THIRD, FrozenArrival.class)).isNotNull();
    FakeLiving zombie = zombie();

    send(zombie, 12.5D);

    assertThat(zombie.location().x()).isCloseTo(12.5D, within(1.0E-9D));
    assertThat(swing(zombie).isCancelled()).isTrue();
    assertThat(bench.player.heardSounds()).isNotEmpty();
    bench.advance(21);
    assertThat(swing(zombie).isCancelled()).isFalse();
  }

  @Test
  void theTopLevelHoldsThreeTimesAsLong() {
    bench.ability("rift", "chronos", AbilitySlot.THIRD, 3);
    taglock();
    FakeLiving zombie = zombie();

    send(zombie, 12.5D);
    bench.advance(40);

    assertThat(swing(zombie).isCancelled()).isTrue();
    bench.advance(21);
    assertThat(swing(zombie).isCancelled()).isFalse();
  }

  @Test
  void aMobSentWithoutTheLearnedAbilityArrivesFree() {
    bench.kit.mutate("rift", "chronos");
    taglock();
    FakeLiving zombie = zombie();

    send(zombie, 12.5D);

    assertThat(zombie.location().x()).isCloseTo(12.5D, within(1.0E-9D));
    assertThat(swing(zombie).isCancelled()).isFalse();
  }

  private FakeLiving zombie() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 4.5D);
    bench.platform.host().track(zombie);
    return zombie;
  }

  private void taglock() {
    bench.profile.getData().getSkillLine("rift").setAdaptation(PairAbility.owned(RiftEnderTaglock.ID, RiftEnderTaglock.class), 1);
  }

  private void send(FakeLiving target, double x) {
    FakeProjectile pearl = bench.world.add(new FakeProjectile(PEARL, new Loc(bench.world, x, SignatureBench.Y, 0.5D)));
    pearl.setShooter(bench.player);
    pearl.data().set(DataKey.adapt(RiftEnderTaglock.TARGET_KEY_NAME, DataCodecs.STRING), target.uuid().toString());
    bench.adapt.post(new ProjectileHitEvent(pearl, null, null, null));
    bench.advance(5);
  }

  private EntityDamageByEntityEvent swing(FakeLiving zombie) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));
  }
}
