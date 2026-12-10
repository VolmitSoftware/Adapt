package art.arcane.adapt.content.skill;

import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.XpEarnings;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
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

/** Breaking end crystals pays Rift XP only for crystals no player placed. */
class RiftEndCrystalXpTest {
  private static final BlockPos BASE = new BlockPos(3, 60, 0);

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Crystal", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    profile = adapt.join(player);
    platform.world().set(BASE, FakeBlockState.of("obsidian"));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void breakingACrystalYouPlacedPaysNothing() {
    player.holding(new FakeItem(Id.minecraft("end_crystal"), 1));
    BlockRef base = platform.world().blockAt(BASE.x(), BASE.y(), BASE.z());
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), base, BlockFace.UP, base.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
    FakeEntity crystal = crystal();
    platform.scheduler().advance(1);

    hit(crystal);

    assertThat(paid()).isZero();
  }

  @Test
  void breakingAnUnplacedCrystalPays() {
    FakeEntity crystal = crystal();
    platform.scheduler().advance(1);

    hit(crystal);

    assertThat(paid()).isPositive();
  }

  private FakeEntity crystal() {
    FakeEntity crystal = new FakeEntity(Id.minecraft("end_crystal"),
        new Loc(platform.world(), BASE.x() + 0.5D, BASE.y() + 1D, BASE.z() + 0.5D));
    platform.world().add(crystal);
    return crystal;
  }

  private void hit(FakeEntity crystal) {
    adapt.post(new EntityDamageByEntityEvent(crystal, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
  }

  private double paid() {
    double requested = 0D;
    for (XpEarnings.SourceSnapshot snapshot : profile.getData().getXpEarnings().snapshot()) {
      if (snapshot.source().contains("end-crystal") || snapshot.source().contains(":kill")) {
        requested += snapshot.requested();
      }
    }
    return requested;
  }
}
