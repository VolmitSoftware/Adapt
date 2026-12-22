package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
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
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Discovery, second ability: Studied Strike. */
class StudiedStrikeTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final double HIT = 10D;
  private static final double ARMOR = 10D;
  /** A bank so small its bonus does not move the armor sums. */
  private static final double TRACE = 1.0E-9D;

  @TempDir
  Path data;

  private KineticsBench k;
  private Outlines outlines;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "discovery", SkillDiscovery.class);
    k.holdMace();
    outlines = new Outlines();
    AdaptPorts.install(MarkPort.class, outlines);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MarkPort.class);
    k.close();
  }

  @Test
  void aSmashOnAStudiedSpeciesIgnoresPartOfItsArmor() {
    k.learn(AbilitySlot.SECOND, 1, StudiedStrike.class);
    study(TRACE);
    FakeLiving zombie = armored(1.5D, 0.5D);

    EntityDamageByEntityEvent e = k.bench.adapt.post(k.damage(zombie, "mace_smash", HIT));

    assertThat(CombatMath.armorReduced(e.damage(), ARMOR, 0D))
        .isCloseTo(0.4D * HIT + 0.6D * CombatMath.armorReduced(HIT, ARMOR, 0D), within(0.01D));
  }

  @Test
  void theTopLevelIgnoresAllOfIt() {
    k.learn(AbilitySlot.SECOND, 3, StudiedStrike.class);
    study(TRACE);
    FakeLiving zombie = armored(1.5D, 0.5D);

    EntityDamageByEntityEvent e = k.bench.adapt.post(k.damage(zombie, "mace_smash", HIT));

    assertThat(CombatMath.armorReduced(e.damage(), ARMOR, 0D)).isCloseTo(HIT, within(0.01D));
  }

  @Test
  void anUnstudiedSpeciesTakesTheHitAsItCame() {
    k.learn(AbilitySlot.SECOND, 3, StudiedStrike.class);
    FakeLiving zombie = armored(1.5D, 0.5D);

    EntityDamageByEntityEvent e = k.bench.adapt.post(k.damage(zombie, "mace_smash", HIT));

    assertThat(e.damage()).isEqualTo(HIT);
  }

  @Test
  void aPlainMaceSwingIsNotASmash() {
    k.learn(AbilitySlot.SECOND, 3, StudiedStrike.class);
    study(TRACE);
    FakeLiving zombie = armored(1.5D, 0.5D);

    EntityDamageByEntityEvent e = k.bench.adapt.post(k.damage(zombie, "player_attack", HIT));

    assertThat(e.damage()).isEqualTo(HIT);
  }

  @Test
  void playersNeverCount() {
    k.learn(AbilitySlot.SECOND, 3, StudiedStrike.class);
    FakePlayer rival = k.bench.world.add(new FakePlayer("Rival", new Loc(k.bench.world, 1.5D, SignatureBench.Y, 0.5D)));
    rival.setAttributeBase(Attributes.ARMOR, ARMOR);

    EntityDamageByEntityEvent e = k.bench.adapt.post(k.damage(rival, "mace_smash", HIT));

    assertThat(e.damage()).isEqualTo(HIT);
  }

  @Test
  void theNotesBonusCountsTwice() {
    k.learn(AbilitySlot.SECOND, 1, StudiedStrike.class);
    k.bench.upgrade("discovery", ExplorersLuck.class, 1);
    study(2D);
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    zombie.withoutAttributes(Attributes.ARMOR);
    DiscoveryFieldNotes notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    double bonus = notes.bonus(k.bench.player, ZOMBIE);
    double plain = k.bench.adapt.post(k.damage(k.zombie(3.5D, 0.5D), "player_attack", HIT)).damage();

    EntityDamageByEntityEvent e = k.bench.adapt.post(k.damage(zombie, "mace_smash", HIT));

    assertThat(bonus).isPositive();
    assertThat(e.damage()).isCloseTo(plain + bonus, within(1.0E-6D));
  }

  @Test
  void aRunningSpearHitCountsAndAStandingOneDoesNot() {
    k.learn(AbilitySlot.SECOND, 3, StudiedStrike.class);
    k.holdSpear();
    study(TRACE);
    FakeLiving zombie = armored(0.5D, 2.5D);

    EntityDamageByEntityEvent standing = k.bench.adapt.post(k.damage(zombie, "player_attack", HIT));
    assertThat(standing.damage()).isEqualTo(HIT);

    move(0.5D);
    EntityDamageByEntityEvent running = k.bench.adapt.post(k.damage(zombie, "player_attack", HIT));
    assertThat(CombatMath.armorReduced(running.damage(), ARMOR, 0D)).isCloseTo(HIT, within(0.01D));
  }

  @Test
  void theHitOutlinesThatSpeciesWithinSixteenBlocks() {
    k.learn(AbilitySlot.SECOND, 1, StudiedStrike.class);
    study(TRACE);
    FakeLiving struck = armored(1.5D, 0.5D);
    FakeLiving near = k.zombie(10.5D, 0.5D);
    FakeLiving far = k.zombie(20.5D, 0.5D);
    FakeLiving other = k.bench.world.add(new FakeLiving(Id.minecraft("skeleton"),
        new Loc(k.bench.world, 3.5D, SignatureBench.Y, 0.5D)));

    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      k.bench.adapt.post(k.damage(struck, "mace_smash", HIT));
      assertThat(spy.named("studied_strike")).hasSize(1);
    }

    assertThat(outlines.keys).contains(struck.uuid().toString(), near.uuid().toString())
        .doesNotContain(far.uuid().toString(), other.uuid().toString());
    assertThat(outlines.ticks).containsOnly(100);
  }

  private FakeLiving armored(double x, double z) {
    FakeLiving zombie = k.zombie(x, z);
    zombie.setAttributeBase(Attributes.ARMOR, ARMOR);
    zombie.setAttributeBase(Attributes.ARMOR_TOUGHNESS, 0D);
    return zombie;
  }

  private void study(double bonus) {
    PlayerProfile profile = k.bench.handler("kinetics", "discovery", AbilitySlot.SECOND, StudiedStrike.class)
        .getPlayer(k.bench.player);
    SpeciesNotes.record(profile, ZOMBIE, bonus, 99D);
  }

  private void move(double dz) {
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at.add(0D, 0D, -dz), at));
  }

  /** Entity outlines drawn, by key and length. */
  private static final class Outlines implements MarkPort {
    final List<String> keys = new CopyOnWriteArrayList<>();
    final List<Integer> ticks = new CopyOnWriteArrayList<>();

    @Override
    public boolean renders(PlayerRef viewer) {
      return true;
    }

    @Override
    public boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style,
                          int durationTicks) {
      keys.add(key);
      ticks.add(durationTicks);
      return true;
    }
  }
}
