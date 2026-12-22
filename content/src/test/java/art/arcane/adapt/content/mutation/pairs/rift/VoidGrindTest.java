package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Enchanting, third ability: Void Grind grinds enchanted gear the armed magnet reaches. */
class VoidGrindTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDroppedEnchantedSwordIsGroundToThreeQuartersOfTheGrindstoneExperience() {
    learn(1);
    assertThat(bench.handler("rift", "enchanting", AbilitySlot.THIRD, VoidGrind.class)).isNotNull();
    bench.player.setSneaking(true);
    FakeItem sword = sword();
    ItemEntityRef drop = spawn(sword);

    assertThat(drop.isValid()).isFalse();
    assertThat(bench.player.totalExperience()).isEqualTo((int) Math.round(VoidGrind.grindstoneExperience(sword) * 0.75D));
  }

  @Test
  void armingTheMagnetGrindsGearAlreadyLyingAtTheTopLevelForExtraExperience() {
    learn(3);
    FakeItem sword = sword();
    ItemEntityRef drop = bench.world.dropItem(new Vec3(2.5D, SignatureBench.Y, 0.5D), sword);
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.advance(1);

    assertThat(drop.isValid()).isFalse();
    assertThat(bench.player.totalExperience()).isEqualTo((int) Math.round(VoidGrind.grindstoneExperience(sword) * 1.25D));
  }

  @Test
  void soulLinkedGearIsLeftForTheMagnet() {
    learn(3);
    bench.player.setSneaking(true);
    FakeItem sword = sword();
    EnchantingSoulVault.link(sword, UUID.randomUUID().toString());

    assertThat(spawn(sword).isValid()).isTrue();
  }

  @Test
  void gearSomeoneThrewIsLeftAlone() {
    learn(3);
    bench.player.setSneaking(true);
    ItemEntityRef drop = bench.world.dropItem(new Vec3(2.5D, SignatureBench.Y, 0.5D), sword());
    drop.setThrower(UUID.randomUUID());

    bench.adapt.post(new ItemSpawnEvent(drop, drop.location()));
    bench.advance(1);

    assertThat(drop.isValid()).isTrue();
  }

  @Test
  void gearDroppedWhereAPlayerDiedIsLeftAlone() {
    learn(3);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.ENTITY_ATTACK, new ArrayList<>(),
        0, false, false, 0, 0, 0));

    assertThat(spawn(sword()).isValid()).isTrue();
    assertThat(bench.player.totalExperience()).isZero();
  }

  @Test
  void anUnarmedMagnetGrindsNothing() {
    learn(3);

    assertThat(spawn(sword()).isValid()).isTrue();
    assertThat(bench.player.totalExperience()).isZero();
  }

  private void learn(int level) {
    bench.ability("rift", "enchanting", AbilitySlot.THIRD, level);
    bench.upgrade("rift", PocketRealm.class, 1);
  }

  private static FakeItem sword() {
    FakeItem sword = FakeItem.tool("diamond_sword", 1561);
    sword.setEnchantment(SHARPNESS, 5);
    return sword;
  }

  private ItemEntityRef spawn(FakeItem item) {
    ItemEntityRef drop = bench.world.dropItem(new Vec3(2.5D, SignatureBench.Y, 0.5D), item);
    bench.adapt.post(new ItemSpawnEvent(drop, drop.location()));
    bench.advance(1);
    return drop;
  }
}
