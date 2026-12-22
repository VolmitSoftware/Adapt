package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EnchantingArcaneSiphonTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Siphoner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void theSiphonAddsNothingToTheDroppedExperience() {
    profile.getData().getSkillLine("enchanting")
        .setAdaptation(AdaptCore.get().getAdaptServer().getSkillRegistry().getAdaptation(EnchantingArcaneSiphon.ID), 5);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2D, 61D, 2D);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250).enchant("sharpness", 2));
    player.holding(FakeItem.tool("diamond_sword", 1561));

    EntityDeathEvent death = adapt.post(new EntityDeathEvent(zombie, player, player, player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 7));

    assertThat(death.droppedExp()).isEqualTo(7);
    assertThat(EnchantingArcaneSiphon.bonusExp(death)).isZero();
  }
}
