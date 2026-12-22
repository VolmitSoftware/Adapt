package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Hunter, first ability: Headwall raises the ground across the path of a hit mob that flees. */
class HeadwallTest {
  private static final int Y = SignatureBench.Y;
  private static final Id GRASS = Id.minecraft("grass_block");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private Headwall wall;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "hunter", SkillHunter.class);
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 14; z++) {
        rig.bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("grass_block"));
      }
    }
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private Headwall learn(int level) {
    wall = rig.learn(AbilitySlot.FIRST, level, Headwall.class);
    return wall;
  }

  private FakeLiving mob(String type, double z) {
    AbilityHitLiving mob = new AbilityHitLiving(rig.bench.adapt, rig.adaptationOf("architect", ArchitectBrickbat.class),
        Id.minecraft(type), new Loc(rig.bench.world, 0.5D, Y, z));
    mob.trait(EntityTrait.ENEMY);
    rig.bench.world.add(mob);
    rig.bench.platform.host().track(mob);
    return mob;
  }

  private EntityDamageByEntityEvent strike(EntityRef victim, double damage) {
    return rig.bench.adapt.post(new EntityDamageByEntityEvent(victim, rig.bench.player, rig.bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /** Hits the mob, lets it settle, then has it run one block farther from the player. */
  private void flee(FakeLiving mob) {
    strike(mob, 1D);
    wall.onTick();
    rig.bench.advance(2);
    Loc at = mob.location();
    mob.moveTo(new Loc(rig.bench.world, at.x(), at.y(), at.z() + 1D));
    wall.onTick();
    rig.bench.advance(2);
  }

  private List<BlockRef> standing() {
    List<BlockRef> found = new ArrayList<>();
    for (int x = -8; x <= 8; x++) {
      for (int z = 0; z <= 14; z++) {
        for (int y = Y; y <= Y + 3; y++) {
          BlockRef block = rig.bench.world.blockAt(x, y, z);
          if (block.type().equals(GRASS)) {
            found.add(block);
          }
        }
      }
    }
    return found;
  }

  @Test
  void aHitMobFleeingPastFiveBlocksRaisesAWallAheadOfIt() {
    learn(1);
    FakeLiving zombie = mob("zombie", 6.5D);

    flee(zombie);

    assertThat(standing()).hasSize(6).allSatisfy((BlockRef block) -> assertThat(block.z()).isEqualTo(9));
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aMobThatWasNeverHitIsNotWalled() {
    learn(1);
    FakeLiving zombie = mob("zombie", 6.5D);
    wall.onTick();
    rig.bench.advance(2);
    zombie.moveTo(new Loc(rig.bench.world, 0.5D, Y, 7.5D));
    wall.onTick();
    rig.bench.advance(2);

    assertThat(standing()).isEmpty();
  }

  @Test
  void aMobInsideFiveBlocksIsNotWalled() {
    learn(1);
    FakeLiving zombie = mob("zombie", 2.5D);

    flee(zombie);

    assertThat(standing()).isEmpty();
  }

  @Test
  void wallWidthAndDurationGrowWithTheLevel() {
    learn(3);
    FakeLiving zombie = mob("zombie", 6.5D);

    flee(zombie);

    assertThat(standing()).hasSize(10);
    rig.bench.advance(90);
    assertThat(standing()).hasSize(10);
    rig.bench.advance(30);
    assertThat(standing()).isEmpty();
  }

  @Test
  void aLevelOneWallSinksAfterThreeSeconds() {
    learn(1);
    FakeLiving zombie = mob("zombie", 6.5D);

    flee(zombie);
    rig.bench.advance(50);
    assertThat(standing()).hasSize(6);
    rig.bench.advance(20);

    assertThat(standing()).isEmpty();
  }

  @Test
  void playersAreNeverWalled() {
    learn(1);
    FakePlayer other = rig.bench.platform.player("Runner", 0.5D, Y, 6.5D);

    flee(other);

    assertThat(standing()).isEmpty();
  }

  @Test
  void bossesAndFliersAreNeverWalled() {
    learn(1);
    FakeLiving warden = mob("warden", 6.5D);
    FakeLiving phantom = mob("phantom", 6.5D);

    flee(warden);
    flee(phantom);

    assertThat(standing()).isEmpty();
  }

  @Test
  void aWallIsRefusedOverWater() {
    learn(1);
    FakeLiving zombie = mob("zombie", 6.5D);
    for (int x = -2; x <= 2; x++) {
      rig.bench.world.set(new BlockPos(x, Y - 1, 9), FakeBlockState.of("water"));
    }

    flee(zombie);

    assertThat(standing()).isEmpty();
  }

  @Test
  void aWallIsRefusedWhereYouMayNotBuild() {
    learn(1);
    FakeLiving zombie = mob("zombie", 6.5D);
    Protector claimed = new Protector() {
      @Override
      public String name() {
        return "no-build";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE;
      }
    };
    AdaptApi.protection().register(claimed);
    try {
      flee(zombie);

      assertThat(standing()).isEmpty();
    } finally {
      AdaptApi.protection().unregister(claimed);
    }
  }

  @Test
  void theNextHitKeepsTheApexRampAndAddsAStack() {
    learn(1);
    ApexPredator apex = rig.bench.upgrade("hunter", ApexPredator.class, 1);
    FakeLiving zombie = mob("zombie", 6.5D);
    long now = System.currentTimeMillis();
    apex.ramps.set(rig.bench.player.uuid(), zombie.uuid(), 2, now);

    flee(zombie);
    int before = apex.ramps.stacks(rig.bench.player.uuid(), zombie.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    strike(zombie, 4D);
    int after = apex.ramps.stacks(rig.bench.player.uuid(), zombie.uuid(), apex.getDecayMillis(), System.currentTimeMillis());

    assertThat(before).isGreaterThanOrEqualTo(2);
    assertThat(after).isGreaterThan(before);
  }

  @Test
  void withoutARampTheNextHitDealsThePlainBonusOnce() {
    learn(1);
    FakeLiving zombie = mob("zombie", 6.5D);

    flee(zombie);
    EntityDamageByEntityEvent first = strike(zombie, 4D);
    EntityDamageByEntityEvent second = strike(zombie, 4D);

    assertThat(first.damage()).isEqualTo(5D);
    assertThat(second.damage()).isEqualTo(4D);
  }

  @Test
  void theSameMobIsNotWalledAgainWithinTenSeconds() {
    learn(1);
    FakeLiving zombie = mob("zombie", 6.5D);
    flee(zombie);
    rig.bench.advance(80);
    assertThat(standing()).isEmpty();

    flee(zombie);

    assertThat(standing()).isEmpty();
  }
}
