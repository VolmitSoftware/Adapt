package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The Big Game Hunter masterwork widens the damage bonus to elite vanilla mobs the plain adaptation passes over. */
class HunterBigGameMasterworkTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> hunter;
  private HunterBigGameHunter bigGame;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Hunter", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillHunter.class));
    profile = adapt.join(player);
    hunter = adapt.core().getAdaptServer().getSkillRegistry().getSkill("hunter");
    bigGame = (HunterBigGameHunter) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(HunterBigGameHunter.ID);
    profile.getData().getSkillLine("hunter").setAdaptation(bigGame, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"hoglin", "zoglin", "piglin_brute", "ghast", "evoker", "polar_bear", "breeze"})
  void aPlainHitOnAnEliteMobGetsNoBonus(String type) {
    assertThat(hit(mob(type))).isEqualTo(4D);
  }

  @ParameterizedTest
  @ValueSource(strings = {"hoglin", "zoglin", "piglin_brute", "ghast", "evoker", "polar_bear", "breeze"})
  void aMasterworkedHitOnAnEliteMobGetsTheBonus(String type) {
    masterwork();

    assertThat(hit(mob(type))).isCloseTo(4D * (1D + bigGame.getBonusDamage(bigGame.getActiveLevel(player))), within(1.0E-9D));
  }

  @ParameterizedTest
  @ValueSource(strings = {"zombie", "pig"})
  void aMasterworkedHitOnAnOrdinaryMobGetsNoBonus(String type) {
    masterwork();

    assertThat(hit(mob(type))).isEqualTo(4D);
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("hunter");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), hunter)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.setAdaptation(bigGame, 1);
  }

  private FakeLiving mob(String type) {
    FakeLiving mob = platform.world().add(new FakeLiving(Id.minecraft(type), new Loc(platform.world(), 1.5D, 61D, 0.5D)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return mob;
  }

  private double hit(FakeLiving target) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY)).damage();
  }
}
