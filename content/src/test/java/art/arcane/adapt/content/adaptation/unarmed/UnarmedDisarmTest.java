package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UnarmedDisarmTest {
  private static final Id PLAYER_ATTACK = Id.minecraft("player_attack");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private UnarmedDisarm disarm;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Brawler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class));
    profile = adapt.join(player);
    disarm = learn(UnarmedDisarm.class);
    disarm.getConfig().chanceBase = 1D;
    disarm.getConfig().mobArmorDropChance = 1D;
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void heldGearThatNeverDropsStaysWithTheMob() {
    FakeLiving zombie = zombie();
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 0F);

    adapt.post(punch(zombie));

    assertThat(platform.world().items()).isEmpty();
    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("iron_sword"));
  }

  @Test
  void wornGearThatNeverDropsStaysWithTheMob() {
    FakeLiving zombie = zombie();
    zombie.setEquipment(EquipmentSlot.HEAD, FakeItem.of("iron_helmet"));
    zombie.setEquipmentDropChance(EquipmentSlot.HEAD, 0F);

    adapt.post(punch(zombie));

    assertThat(platform.world().items()).isEmpty();
    assertThat(zombie.equipment(EquipmentSlot.HEAD).type()).isEqualTo(Id.minecraft("iron_helmet"));
  }

  @Test
  void ordinaryHeldGearIsKnockedLoose() {
    FakeLiving zombie = zombie();
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    adapt.post(punch(zombie));

    assertThat(platform.world().items()).hasSize(1);
    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).type().isAir()).isTrue();
  }

  @Test
  void aKnockedWeaponDropsOnlyAtTheMobsDropChance() {
    FakeLiving drowned = zombie();
    drowned.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("trident", 250));
    drowned.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, Float.MIN_VALUE);

    adapt.post(punch(drowned));

    assertThat(platform.world().items()).isEmpty();
    assertThat(drowned.equipment(EquipmentSlot.MAIN_HAND).type().isAir()).isTrue();
  }

  @Test
  void wornArmorDropsOnlyAtTheMobsDropChance() {
    FakeLiving zombie = zombie();
    zombie.setEquipment(EquipmentSlot.HEAD, FakeItem.of("iron_helmet"));
    zombie.setEquipmentDropChance(EquipmentSlot.HEAD, Float.MIN_VALUE);

    adapt.post(punch(zombie));

    assertThat(platform.world().items()).isEmpty();
    assertThat(zombie.equipment(EquipmentSlot.HEAD).type().isAir()).isTrue();
  }

  private FakeLiving zombie() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 1.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    return zombie;
  }

  private EntityDamageByEntityEvent punch(FakeLiving victim) {
    return new EntityDamageByEntityEvent(victim, player, player, DamageCause.ENTITY_ATTACK, PLAYER_ATTACK, 1D, false, null);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("unarmed").setAdaptation(adaptation, adaptation.getMaxLevel());
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
