package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntitySpellCastEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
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

/** Blocking leading Enchanting, third ability: Unweaving Bash switches off armor enchantments and cuts off casters. */
class UnweavingBashTest {
  private static final int Y = SignatureBench.Y;
  private static final double ARMOR = 20D;
  private static final double KEPT = 1D - 16 * 0.04D;
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final List<EquipmentSlot> PIECES = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "enchanting", SkillEnchanting.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBashedZombieInProtectionFourTakesPlainArmorDamageForFourSeconds() {
    shield.ability(AbilitySlot.THIRD, 1, UnweavingBash.class);
    FakeLiving target = armored(shield.zombie(0.5D, 2D));

    shield.bash(target, 4D);

    assertPlainArmor(struck(target, 6D), 6D);
    shield.bench.advance(79);
    assertPlainArmor(struck(target, 6D), 6D);
    shield.bench.advance(2);
    assertThat(struck(target, 6D).damage()).isEqualTo(6D);
  }

  @Test
  void theTopLevelHoldsSixSeconds() {
    shield.ability(AbilitySlot.THIRD, 3, UnweavingBash.class);
    FakeLiving target = armored(shield.zombie(0.5D, 2D));

    shield.bash(target, 4D);
    shield.bench.advance(115);

    assertPlainArmor(struck(target, 6D), 6D);
    shield.bench.advance(6);
    assertThat(struck(target, 6D).damage()).isEqualTo(6D);
  }

  @Test
  void aPlayerIsUnwovenForOneAndAHalfSecondsAndKeepsEveryEffect() {
    shield.ability(AbilitySlot.THIRD, 1, UnweavingBash.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, Y, 2D);
    armored(rival);
    rival.addEffect(EffectInstance.of(Id.minecraft("strength"), 400, 1));
    rival.setAbsorption(4D);

    shield.bash(rival, 1D);

    assertPlainArmor(struck(rival, 6D), 6D);
    shield.bench.advance(31);
    assertThat(struck(rival, 6D).damage()).isEqualTo(6D);
    assertThat(rival.hasEffect(Id.minecraft("strength"))).isTrue();
    assertThat(rival.absorption()).isEqualTo(4D);
  }

  @Test
  void thornsDoNotReflectWhileUnwoven() {
    shield.ability(AbilitySlot.THIRD, 1, UnweavingBash.class);
    FakeLiving target = armored(shield.zombie(0.5D, 2D));
    target.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("diamond_chestplate", 528).enchant("protection", 4).enchant("thorns", 3));

    shield.bash(target, 4D);
    EntityDamageByEntityEvent thorns = BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(
        shield.bench.player, target, target, DamageCause.THORNS, Id.minecraft("thorns"), 3D, false, FinalDamage.IDENTITY));

    assertThat(thorns.isCancelled()).isTrue();
  }

  @Test
  void armorEnchantmentsAreUnchangedAfterTheWindow() {
    shield.ability(AbilitySlot.THIRD, 3, UnweavingBash.class);
    FakeLiving target = armored(shield.zombie(0.5D, 2D));

    shield.bash(target, 4D);
    shield.bench.advance(200);

    for (EquipmentSlot slot : PIECES) {
      assertThat(target.equipment(slot).enchantmentLevel(PROTECTION)).isEqualTo(4);
    }
  }

  @Test
  void aPlainHitUnweavesNothing() {
    shield.ability(AbilitySlot.THIRD, 3, UnweavingBash.class);
    FakeLiving target = armored(shield.zombie(0.5D, 2D));

    shield.bench.kit.hit(shield.bench.player, target, 4D, false);

    assertThat(struck(target, 6D).damage()).isEqualTo(6D);
  }

  @Test
  void aBashedEvokerCannotCastForThreeSeconds() {
    shield.ability(AbilitySlot.THIRD, 1, UnweavingBash.class);
    FakeLiving evoker = shield.bench.world.add(new FakeLiving(Id.minecraft("evoker"), at(2D)));

    shield.bash(evoker, 1D);

    assertThat(cast(evoker).isCancelled()).isTrue();
    FakeEntity fangs = shield.bench.world.add(new FakeEntity(Id.minecraft("evoker_fangs"), at(0.5D)));
    EntityDamageByEntityEvent bite = BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(
        shield.bench.player, fangs, evoker, DamageCause.MAGIC, Id.minecraft("indirect_magic"), 6D, false, FinalDamage.IDENTITY));
    assertThat(bite.isCancelled()).isTrue();
    FakeLiving vex = new FakeLiving(Id.minecraft("vex"), at(2D));
    assertThat(shield.bench.adapt.post(new CreatureSpawnEvent(vex, at(2D), CreatureSpawnEvent.Reason.SPELL, evoker))
        .isCancelled()).isTrue();

    shield.bench.advance(61);
    assertThat(cast(evoker).isCancelled()).isFalse();
  }

  @Test
  void aBashedWitchStopsDrinkingAndCannotDrinkForThreeSeconds() {
    shield.ability(AbilitySlot.THIRD, 1, UnweavingBash.class);
    FakeLiving witch = shield.bench.world.add(new FakeLiving(Id.minecraft("witch"), at(2D)));
    witch.setActiveItem(FakeItem.of("potion"));

    shield.bash(witch, 1D);

    assertThat(witch.activeItem().isEmpty()).isTrue();
    assertThat(drink(witch).isCancelled()).isTrue();
    shield.bench.advance(61);
    assertThat(drink(witch).isCancelled()).isFalse();
  }

  @Test
  void aBashedVexIsUnmade() {
    shield.ability(AbilitySlot.THIRD, 1, UnweavingBash.class);
    FakeLiving vex = shield.bench.world.add(new FakeLiving(Id.minecraft("vex"), at(2D)));

    shield.bash(vex, 1D);

    assertThat(vex.isValid()).isFalse();
  }

  private static <L extends LivingRef> L armored(L wearer) {
    for (EquipmentSlot slot : PIECES) {
      wearer.setEquipment(slot, FakeItem.tool("diamond_helmet", 400).enchant("protection", 4));
    }
    if (wearer instanceof FakeLiving living) {
      living.setAttributeBase(Attributes.ARMOR, ARMOR);
      living.setAttributeBase(Attributes.ARMOR_TOUGHNESS, 0D);
    }
    return wearer;
  }

  /** Another zombie hits the target, so no bash rides the hit. */
  private EntityDamageByEntityEvent struck(LivingRef target, double damage) {
    FakeLiving other = shield.zombie(4.5D, 4D);
    return BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(target, other, other,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private static void assertPlainArmor(EntityDamageByEntityEvent hit, double damage) {
    assertThat(hit.damage()).isGreaterThan(damage);
    assertThat(CombatMath.armorReduced(hit.damage(), ARMOR, 0D) * KEPT)
        .isCloseTo(CombatMath.armorReduced(damage, ARMOR, 0D), within(1.0E-4D));
  }

  private EntitySpellCastEvent cast(FakeLiving caster) {
    return shield.bench.adapt.post(new EntitySpellCastEvent(caster, EntitySpellCastEvent.FANGS));
  }

  private EntityPotionEffectEvent drink(FakeLiving witch) {
    return shield.bench.adapt.post(new EntityPotionEffectEvent(witch, Id.minecraft("regeneration"), null,
        EffectInstance.of(Id.minecraft("regeneration"), 900, 0), EntityPotionEffectEvent.Action.ADDED,
        EntityPotionEffectEvent.Cause.POTION_DRINK));
  }

  private Loc at(double z) {
    return new Loc(shield.bench.world, 0.5D, Y, 0.5D + z);
  }
}
