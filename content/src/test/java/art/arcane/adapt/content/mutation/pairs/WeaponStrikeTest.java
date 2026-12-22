package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class WeaponStrikeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PairAbility<?> owner;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    owner = SafeTeleportTest.owner(bench);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 7D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShareOfADiamondSwordLandsWithItsSharpness() {
    FakeLiving zombie = SafeTeleportTest.creature(bench, "zombie", 2D);
    ItemRef sword = item("diamond_sword");
    sword.setEnchantment(Id.minecraft("sharpness"), 1);

    assertThat(WeaponStrike.strike(owner, bench.player, zombie, sword, 0.5D, 0.1D, Vec3.ZERO)).isTrue();

    assertThat(zombie.damageTaken()).isCloseTo(3.5D + 1D, within(1.0E-6D));
    assertThat(sword.damage()).isZero();
  }

  @Test
  void fireAspectLightsAndKnockbackPushesAlongTheHeading() {
    FakeLiving zombie = SafeTeleportTest.creature(bench, "zombie", 2D);
    ItemRef sword = item("iron_sword");
    sword.setEnchantment(Id.minecraft("fire_aspect"), 2);
    sword.setEnchantment(Id.minecraft("knockback"), 1);

    WeaponStrike.strike(owner, bench.player, zombie, sword, 1D, 1D, new Vec3(0.4D, 0.1D, 0D));

    assertThat(zombie.fireTicks()).isEqualTo(2 * WeaponStrike.FIRE_TICKS_PER_LEVEL);
    assertThat(zombie.velocity().x()).isCloseTo(0.4D + WeaponStrike.KNOCKBACK_PER_LEVEL, within(1.0E-6D));
    assertThat(zombie.velocity().y()).isCloseTo(0.1D, within(1.0E-6D));
  }

  @Test
  void aPlayerTakesThePlayerShare() {
    FakePlayer rival = bench.platform.player("Rival", 2D, SignatureBench.Y, 0D);
    double before = rival.health();

    assertThat(WeaponStrike.strike(owner, bench.player, rival, item("iron_sword"), 0.5D, 0.1D, Vec3.ZERO)).isTrue();

    assertThat(before - rival.health()).isCloseTo(0.7D, within(1.0E-6D));
  }

  @Test
  void anAllyOrAPlayerUnderNoPvpIsRefused() {
    FakeLiving pet = SafeTeleportTest.creature(bench, "wolf", 2D);
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(bench.player.uuid());
    FakePlayer rival = bench.platform.player("Rival", 3D, SignatureBench.Y, 0D);
    Protector noPvp = new NoPvp();
    AdaptApi.protection().register(noPvp);
    try {
      assertThat(WeaponStrike.strike(owner, bench.player, pet, item("iron_sword"), 1D, 1D, Vec3.ZERO)).isFalse();
      assertThat(WeaponStrike.strike(owner, bench.player, rival, item("iron_sword"), 1D, 1D, Vec3.ZERO)).isFalse();
      assertThat(pet.damageTaken()).isZero();
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }
  }

  private ItemRef item(String type) {
    return bench.platform.items().create(Id.minecraft(type), 1);
  }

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
}
