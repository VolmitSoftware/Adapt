package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SkullBatteryTest {
  private static final Id SKULL = Id.minecraft("wither_skull");

  @TempDir
  Path data;

  private NetherBench nether;
  private NetherGolems golems;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillGolemancy.class, "golemancy");
    golems = new NetherGolems(nether);
  }

  @AfterEach
  void stop() {
    golems.close();
    nether.close();
  }

  @Test
  void aGolemThrowsASkullAtItsTargetOnTheIntervalAndOnItsOwnTimer() {
    nether.learn(AbilitySlot.SECOND, 1, SkullBattery.class);
    fighting(golems.golem(2D), nether.zombie(8D, 0.5D));

    nether.bench.advance(12);
    assertThat(skulls()).hasSize(1);
    nether.bench.advance(100);
    assertThat(skulls()).hasSize(1);
    nether.bench.advance(70);
    assertThat(skulls()).hasSize(2);
  }

  @Test
  void aSkullFliesFromTheGolemTowardItsTargetCreditedToTheOwner() {
    nether.learn(AbilitySlot.SECOND, 1, SkullBattery.class);
    fighting(golems.golem(2D), nether.zombie(8D, 0.5D));

    nether.bench.advance(12);

    EntityRef skull = skulls().get(0);
    assertThat(skull.location().x()).isGreaterThan(2D);
    assertThat(skull.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void onlyAFewGolemsThrowAtOnceAndMoreAtHigherLevels() {
    nether.learn(AbilitySlot.SECOND, 1, SkullBattery.class);
    FakeLiving zombie = nether.zombie(10D, 0.5D);
    for (int i = 0; i < 5; i++) {
      fighting(golems.golem(2D + i * 0.5D), zombie);
    }

    nether.bench.advance(12);
    assertThat(skulls()).hasSize(2);

    nether.learn(AbilitySlot.SECOND, 3, SkullBattery.class);
    nether.bench.advance(12);
    assertThat(skulls()).hasSize(2 + 2);
  }

  @Test
  void aGolemThatFightsNothingOrSomethingFarAwayThrowsNothing() {
    nether.learn(AbilitySlot.SECOND, 1, SkullBattery.class);
    golems.golem(2D);
    fighting(golems.golem(3D), nether.zombie(40D, 0.5D));

    nether.bench.advance(40);

    assertThat(skulls()).isEmpty();
  }

  @Test
  void aGolemNeverThrowsAtAVillagerOrAnotherPlayersPetOrGolem() {
    nether.learn(AbilitySlot.SECOND, 1, SkullBattery.class);
    fighting(golems.golem(2D), nether.mob("villager", 6D, 0.5D));
    NetherMob someoneElses = nether.bench.world.add(new NetherMob(Id.minecraft("iron_golem"),
        new Loc(nether.bench.world, 7D, SignatureBench.Y, 0.5D)));
    someoneElses.setTameOwner(UUID.randomUUID());
    fighting(golems.golem(3D), someoneElses);

    nether.bench.advance(40);

    assertThat(skulls()).isEmpty();
  }

  @Test
  void aPlayerTargetOnlyCountsWhereTheOwnerMayHurtThem() {
    nether.learn(AbilitySlot.SECOND, 1, SkullBattery.class);
    FakePlayer other = nether.bench.platform.player("Other", 8D, SignatureBench.Y, 0.5D);
    fighting(golems.golem(2D), other);

    nether.bench.advance(12);
    int withPvp = skulls().size();
    skulls().forEach(EntityRef::remove);
    Protector noPvp = new NoPvp();
    AdaptApi.protection().register(noPvp);
    try {
      nether.bench.advance(200);
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(withPvp).isEqualTo(1);
    assertThat(skulls()).isEmpty();
  }

  @Test
  void theBlastSparesEverythingButTheTargetAndNearbyHostiles() {
    UUID target = UUID.randomUUID();
    FakeLiving struckVillager = nether.mob("villager", 4D, 0.5D);
    FakeLiving hostile = nether.zombie(4D, 1D);
    FakeLiving pet = nether.mob("wolf", 4D, 1.5D);
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(nether.bench.player.uuid());
    NetherMob golem = golems.golem(5D);
    FakePlayer bystander = nether.bench.platform.player("Bystander", 4D, SignatureBench.Y, 2D);

    assertThat(SkullBattery.inBlast(hostile, target)).isTrue();
    assertThat(SkullBattery.inBlast(struckVillager, target)).isFalse();
    assertThat(SkullBattery.inBlast(pet, target)).isFalse();
    assertThat(SkullBattery.inBlast(golem, target)).isFalse();
    assertThat(SkullBattery.inBlast(bystander, target)).isFalse();
    assertThat(SkullBattery.inBlast(bystander, bystander.uuid())).isTrue();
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

  private void fighting(NetherMob golem, FakeLiving target) {
    golem.setTarget(target);
  }

  private List<EntityRef> skulls() {
    List<EntityRef> found = new ArrayList<>();
    for (EntityRef entity : nether.bench.world.entities()) {
      if (SKULL.equals(entity.type())) {
        found.add(entity);
      }
    }
    return found;
  }
}
