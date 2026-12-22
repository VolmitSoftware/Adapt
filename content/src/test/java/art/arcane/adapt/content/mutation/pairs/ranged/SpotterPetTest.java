package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.viewer.ViewerHost;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Ranged leading Taming, third ability: Spotter Pet outlines hidden hostiles while a bow is drawn near your pet. */
class SpotterPetTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private ViewerHost viewers;
  private TestAdapt adapt;
  private FakePlayer player;
  private MutationKit kit;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    viewers = mock(ViewerHost.class);
    platform = TestPlatform.builder(data).viewers(viewers).build();
    player = platform.player("Spotter", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class, SkillTaming.class));
    AdaptPlayer profile = adapt.join(player);
    kit = new MutationKit(adapt, profile);
    player.holding(new FakeItem(ArrowShots.BOW, 1));
    zombie = MutationKit.zombie(platform.world(), 0.5D, 61D, 10.5D);
    player.setLineOfSight(false);
  }

  @AfterEach
  void stop() {
    ViewerGlowPort.current().discardViewer(player.uuid());
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aHiddenHostileIsOutlinedWhileDrawingAndClearedAfter() {
    kit.mutate("ranged", "taming");
    kit.learn("ranged", "taming", AbilitySlot.THIRD, 1);
    pet();

    draw();
    platform.scheduler().advance(1);
    verify(viewers).setGlow(player, zombie, GlowColor.RED);

    player.setActiveItem(FakeItem.empty());
    spotter().onTick();
    platform.scheduler().advance(1);
    verify(viewers).clearGlow(eq(player), eq(zombie.entityId()));
  }

  @Test
  void theDrawStartsAfterTheClickIsHandledAndTheHiddenHostileIsStillOutlined() {
    kit.mutate("ranged", "taming");
    kit.learn("ranged", "taming", AbilitySlot.THIRD, 1);
    pet();

    player.setActiveItem(FakeItem.empty());
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
    player.setActiveItem(player.inventory().mainHand());
    platform.scheduler().advance(1);

    verify(viewers).setGlow(player, zombie, GlowColor.RED);
  }

  @Test
  void withoutAPetNearbyNothingIsOutlined() {
    kit.mutate("ranged", "taming");
    kit.learn("ranged", "taming", AbilitySlot.THIRD, 3);

    draw();
    platform.scheduler().advance(1);

    verify(viewers, never()).setGlow(eq(player), any(), any(GlowColor.class));
  }

  @Test
  void aWolfWithinSixteenBlocksSpotsHiddenHostiles() {
    kit.mutate("ranged", "taming");
    kit.learn("ranged", "taming", AbilitySlot.THIRD, 1);
    RangedMob.pet(platform, player, 15.5D, 0.5D);

    draw();
    platform.scheduler().advance(1);

    verify(viewers).setGlow(player, zombie, GlowColor.RED);
  }

  @Test
  void noParrotIsNeeded() {
    kit.mutate("ranged", "taming");
    kit.learn("ranged", "taming", AbilitySlot.THIRD, 1);
    RangedMob cat = RangedMob.animal(platform, Id.minecraft("cat"), 3.5D, 0.5D);
    cat.trait(EntityTrait.TAMEABLE);
    cat.setTameOwner(player.uuid());

    draw();
    platform.scheduler().advance(1);

    verify(viewers).setGlow(player, zombie, GlowColor.RED);
  }

  @Test
  void anotherPlayersPetDoesNotSpot() {
    kit.mutate("ranged", "taming");
    kit.learn("ranged", "taming", AbilitySlot.THIRD, 3);
    FakePlayer other = platform.player("Other", 20.5D, 61D, 20.5D);
    RangedMob.pet(platform, other, 2.5D, 0.5D);

    draw();
    platform.scheduler().advance(1);

    verify(viewers, never()).setGlow(eq(player), any(), any(GlowColor.class));
  }

  @Test
  void thePetWanderingOutOfReachClearsTheOutlines() {
    kit.mutate("ranged", "taming");
    kit.learn("ranged", "taming", AbilitySlot.THIRD, 1);
    RangedMob wolf = pet();
    draw();
    platform.scheduler().advance(1);
    verify(viewers).setGlow(player, zombie, GlowColor.RED);

    wolf.moveTo(player.location().add(30D, 0D, 0D));
    spotter().onTick();
    platform.scheduler().advance(1);

    verify(viewers).clearGlow(eq(player), eq(zombie.entityId()));
  }

  @Test
  void aHostileInPlainSightIsNotOutlined() {
    kit.mutate("ranged", "taming");
    kit.learn("ranged", "taming", AbilitySlot.THIRD, 3);
    pet();
    player.setLineOfSight(true);

    draw();
    platform.scheduler().advance(1);

    verify(viewers, never()).clearGlow(eq(player), anyInt());
    verify(viewers, never()).setGlow(eq(player), any(), any(GlowColor.class));
  }

  @Test
  void drawingOnABlockWhoseUseIsDeniedStillOutlinesAHiddenHostile() {
    kit.mutate("ranged", "taming");
    kit.learn("ranged", "taming", AbilitySlot.THIRD, 1);
    pet();
    player.setActiveItem(player.inventory().mainHand());

    adapt.post(Clicks.onDeniedBlock(player, Hand.MAIN_HAND, UseResult.DEFAULT));
    platform.scheduler().advance(1);

    verify(viewers).setGlow(player, zombie, GlowColor.RED);
  }

  @Test
  void aDrawWhoseItemUseIsDeniedOutlinesNothing() {
    kit.mutate("ranged", "taming");
    kit.learn("ranged", "taming", AbilitySlot.THIRD, 1);
    pet();
    player.setActiveItem(player.inventory().mainHand());

    adapt.post(Clicks.onDeniedBlock(player, Hand.MAIN_HAND, UseResult.DENY));
    platform.scheduler().advance(1);

    verify(viewers, never()).setGlow(eq(player), any(), any(GlowColor.class));
  }

  private RangedMob pet() {
    return RangedMob.pet(platform, player, 12.5D, 0.5D);
  }

  private void draw() {
    player.setActiveItem(player.inventory().mainHand());
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private SpotterPet spotter() {
    return (SpotterPet) kit.adaptation("ranged", "taming", AbilitySlot.THIRD).getSignature();
  }
}
