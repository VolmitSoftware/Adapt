package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Taming, second ability: Void Rations feeds a hurt pet from the ender chest. */
class VoidRationsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillTaming.class));
    bench.player.holding(FakeItem.empty());
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHurtWolfEatsMeatFromTheEnderChest() {
    learn(1);
    bench.upgrade("rift", PocketRealm.class, 1);
    bench.player.enderChest().addItem(FakeItem.of("cooked_beef"));
    FakeLiving wolf = pet("wolf");

    PlayerInteractEntityEvent e = feed(wolf);

    assertThat(e.isCancelled()).isTrue();
    assertThat(wolf.health()).isGreaterThan(10D);
    assertThat(bench.player.enderChest().contains(Id.minecraft("cooked_beef"), 1)).isFalse();
  }

  @Test
  void aCatDoesNotEatMeat() {
    learn(3);
    bench.upgrade("rift", PocketRealm.class, 1);
    bench.player.enderChest().addItem(FakeItem.of("cooked_beef"));
    FakeLiving cat = pet("cat");

    feed(cat);

    assertThat(cat.health()).isEqualTo(10D);
    assertThat(bench.player.enderChest().contains(Id.minecraft("cooked_beef"), 1)).isTrue();
  }

  @Test
  void theTopLevelHealsMorePerBite() {
    learn(3);
    bench.upgrade("rift", PocketRealm.class, 1);
    bench.player.enderChest().addItem(FakeItem.of("cod"));
    FakeLiving cat = pet("cat");

    feed(cat);

    assertThat(cat.health()).isGreaterThan(14D);
  }

  @Test
  void withoutPocketRealmThePetGoesHungry() {
    learn(3);
    bench.player.enderChest().addItem(FakeItem.of("cooked_beef"));
    FakeLiving wolf = pet("wolf");

    feed(wolf);

    assertThat(wolf.health()).isEqualTo(10D);
  }

  private void learn(int level) {
    bench.ability("rift", "taming", AbilitySlot.SECOND, level);
    assertThat(bench.handler("rift", "taming", AbilitySlot.SECOND, VoidRations.class)).isNotNull();
  }

  private FakeLiving pet(String type) {
    FakeLiving pet = new FakeLiving(Id.minecraft(type), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D));
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(bench.player.uuid());
    pet.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    pet.setHealth(10D);
    return bench.world.add(pet);
  }

  private PlayerInteractEntityEvent feed(FakeLiving pet) {
    PlayerInteractEntityEvent e = bench.adapt.post(new PlayerInteractEntityEvent(bench.player, pet, Hand.MAIN_HAND, new Vec3(0D, 0.5D, 0D)));
    bench.advance(2);
    return e;
  }
}
