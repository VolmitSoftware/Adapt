package art.arcane.adapt.content.adaptation.chronos.upgraded;

import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** A rewind tells its observers whether a killing blow spent it or the player chose it. */
class SecondChanceReturnTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private final List<SecondChance.Return> paths = new CopyOnWriteArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Rewinder", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class, SkillStealth.class));
    AdaptPlayer profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("chronos", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("chronos"), registry.getSkill("stealth"), "Rewinder"))
        .isEqualTo(SkillMutations.Result.MUTATED);
    SecondChance secondChance = SkillHost.of(registry.getSkill("chronos")).getUpgrades().stream()
        .filter(SecondChance.class::isInstance).map(SecondChance.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("chronos").setAdaptation(secondChance, 1);
    secondChance.observe((who, path, landed) -> paths.add(path));
    Loc mark = player.location();
    adapt.post(new PlayerMoveEvent(player, mark, mark));
    player.teleport(new Loc(platform.world(), 12.5D, 61D, 0.5D), TeleportCause.PLUGIN);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aChosenRewindIsNoDeathSave() {
    player.setSneaking(true);

    adapt.post(new PlayerSwapHandItemsEvent(player, player.inventory().offHand(), player.inventory().mainHand()));
    platform.scheduler().advance(1);

    assertThat(paths).isNotEmpty().allMatch((SecondChance.Return path) -> !path.deathSave());
  }

  @Test
  void aKillingBlowsRewindIsADeathSave() {
    adapt.post(new EntityDamageEvent(player, DamageCause.MAGIC, Id.minecraft("magic"), 500D, FinalDamage.IDENTITY));
    platform.scheduler().advance(1);

    assertThat(paths).isNotEmpty().allMatch(SecondChance.Return::deathSave);
  }
}
