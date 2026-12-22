package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TargetRulesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void bossKindsAndHeavyMobsAreBosses() {
    assertThat(TargetRules.isBoss(Mob.at(bench.platform, "warden", 2D))).isTrue();
    assertThat(TargetRules.isBoss(Mob.at(bench.platform, "wither", 2D))).isTrue();
    assertThat(TargetRules.isBoss(Mob.at(bench.platform, "zombie", 2D))).isFalse();
    Mob tagged = Mob.at(bench.platform, "zombie", 2D);
    tagged.trait(EntityTrait.BOSS);
    assertThat(TargetRules.isBoss(tagged)).isTrue();

    Mob heavy = Mob.at(bench.platform, "zombie", 3D);
    heavy.setAttributeBase(Attributes.MAX_HEALTH, 200D);
    assertThat(TargetRules.isBoss(heavy)).isTrue();
    assertThat(TargetRules.isBoss(heavy, 250D)).isFalse();
  }

  @Test
  void aRaiderUnderABannerIsACaptain() {
    Mob pillager = Mob.at(bench.platform, "pillager", 2D);
    assertThat(TargetRules.isBoss(pillager)).isFalse();

    pillager.setEquipment(EquipmentSlot.HEAD, bench.platform.items().create(Id.minecraft("white_banner"), 1));

    assertThat(TargetRules.isBoss(pillager)).isTrue();
  }

  @Test
  void everyClaimedKindIsClaimed() {
    Mob named = Mob.at(bench.platform, "zombie", 2D);
    named.setCustomName("Steve", true);
    Mob pet = Mob.at(bench.platform, "wolf", 3D);
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(bench.player.uuid());
    Mob built = Mob.at(bench.platform, "iron_golem", 4D);
    built.setPlayerCreated(true);
    Mob ridden = Mob.at(bench.platform, "horse", 5D);
    ridden.addPassenger(bench.player);
    Mob saddled = Mob.at(bench.platform, "pig", 6D);
    saddled.setEquipment(EquipmentSlot.SADDLE, bench.platform.items().create(Id.minecraft("saddle"), 1));

    assertThat(TargetRules.claimed(bench.player)).isTrue();
    assertThat(TargetRules.claimed(named)).isTrue();
    assertThat(TargetRules.claimed(Mob.at(bench.platform, "wandering_trader", 7D))).isTrue();
    assertThat(TargetRules.claimed(Mob.at(bench.platform, "villager", 8D))).isTrue();
    assertThat(TargetRules.claimed(Mob.at(bench.platform, "armor_stand", 9D))).isTrue();
    assertThat(TargetRules.claimed(pet)).isTrue();
    assertThat(TargetRules.claimed(built)).isTrue();
    assertThat(TargetRules.claimed(ridden)).isTrue();
    assertThat(TargetRules.claimed(saddled)).isTrue();
    assertThat(TargetRules.claimed(Mob.at(bench.platform, "iron_golem", 10D))).isFalse();
    assertThat(TargetRules.claimed(Mob.at(bench.platform, "zombie", 11D))).isFalse();
  }

  @Test
  void teammatesAndOwnPetsAreAlliesButNotSomeoneElsesPet() {
    FakePlayer mate = bench.platform.player("Mate", 3D, SignatureBench.Y, 0D);
    FakePlayer stranger = bench.platform.player("Stranger", 4D, SignatureBench.Y, 0D);
    bench.player.addTeammate(mate);
    Mob own = Mob.at(bench.platform, "wolf", 2D);
    own.trait(EntityTrait.TAMEABLE);
    own.setTameOwner(bench.player.uuid());
    Mob theirs = Mob.at(bench.platform, "wolf", 5D);
    theirs.trait(EntityTrait.TAMEABLE);
    theirs.setTameOwner(stranger.uuid());

    assertThat(TargetRules.isAlly(bench.player, bench.player)).isTrue();
    assertThat(TargetRules.isAlly(bench.player, mate)).isTrue();
    assertThat(TargetRules.isAlly(bench.player, stranger)).isFalse();
    assertThat(TargetRules.isAlly(bench.player, own)).isTrue();
    assertThat(TargetRules.isAlly(bench.player, theirs)).isFalse();
  }

  @Test
  void aMountBeingRiddenCannotBeMovedButAPlainMobAndOwnPetCan() {
    Mob zombie = Mob.at(bench.platform, "zombie", 2D);
    Mob horse = Mob.at(bench.platform, "horse", 3D);
    FakePlayer rider = bench.platform.player("Rider", 3D, SignatureBench.Y, 0D);
    horse.addPassenger(rider);
    Mob own = Mob.at(bench.platform, "wolf", 4D);
    own.trait(EntityTrait.TAMEABLE);
    own.setTameOwner(bench.player.uuid());

    assertThat(TargetRules.movable(bench.player, zombie)).isTrue();
    assertThat(TargetRules.movable(bench.player, own)).isTrue();
    assertThat(TargetRules.movable(bench.player, horse)).isFalse();
    assertThat(TargetRules.movable(bench.player, Mob.at(bench.platform, "warden", 5D))).isFalse();
    assertThat(TargetRules.movable(bench.player, Mob.at(bench.platform, "villager", 6D))).isFalse();
  }

  @Test
  void harmableRefusesAPlayerWhenRegionPvpIsOffAndAlwaysRefusesAllies() {
    Adaptation<?> owner = PairAbility.owned(StealthCore.ID, StealthCore.class);
    FakePlayer stranger = bench.platform.player("Stranger", 3D, SignatureBench.Y, 0D);
    FakePlayer mate = bench.platform.player("Mate", 4D, SignatureBench.Y, 0D);
    bench.player.addTeammate(mate);
    Mob zombie = Mob.at(bench.platform, "zombie", 2D);

    assertThat(TargetRules.harmable(owner, bench.player, zombie)).isTrue();
    assertThat(TargetRules.harmable(owner, bench.player, stranger)).isTrue();
    assertThat(TargetRules.harmable(owner, bench.player, mate)).isFalse();

    Protector noPvp = new NoPvp();
    AdaptApi.protection().register(noPvp);
    try {
      assertThat(TargetRules.harmable(owner, bench.player, stranger)).isFalse();
      assertThat(TargetRules.harmable(owner, bench.player, zombie)).isTrue();
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }
  }

  /** A region where players may not hurt each other. */
  private static final class NoPvp implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.PVP;
    }
  }

  /** A mob fake for the pair helper tests that keeps its target and what it was told to walk to. */
  static final class Mob extends FakeLiving implements MobRef {
    private LivingRef target;
    private Loc pathedTo;
    private boolean playerCreated;

    Mob(Id type, Loc at) {
      super(type, at);
    }

    /** A tracked mob at full 20 health on the bench line, {@code x} blocks east of the origin. */
    static Mob at(TestPlatform platform, String type, double x) {
      Mob mob = platform.world().add(new Mob(Id.minecraft(type), new Loc(platform.world(), x, SignatureBench.Y, 0D)));
      mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
      mob.setHealth(20D);
      if ("villager".equals(type) || "wandering_trader".equals(type)) {
        mob.trait(EntityTrait.VILLAGER);
      }
      if ("armor_stand".equals(type)) {
        mob.trait(EntityTrait.ARMOR_STAND);
      }
      platform.host().track(mob);
      return mob;
    }

    Loc pathedTo() {
      return pathedTo;
    }

    @Override
    public double maxHealth() {
      return attributeValue(Attributes.MAX_HEALTH);
    }

    @Override
    public LivingRef target() {
      return target;
    }

    @Override
    public void setTarget(LivingRef target) {
      this.target = target;
    }

    @Override
    public boolean isAware() {
      return true;
    }

    @Override
    public void setAware(boolean aware) {
    }

    @Override
    public boolean pathTo(Loc destination, double speed) {
      pathedTo = destination;
      return true;
    }

    @Override
    public boolean hasPath() {
      return pathedTo != null;
    }

    @Override
    public void stopPathing() {
      pathedTo = null;
    }

    @Override
    public void lookAt(Loc target) {
    }

    @Override
    public boolean rangedAttack(LivingRef target) {
      return false;
    }

    @Override
    public boolean isPlayerCreated() {
      return playerCreated;
    }

    @Override
    public void setPlayerCreated(boolean created) {
      playerCreated = created;
    }

    @Override
    public int weatheringStage() {
      return 0;
    }

    @Override
    public boolean isWaxed() {
      return false;
    }

    @Override
    public void setWeathering(int stage, boolean waxed) {
    }

    @Override
    public CopperGolemState copperGolemState() {
      return CopperGolemState.IDLE;
    }

    @Override
    public void setCopperGolemState(CopperGolemState state) {
    }

    @Override
    public void setBurnsInDaylight(boolean burns) {
    }

    @Override
    public MobGoalsRef goals() {
      return TestPlatform.noop(MobGoalsRef.class);
    }
  }
}
