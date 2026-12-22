package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Ranged, first ability: your llamas come to your fights and spit at what you shoot. */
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

  @Test
  void aLlamaTwentyBlocksAwayWalksToYouWhenYouShoot() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 20.5D, 0.5D);

    shoot(pets.enemy("zombie", 8.5D, 0.5D));
    pets.bench.advance(1);

    assertThat(llama.pathedTo()).isNotNull();
    assertThat(llama.pathedTo().distance(pets.player.location())).isLessThan(1D);
  }

  @Test
  void aLeashedLlamaDoesNotWalk() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 20.5D, 0.5D);
    pets.bench.platform.host().animals().setLeashHolder(llama, pets.animal("cow", 21.5D, 0.5D));

    shoot(pets.enemy("zombie", 8.5D, 0.5D));
    pets.bench.advance(1);

    assertThat(llama.pathedTo()).isNull();
  }

  @Test
  void aFencedLlamaWithNoPathStays() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 20.5D, 0.5D);
    llama.penIn();
    Loc before = llama.location();

    shoot(pets.enemy("zombie", 8.5D, 0.5D));
    pets.bench.advance(1);

    assertThat(llama.pathedTo()).isNull();
    assertThat(llama.location()).isEqualTo(before);
  }

  @Test
  void theSpitSlowsWithoutPinningShot() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 2.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 8.5D, 0.5D);

    spitOn(llama, zombie);

    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isZero();
  }

  @Test
  void pinningShotStrengthensTheSlow() {
    pets.learn(1);
    pets.upgrade("ranged", HuntersWeb.class, 1);
    PetMob llama = pets.pet("llama", 2.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 8.5D, 0.5D);

    spitOn(llama, zombie);

    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(1);
  }

  @Test
  void aLlamaRalliesAtMostOnceEveryTenSeconds() {
    pets.learn(3);
    PetMob llama = pets.pet("llama", 20.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 8.5D, 0.5D);
    shoot(zombie);
    pets.bench.advance(1);
    assertThat(llama.pathedTo()).isNotNull();
    llama.stopPathing();

    shoot(zombie);
    pets.bench.advance(1);

    assertThat(llama.pathedTo()).isNull();
  }

  @Test
  void aStraySpitOnAPlayerYouMayNotHurtDoesNothing() {
    pets.learn(1);
    PetMob llama = pets.pet("llama", 2.5D, 0.5D);
    FakePlayer friend = pets.bench.platform.player("Friend", 5.5D, 61D, 0.5D);
    Protector noPvp = new NoPvp();
    AdaptApi.protection().register(noPvp);
    try {
      FakeProjectile spit = pets.bench.world.add(new FakeProjectile(Id.minecraft("llama_spit"), new Loc(pets.bench.world, 5D, 62D, 0.5D)));
      spit.setShooter(llama);
      pets.bench.adapt.post(new EntityDamageByEntityEvent(friend, spit, llama, DamageCause.PROJECTILE,
          Id.minecraft("spit"), 1D, false, FinalDamage.IDENTITY));
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(friend.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  private void spitOn(PetMob llama, PetMob target) {
    FakeProjectile spit = pets.bench.world.add(new FakeProjectile(Id.minecraft("llama_spit"), new Loc(pets.bench.world, 8D, 62D, 0.5D)));
    spit.setShooter(llama);
    pets.bench.adapt.post(new EntityDamageByEntityEvent(target, spit, llama, DamageCause.PROJECTILE,
        Id.minecraft("spit"), 1D, false, FinalDamage.IDENTITY));
  }

  private void shoot(PetMob target) {
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(pets.bench.world, 8D, 62D, 0.5D)));
    arrow.setShooter(pets.player);
    pets.bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, pets.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }

  private static final class NoPvp implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVP;
    }
  }
}
