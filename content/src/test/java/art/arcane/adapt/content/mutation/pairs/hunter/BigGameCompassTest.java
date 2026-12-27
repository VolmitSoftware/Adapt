package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.TrackersCompass;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.AdaptPorts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Discovery, first ability: Big Game Compass reads out nearby big game. */
class BigGameCompassTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MarkPort.class);
    hunter.close();
  }

  @Test
  void aRavagerWithinReachIsReadOutWithItsDistance() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);
    hunter.mob("ravager", 0.5D, 40.5D, EntityTrait.MONSTER);

    hunter.tick(AbilitySlot.FIRST);

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Ravager").contains("40"));
  }

  @Test
  void theTopLevelReachesFarther() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);
    hunter.mob("warden", 0.5D, 100.5D, EntityTrait.MONSTER);

    hunter.tick(AbilitySlot.FIRST);

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Warden"));
  }

  @Test
  void aRavagerPastTheFirstLevelReachIsNotShown() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);
    hunter.mob("ravager", 0.5D, 90.5D, EntityTrait.MONSTER);

    hunter.tick(AbilitySlot.FIRST);

    assertThat(hunter.bench.player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Ravager"));
  }

  @Test
  void aWildHoglinIsAnnouncedOnce() {
    learn(1);
    hoglin(0.5D, 40.5D);

    tick(3);

    assertThat(bars("Hoglin")).isEqualTo(1);
  }

  @Test
  void aSecondHoglinInTheHerdDoesNotReannounce() {
    learn(1);
    hoglin(0.5D, 30.5D);
    hoglin(6.5D, 34.5D);

    tick(1);
    hunter.bench.player.moveTo(new Loc(hunter.bench.world, 6.5D, 61D, 20.5D));
    tick(2);

    assertThat(bars("Hoglin")).isEqualTo(1);
  }

  @Test
  void aNewHoglinInsideTheQuietTimeIsNotAnnounced() {
    BigGameCompass compass = learn(1);
    PairCooldowns.set(compass, 0L);
    HunterMob first = hoglin(0.5D, 30.5D);
    tick(1);
    first.remove();
    tick(1);

    hoglin(0.5D, -30.5D);
    tick(1);

    assertThat(bars("Hoglin")).isEqualTo(1);
  }

  @Test
  void aNewHoglinAfterTheQuietTimeIsAnnouncedAgain() {
    BigGameCompass compass = learn(1);
    PairCooldowns.set(compass, 0L);
    HunterBench.Clock clock = hunter.clock();
    HunterMob first = hoglin(0.5D, 30.5D);
    tick(1);
    first.remove();
    tick(1);
    clock.advance(compass.getConfig().speciesQuietMillis + 1L);

    hoglin(0.5D, -30.5D);
    tick(1);

    assertThat(bars("Hoglin")).isEqualTo(2);
  }

  @Test
  void aRavagerReplacesAHoglinQuarry() {
    BigGameCompass compass = learn(1);
    PairCooldowns.set(compass, 0L);
    hoglin(0.5D, 20.5D);
    tick(1);

    hunter.mob("ravager", 0.5D, 50.5D, EntityTrait.MONSTER);
    tick(2);

    assertThat(bars("Hoglin")).isEqualTo(1);
    assertThat(bars("Ravager")).isEqualTo(2);
  }

  @Test
  void aRavagerStaysOnTheStripEachTick() {
    learn(1);
    hunter.mob("ravager", 0.5D, 40.5D, EntityTrait.MONSTER);

    tick(3);

    assertThat(bars("Ravager")).isEqualTo(3);
  }

  @Test
  void theQuarryStaysReadableWhileOmniscienceReadsACreature() {
    learn(1);
    Omniscience omniscience = hunter.bench.upgrade("discovery", Omniscience.class, 3);
    omniscience.pinPoint(hunter.bench.player, new Loc(hunter.bench.world, 900D, 61D, 0D), Text.literal("Mill by the old river"));
    omniscience.pinPoint(hunter.bench.player, new Loc(hunter.bench.world, 0D, 61D, 900D), Text.literal("Storehouse on a hill"));
    HunterMob zombie = hunter.zombie(0.5D, 4.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 2D);
    zombie.setAttributeBase(Attributes.ATTACK_DAMAGE, 3D);
    zombie.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.23D);
    zombie.setAttributeBase(Attributes.FOLLOW_RANGE, 35D);
    hunter.mob("ravager", 0.5D, 40.5D, EntityTrait.MONSTER);
    AdaptHud.start();
    try {
      omniscience.onTick();
      hunter.bench.advance(1);
      tick(1);

      assertThat(hunter.bench.player.actionBars().getLast()).contains("Zombie").contains("Ravager: 40 blocks")
          .contains("Mill by the old river");
    } finally {
      AdaptHud.stop();
    }
  }

  @Test
  void theTrackersCompassKindIsSkipped() {
    learn(1);
    hunter.bench.upgrade("hunter", ApexPredator.class, 1);
    // The held compass has its own half-second readout. Keep it equipped but
    // isolate the Big Game Compass pulses from that independent source of HUD text.
    ApexPredator apex = PairAbility.owned(Id.adapt("hunter/upgrade/apex_predator"), ApexPredator.class);
    assertThat(apex).isNotNull();
    apex.setInterval(3_600_000L);
    Id kind = Id.minecraft("hoglin");
    hunter.bench.player.holding(trackersCompass(kind));
    assertThat(TrackersCompass.trackedKind(hunter.bench.player)).isEqualTo(kind);
    hoglin(0.5D, 30.5D);

    tick(2);

    assertThat(bars("Hoglin")).isZero();
    hunter.bench.player.holding(FakeItem.tool("iron_sword", 250));
    tick(2);
    assertThat(bars("Hoglin")).isEqualTo(1L);
  }

  @Test
  void anIronGolemIsIgnored() {
    learn(3);
    hunter.mob("iron_golem", 0.5D, 20.5D, EntityTrait.GOLEM);

    tick(2);

    assertThat(hunter.bench.player.actionBars()).isEmpty();
  }

  @Test
  void aBredHoglinIsIgnored() {
    learn(3);
    HunterMob bred = hoglin(0.5D, 20.5D);
    MobOrigin.record(bred, CreatureSpawnEvent.Reason.BREEDING);

    tick(2);

    assertThat(bars("Hoglin")).isZero();
  }

  @Test
  void aZombieIsIgnored() {
    learn(3);
    hunter.zombie(0.5D, 20.5D);

    tick(2);

    assertThat(hunter.bench.player.actionBars()).isEmpty();
  }

  @Test
  void withoutOmniscienceNothingIsShown() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.mob("ravager", 0.5D, 20.5D, EntityTrait.MONSTER);

    hunter.tick(AbilitySlot.FIRST);

    assertThat(hunter.bench.player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Ravager"));
  }

  @Test
  void theQuarryIsBothPointedAtAndOutlined() {
    HunterMarks marks = draws();
    learn(1);
    HunterMob ravager = hunter.mob("ravager", 0.5D, 40.5D, EntityTrait.MONSTER);

    tick(1);

    assertThat(marks.pointedAt()).containsExactly(ravager.location());
    assertThat(marks.outlined()).containsExactly(ravager.uuid());
  }

  @Test
  void theMarksOfALostQuarryAreCleared() {
    HunterMarks marks = draws();
    learn(1);
    HunterMob ravager = hunter.mob("ravager", 0.5D, 40.5D, EntityTrait.MONSTER);
    tick(1);

    ravager.remove();
    tick(1);

    assertThat(marks.pointedAt()).isEmpty();
    assertThat(marks.outlined()).isEmpty();
  }

  private static HunterMarks draws() {
    HunterMarks marks = new HunterMarks();
    AdaptPorts.install(MarkPort.class, marks);
    return marks;
  }

  private BigGameCompass learn(int level) {
    hunter.learn(AbilitySlot.FIRST, level);
    // Omniscience redraws its readout by the real clock, which would show the line more often than the compass pulses.
    hunter.bench.upgrade("discovery", Omniscience.class, 1).setInterval(3_600_000L);
    return hunter.bench.handler("hunter", "discovery", BigGameCompass.class);
  }

  private HunterMob hoglin(double x, double z) {
    return hunter.mob("hoglin", x, z, EntityTrait.MONSTER, EntityTrait.ANIMAL);
  }

  private void tick(int times) {
    for (int i = 0; i < times; i++) {
      hunter.tick(AbilitySlot.FIRST);
    }
  }

  private long bars(String name) {
    return hunter.bench.player.actionBars().stream().filter((String bar) -> bar.contains(name)).count();
  }

  private static ItemRef trackersCompass(Id kind) {
    TrackersCompass tool = (TrackersCompass) PairAbility.owned(Id.adapt("hunter/upgrade/apex_predator"), ApexPredator.class)
        .getTools().getFirst();
    ItemRef item = tool.create(new TrackersCompass.Data());
    item.data().set(DataKey.of(TrackersCompass.ID, DataCodecs.STRING),
        "{\"kinds\":[\"" + kind + "\"],\"selected\":0,\"killed\":[]}");
    return item;
  }
}
