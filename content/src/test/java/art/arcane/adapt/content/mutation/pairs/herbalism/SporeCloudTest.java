package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Brewing, third ability: Spore Cloud hangs an off-hand lingering potion over a Spore Bloom. */
class SporeCloudTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id LINGERING = Id.minecraft("lingering_potion");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBrewing.class));
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    bench.platform.host().potion(Id.minecraft("poison"), EffectInstance.of(POISON, 900, 0));
    for (int x = -6; x <= 6; x++) {
      for (int z = -6; z <= 6; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("mycelium"));
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBloomWithALingeringPotionPoisonsMobsOverItAndUsesTheBottle() {
    bench.ability("herbalism", "brewing", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("herbalism", "brewing", AbilitySlot.THIRD, SporeCloud.class)).isNotNull();
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 2.5D);
    potionInOffHand();

    bloom();
    bench.advance(2);

    assertThat(zombie.hasEffect(POISON)).isTrue();
    assertThat(bench.count(LINGERING)).isZero();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theCasterStandingInTheCloudIsLeftAlone() {
    bench.ability("herbalism", "brewing", AbilitySlot.THIRD, 1);
    potionInOffHand();

    bloom();
    bench.advance(2);

    assertThat(bench.player.hasEffect(POISON)).isFalse();
  }

  @Test
  void theCloudKeepsWorkingForItsLength() {
    bench.ability("herbalism", "brewing", AbilitySlot.THIRD, 3);
    potionInOffHand();
    bloom();
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 2.5D);

    bench.advance(100);

    assertThat(zombie.hasEffect(POISON)).isTrue();
  }

  @Test
  void aBloomWithoutAPotionLeavesNoCloud() {
    bench.ability("herbalism", "brewing", AbilitySlot.THIRD, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 2.5D);

    bloom();
    bench.advance(40);

    assertThat(zombie.hasEffect(POISON)).isFalse();
  }

  @Test
  void aPlayerWhereFightingIsOffIsLeftAloneWhileMobsStillGetPoisoned() {
    bench.ability("herbalism", "brewing", AbilitySlot.THIRD, 1);
    FakePlayer bystander = bench.platform.player("Bystander", 2.5D, SignatureBench.Y, 1.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 2.5D);
    potionInOffHand();
    Protector noPvp = new NoPvp();
    AdaptApi.protection().register(noPvp);
    try {
      bloom();
      bench.advance(2);
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(bystander.hasEffect(POISON)).isFalse();
    assertThat(zombie.hasEffect(POISON)).isTrue();
  }

  /** A region where players may not hurt each other. */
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

  private void potionInOffHand() {
    FakeItem potion = new FakeItem(LINGERING, 1);
    potion.setPotionContents(PotionContents.of(Id.minecraft("poison")));
    bench.player.inventory().setOffHand(potion);
  }

  private void bloom() {
    bench.player.setSneaking(true);
    bench.player.setFoodLevel(20);
    bench.player.holding(new FakeItem(Id.minecraft("red_mushroom"), 16));
    bench.world.set(new BlockPos(0, SignatureBench.Y, 1), FakeBlockState.of("red_mushroom"));
    BlockRef mushroom = bench.world.blockAt(0, SignatureBench.Y, 1);
    BridgedPost.post(bench.adapt.bus(), () -> new BlockPlaceEvent(bench.player, mushroom, FakeBlockState.of("air"),
        mushroom.relative(0, -1, 0), bench.player.inventory().mainHand(), Hand.MAIN_HAND));
  }
}
