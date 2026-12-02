package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** On Bukkit with a vanilla client, sneak + right-click must arm the charge with the hands a client sends it for. */
class UnarmedBatteringChargeArmTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private UnarmedBatteringCharge charge;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Rammer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class));
    AdaptPlayer profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    charge = (UnarmedBatteringCharge) registry.getAdaptation(UnarmedBatteringCharge.ID);
    profile.getData().getSkillLine("unarmed").setAdaptation(charge, 1);
    PlayerApi.directory().require(player).preferences()
        .set(UnarmedBatteringCharge.ID, UnarmedPreferences.ARM, CommonPreferences.Toggle.ON);
    player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void sneakRightClickOnABlockArmsBareFists() throws Exception {
    platform.world().set(0, 60, 1, "stone");

    adapt.post(use(InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, FakeItem.empty(), platform.world().blockAt(0, 60, 1)));

    assertThat(armed()).containsKey(player.uuid());
  }

  @Test
  void sneakRightClickWithAnOffHandShieldArms() throws Exception {
    player.inventory().setHand(Hand.OFF_HAND, FakeItem.of("shield"));

    adapt.post(use(InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, FakeItem.of("shield"), null));

    assertThat(armed()).containsKey(player.uuid());
  }

  @Test
  void anOffHandClickBehindAMainHandItemDoesNotArm() throws Exception {
    player.holding(FakeItem.of("stone"));

    adapt.post(use(InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND, FakeItem.empty(), null));

    assertThat(armed()).doesNotContainKey(player.uuid());
  }

  private PlayerInteractEvent use(InteractAction action, Hand hand, ItemRef item, BlockRef block) {
    return new PlayerInteractEvent(player, action, hand, item, block, null, null, UseResult.DEFAULT, UseResult.DEFAULT);
  }

  @SuppressWarnings("unchecked")
  private Map<UUID, Long> armed() throws Exception {
    Field field = UnarmedBatteringCharge.class.getDeclaredField("armedUntil");
    field.setAccessible(true);
    return (Map<UUID, Long>) field.get(charge);
  }
}
