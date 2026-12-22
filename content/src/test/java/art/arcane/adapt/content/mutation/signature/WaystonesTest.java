package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery and Rift, either leading, fill the first ability slot with Waystones. */
class WaystonesTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private MutationKit kit;
  private Omniscience omniscience;
  private PocketRealm realm;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Seeker", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class, SkillRift.class));
    profile = adapt.join(player);
    kit = new MutationKit(adapt, profile);
    omniscience = upgrade("discovery", Omniscience.class);
    realm = upgrade("rift", PocketRealm.class);
    platform.world().structuresAt(new ChunkPos(0, 0), List.of(
        new GeneratedStructure(Id.minecraft("village_plains"), Id.minecraft("jigsaw"), new Box(-8D, 50D, -8D, 8D, 80D, 8D)),
        new GeneratedStructure(Id.minecraft("desert_pyramid"), Id.minecraft("jigsaw"), new Box(9D, 50D, -8D, 15D, 80D, 8D))));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theLevelCapsHowManyWaystonesStand() throws ReflectiveOperationException {
    prepare("rift", "discovery", 1);
    Waystones waystones = (Waystones) kit.adaptation("rift", "discovery", AbilitySlot.FIRST).getSignature();
    List<Omniscience.Structure> found = found();
    assertThat(found).hasSize(2);
    setCaps(waystones, 1, 2, 3);

    waystones.run(player, found.get(0));
    waystones.run(player, found.get(1));

    assertThat(realm.waystone(player, found.get(0).id())).isNotNull();
    assertThat(realm.waystone(player, found.get(1).id())).isNull();
    assertThat(waystones.allowed(3)).isGreaterThan(waystones.allowed(2)).isGreaterThan(waystones.allowed(1));
  }

  @Test
  void theDefaultCapsAreEightSixteenAndTwentyFour() {
    prepare("rift", "discovery", 1);
    Waystones waystones = (Waystones) kit.adaptation("rift", "discovery", AbilitySlot.FIRST).getSignature();

    assertThat(waystones.allowed(1)).isEqualTo(8);
    assertThat(waystones.allowed(2)).isEqualTo(16);
    assertThat(waystones.allowed(3)).isEqualTo(24);
  }

  @Test
  void waystonesNeverUseUpRiftAnchorSlots() throws ReflectiveOperationException {
    prepare("rift", "discovery", 1);
    Waystones waystones = (Waystones) kit.adaptation("rift", "discovery", AbilitySlot.FIRST).getSignature();
    Field base = realm.getConfig().getClass().getDeclaredField("anchorsBase");
    base.setAccessible(true);
    base.setInt(realm.getConfig(), -100);
    assertThat(realm.anchorCap(player)).as("one anchor slot").isEqualTo(1);
    List<Omniscience.Structure> found = found();

    waystones.run(player, found.get(0));
    waystones.run(player, found.get(1));

    assertThat(realm.waystone(player, found.get(0).id())).isNotNull();
    assertThat(realm.waystone(player, found.get(1).id())).isNotNull();
  }

  @Test
  void arrivingAtAWaystoneNamesTheStructure() {
    prepare("rift", "discovery", 1);
    Waystones waystones = (Waystones) kit.adaptation("rift", "discovery", AbilitySlot.FIRST).getSignature();
    Omniscience.Structure village = found().getFirst();
    waystones.run(player, village);
    Loc column = new Loc(platform.world(), village.x() + 0.5D, 61D, village.z() + 0.5D);

    RiftTeleports.travelling(player, column);
    adapt.post(new PlayerTeleportEvent(player, player.location(), column, TeleportCause.PLUGIN));
    platform.scheduler().advance(4);

    assertThat(player.actionBars()).anyMatch((String line) -> line.contains(village.name()));
  }

  @Test
  void nothingIsOfferedWithoutTheMutationOrPocketRealm() {
    kit.mutate("rift", "discovery");
    profile.getData().getSkillLine("discovery").setAdaptation(omniscience, 1);
    loot();
    Waystones waystones = (Waystones) kit.adaptation("rift", "discovery", AbilitySlot.FIRST).getSignature();
    Omniscience.Structure village = found().getFirst();
    assertThat(waystones.label(player, village)).as("not learned").isNull();

    kit.learn("rift", "discovery", AbilitySlot.FIRST, 3);
    assertThat(waystones.label(player, village)).as("no Pocket Realm").isNull();
    waystones.run(player, village);

    assertThat(realm.anchors(player)).isEmpty();
  }

  private void setCaps(Waystones waystones, int... caps) throws ReflectiveOperationException {
    Field field = waystones.getConfig().getClass().getDeclaredField("waystonesByLevel");
    field.setAccessible(true);
    field.set(waystones.getConfig(), caps);
  }

  private void prepare(String lead, String partner, int level) {
    kit.mutate(lead, partner);
    profile.getData().getSkillLine("discovery").setAdaptation(omniscience, 1);
    profile.getData().getSkillLine("rift").setAdaptation(realm, 3);
    kit.learn(lead, partner, AbilitySlot.FIRST, level);
    loot();
  }

  private void loot() {
    adapt.post(new PlayerLootGenerateEvent(player, new Loc(platform.world(), 0D, 62D, 0D)));
    adapt.post(new PlayerLootGenerateEvent(player, new Loc(platform.world(), 12D, 62D, 0D)));
  }

  private List<Omniscience.Structure> found() {
    return omniscience.structures(player);
  }

  private <A extends Adaptation<?>> A upgrade(String skill, Class<A> type) {
    return SkillHost.of(kit.registry().getSkill(skill)).getUpgrades().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
  }
}
