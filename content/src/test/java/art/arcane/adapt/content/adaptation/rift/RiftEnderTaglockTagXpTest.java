package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Tagging pays only for new taglocks, within the transfer allowance, so spamming tags on a penned mob earns nothing. */
class RiftEnderTaglockTagXpTest {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private RiftEnderTaglock taglock;
  private FakeLiving cow;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Tagger", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    profile = adapt.join(player);
    taglock = (RiftEnderTaglock) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftEnderTaglock.ID);
    profile.getData().getSkillLine("rift").setAdaptation(taglock, 3);
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
    player.setSneaking(true);
    cow = new FakeLiving(Id.minecraft("cow"), new Loc(platform.world(), 1.5D, 64D, 0.5D));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void retaggingTheSameTaglockOnTheSameMobPaysOnce() {
    player.inventory().setMainHand(new FakeItem(ENDER_PEARL, 1));
    hit();
    double first = XpPaid.by(profile, taglock);

    for (int click = 0; click < 10; click++) {
      hit();
    }

    assertThat(first).isPositive();
    assertThat(XpPaid.by(profile, taglock)).isEqualTo(first);
  }

  @Test
  void taggingAPileOfPearlsPaysAtMostOneStackPerWindow() {
    FakeItem pile = new FakeItem(ENDER_PEARL, 16);
    int stackSize = pile.maxStackSize();
    player.inventory().setMainHand(pile);
    hit();
    double perTag = XpPaid.by(profile, taglock);

    for (int round = 0; round < stackSize / 16 + 2; round++) {
      player.inventory().setMainHand(new FakeItem(ENDER_PEARL, 16));
      for (int click = 0; click < 16; click++) {
        hit();
      }
    }

    assertThat(perTag).isPositive();
    assertThat(XpPaid.by(profile, taglock)).isLessThanOrEqualTo(perTag * stackSize + 1.0E-6D);
  }

  @Test
  void aTaggedPearlClickOnACraftingTableWithoutSneakingOpensTheTable() {
    player.inventory().setMainHand(new FakeItem(ENDER_PEARL, 1));
    hit();
    ItemRef tagged = player.inventory().mainHand();
    player.setSneaking(false);
    platform.world().set(2, 64, 0, "crafting_table");

    PlayerInteractEvent click = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, tagged, platform.world().blockAt(2, 64, 0), BlockFace.WEST, null, UseResult.DEFAULT,
        UseResult.DEFAULT));

    assertThat(click.useBlock()).isEqualTo(UseResult.DEFAULT);
    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
  }

  private void hit() {
    adapt.post(new EntityDamageByEntityEvent(cow, player, player, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"),
        1D, false, FinalDamage.IDENTITY));
  }
}
