package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.testkit.AbilityHitLiving;
import art.arcane.adapt.testkit.FakeItem;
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
import static org.assertj.core.api.Assertions.within;

/** Axes leading Enchanting, third ability: Inscribed Ground spreads every axe swing to the whole glyph circle. */
class InscribedGroundTest {
  private static final double HIT = 6D;
  private static final Id ZOMBIE = Id.minecraft("zombie");

  @TempDir
  Path data;

  private AxesBench axes;
  private SignatureBench bench;
  private SunderingCleave cleave;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillEnchanting.class));
    bench = axes.bench;
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.player.setLevel(10);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aCastSpendsTwoLevelsAndDrawsTheRing() {
    learn(1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_INSCRIBED_GROUND);

    PlayerInteractEvent click = cast();

    assertThat(bench.player.level()).isEqualTo(8);
    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
    assertThat(cues).isNotEmpty();
  }

  @Test
  void noCastBelowTwoLevels() {
    learn(1);
    bench.player.setLevel(1);
    FakeLiving primary = mob(ZOMBIE, 0.5D, 2.5D);
    FakeLiving behind = mob(ZOMBIE, 0.5D, -1.5D);

    cast();
    hit(primary);

    assertThat(bench.player.level()).isEqualTo(1);
    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void aSwingInsideStrikesEveryHostileInsideAtTheFullHit() {
    learn(1);
    FakeLiving primary = mob(ZOMBIE, 0.5D, 2.5D);
    FakeLiving behind = mob(ZOMBIE, 0.5D, -1.5D);
    FakeLiving left = mob(ZOMBIE, -1.5D, 0.5D);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_INSCRIBED_GROUND);

    cast();
    hit(primary);

    assertThat(behind.damageTaken()).isCloseTo(HIT, within(1.0E-6D));
    assertThat(left.damageTaken()).isCloseTo(HIT, within(1.0E-6D));
    assertThat(cleave.stacks(bench.player, behind)).isEqualTo(1);
    assertThat(cues.size()).isGreaterThanOrEqualTo(3);
  }

  @Test
  void theRadiusAndDurationGrowWithLevel() {
    InscribedGround ground = learn(3);
    FakeLiving primary = mob(ZOMBIE, 0.5D, 2.5D);
    FakeLiving far = mob(ZOMBIE, 0.5D, -4.0D);

    cast();
    hit(primary);

    assertThat(far.damageTaken()).isCloseTo(HIT, within(1.0E-6D));
    assertThat(ground.radius(1)).isEqualTo(3D);
    assertThat(ground.radius(3)).isEqualTo(5D);
    assertThat(ground.durationMillis(1)).isEqualTo(6_000L);
    assertThat(ground.durationMillis(3)).isEqualTo(10_000L);
  }

  @Test
  void aSwingOutsideTheCircleDoesNothingExtra() {
    learn(1);
    cast();
    FakeLiving behind = mob(ZOMBIE, 0.5D, -1.5D);
    bench.player.teleport(new Loc(bench.world, 20.5D, SignatureBench.Y, 0.5D), null);
    FakeLiving primary = mob(ZOMBIE, 20.5D, 2.5D);

    hit(primary);

    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void theCircleEnds() {
    learn(1);
    cast();
    FakeLiving primary = mob(ZOMBIE, 0.5D, 2.5D);
    FakeLiving behind = mob(ZOMBIE, 0.5D, -1.5D);

    bench.advance(130);
    hit(primary);

    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void aSwingStrikesAtMostTwelve() {
    learn(3);
    FakeLiving primary = mob(ZOMBIE, 0.5D, 2.5D);
    List<FakeLiving> crowd = new ArrayList<>();
    for (int i = 0; i < 14; i++) {
      double angle = Math.PI + (i - 6.5D) * 0.2D;
      crowd.add(mob(ZOMBIE, 0.5D + Math.sin(angle) * 3D, 0.5D + Math.cos(angle) * 3D));
    }

    cast();
    hit(primary);

    long struck = crowd.stream().filter((FakeLiving zombie) -> zombie.damageTaken() > 0D).count();
    assertThat(struck).isEqualTo(12L);
  }

  @Test
  void playersInsideTakeAtMostFour() {
    learn(1);
    FakeLiving primary = mob(ZOMBIE, 0.5D, 2.5D);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, -1.5D);
    double[] taken = new double[1];
    bench.adapt.bus().register(new Object(), EntityDamageByEntityEvent.class,
        art.arcane.adapt.platform.event.EventPriority.MONITOR, false, (EntityDamageByEntityEvent e) -> {
          if (e.entity().uuid().equals(rival.uuid())) {
            taken[0] += e.damage();
          }
        });

    cast();
    hit(primary, 40D);

    assertThat(taken[0]).isLessThanOrEqualTo(4D + 1.0E-9D);
  }

  @Test
  void petsAndVillagersAreSkipped() {
    learn(1);
    FakeLiving primary = mob(ZOMBIE, 0.5D, 2.5D);
    FakeLiving villager = new AbilityHitLiving(bench.adapt, cleave, Id.minecraft("villager"),
        new Loc(bench.world, 0.5D, SignatureBench.Y, -1.5D));
    villager.trait(EntityTrait.VILLAGER);
    bench.world.add(villager);
    FakeLiving wolf = new AbilityHitLiving(bench.adapt, cleave, Id.minecraft("wolf"),
        new Loc(bench.world, -1.5D, SignatureBench.Y, 0.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    bench.world.add(wolf);

    cast();
    hit(primary);

    assertThat(villager.damageTaken()).isZero();
    assertThat(wolf.damageTaken()).isZero();
  }

  private InscribedGround learn(int level) {
    bench.ability("axes", "enchanting", AbilitySlot.THIRD, level);
    cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    return bench.handler("axes", "enchanting", AbilitySlot.THIRD, InscribedGround.class);
  }

  private PlayerInteractEvent cast() {
    bench.player.setSneaking(true);
    PlayerInteractEvent click = bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, bench.player.inventory().mainHand(), bench.world.blockAt(0, 60, 0), BlockFace.UP, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
    bench.player.setSneaking(false);
    return click;
  }

  /** A hostile that, as on a server, fires a damage event when the player's arc strikes it. */
  private FakeLiving mob(Id type, double x, double z) {
    AbilityHitLiving mob = new AbilityHitLiving(bench.adapt, cleave, type, new Loc(bench.world, x, SignatureBench.Y, z));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.ARMOR, 4D);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    mob.setHealth(1000D);
    return bench.world.add(mob);
  }

  private void hit(LivingRef target) {
    hit(target, HIT);
  }

  private void hit(LivingRef target, double damage) {
    bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
    bench.advance(1);
  }
}
