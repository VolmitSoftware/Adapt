package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MeleeWeaponOverrideTest {
  @TempDir
  Path data;

  @Test
  void aSwordAdaptationReadsTheOverrideForThatHitOnly() {
    TestPlatform platform = TestPlatform.builder(data).build();
    try (TestAdapt adapt = TestAdapt.start(platform, List.of(SkillSwords.class))) {
      FakePlayer player = platform.player("Miner", 0.5D, 64D, 0.5D);
      AdaptPlayer profile = adapt.join(player);
      Adaptation<?> upgrade = SkillHost.of(adapt.core().getAdaptServer().getSkillRegistry().getSkill("swords"))
          .adaptations().get(0);
      profile.getData().getSkillLine("swords").setAdaptation(upgrade, 1);
      ItemRef pickaxe = platform.items().create(Id.minecraft("iron_pickaxe"), 1);
      ItemRef sword = platform.items().create(Id.minecraft("iron_sword"), 1);
      player.inventory().setMainHand(pickaxe);
      FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2D, 64D, 0D)));

      EntityDamageByEntityEvent plain = swing(player, zombie);
      assertThat(upgrade.resolveMeleeContext(plain, ItemKinds::isSword)).isNull();

      EntityDamageByEntityEvent swing = swing(player, zombie);
      Adaptation.MeleeContext.overrideWeapon(swing, sword);
      Adaptation.MeleeContext context = upgrade.resolveMeleeContext(swing, ItemKinds::isSword);

      assertThat(context).isNotNull();
      assertThat(context.weaponOverride()).isSameAs(sword);
      assertThat(context.weapon()).isSameAs(sword);
      assertThat(context.mainHand()).isSameAs(pickaxe);
      assertThat(Adaptation.MeleeContext.overriddenWeapon(swing)).isSameAs(sword);
      assertThat(upgrade.resolveMeleeContext(swing(player, zombie), ItemKinds::isSword)).isNull();
    }
  }

  @Test
  void anOverrideThatFailsTheWeaponCheckRefusesEvenASwordInHand() {
    TestPlatform platform = TestPlatform.builder(data).build();
    try (TestAdapt adapt = TestAdapt.start(platform, List.of(SkillSwords.class))) {
      FakePlayer player = platform.player("Miner", 0.5D, 64D, 0.5D);
      AdaptPlayer profile = adapt.join(player);
      Adaptation<?> upgrade = SkillHost.of(adapt.core().getAdaptServer().getSkillRegistry().getSkill("swords"))
          .adaptations().get(0);
      profile.getData().getSkillLine("swords").setAdaptation(upgrade, 1);
      player.inventory().setMainHand(platform.items().create(Id.minecraft("iron_sword"), 1));
      FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2D, 64D, 0D)));

      EntityDamageByEntityEvent swing = swing(player, zombie);
      Adaptation.MeleeContext.overrideWeapon(swing, platform.items().create(Id.minecraft("iron_pickaxe"), 1));

      assertThat(upgrade.resolveMeleeContext(swing, ItemKinds::isSword)).isNull();
      assertThat(upgrade.resolveMeleeContext(swing(player, zombie), ItemKinds::isSword)).isNotNull();
    }
  }

  private static EntityDamageByEntityEvent swing(FakePlayer player, FakeLiving target) {
    return new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"),
        5D, false, null);
  }
}
