package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.taming.TameInterceptor;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeDisplay;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeProjectile;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** The taming lane's shared reads: bites, kills, Last Breath saves, Guardian Instinct intercepts and wolf trips. */
class PetEventsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTaming.class, SkillArchitect.class));
    bench.kit.mutate("taming", "architect");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPetsMeleeHitIsItsBiteButAHitOnItsOwnerIsNot() {
    PetMob wolf = PetMob.pet(bench.platform, bench.player, 1.5D, 0.5D);
    PetMob cow = PetMob.animal(bench.platform, Id.minecraft("cow"), 3.5D, 0.5D);

    assertThat(PetEvents.biter(bite(wolf, cow))).isSameAs(wolf);
    assertThat(PetEvents.biter(new EntityDamageByEntityEvent(bench.player, wolf, wolf, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY))).isNull();
    assertThat(PetEvents.owner(wolf)).isSameAs(bench.player);
  }

  @Test
  void aKillByAPetNamesThePet() {
    PetMob wolf = PetMob.pet(bench.platform, bench.player, 1.5D, 0.5D);
    PetMob cow = PetMob.animal(bench.platform, Id.minecraft("cow"), 3.5D, 0.5D);

    EntityDeathEvent death = new EntityDeathEvent(cow, null, wolf, wolf, DamageCause.ENTITY_ATTACK, List.of(), 0);

    assertThat(PetEvents.killer(death)).isSameAs(wolf);
  }

  @Test
  void bloodBondsSaveSpendsThePetsCooldown() {
    BloodBond bond = bench.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = PetMob.pet(bench.platform, bench.player, 1.5D, 0.5D);
    wolf.setHealth(2D);

    EntityDamageEvent hit = bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bond.saveSpent(bench.player, wolf)).isTrue();
    assertThat(wolf.health()).isEqualTo(1D);
  }

  @Test
  void withoutBloodBondNoSaveIsSeen() {
    PetMob wolf = PetMob.pet(bench.platform, bench.player, 1.5D, 0.5D);
    wolf.setHealth(2D);

    EntityDamageEvent hit = bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, FinalDamage.IDENTITY));

    assertThat(hit.isCancelled()).isFalse();
  }

  @Test
  void onlyAcceptedInterceptsNotifyDefensesWithTheChosenPetAndItsShare() {
    BloodBond bond = bench.upgrade("taming", BloodBond.class, 3);
    PetMob near = PetMob.pet(bench.platform, bench.player, 1.5D, 0.5D);
    PetMob far = PetMob.pet(bench.platform, bench.player, 6.5D, 0.5D);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 8D, 62D, 0.5D)));
    EntityDamageByEntityEvent shot = new EntityDamageByEntityEvent(bench.player, arrow, arrow, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 5D, false, FinalDamage.IDENTITY);
    List<TameInterceptor.Interception> hits = new ArrayList<>();
    Subscription hook = TameInterceptor.onIntercept((PlayerRef owner, TameInterceptor.Interception hit) -> hits.add(hit));
    try {
      shot.setCancelled(true);
      bench.adapt.post(shot);
      assertThat(hits).isEmpty();
      new TameInterceptor(bond).intercept(bench.player, arrow, 5D, 12D, 0.6D, 1D);
      assertThat(hits).hasSize(1);
      assertThat(hits.getFirst().pet()).isSameAs(near);
      assertThat(hits.getFirst().shot()).isSameAs(arrow);
      assertThat(hits.getFirst().damage()).isEqualTo(2D);
      assertThat(near.health()).as("still leaping").isEqualTo(20D);
      bench.advance(6);
      assertThat(near.health()).isEqualTo(18D);
      assertThat(far.health()).isEqualTo(20D);
    } finally {
      hook.cancel();
    }
    new TameInterceptor(bond).intercept(bench.player, null, 5D, 12D, 0.6D, 1D);
    assertThat(hits).hasSize(1);
  }

  @Test
  void aWolfRunsToAnItemAndBringsItBack() {
    PetMob wolf = PetMob.pet(bench.platform, bench.player, 2.5D, 0.5D);
    Loc spot = new Loc(bench.world, 10.5D, 61D, 0.5D);
    FakeItemEntity bone = bench.world.add(new FakeItemEntity(spot, FakeItem.of("bone")));
    bench.world.spawnDisplays();
    WolfErrands errands = new WolfErrands((TamingFetch) bench.registry.getAdaptation(TamingFetch.ID));

    assertThat(errands.idleWolf(bench.player, 8D, spot, (MobRef mob) -> true)).isSameAs(wolf);
    assertThat(errands.send(bench.player, wolf, spot, bone.uuid(), 1.2D, 10_000L, WolfErrands.item(bone, WolfErrands.toInventory()))).isTrue();
    bench.advance(1);
    assertThat(wolf.pathedTo()).isEqualTo(spot);
    assertThat(errands.claimed(bone.uuid())).isTrue();

    wolf.moveTo(spot);
    bench.advance(5);
    assertThat(bone.isValid()).isFalse();
    FakeDisplay mouth = bench.world.displays().stream()
        .filter((FakeDisplay display) -> display.look().equals(Id.minecraft("bone"))).findFirst().orElseThrow();
    bench.advance(1);
    assertThat(mouth.shownTo(bench.player)).isTrue();
    assertThat(mouth.isValid()).isTrue();
    wolf.moveTo(bench.player.location());
    bench.advance(5);
    assertThat(mouth.isValid()).as("handed over").isFalse();

    assertThat(bench.player.inventory().contains(Id.minecraft("bone"), 1)).isTrue();
    assertThat(errands.running(bench.player.uuid())).isZero();
  }

  private EntityDamageByEntityEvent bite(PetMob pet, PetMob victim) {
    return new EntityDamageByEntityEvent(victim, pet, pet, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 3D,
        false, FinalDamage.IDENTITY);
  }
}
