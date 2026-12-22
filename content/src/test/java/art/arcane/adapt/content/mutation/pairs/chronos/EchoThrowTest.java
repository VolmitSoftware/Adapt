package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Axes, second ability: Echo Throw replays a Worldsplitter throw's hit and smash a second later. */
class EchoThrowTest {
  private static final double FAR = 12.5D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private AxeThrowRig rig;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAxes.class));
    rig = new AxeThrowRig(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theEchoRepeatsHitAndSmash() {
    bench.ability("chronos", "axes", AbilitySlot.SECOND, 1);
    FakeLiving victim = rig.zombie(0.5D, FAR);
    FakeLiving neighbor = rig.zombie(2.5D, FAR);

    rig.land(victim);
    bench.advance(14);
    double victimFirst = victim.damageTaken();
    double neighborFirst = neighbor.damageTaken();
    bench.advance(14);
    Worldsplitter splitter = splitter();
    double direct = AxeThrow.meleeBaseDamage(AxeThrowRig.IRON_AXE) * splitter.getDamageMultiplier(1) * 0.5D;
    double smashEdge = splitter.getSmashDamage(1) * 0.5D * 0.4D;

    assertThat(victimFirst).isPositive();
    assertThat(victim.damageTaken() - victimFirst).isGreaterThanOrEqualTo(direct * 0.99D);
    assertThat(neighbor.damageTaken() - neighborFirst).isGreaterThanOrEqualTo(smashEdge * 0.99D);
  }

  @Test
  void aHigherLevelEchoesHarder() {
    bench.ability("chronos", "axes", AbilitySlot.SECOND, 1);
    double low = echoDamage();
    bench.close();
    start();
    bench.ability("chronos", "axes", AbilitySlot.SECOND, 3);
    double high = echoDamage();

    assertThat(high).isGreaterThan(low * 1.5D);
  }

  @Test
  void theEchoFollowsAPulledVictim() {
    bench.ability("chronos", "axes", AbilitySlot.SECOND, 1);
    FakeLiving victim = rig.zombie(0.5D, FAR);
    FakeLiving waiting = rig.zombie(0.5D, FAR + 20D);

    rig.land(victim);
    bench.advance(8);
    victim.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, FAR + 20D));
    bench.advance(4);
    double before = waiting.damageTaken();
    bench.advance(14);

    assertThat(before).isZero();
    assertThat(waiting.damageTaken()).isPositive();
  }

  @Test
  void theEchoAddsASunderStackToEachCreatureItHits() {
    bench.ability("chronos", "axes", AbilitySlot.SECOND, 1);
    SunderingCleave cleave = bench.upgrade("axes", SunderingCleave.class, 3);
    FakeLiving victim = rig.zombie(0.5D, FAR);
    FakeLiving neighbor = rig.zombie(2.5D, FAR);

    rig.land(victim);
    bench.advance(14);
    int before = cleave.stacks(bench.player, neighbor);
    bench.advance(14);

    assertThat(cleave.stacks(bench.player, neighbor)).isGreaterThan(before);
  }

  @Test
  void theEchoNeverHitsTheThrowerOrTheirPets() {
    bench.ability("chronos", "axes", AbilitySlot.SECOND, 3);
    FakeLiving victim = rig.zombie(0.5D, 1.5D);
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 1.5D, SignatureBench.Y, 1.5D));
    wolf.trait(EntityTrait.ANIMAL);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    bench.world.add(wolf);

    rig.land(victim);
    bench.advance(14);
    double thrower = bench.player.damageTaken();
    double pet = wolf.damageTaken();
    bench.advance(14);

    assertThat(bench.player.damageTaken()).isEqualTo(thrower);
    assertThat(wolf.damageTaken()).isEqualTo(pet);
  }

  @Test
  void withoutTheAbilityNothingEchoes() {
    bench.kit.mutate("chronos", "axes");
    FakeLiving victim = rig.zombie(0.5D, FAR);

    rig.land(victim);
    bench.advance(14);
    double first = victim.damageTaken();
    bench.advance(14);

    assertThat(first).isPositive();
    assertThat(victim.damageTaken()).isEqualTo(first);
  }

  private double echoDamage() {
    FakeLiving victim = rig.zombie(0.5D, FAR);
    rig.land(victim);
    bench.advance(14);
    double first = victim.damageTaken();
    bench.advance(14);
    return victim.damageTaken() - first;
  }

  private Worldsplitter splitter() {
    return (Worldsplitter) bench.registry.getAdaptation(Worldsplitter.ID);
  }
}
