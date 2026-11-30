package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsMachete;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

/** {@link SignatureBench} with the Machete swings and grindstone rituals the Swords Machete and ritual tests share. */
final class HoningBench {
  final SignatureBench bench;

  HoningBench(Path data, Class<? extends SimpleSkill<?>> partner) {
    bench = new SignatureBench(data, List.of(SkillSwords.class, partner));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  void close() {
    bench.close();
  }

  /** Learns the ability in {@code slot} of Swords leading {@code partner} at {@code level}. */
  void ability(String partner, AbilitySlot slot, int level) {
    bench.ability("swords", partner, slot, level);
  }

  /** Sets the player's level in the adaptation {@code id} of {@code skill}, as if learned. */
  <A extends Adaptation<?>> A learn(String skill, Id id, Class<A> type, int level) {
    A adaptation = type.cast(bench.registry.getAdaptation(id));
    bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
    return adaptation;
  }

  SwordsMachete machete(int level) {
    return learn("swords", SwordsMachete.ID, SwordsMachete.class, level);
  }

  /** Learns Whetstone Ritual, clearing the sharpness and timer an earlier test left on the shared adaptation. */
  SwordsWhetstoneRitual ritual(int level) {
    SwordsWhetstoneRitual ritual = learn("swords", SwordsWhetstoneRitual.ID, SwordsWhetstoneRitual.class, level);
    ritual.sharpUntil.remove(bench.player.uuid());
    ritual.ritualCooldown.clear(bench.player.uuid());
    return ritual;
  }

  /** The block at the center of the player's Machete sphere. */
  BlockPos swingCenter() {
    Loc eye = bench.player.eyeLocation();
    return eye.add(bench.player.location().direction().multiply(2.25D)).add(0, -0.5D, 0).blockPos();
  }

  void set(BlockPos at, String state) {
    bench.world.set(at, FakeBlockState.of(state));
  }

  BlockRef block(BlockPos at) {
    return bench.world.blockAt(at.x(), at.y(), at.z());
  }

  /** A main-hand left click in the air with what the player holds: one Machete swing. */
  PlayerInteractEvent swing() {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** A sneaking main-hand right click on a grindstone placed beside the player: one Whetstone Ritual attempt. */
  PlayerInteractEvent grind() {
    BlockPos at = new BlockPos(0, SignatureBench.Y, 2);
    set(at, "grindstone");
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block(at), BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
