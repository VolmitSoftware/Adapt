package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftEnderTaglock;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.fx.ViewerGlowPort;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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

/** Rift leading Discovery, second ability: Tagged Study reads and outlines a creature you tag with Ender Taglock. */
class TaggedStudyTest {
  private static final Id PEARL = Id.minecraft("ender_pearl");

  @TempDir
  Path data;

  private TestPlatform platform;
  private ViewerHost viewers;
  private TestAdapt adapt;
  private FakePlayer player;
  private MutationKit kit;

  @BeforeEach
  void start() {
    viewers = mock(ViewerHost.class);
    platform = TestPlatform.builder(data).viewers(viewers).build();
    player = platform.player("Scholar", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class, SkillDiscovery.class));
    kit = new MutationKit(adapt, adapt.join(player));
  }

  @AfterEach
  void stop() {
    ViewerGlowPort.current().discardViewer(player.uuid());
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aTaggedCreatureIsReadAndOutlinedForTheFirstLevelTime() {
    kit.mutate("rift", "discovery");
    kit.learn("rift", "discovery", AbilitySlot.SECOND, 1);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 0.5D, 61D, 2.5D);

    tag(zombie);

    verify(viewers).setGlow(player, zombie, GlowColor.LIGHT_PURPLE);
    assertThat(player.actionBars()).isNotEmpty();
    platform.scheduler().advance(199);
    verify(viewers, never()).clearGlow(eq(player), anyInt());
    platform.scheduler().advance(2);
    verify(viewers).clearGlow(player, zombie.entityId());
  }

  @Test
  void theTopLevelOutlineOutlastsTheFirstLevelOne() {
    kit.mutate("rift", "discovery");
    kit.learn("rift", "discovery", AbilitySlot.SECOND, 3);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 0.5D, 61D, 2.5D);

    tag(zombie);
    platform.scheduler().advance(500);

    verify(viewers, never()).clearGlow(eq(player), anyInt());
  }

  @Test
  void aHitWithoutTheLearnedAbilityOutlinesNothing() {
    kit.mutate("rift", "discovery");
    FakeLiving zombie = MutationKit.zombie(platform.world(), 0.5D, 61D, 2.5D);

    tag(zombie);

    verify(viewers, never()).setGlow(eq(player), any(), any(GlowColor.class));
  }

  /** The hit as Ender Taglock leaves it once it has tagged the target: cancelled, with the tagged pearl in hand. */
  private EntityDamageByEntityEvent tag(FakeLiving target) {
    FakeItem pearl = new FakeItem(PEARL, 1);
    pearl.data().set(DataKey.adapt(RiftEnderTaglock.TARGET_KEY_NAME, DataCodecs.STRING), target.uuid().toString());
    player.setSneaking(true);
    player.holding(pearl);
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY);
    hit.setCancelled(true);
    return adapt.post(hit);
  }
}
