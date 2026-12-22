package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Hunter, second ability: Culling Throw kills badly wounded mobs and leaps to the next wounded hostile. */
class CullingThrowTest {
  private static final double AXE = AxeThrow.meleeBaseDamage(Id.minecraft("iron_axe"));

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving prey;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillHunter.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    prey = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 4.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aThrowAtTheThresholdCullsTheMob() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_CULLING_THROW);
    prey.setHealth(5D);

    throwAt(prey);

    assertThat(prey.health()).isZero();
    assertThat(cues).isNotEmpty();
  }

  @Test
  void aHigherLevelCullsHealthierMobs() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 1);
    prey.setHealth(6D);
    throwAt(prey);
    assertThat(prey.health()).isPositive();

    axes.bench.kit.learn("axes", "hunter", AbilitySlot.SECOND, 2);
    throwAt(prey);
    assertThat(prey.health()).isZero();
  }

  @Test
  void aMobOverTheMaxHealthCapIsNotCulled() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 3);
    FakeLiving brute = axes.bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(axes.bench.world, 2.5D, 61D, 4.5D)) {
      @Override
      public double maxHealth() {
        return 120D;
      }
    });
    brute.trait(EntityTrait.ENEMY);
    brute.setHealth(10D);

    assertThat(handler().cullable(brute, 3)).isFalse();
    assertThat(handler().cullable(prey, 3)).isFalse();
    prey.setHealth(7D);
    assertThat(handler().cullable(prey, 3)).isTrue();
  }

  @Test
  void elderGuardiansWardensAndRaidCaptainsAreNeverCulled() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 3);
    FakeLiving guardian = wounded("elder_guardian");
    FakeLiving warden = wounded("warden");
    FakeLiving captain = wounded("pillager");
    captain.setEquipment(EquipmentSlot.HEAD, FakeItem.of("white_banner"));

    throwAt(guardian);
    throwAt(warden);
    throwAt(captain);

    assertThat(guardian.health()).isPositive();
    assertThat(warden.health()).isPositive();
    assertThat(captain.health()).isPositive();
  }

  @Test
  void theChainSkipsPetsVillagersAndPassives() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 3);
    prey.setHealth(2D);
    FakeLiving pet = MutationKit.zombie(axes.bench.world, 1.5D, 61D, 4.5D);
    pet.setTameOwner(axes.bench.player.uuid());
    pet.setHealth(4D);
    FakeLiving otherPet = MutationKit.zombie(axes.bench.world, -0.5D, 61D, 4.5D);
    otherPet.setTameOwner(java.util.UUID.randomUUID());
    otherPet.setHealth(4D);
    FakeLiving villager = new FakeLiving(Id.minecraft("villager"), new Loc(axes.bench.world, 0.5D, 61D, 5.5D));
    villager.trait(EntityTrait.VILLAGER);
    axes.bench.world.add(villager);
    villager.setHealth(4D);
    FakeLiving cow = axes.bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(axes.bench.world, 0.5D, 61D, 3.5D)));
    cow.setHealth(4D);
    FakeLiving hostile = MutationKit.zombie(axes.bench.world, 5.5D, 61D, 4.5D);
    hostile.setHealth(4D);

    throwAt(prey);
    axes.bench.advance(CullingThrow.CHAIN_TICKS * 3);

    assertThat(hostile.health()).isZero();
    assertThat(pet.damageTaken()).isZero();
    assertThat(otherPet.damageTaken()).isZero();
    assertThat(villager.damageTaken()).isZero();
    assertThat(cow.damageTaken()).isZero();
  }

  @Test
  void theChainNeverStrikesTheSameCreatureTwice() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 3);
    prey.setHealth(2D);
    FakeLiving wounded = MutationKit.zombie(axes.bench.world, 3.5D, 61D, 4.5D);
    wounded.setHealth(10D);

    throwAt(prey);
    axes.bench.advance(CullingThrow.CHAIN_TICKS * 4);

    assertThat(wounded.damageTaken()).isCloseTo(AXE, within(1.0E-9));
  }

  @Test
  void playersAreNeverExecutedButTakeTheBonusWhenWounded() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 3);
    FakePlayer rival = axes.bench.world.add(new FakePlayer("Rival", new Loc(axes.bench.world, 0.5D, 61D, 6.5D)));
    axes.bench.platform.host().track(rival);
    rival.setHealth(10D);

    throwAt(rival);
    assertThat(rival.damageTaken()).isZero();

    rival.setHealth(4D);
    throwAt(rival);
    assertThat(rival.health()).isPositive();
    assertThat(rival.damageTaken()).isCloseTo(AXE * 0.4D, within(1.0E-9));
  }

  @Test
  void withoutTheAbilityAWoundedMobIsNotCulled() {
    axes.bench.kit.mutate("axes", "hunter");
    prey.setHealth(2D);

    throwAt(prey);

    assertThat(prey.health()).isPositive();
  }

  private FakeLiving wounded(String type) {
    FakeLiving mob = axes.bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(axes.bench.world, 0.5D, 61D, 8.5D)));
    mob.trait(EntityTrait.ENEMY);
    mob.setHealth(2D);
    return mob;
  }

  private void throwAt(FakeLiving target) {
    axes.land(axes.thrown("iron_axe"), target);
  }

  private CullingThrow handler() {
    return axes.bench.handler("axes", "hunter", AbilitySlot.SECOND, CullingThrow.class);
  }
}
