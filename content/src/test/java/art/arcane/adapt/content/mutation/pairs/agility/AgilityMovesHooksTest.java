package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.AgilitySlipstreamSlide;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class AgilityMovesHooksTest {
  private static final Id KEY = Id.adapt("test/airtime");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Runner", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class, SkillStealth.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    AgilityMoves.Airtime.end(player.uuid());
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void airtimeCountersCapAndClearOnLanding() {
    UUID target = UUID.randomUUID();
    player.setOnGround(false);

    assertThat(AgilityMoves.Airtime.take(player, KEY, 2)).isTrue();
    assertThat(AgilityMoves.Airtime.take(player, KEY, 2)).isTrue();
    assertThat(AgilityMoves.Airtime.take(player, KEY, 2)).isFalse();
    assertThat(AgilityMoves.Airtime.count(player, KEY)).isEqualTo(2);
    assertThat(AgilityMoves.Airtime.first(player, KEY, target)).isTrue();
    assertThat(AgilityMoves.Airtime.first(player, KEY, target)).isFalse();

    new AgilityMoves.AirtimeEnds().on(new PlayerMoveEvent(player, player.location(), player.location()));
    assertThat(AgilityMoves.Airtime.count(player, KEY)).isEqualTo(2);
    player.setOnGround(true);
    new AgilityMoves.AirtimeEnds().on(new PlayerMoveEvent(player, player.location(), player.location()));

    assertThat(AgilityMoves.Airtime.count(player, KEY)).isZero();
    assertThat(AgilityMoves.Airtime.first(player, KEY, target)).isTrue();
  }

  @Test
  void slidesAreLoggedAsMoves() {
    assertThat(AgilityMoves.movedWithin(player, 10_000L)).isFalse();
    learn(AgilitySlipstreamSlide.class, 1);
    player.setSprinting(true);
    player.setOnGround(true);
    run();

    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(AgilityMoves.movedWithin(player, 10_000L, AgilityMoves.MoveKind.SLIDE)).isTrue();
    assertThat(AgilityMoves.movedWithin(player, 10_000L, AgilityMoves.MoveKind.DASH)).isFalse();
    assertThat(AgilityMoves.lastMove(player).kind()).isEqualTo(AgilityMoves.MoveKind.SLIDE);
  }

  @Test
  void airChargesRefundAndDashesAreSpotted() {
    learn(AgilityAirDash.class, 1);
    AtomicInteger dashes = new AtomicInteger();
    AgilityMoves.DashSpotter.onDash(KEY, (PlayerRef p) -> dashes.incrementAndGet());
    player.setSprinting(true);
    player.setOnGround(true);
    run();
    player.setOnGround(false);
    run();
    player.setVelocity(Vec3.ZERO);

    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, null, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
    AgilityDash.onDash(KEY, (AgilityDash.DashStart start) -> {
    });

    assertThat(dashes.get()).isEqualTo(1);
    assertThat(AgilityMoves.refundAirCharges(player, 2)).isTrue();
    assertThat(AgilityMoves.refundAirCharges(player, 1)).isFalse();
    player.setOnGround(true);
    assertThat(AgilityMoves.refundAirCharges(player, 1)).isFalse();
  }

  @Test
  void highJumpSpotterSeesSkyrunnersGroundJump() {
    mutate();
    Skyrunner sky = upgrade(Skyrunner.class, 1);
    AtomicInteger spotted = new AtomicInteger();
    AgilityMoves.HighJumpSpotter spotter = new AgilityMoves.HighJumpSpotter(sky, true, (PlayerRef p) -> true,
        (PlayerRef p) -> spotted.incrementAndGet());
    player.setOnGround(true);
    player.setSneaking(true);

    adapt.post(new PlayerJumpEvent(player, player.location()));
    spotter.cancel();
    adapt.post(new PlayerJumpEvent(player, player.location()));

    assertThat(spotted.get()).isEqualTo(1);
  }

  private void run() {
    Loc from = player.location();
    Loc to = from.add(0D, 0D, 0.2D);
    player.moveTo(to);
    adapt.post(new PlayerMoveEvent(player, from, to));
  }

  private void mutate() {
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("agility", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("agility"), registry.getSkill("stealth"), "Runner"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type, int level) {
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    A upgrade = SkillHost.of(registry.getSkill("agility")).getUpgrades().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("agility").setAdaptation(upgrade, level);
    return upgrade;
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("agility");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("agility").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
