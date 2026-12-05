package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RangedCalledShotTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRanged ranged;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Archer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class));
    profile = adapt.join(player);
    ranged = (SkillRanged) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("ranged");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aShotHeldPastTheFocusTimePiercesTwoMoreTargets() throws Exception {
    masterwork();
    draw();
    heldFor(2600L);

    FakeProjectile arrow = loose();
    platform.scheduler().advance(2);

    assertThat(arrow.pierceLevel()).isEqualTo(2);
  }

  @Test
  void aShotLoosedAtOnceIsNotFocused() {
    masterwork();
    draw();

    FakeProjectile arrow = loose();
    platform.scheduler().advance(2);

    assertThat(arrow.pierceLevel()).isZero();
  }

  @Test
  void aLongDrawDoesNothingWithoutMasterwork() {
    draw();

    FakeProjectile arrow = loose();
    platform.scheduler().advance(2);

    assertThat(arrow.pierceLevel()).isZero();
  }

  private void draw() {
    FakeItem bow = FakeItem.tool(Id.minecraft("bow"), 384);
    player.holding(bow);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bow, null, null, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private FakeProjectile loose() {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, 62.5D, 0.5D));
    arrow.setShooter(player);
    adapt.post(new EntityShootBowEvent(player, FakeItem.tool(Id.minecraft("bow"), 384), null, arrow, Hand.MAIN_HAND, 1F, true));
    return arrow;
  }

  /** Backdates the held draw, standing in for the time the player kept the string back. */
  @SuppressWarnings("unchecked")
  private void heldFor(long millis) throws Exception {
    Field field = SkillRanged.class.getDeclaredField("draws");
    field.setAccessible(true);
    Map<UUID, Object> draws = (Map<UUID, Object>) field.get(ranged);
    Class<?> type = Class.forName(SkillRanged.class.getName() + "$Draw");
    Constructor<?> constructor = type.getDeclaredConstructor(long.class, long.class);
    constructor.setAccessible(true);
    assertThat(draws).containsKey(player.uuid());
    draws.put(player.uuid(), constructor.newInstance(System.currentTimeMillis() - millis, 2500L));
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("ranged");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), ranged)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
