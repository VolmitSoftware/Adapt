package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Ranged, first ability: your llamas spit at what you shoot. */
class LlamaArtilleryTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillRanged.class, "ranged", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void yourLlamaSpitsAtWhatYouShoot() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 2.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 8.5D, 0.5D);

    shoot(zombie);

    assertThat(pets.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theSpitCarriesPinningShot() {
    pets.learn(1);
    pets.upgrade("ranged", HuntersWeb.class, 1);
    PetMob llama = pets.pet("llama", 2.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 8.5D, 0.5D);
    FakeProjectile spit = pets.bench.world.add(new FakeProjectile(Id.minecraft("llama_spit"), new Loc(pets.bench.world, 8D, 62D, 0.5D)));
    spit.setShooter(llama);

    pets.bench.adapt.post(new EntityDamageByEntityEvent(zombie, spit, llama, DamageCause.PROJECTILE,
        Id.minecraft("spit"), 1D, false, FinalDamage.IDENTITY));

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void withoutALlamaNothingSpits() {
    pets.learn(3);
    shoot(pets.enemy("zombie", 8.5D, 0.5D));

    assertThat(pets.player.heardSounds()).isEmpty();
  }

  private void shoot(PetMob target) {
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(pets.bench.world, 8D, 62D, 0.5D)));
    arrow.setShooter(pets.player);
    pets.bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, pets.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }
}
