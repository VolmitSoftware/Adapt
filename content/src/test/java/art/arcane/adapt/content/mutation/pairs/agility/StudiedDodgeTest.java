package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Discovery, third ability: Studied Dodge sidesteps shots from species you have hunted. */
class StudiedDodgeTest {
  private static final int SHOTS = 400;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ExplorersLuck luck;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theChanceScalesWithBankedKills() {
    learn(1);
    hunt("skeleton", 100);
    hunt("stray", 1);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 6.5D);
    AgilityMob stray = AgilityMob.at(bench, "stray", 6.5D, 0.5D);
    walk();

    int known = dodged(skeleton);
    int glimpsed = dodged(stray);

    assertThat(luck.knowledge(bench.player, Id.minecraft("skeleton"))).isEqualTo(1D);
    assertThat(known).isBetween(150, 250);
    assertThat(glimpsed).isLessThan(known / 2);
    assertThat(glimpsed).isPositive();
  }

  @Test
  void aHigherLevelDodgesAKnownSpeciesMoreOften() {
    learn(3);
    hunt("skeleton", 100);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 6.5D);
    walk();

    assertThat(dodged(skeleton)).isGreaterThan(320);
  }

  @Test
  void anUnkilledSpeciesGetsNoWalkingDodge() {
    learn(3);
    hunt("skeleton", 100);
    AgilityMob pillager = AgilityMob.at(bench, "pillager", 6.5D, 0.5D);
    walk();

    assertThat(dodged(pillager)).isZero();
  }

  @Test
  void aBossIsDodgedOnlyWhileSprintingAndNeverAboveUntouchablesChance() {
    learn(3);
    hunt("wither", 100);
    AgilityParents.untouchableDodgeChance(bench, 0.3D);
    AgilityMob wither = AgilityMob.at(bench, "wither", 0.5D, 6.5D);

    walk();
    int walking = dodged(wither);
    bench.player.setSprinting(true);
    int sprinting = dodged(wither);

    assertThat(walking).isZero();
    assertThat(sprinting).isBetween(80, 160);
  }

  @Test
  void aKnownSpeciesIsDodgedMoreWhileSprinting() {
    learn(1);
    hunt("skeleton", 100);
    AgilityParents.untouchableDodgeChance(bench, 0.3D);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 6.5D);
    bench.player.setSprinting(true);
    AgilityParents.move(bench);

    assertThat(dodged(skeleton)).isBetween(200, 300);
  }

  @Test
  void farmedKillsDoNotRaiseTheChance() {
    learn(3);
    Prey farmed = prey("skeleton");
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);
    kill(farmed);
    double afterFarm = luck.knowledge(bench.player, Id.minecraft("skeleton"));
    kill(prey("skeleton"));

    assertThat(afterFarm).isZero();
    assertThat(luck.knowledge(bench.player, Id.minecraft("skeleton"))).isPositive();
  }

  @Test
  void playersAreDodgedOnlyWhileSprintingAndNeverAboveUntouchablesChance() {
    learn(3);
    AgilityParents.untouchableDodgeChance(bench, 0.3D);
    FakePlayer archer = bench.platform.player("Archer", 6.5D, SignatureBench.Y, 0.5D);

    walk();
    int walking = dodged(archer);
    bench.player.setSprinting(true);
    int sprinting = dodged(archer);

    assertThat(walking).isZero();
    assertThat(sprinting).isBetween(80, 160);
  }

  private int dodged(FakeLiving shooter) {
    int dodged = 0;
    for (int shot = 0; shot < SHOTS; shot++) {
      dodged += AgilityParents.shot(bench, shooter).isCancelled() ? 1 : 0;
    }
    return dodged;
  }

  private void walk() {
    bench.player.setSprinting(false);
    AgilityParents.move(bench);
  }

  /** Kills of {@code species} banked straight through Explorer's Luck, as unfarmed kills are. */
  private void hunt(String species, int kills) {
    for (int kill = 0; kill < kills; kill++) {
      luck.killOwned(bench.player, Id.minecraft(species));
    }
  }

  private Prey prey(String species) {
    Prey prey = bench.world.add(new Prey(Id.minecraft(species), new Loc(bench.world, 3.5D, SignatureBench.Y, 3.5D)));
    prey.killer = bench.player;
    return prey;
  }

  private void kill(Prey victim) {
    bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK, List.of(), 0));
    bench.advance(1);
  }

  private void learn(int level) {
    bench.ability("agility", "discovery", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
    luck = AgilityParents.learn(bench, "discovery", ExplorersLuck.class, 1);
  }

  /** A creature the bench player is credited with killing. */
  private static final class Prey extends FakeLiving {
    private PlayerRef killer;

    Prey(Id type, Loc at) {
      super(type, at);
    }

    @Override
    public PlayerRef killer() {
      return killer;
    }
  }
}
