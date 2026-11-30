package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophySkinner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Hunter, first ability: Scent Brew trails what your brews reach, and cleans kills at the top. */
class ScentBrewTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHunter.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aSplashedMobStartsATrail() {
    bench.ability("brewing", "hunter", AbilitySlot.FIRST, 1);
    ScentBrew ability = bench.handler("brewing", "hunter", AbilitySlot.FIRST, ScentBrew.class);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);

    assertThat(ability.hasTickDemand()).isTrue();
  }

  @Test
  void aTopLevelKillOnTheTrailCanDropATrophy() {
    bench.ability("brewing", "hunter", AbilitySlot.FIRST, 3);
    HunterTrophySkinner skinner = PairAbility.owned(HunterTrophySkinner.ID, HunterTrophySkinner.class);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), zombie.location(), zombie);

    int trophies = 0;
    for (int kill = 0; kill < 40 && trophies == 0; kill++) {
      FakeLiving prey = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);
      BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"), prey.location(), prey);
      EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(prey, bench.player, bench.player, bench.player,
          DamageCause.ENTITY_ATTACK, List.of(), 0));
      trophies += death.drops().size();
    }

    assertThat(skinner).isNotNull();
    assertThat(trophies).isPositive();
  }

  @Test
  void aSplashSomeoneElseBrewedLeavesNoTrail() {
    bench.ability("brewing", "hunter", AbilitySlot.FIRST, 3);
    ScentBrew ability = bench.handler("brewing", "hunter", AbilitySlot.FIRST, ScentBrew.class);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    BrewTestKit.splash(bench, Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("poison")), zombie.location(), zombie);

    assertThat(ability.hasTickDemand()).isFalse();
  }
}
