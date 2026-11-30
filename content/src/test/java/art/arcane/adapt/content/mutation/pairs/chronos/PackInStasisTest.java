package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Taming, second ability: Pack in Stasis makes pet bites on pinned mobs hit harder. */
class PackInStasisTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void yourPetBitesAPinnedMobHarder() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    assertThat(bite(zombie, pet(bench.player.uuid())).damage()).isEqualTo(5D);
  }

  @Test
  void theTopLevelAddsFourDamage() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    assertThat(bite(zombie, pet(bench.player.uuid())).damage()).isEqualTo(7D);
  }

  @Test
  void someoneElsesPetBitesPlain() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    assertThat(bite(zombie, pet(UUID.randomUUID())).damage()).isEqualTo(3D);
  }

  @Test
  void aMobOutsideTheFieldIsBittenPlain() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 20.5D, SignatureBench.Y, 0.5D);

    assertThat(bite(zombie, pet(bench.player.uuid())).damage()).isEqualTo(3D);
  }

  private void learn(int level) {
    bench.ability("chronos", "taming", AbilitySlot.SECOND, level);
    bench.handler("chronos", "taming", AbilitySlot.SECOND, PackInStasis.class);
  }

  private FakeLiving pet(UUID owner) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D));
    wolf.setTameOwner(owner);
    return bench.world.add(wolf);
  }

  private EntityDamageByEntityEvent bite(FakeLiving target, FakeLiving pet) {
    return StasisBench.hit(bench, target, pet, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 3D);
  }
}
