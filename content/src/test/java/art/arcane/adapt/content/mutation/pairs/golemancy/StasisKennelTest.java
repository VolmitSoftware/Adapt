package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.GrandOverseer;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Taming, third ability: Stasis Kennel holds a pet in place with the Crook. */
class StasisKennelTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillTaming.class;
  }

  @Override
  String partner() {
    return "taming";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void theCrookHoldsYourPetInStasis() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(GolemItems.crook());
    FakeLiving wolf = pet(2.5D);

    PlayerInteractEntityEvent e = click(wolf);

    assertThat(e.isCancelled()).isTrue();
    assertThat(wolf.hasAi()).isFalse();
    assertThat(wolf.isInvulnerable()).isTrue();
  }

  @Test
  void aSecondClickWakesIt() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(GolemItems.crook());
    FakeLiving wolf = pet(2.5D);

    click(wolf);
    click(wolf);

    assertThat(wolf.hasAi()).isTrue();
    assertThat(wolf.isInvulnerable()).isFalse();
  }

  @Test
  void theFirstLevelHoldsOnePet() {
    learn(1);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(GolemItems.crook());
    FakeLiving first = pet(2.5D);
    FakeLiving second = pet(3.5D);

    click(first);
    click(second);

    assertThat(first.hasAi()).isFalse();
    assertThat(second.hasAi()).isTrue();
  }

  @Test
  void withoutTheCrookNothingHappens() {
    learn(3);
    rig.learn("golemancy", GrandOverseer.class, 1);
    bench.player.holding(FakeItem.of("stick"));
    FakeLiving wolf = pet(2.5D);

    click(wolf);

    assertThat(wolf.hasAi()).isTrue();
  }

  private FakeLiving pet(double x) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    return bench.world.add(wolf);
  }

  private PlayerInteractEntityEvent click(FakeLiving pet) {
    return bench.adapt.post(new PlayerInteractEntityEvent(bench.player, pet, Hand.MAIN_HAND, new Vec3(0D, 0.5D, 0D)));
  }
}
