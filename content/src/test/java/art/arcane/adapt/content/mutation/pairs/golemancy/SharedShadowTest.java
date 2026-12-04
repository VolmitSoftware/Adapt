package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SharedShadowTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillStealth.class;
  }

  @Override
  String partner() {
    return "stealth";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void withoutShadowmeldFollowersStayVisible() {
    learn(3);
    SharedShadow shadow = handler(SharedShadow.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D).mode(GolemMode.FOLLOW);

    shadow.pulse(bench.player);
    bench.advance(2);

    assertThat(StealthShadowmeld.isMelded(bench.player)).isFalse();
    assertThat(golem.mob().isInvisible()).isFalse();
  }

  @Test
  void aShadedFollowerIsShownBeforeItsChunkUnloads() {
    learn(3);
    rig.learn("stealth", UmbralForm.class, 1);
    SharedShadow shadow = handler(SharedShadow.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D).mode(GolemMode.FOLLOW);
    bench.player.setSneaking(true);
    bench.player.setInvisible(true);
    shadow.pulse(bench.player);
    bench.advance(2);
    boolean hid = golem.mob().isInvisible();

    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.UNLOAD,
        List.of(golem.mob())));

    assertThat(hid).isTrue();
    assertThat(golem.mob().isInvisible()).isFalse();
  }

  @Test
  void aFollowerSavedWhileShadedIsShownWhenItLoads() {
    learn(3);
    SharedShadow shadow = handler(SharedShadow.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D).mode(GolemMode.FOLLOW);
    bench.player.setSneaking(true);
    bench.player.setInvisible(true);
    shadow.pulse(bench.player);
    bench.advance(2);

    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD,
        List.of(golem.mob())));

    assertThat(golem.mob().isInvisible()).isFalse();
  }
}
